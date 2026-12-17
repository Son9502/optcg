package engine.core;

import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.Leader;
import engine.control.Decider;
import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.Option;
import engine.player.Player;
import engine.ui.cli.CliController;

import java.util.List;

/**
 * Runs one attack: its declaration ([When Attacking], then the defender's [On Your
 * Opponent's Attack]), the defender's block window, their counter window, the battle
 * itself, and the trigger window for each life card taken. Every
 * choice is asked through {@link Decider}, with the options from {@link LegalMoves}.
 * The CLI is only called to announce what happened.
 */
public final class Battle {

    private final GameState state;
    private final BattleSystem battle;
    private final Decider decider;
    private final LegalMoves legalMoves;
    private final CliController cli;

    public Battle(GameState state, BattleSystem battle, Decider decider, LegalMoves legalMoves, CliController cli) {
        this.state = state;
        this.battle = battle;
        this.decider = decider;
        this.legalMoves = legalMoves;
        this.cli = cli;
    }

    /** Runs the attack of {@code attacker} on {@code target}, which belongs to the defending player. */
    public void run(Card attacker, Card target) {
        Player defender = target.getOwner();
        // The attack step: [When Attacking], then [On Your Opponent's Attack]
        if (!battle.declareAttack(attacker, defender) || state.isGameOver()) return;
        if (!(target instanceof Leader) && !defender.getField().getCards().contains(target)) return; // target left
        target = blockStep(defender, attacker, target);
        int counterBoost = counterStep(defender, attacker, target);

        boolean targetIsLeader = target instanceof Leader;
        int lifeBefore = targetIsLeader ? defender.getLife().size() : 0;
        List<Card> lifeCardsTaken = battle.resolve(attacker, target, counterBoost);
        int lifeAfter = targetIsLeader ? defender.getLife().size() : 0;
        boolean attackerWon = targetIsLeader
                ? lifeAfter < lifeBefore || state.isGameOver()
                : !defender.getField().getCards().contains(target);
        cli.announceBattleResult(attacker, target, attackerWon, lifeAfter, lifeBefore - lifeAfter);

        for (Card lifeCard : lifeCardsTaken) triggerStep(defender, lifeCard);
    }

    /** Asks the defender for a blocker. Returns the card that is now being attacked. */
    private Card blockStep(Player defender, Card attacker, Card target) {
        List<Option> options = legalMoves.block(defender, attacker);
        if (options.isEmpty()) return target;
        Move move = decider.ask(new Decision(DecisionType.BLOCK, defender,
                attackLine(attacker, target, 0) + ": block?", options));
        if (!(move instanceof Move.PickCard pick)) return target;
        Card blocker = card(pick.card());
        blocker.rest(); // activating [Blocker] rests the Character
        cli.announceBlocker(blocker, attacker);
        return blocker;
    }

    /** Asks the defender for counters until they pass or have none left. Returns the total power added. */
    private int counterStep(Player defender, Card attacker, Card target) {
        int boost = 0;
        boolean countered = false;
        while (!state.isGameOver()) {
            List<Option> options = legalMoves.counter(defender, countered);
            if (options.isEmpty()) break;
            Move move = decider.ask(new Decision(DecisionType.COUNTER, defender,
                    attackLine(attacker, target, boost) + ": " + (countered ? "counter again?" : "counter?"), options));
            if (!(move instanceof Move.PickCard pick)) break;
            Card counterCard = card(pick.card());
            int added = battle.applyCounter(defender, counterCard, target);
            boost += added;
            countered = true;
            cli.announceCounter(counterCard, added);
        }
        return boost;
    }

    /** Asks the life card's owner whether to activate its [Trigger]. Cards without one just stay in hand. */
    private void triggerStep(Player owner, Card lifeCard) {
        List<Option> options = legalMoves.trigger(lifeCard);
        if (options.isEmpty()) return;
        cli.showTriggerText(lifeCard);
        Move move = decider.ask(new Decision(DecisionType.TRIGGER, owner,
                "You took " + lifeCard.getData().name() + " from your life: activate its [Trigger]?", options));
        if (move instanceof Move.Confirm c && c.yes()) {
            cli.announceTrigger(owner, lifeCard);
            battle.resolveTrigger(owner, lifeCard);
        }
    }

    /** "Zoro [Leader] (6000 power) attacks Nami [Character 1] (3000 power)", with counters so far added. */
    private String attackLine(Card attacker, Card target, int counterBoost) {
        return legalMoves.describe(attacker) + " (" + battle.battlePower(attacker) + " power) attacks "
                + legalMoves.describe(target) + " (" + (battle.battlePower(target) + counterBoost) + " power)";
    }

    private Card card(int instanceId) {
        Card card = state.getCardByInstanceId(instanceId);
        if (card == null) throw new IllegalStateException("No card with instance id " + instanceId);
        return card;
    }
}
