package engine.core;

import engine.cards.Card;
import engine.cards.Leader;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectText;
import engine.control.Decider;
import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.Option;
import engine.player.Player;
import engine.zones.Zone;
import engine.zones.ZoneType;

import java.util.ArrayList;
import java.util.List;

/**
 * The choices made while an effect resolves or a cost is paid, asked through
 * {@link Decider} (controller-layer.md §1, #13 and #14, and the cost choices).
 * {@code GameEngine} installs it on {@link GameState} as the target, modal and
 * cost selector, so {@code EffectFactory} and {@code payActivationCost} ask the
 * right player without knowing about controllers.
 *
 * <ul>
 *   <li><b>Targets</b> ({@code EFFECT_TARGET}): one card per question, up to the
 *       effect's limit, each question with a pass option. Every target choice is
 *       treated as "up to N", since the compiled data doesn't say which aren't.</li>
 *   <li><b>"Choose one"</b> ({@code MODAL}): one entry per branch.</li>
 *   <li><b>Costs</b> ({@code COST_TRASH}, {@code COST_REST}, {@code COST_REVEAL}): one card per question,
 *       no pass: a cost must be paid in full.</li>
 * </ul>
 *
 * Labels never name a card the chooser can't see: face-down life cards and cards
 * in the other player's hand are described by position only.
 */
public final class EffectChoices {

    private final Decider decider;
    private final LegalMoves legalMoves;
    private final GameState state;

    public EffectChoices(GameState state, Decider decider, LegalMoves legalMoves) {
        this.state = state;
        this.decider = decider;
        this.legalMoves = legalMoves;
    }

    /** Points {@code state}'s target, modal and cost selectors at this. */
    public void install() {
        state.setTargetSelector(this::targets);
        state.setModalSelector(this::branch);
        state.setCostSelector(this::costCards);
        state.setCostConfirmer(this::payCost);
    }

    /** Whether to pay an ability's cost: "Pay (rest 3 DON!!)" or "Don't pay". */
    public boolean payCost(Player chooser, Card source, engine.cards.abilities.Ability ability) {
        String cost = LegalMoves.costLabel(ability.getCosts());
        String name = source.getData() != null ? source.getData().name() : "a card";
        Move move = decider.ask(new Decision(DecisionType.PAY_COST, chooser,
                name + "'s [" + EffectText.trigger(ability.getTriggerType()) + "]: pay " + cost + "?",
                List.of(new Option(new Move.Confirm(true), "Pay " + cost),
                        new Option(new Move.Confirm(false), "Don't pay (the effect doesn't happen)"))));
        return move instanceof Move.Confirm c && c.yes();
    }

    /** Up to {@code count} cards, one question each; the chooser can stop at any point. */
    public List<Card> targets(Player chooser, List<Card> candidates, int count, String prompt) {
        return pick(DecisionType.EFFECT_TARGET, chooser, candidates, count, prompt, true);
    }

    /** Exactly {@code count} cards to pay a cost, one question each. */
    public List<Card> costCards(DecisionType type, Player chooser, List<Card> candidates, int count, String prompt) {
        return pick(type, chooser, candidates, count, prompt, false);
    }

    /** The index of the chosen branch of a "choose one" effect. */
    public int branch(Player chooser, List<List<EffectData>> choices, String prompt) {
        List<Option> options = new ArrayList<>();
        for (int i = 0; i < choices.size(); i++) {
            options.add(new Option(new Move.PickBranch(i), EffectText.branch(choices.get(i))));
        }
        Move move = decider.ask(new Decision(DecisionType.MODAL, chooser, prompt, options));
        return ((Move.PickBranch) move).index();
    }

    private List<Card> pick(DecisionType type, Player chooser, List<Card> candidates, int count, String prompt,
                            boolean canStop) {
        List<Card> chosen = new ArrayList<>();
        List<Card> remaining = new ArrayList<>(candidates);
        while (chosen.size() < count && !remaining.isEmpty()) {
            List<Option> options = new ArrayList<>();
            for (Card c : remaining) {
                options.add(new Option(new Move.PickCard(c.getInstanceId()), label(c, chooser)));
            }
            if (canStop) {
                options.add(new Option(new Move.Pass(), chosen.isEmpty() ? "Choose none" : "Stop here"));
            }
            String question = count > 1 ? prompt + " (" + (chosen.size() + 1) + " of " + (canStop ? "up to " : "") + count + ")" : prompt;
            Move move = decider.ask(new Decision(type, chooser, question, options));
            if (!(move instanceof Move.PickCard pickCard)) break;
            Card card = remaining.stream().filter(c -> c.getInstanceId() == pickCard.card()).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Picked a card that wasn't offered: " + pickCard));
            chosen.add(card);
            remaining.remove(card);
        }
        return chosen;
    }

    /**
     * How {@code card} is shown to {@code chooser}: "Nami [Character 2] (3000 power)",
     * "Kaido's Jack [Character 1] (4000 power)", "Usopp (in your hand)", or, for a card
     * they can't see, "Life card 2 (face down)" or "Card 3 in Kaido's hand".
     */
    String label(Card card, Player chooser) {
        Player owner = card.getOwner();
        String whose = owner == null || owner == chooser ? "" : owner.getName() + "'s ";
        Zone zone = card.getZone();
        ZoneType type = zone == null ? null : zone.getType();
        boolean hidden = !engine.control.PlayerView.canSee(card, chooser); // the same rule as card details
        if (hidden && type == ZoneType.LIFE) {
            String lifeOf = owner == null || owner == chooser ? "Life card " : owner.getName() + "'s life card ";
            return lifeOf + (zone.getCards().indexOf(card) + 1) + " (face down)";
        }
        if (hidden) {
            return "Card " + (zone.getCards().indexOf(card) + 1) + " in " + owner.getName() + "'s hand";
        }
        String name = card.getData() != null ? card.getData().name() : "card " + card.getInstanceId();
        if (card instanceof Leader || type == ZoneType.CHARACTER) {
            return whose + legalMoves.describe(card) + " (" + legalMoves.battlePower(card) + " power)";
        }
        if (type == ZoneType.STAGE) return whose + legalMoves.describe(card);
        if (type == ZoneType.HAND) return name + " (in your hand)";
        if (type == ZoneType.TRASH) return whose + name + " (in trash)";
        if (type == ZoneType.LIFE) return whose + name + " (life, face up)";
        return whose + name;
    }
}
