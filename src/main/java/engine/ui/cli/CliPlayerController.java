package engine.ui.cli;

import engine.control.Decision;
import engine.control.PlayerController;
import engine.control.PlayerView;

import java.io.PrintStream;

/**
 * A person at the terminal. Prints the decision's options as a numbered list and
 * reads the choice from the shared {@link InputHandler}. Two people playing at one
 * terminal each get a {@code CliPlayerController}, both on the same reader.
 *
 * <p>The game asks it the mulligan through {@code Decider}. The other decision
 * points move onto {@code PlayerController} one window at a time
 * (controller-layer.md §4).
 */
public class CliPlayerController implements PlayerController {

    private final InputHandler input;
    private final PrintStream out;

    /** Prints where the reader prints its prompts. */
    public CliPlayerController(InputHandler input) {
        this(input, input.out());
    }

    public CliPlayerController(InputHandler input, PrintStream out) {
        this.input = input;
        this.out = out;
    }

    /**
     * Prints the prompt and the options numbered from 1, and reads a number.
     *
     * @return the chosen option's index (0-based)
     * @throws InputHandler.InputEndedException if the input runs out first
     */
    @Override
    public int choose(Decision decision, PlayerView view) {
        out.println(decision.chooser().getName() + ": " + decision.prompt());
        for (int i = 0; i < decision.options().size(); i++) {
            out.println("  " + (i + 1) + ". " + decision.options().get(i).label());
        }
        return input.readInt("Choose (1-" + decision.options().size() + "): ", 1, decision.options().size()) - 1;
    }
}
