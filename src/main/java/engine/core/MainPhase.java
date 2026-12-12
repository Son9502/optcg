package engine.core;

import engine.cards.Card;
import engine.cards.DonCard;
import engine.cards.abilities.Ability;
import engine.cards.types.CardType;
import engine.control.Decider;
import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.Option;
import engine.player.Player;
import engine.ui.cli.CliController;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs a player's main phase: asks for a move through {@link Decider}, applies it,
 * and repeats until the player ends the phase or the game ends. The moves on offer
 * come from {@link LegalMoves}; this class applies them and holds no display code.
 *
 * <p>Still reaching into the CLI, until later steps of controller-layer.md §4: the
 * block, counter and trigger windows after an attack ({@link CliController#defend},
 * step 3.3), and the announcements, which move behind a listener interface.
 */
public final class MainPhase {

    private final GameState state;
    private final TurnManager turns;
    private final Decider decider;
    private final LegalMoves legalMoves;
    private final CliController cli;

    public MainPhase(GameState state, TurnManager turns, Decider decider, LegalMoves legalMoves, CliController cli) {
        this.state = state;
        this.turns = turns;
        this.decider = decider;
        this.legalMoves = legalMoves;
        this.cli = cli;
    }

    /**
     * Runs {@code active}'s main phase. Advances to the next phase when they choose
     * to end it; returns without advancing if the game ends first.
     */
    public void run(Player active) {
        while (!state.isGameOver()) {
            cli.showMainPhaseStatus(active);
            Move move = decider.ask(new Decision(DecisionType.MAIN_ACTION, active,
                    "Your main phase: choose a move", legalMoves.mainPhase(active)));
            if (move instanceof Move.EndPhase) {
                turns.advancePhase();
                return;
            }
            apply(active, move);
        }
    }

    private void apply(Player active, Move move) {
        switch (move) {
            case Move.PlayCard m -> play(active, card(m.card()));
            case Move.AttachDon m -> attachDon(active, card(m.target()));
            case Move.Attack m -> attack(active, card(m.attacker()), card(m.target()));
            case Move.ActivateAbility m -> activate(active, card(m.card()), m.abilityIndex());
            default -> throw new IllegalStateException("Not a main-phase move: " + move);
        }
    }

    private Card card(int instanceId) {
        Card card = state.getCardByInstanceId(instanceId);
        if (card == null) throw new IllegalStateException("No card with instance id " + instanceId);
        return card;
    }

    private void play(Player active, Card card) {
        CardType type = card.getData().cardType();
        if (type == CardType.CHARACTER && active.getField().getCards().size() >= 5) {
            Card replaced = askWhichCharacterToTrash(active);
            state.trash(active, replaced);
            cli.announceTrashedToMakeRoom(replaced);
        } else if (type == CardType.STAGE && !active.getStage().isEmpty()) {
            // Choosing to play the Stage is the choice to replace the old one: the move's label says so
            Card replaced = active.getStage().getCards().get(0);
            state.trash(active, replaced);
            cli.announceTrashedToMakeRoom(replaced);
        }
        state.playCard(active, card);
        cli.announceCardPlayed(active, card);
    }

    private Card askWhichCharacterToTrash(Player active) {
        List<Option> options = new ArrayList<>();
        List<Card> field = active.getField().getCards();
        for (int i = 0; i < field.size(); i++) {
            Card c = field.get(i);
            options.add(new Option(new Move.PickCard(c.getInstanceId()),
                    "Trash " + legalMoves.describe(c) + " (" + c.getTotalPower() + " power)"));
        }
        Move pick = decider.ask(new Decision(DecisionType.REPLACE_CHARACTER, active,
                "Your field is full: choose a Character to trash", options));
        return card(((Move.PickCard) pick).card());
    }

    private void attachDon(Player active, Card target) {
        // Active DON!! in the cost area are interchangeable, so the first one is given (controller-layer.md §6)
        for (Card c : active.getCost().getCards()) {
            if (c instanceof DonCard don && !don.isRested() && !don.isAttached()) {
                state.attachDon(target, don);
                cli.announceDonAttached(target);
                return;
            }
        }
        throw new IllegalStateException(active.getName() + " has no active DON!! to give");
    }

    private void attack(Player active, Card attacker, Card target) {
        cli.announceAttack(attacker, target);
        cli.defend(state.getOpponent(active), attacker, target);
    }

    private void activate(Player active, Card card, int abilityIndex) {
        Ability ability = card.getAbilities().get(abilityIndex);
        if (!state.payActivationCost(active, ability.getCosts(), card)) {
            throw new IllegalStateException("Offered an ability whose cost can't be paid: " + legalMoves.describe(card));
        }
        state.getAbilityManager().activate(ability, card, active);
        cli.announceActivation(active, card, ability);
    }
}
