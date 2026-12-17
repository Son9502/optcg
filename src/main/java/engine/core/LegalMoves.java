package engine.core;

import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Ability;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
import engine.cards.keywords.Keyword;
import engine.cards.types.CardType;
import engine.control.Move;
import engine.control.Option;
import engine.player.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds the list of legal moves at a decision point. The engine owns these rules;
 * controllers only pick from the list. Order is deterministic (built from zone
 * order, never from hash iteration), so a log of chosen indices replays a game.
 */
public final class LegalMoves {

    private final GameState state;
    private final TurnManager turns;
    private final BattleSystem battle;

    /** The first menu step of each kind of main-phase move ({@link Option#path()}); End phase has no group. */
    public static final String PLAY = "Play a card";
    public static final String GIVE_DON = "Give DON!!";
    public static final String ATTACK = "Attack";
    public static final String ACTIVATE = "Activate an ability";

    public LegalMoves(GameState state, TurnManager turns, BattleSystem battle) {
        this.state = state;
        this.turns = turns;
        this.battle = battle;
    }

    /**
     * Every move {@code active} can make in their main phase, in this order:
     * <ol>
     *   <li>play a card from hand they can afford (one entry per distinct card; copies are interchangeable)</li>
     *   <li>give a DON!! to a Character or the Leader, rested or not, if they have an active DON!!</li>
     *   <li>attack: every legal attacker with every legal target, from turn 3 on</li>
     *   <li>activate an [Activate: Main] ability that is usable and affordable</li>
     *   <li>end the phase (always last, so the list is never empty)</li>
     * </ol>
     */
    public List<Option> mainPhase(Player active) {
        state.refreshContinuous(); // costs and keywords below include always-on effects
        List<Option> options = new ArrayList<>();
        addPlays(active, options);
        addDonAttachments(active, options);
        addAttacks(active, options);
        addActivations(active, options);
        options.add(new Option(new Move.EndPhase(), "End phase"));
        return options;
    }

    /**
     * The defender's block window: each active [Blocker] Character, then {@code Pass}.
     * Empty when there's nothing to ask: no blocker, or the attacker can't be blocked.
     */
    public List<Option> block(Player defender, Card attacker) {
        List<Option> options = new ArrayList<>();
        if (attacker.hasKeyword(Keyword.UNBLOCKABLE)) return options;
        for (Card blocker : battle.getValidBlockers(defender)) {
            options.add(new Option(new Move.PickCard(blocker.getInstanceId()),
                    "Block with " + describe(blocker) + " (" + battle.battlePower(blocker) + " power)"));
        }
        if (!options.isEmpty()) options.add(new Option(new Move.Pass(), "Don't block"));
        return options;
    }

    /**
     * The defender's counter window: each counter card in hand (one entry per distinct
     * card; copies are interchangeable), then {@code Pass}. Empty when there's none.
     *
     * @param countered whether a counter has already been played in this battle, which
     *                  only changes the Pass label
     */
    public List<Option> counter(Player defender, boolean countered) {
        List<Option> options = new ArrayList<>();
        Set<String> offered = new HashSet<>();
        for (Card card : battle.getValidCounters(defender)) {
            if (!offered.add(card.getData().getId())) continue;
            String label = card.getData().cardType() == CardType.EVENT
                    ? "Play " + card.getData().name() + " (a [Counter] event)"
                    : "Counter with " + card.getData().name() + " (+" + card.getData().counter() + " power)";
            options.add(new Option(new Move.PickCard(card.getInstanceId()), label));
        }
        if (!options.isEmpty()) options.add(new Option(new Move.Pass(), countered ? "No more counters" : "Don't counter"));
        return options;
    }

    /**
     * The trigger window for a life card that was just taken: activate its [Trigger]
     * or keep it in hand. Empty when the card has no [Trigger], since it just goes to hand.
     */
    public List<Option> trigger(Card lifeCard) {
        boolean hasTrigger = lifeCard.getAbilities().stream().anyMatch(a -> a.getTriggerType() == Trigger.TRIGGER);
        if (!hasTrigger) return List.of();
        String name = lifeCard.getData().name();
        return List.of(
                new Option(new Move.Confirm(true), "Activate " + name + "'s [Trigger]"),
                new Option(new Move.Confirm(false), "Keep " + name + " in your hand"));
    }

    /** The number of active DON!! in the cost area not attached to anything: what can pay a cost now. */
    static int activeDon(Player player) {
        int count = 0;
        for (Card c : player.getCost().getCards()) {
            if (c instanceof DonCard don && !don.isRested() && !don.isAttached()) count++;
        }
        return count;
    }

    private void addPlays(Player active, List<Option> options) {
        int don = activeDon(active);
        Set<String> offered = new HashSet<>(); // only for de-duplication; order comes from the hand
        for (Card card : active.getHand().getCards()) {
            if (card instanceof DonCard || card.getData() == null) continue;
            if (card.getEffectiveCost() > don) continue;
            if (!offered.add(card.getData().getId())) continue;
            String detail = playDetail(active, card);
            options.add(new Option(new Move.PlayCard(card.getInstanceId()), "Play " + detail,
                    List.of(PLAY, detail)));
        }
    }

    /** "Nami (cost 2, 1000 power)", plus what playing it replaces. */
    private String playDetail(Player active, Card card) {
        StringBuilder label = new StringBuilder(card.getData().name())
                .append(" (cost ").append(card.getEffectiveCost());
        CardType type = card.getData().cardType();
        if (type == CardType.CHARACTER) label.append(", ").append(card.getData().power()).append(" power");
        label.append(")");
        if (type == CardType.CHARACTER && active.getField().getCards().size() >= 5) {
            label.append(": field full, you'll trash a Character");
        } else if (type == CardType.STAGE && !active.getStage().isEmpty()) {
            label.append(": replaces ").append(active.getStage().getCards().get(0).getData().name());
        }
        return label.toString();
    }

    private void addDonAttachments(Player active, List<Option> options) {
        if (activeDon(active) == 0) return;
        List<Card> targets = new ArrayList<>(active.getField().getCards());
        if (active.getLeader() != null) targets.add(active.getLeader());
        for (Card target : targets) {
            String detail = withPower(target);
            options.add(new Option(new Move.AttachDon(target.getInstanceId()), "Give a DON!! to " + describe(target),
                    List.of(GIVE_DON, detail)));
        }
    }

    private void addAttacks(Player active, List<Option> options) {
        if (turns.getTurnCount() < 3) return; // neither player attacks on their first turn
        Player opponent = state.getOpponent(active);
        for (Card attacker : battle.getValidAttackers(active)) {
            for (Card target : battle.getValidTargets(opponent, attacker)) {
                String targetDetail = target instanceof Leader
                        ? describe(target) + " (" + battle.battlePower(target) + " power, "
                                + opponent.getLife().size() + " life)"
                        : withPower(target);
                options.add(new Option(new Move.Attack(attacker.getInstanceId(), target.getInstanceId()),
                        "Attack: " + describe(attacker) + " → " + describe(target),
                        List.of(ATTACK, withPower(attacker), targetDetail)));
            }
        }
    }

    private void addActivations(Player active, List<Option> options) {
        AbilityManager am = state.getAbilityManager();
        List<Card> sources = new ArrayList<>();
        if (active.getLeader() != null) sources.add(active.getLeader());
        sources.addAll(active.getField().getCards());
        sources.addAll(active.getStage().getCards());
        for (Card card : sources) {
            List<Ability> abilities = card.getAbilities();
            for (int i = 0; i < abilities.size(); i++) {
                Ability a = abilities.get(i);
                if (a.getTriggerType() != Trigger.ACTIVATED_MAIN) continue;
                if (am != null && !am.isUsable(a, card)) continue;
                if (!state.canAffordActivation(active, a.getCosts(), card)) continue;
                String cost = costLabel(a.getCosts());
                String detail = describe(card) + "'s [Activate: Main]" + (cost.isEmpty() ? "" : " " + cost);
                options.add(new Option(new Move.ActivateAbility(card.getInstanceId(), i), "Activate " + detail,
                        List.of(ACTIVATE, detail)));
            }
        }
    }

    /** A card's power in a battle right now (see {@link BattleSystem#battlePower}). */
    int battlePower(Card card) {
        return battle.battlePower(card);
    }

    /** "Zoro [Leader] (6000 power)": where it is, and its power in a battle right now. */
    private String withPower(Card card) {
        return describe(card) + " (" + battle.battlePower(card) + " power)";
    }

    /**
     * A card's name with where it is, so two copies on the field can be told apart:
     * "Zoro [Leader]", "Nami [Character 2]", "Thousand Sunny [Stage]".
     */
    String describe(Card card) {
        String name = card.getData() != null ? card.getData().name() : "card " + card.getInstanceId();
        Player owner = card.getOwner();
        if (owner != null && card == owner.getLeader()) return name + " [Leader]";
        if (owner != null) {
            int position = owner.getField().getCards().indexOf(card);
            if (position >= 0) return name + " [Character " + (position + 1) + "]";
            if (owner.getStage().getCards().contains(card)) return name + " [Stage]";
        }
        return name;
    }

    /** An activation cost as text, e.g. "(DON!! −1) + (rest this card)". Empty if free. */
    static String costLabel(List<Cost> costs) {
        if (costs == null || costs.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (Cost cost : costs) {
            parts.add(switch (cost.type) {
                case DON               -> "(DON!! ×" + cost.amount + ")";
                case DON_MINUS         -> "(DON!! −" + cost.amount + ")";
                case DON_REST          -> "(rest " + cost.amount + " DON!!)";
                case TRASH             -> "(trash " + cost.amount + (cost.filter != null ? " matching" : "")
                                          + " card" + (cost.amount == 1 ? "" : "s") + " from hand)";
                case REVEAL            -> "(reveal " + cost.amount + (cost.filter != null ? " matching" : "")
                                          + " card" + (cost.amount == 1 ? "" : "s") + " from hand)";
                case TRASH_SELF        -> "(trash this card)";
                case KO_SELF           -> "(K.O. this card)";
                case REST_SELF         -> "(rest this card)";
                case REST_NAMED        -> "(rest 1 of your named cards)";
                case REST_CHARACTER    -> "(rest " + cost.amount + " of your Characters)";
                case REST_ANY          -> "(rest " + cost.amount + " of your cards)";
                case RETURN_SELF       -> "(return this card to hand)";
                case PLACE_BOTTOM_SELF -> "(place this card at the bottom of the deck)";
                case LIFE_TO_HAND      -> "(put " + cost.amount + " Life into hand)";
                case LIFE_TO_TRASH     -> "(trash " + cost.amount + " Life)";
                case LIFE_FACE_UP      -> "(turn " + cost.amount + " Life face-up)";
            });
        }
        return String.join(" + ", parts);
    }
}
