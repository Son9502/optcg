package engine.control;

import java.util.List;
import java.util.Objects;

/**
 * One entry in a decision's list: the move, and the text a human sees for it.
 * Controllers that aren't human ignore the label and the path.
 *
 * <p>{@code path} is the same option as a route through nested menus, for a display
 * that groups a long list: {@code ["Attack", "Zoro [Leader] (6000 power)", "Nami [Character 1] (3000 power)"]}
 * means "open Attack, pick Zoro, pick Nami". Options sharing a first step form one
 * group. An option with a one-step path (the default: just its label) isn't grouped.
 * The path is display only: the move alone says what happens.
 *
 * @param move  what happens if this option is chosen
 * @param label the whole option in one line, for a flat list or a log
 * @param path  the option as menu steps; never empty
 */
public record Option(Move move, String label, List<String> path) {
    public Option {
        Objects.requireNonNull(move, "move");
        Objects.requireNonNull(label, "label");
        path = List.copyOf(path);
        if (path.isEmpty()) throw new IllegalArgumentException("An option's path needs at least one step");
    }

    /** An option shown as one line, not grouped. */
    public Option(Move move, String label) {
        this(move, label, List.of(label));
    }
}
