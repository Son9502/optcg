package engine.control;

import java.util.Objects;

/**
 * One entry in a decision's list: the move, and the text a human sees for it.
 * Controllers that aren't human ignore the label.
 */
public record Option(Move move, String label) {
    public Option {
        Objects.requireNonNull(move, "move");
        Objects.requireNonNull(label, "label");
    }
}
