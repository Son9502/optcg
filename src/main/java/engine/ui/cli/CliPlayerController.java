package engine.ui.cli;

import engine.control.Decision;
import engine.control.PlayerController;
import engine.control.PlayerView;
import engine.player.Player;

import java.io.PrintStream;

/**
 * A person at the terminal. Prints the decision's options as a numbered list and
 * reads the choice from the shared {@link InputHandler}. Two people playing at one
 * terminal each get a {@code CliPlayerController}, both on the same reader.
 *
 * <p>With a {@link Viewer}, three local commands show the game without making a
 * move, then ask again: {@code h} (your hand), {@code f} (your field) and
 * {@code o} (your opponent's field). They are display only, never options, so they
 * don't appear in the decision or its log.
 *
 * <p>The game asks it the mulligan and the main phase through {@code Decider}. The
 * block, counter and trigger windows follow (controller-layer.md §4).
 */
public class CliPlayerController implements PlayerController {

    /** Shows parts of the game on request. {@link CliController} implements it. */
    public interface Viewer {
        void showHand(Player chooser);
        void showField(Player chooser);
        void showOpponentField(Player chooser);
    }

    private final InputHandler input;
    private final PrintStream out;
    private final Viewer viewer;

    /** Prints where the reader prints its prompts; no local commands. */
    public CliPlayerController(InputHandler input) {
        this(input, input.out(), null);
    }

    /** Prints where the reader prints its prompts, with the h, f and o commands. */
    public CliPlayerController(InputHandler input, Viewer viewer) {
        this(input, input.out(), viewer);
    }

    public CliPlayerController(InputHandler input, PrintStream out) {
        this(input, out, null);
    }

    public CliPlayerController(InputHandler input, PrintStream out, Viewer viewer) {
        this.input = input;
        this.out = out;
        this.viewer = viewer;
    }

    /**
     * Prints the prompt and the options numbered from 1, and reads a number, running
     * any local commands typed first.
     *
     * @return the chosen option's index (0-based)
     * @throws InputHandler.InputEndedException if the input runs out first
     */
    @Override
    public int choose(Decision decision, PlayerView view) {
        int n = decision.options().size();
        out.println(decision.chooser().getName() + ": " + decision.prompt());
        for (int i = 0; i < n; i++) {
            out.println("  " + (i + 1) + ". " + decision.options().get(i).label());
        }
        if (viewer != null) {
            out.println("  (h: your hand, f: your field, o: opponent's field)");
        }
        while (true) {
            String answer = input.readString("Choose (1-" + n + "): ").trim().toLowerCase();
            if (viewer != null && runCommand(answer, decision.chooser())) {
                continue;
            }
            try {
                int choice = Integer.parseInt(answer);
                if (choice >= 1 && choice <= n) {
                    return choice - 1;
                }
                out.println("Input must be between 1 and " + n + ".");
            } catch (NumberFormatException e) {
                out.println(viewer != null
                        ? "Enter a number from 1 to " + n + ", or h, f or o."
                        : "Invalid input. Please enter a valid integer.");
            }
        }
    }

    /** Runs a local command, if {@code answer} is one. */
    private boolean runCommand(String answer, Player chooser) {
        switch (answer) {
            case "h" -> viewer.showHand(chooser);
            case "f" -> viewer.showField(chooser);
            case "o" -> viewer.showOpponentField(chooser);
            default -> {
                return false;
            }
        }
        return true;
    }
}
