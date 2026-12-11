package engine;

import engine.core.GameEngine;
import engine.core.GameState;
import engine.setup.GameFactory;
import java.util.OptionalLong;
import java.util.Random;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        long seed;
        try {
            seed = seedFromArgs(args).orElseGet(() -> new Random().nextLong());
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println("Usage: Main [--seed <number>]");
            System.exit(2);
            return;
        }

        Scanner sc = new Scanner(System.in);

        System.out.println("=== One Piece TCG ===");
        System.out.println("Select a deck:");
        for (int i = 0; i < GameFactory.DECK_NAMES.length; i++) {
            System.out.println("  " + GameFactory.DECK_NAMES[i]); // names already carry their number
        }

        int p1 = readChoice(sc, "Player 1 deck (1-12): ", 12);
        int p2 = readChoice(sc, "Player 2 deck (1-12): ", 12);

        GameState gameState = GameFactory.createGame(p1 - 1, p2 - 1, seed);
        // Printed so a bug report can name the seed: the same seed, decks and choices replay the game
        System.out.println("Game seed: " + seed + " (replay the same shuffles with --seed " + seed + ")");
        GameEngine engine = new GameEngine(gameState);
        engine.run();
    }

    /**
     * Reads {@code --seed <number>} or {@code --seed=<number>} from the command line.
     *
     * @return the seed, or empty if none was given
     * @throws IllegalArgumentException if {@code --seed} has no value or a value that isn't a whole number
     */
    static OptionalLong seedFromArgs(String[] args) {
        for (int i = 0; i < args.length; i++) {
            String value;
            if (args[i].equals("--seed")) {
                if (i + 1 >= args.length)
                    throw new IllegalArgumentException("--seed needs a number");
                value = args[i + 1];
            } else if (args[i].startsWith("--seed=")) {
                value = args[i].substring("--seed=".length());
            } else {
                continue;
            }
            try {
                return OptionalLong.of(Long.parseLong(value.trim()));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("--seed must be a whole number, got: " + value);
            }
        }
        return OptionalLong.empty();
    }

    private static int readChoice(Scanner sc, String prompt, int max) {
        while (true) {
            System.out.print(prompt);
            String line = sc.nextLine().trim();
            try {
                int n = Integer.parseInt(line);
                if (n >= 1 && n <= max) return n;
            } catch (NumberFormatException ignored) {}
            System.out.println("Please enter a number between 1 and " + max + ".");
        }
    }
}
