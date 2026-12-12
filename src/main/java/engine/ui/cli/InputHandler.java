package engine.ui.cli;

import java.io.InputStream;
import java.io.PrintStream;
import java.util.NoSuchElementException;
import java.util.Scanner;

/**
 * The game's only line reader. {@code Main} creates one over standard input and
 * passes it to everything that reads input: deck selection, {@link CliController}
 * and every {@link CliPlayerController}. A second reader on the same stream would
 * buffer lines the first one never sees, which breaks piped and scripted input.
 */
public class InputHandler {

    /** Thrown when the input runs out (end of file, or a closed pipe) while a prompt is waiting. */
    public static class InputEndedException extends RuntimeException {
        public InputEndedException() {
            super("Input ended while waiting for an answer");
        }
    }

    private final Scanner scanner;
    private final PrintStream out;

    /**
     * @param in  where answers are read from
     * @param out where prompts and re-prompts are printed
     */
    public InputHandler(InputStream in, PrintStream out) {
        this.scanner = new Scanner(in);
        this.out = out;
    }

    /** Where this reader prints its prompts. */
    public PrintStream out() {
        return out;
    }

    /** Reads one line, without its line ending. */
    private String nextLine() {
        try {
            return scanner.nextLine();
        } catch (NoSuchElementException e) {
            throw new InputEndedException();
        }
    }

    /**
     * Reads a whole number from {@code min} to {@code max}, asking again until it gets one.
     *
     * @throws InputEndedException if the input runs out first
     */
    public int readInt(String prompt, int min, int max) {
        while (true) {
            out.print(prompt);
            try {
                int input = Integer.parseInt(nextLine().trim());
                if (input >= min && input <= max) {
                    return input;
                }
                out.println("Input must be between " + min + " and " + max + ".");
            } catch (NumberFormatException e) {
                out.println("Invalid input. Please enter a valid integer.");
            }
        }
    }

    /**
     * Reads one line of text.
     *
     * @throws InputEndedException if the input runs out first
     */
    public String readString(String prompt) {
        out.print(prompt);
        return nextLine();
    }

    /**
     * Asks a yes/no question, accepting y, yes, n or no in any case, and asking again otherwise.
     *
     * @throws InputEndedException if the input runs out first
     */
    public boolean confirm(String prompt) {
        while (true) {
            out.print(prompt + " (y/n): ");
            String input = nextLine().trim().toLowerCase();
            if (input.equals("y") || input.equals("yes")) {
                return true;
            } else if (input.equals("n") || input.equals("no")) {
                return false;
            }
            out.println("Invalid input. Please enter 'y' or 'n'.");
        }
    }
}
