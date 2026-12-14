package engine.control;

import engine.core.GameState;
import engine.core.TurnManager;
import engine.player.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The one go-between for the engine and the players, and the only code that calls
 * {@link PlayerController#choose}. It sends each {@link Decision} to the controller
 * of the player who must answer, with that player's {@link PlayerView}, and checks
 * that the answer is one of the options.
 *
 * <p>It holds no rules: the engine builds the options and applies the move. It
 * records every answer in a decision log ({@link #log()}, controller-layer.md §2.5),
 * which is why every choice has to come through this class.
 */
public final class Decider {

    private final GameState state;
    private final PlayerController player1;
    private final PlayerController player2;
    private final TurnManager turns;
    private final List<DecisionRecord> log = new ArrayList<>();

    /**
     * A Decider whose log records turn 0 and no phase: for tests of single windows.
     *
     * @param state   the game; used to build each chooser's view
     * @param player1 the controller for {@code state.getPlayer1()}
     * @param player2 the controller for {@code state.getPlayer2()}
     */
    public Decider(GameState state, PlayerController player1, PlayerController player2) {
        this(state, player1, player2, null);
    }

    /** @param turns where the log reads the turn and phase of each decision; may be null */
    public Decider(GameState state, PlayerController player1, PlayerController player2, TurnManager turns) {
        this.state = Objects.requireNonNull(state, "state");
        this.player1 = Objects.requireNonNull(player1, "player1");
        this.player2 = Objects.requireNonNull(player2, "player2");
        this.turns = turns;
    }

    /** Every decision asked so far, in order. Read-only; it keeps growing as the game goes on. */
    public List<DecisionRecord> log() {
        return Collections.unmodifiableList(log);
    }

    /**
     * Asks the decision's chooser and returns the move they picked.
     *
     * @throws IllegalArgumentException if the chooser isn't one of this game's players
     * @throws IllegalStateException    if the controller returns an index that isn't an option
     */
    public Move ask(Decision decision) {
        Objects.requireNonNull(decision, "decision");
        state.refreshContinuous(); // what the chooser sees is the game as it stands
        PlayerController controller = controllerFor(decision.chooser());
        int choice = controller.choose(decision, PlayerView.of(state, decision.chooser()));
        if (!decision.isValidChoice(choice)) {
            throw new IllegalStateException(controller.getClass().getSimpleName() + " chose " + choice
                    + " for " + decision.type() + ", which has options 0 to " + (decision.options().size() - 1));
        }
        log.add(new DecisionRecord(log.size(),
                turns == null ? 0 : turns.getTurnCount(),
                turns == null ? null : turns.getCurrentPhase(),
                decision.type(),
                decision.chooser() == state.getPlayer1() ? 1 : 2,
                decision.options().stream().map(Option::move).toList(),
                choice));
        return decision.moveAt(choice);
    }

    private PlayerController controllerFor(Player chooser) {
        if (chooser == state.getPlayer1()) return player1;
        if (chooser == state.getPlayer2()) return player2;
        throw new IllegalArgumentException(chooser.getName() + " isn't a player in this game");
    }
}
