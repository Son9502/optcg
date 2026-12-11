package engine.control;

import engine.player.Player;

import java.util.List;
import java.util.Objects;

/**
 * A question the engine asks one player. The engine builds every legal option;
 * the player's controller returns the index of one. Options are never empty, and
 * their order is deterministic (built from zone order), so the same game asks
 * the same questions in the same order and a log of chosen indices replays it.
 *
 * @param type    what kind of question this is
 * @param chooser the player who must answer
 * @param prompt  the question, for a human
 * @param options the legal choices; the list is copied and can't be changed
 */
public record Decision(DecisionType type, Player chooser, String prompt, List<Option> options) {
    public Decision {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(chooser, "chooser");
        Objects.requireNonNull(prompt, "prompt");
        options = List.copyOf(options); // also rejects null entries
        if (options.isEmpty())
            throw new IllegalArgumentException("A decision needs at least one option: " + type);
    }

    /** Whether {@code index} names one of the options. */
    public boolean isValidChoice(int index) {
        return index >= 0 && index < options.size();
    }

    /** The move at {@code index}. */
    public Move moveAt(int index) {
        if (!isValidChoice(index))
            throw new IndexOutOfBoundsException("Choice " + index + " of " + options.size() + " options for " + type);
        return options.get(index).move();
    }
}
