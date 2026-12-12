package engine.control;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Plays a fixed list of moves in order. Used by tests to drive a game without
 * standard input, and later by the walkthrough for the opponent's moves.
 *
 * <p>It fails loudly instead of guessing: if the next scripted move isn't one of
 * the options, or the script has run out, {@link #choose} throws and names the
 * decision and what was offered. A test that scripts an illegal move therefore
 * fails at that move, not several turns later.
 */
public final class ScriptedController implements PlayerController {

    private final Deque<Move> script;

    public ScriptedController(Move... moves) {
        this(List.of(moves));
    }

    public ScriptedController(List<Move> moves) {
        this.script = new ArrayDeque<>(moves); // rejects null moves
    }

    /**
     * Returns the index of the next scripted move among the options.
     *
     * @throws IllegalStateException if the script has run out, or its next move isn't offered
     */
    @Override
    public int choose(Decision decision, PlayerView view) {
        if (script.isEmpty()) {
            throw new IllegalStateException("The script ran out at " + describe(decision));
        }
        Move next = script.peek();
        for (int i = 0; i < decision.options().size(); i++) {
            if (decision.options().get(i).move().equals(next)) {
                script.poll();
                return i;
            }
        }
        throw new IllegalStateException("Scripted move " + next + " isn't offered at " + describe(decision));
    }

    /** Whether every scripted move has been played. */
    public boolean isFinished() {
        return script.isEmpty();
    }

    /** How many scripted moves are left. */
    public int remaining() {
        return script.size();
    }

    private static String describe(Decision decision) {
        return decision.type() + " for " + decision.chooser().getName() + ". Offered: "
                + decision.options().stream().map(o -> o.move().toString()).collect(Collectors.joining(", "));
    }
}
