package engine;

import engine.core.GameEngine;
import engine.core.GameState;
import engine.data.CardDatabase;
import engine.data.ProjectPaths;
import engine.setup.DeckChoice;
import engine.setup.DeckList;
import engine.setup.DeckListReader;
import engine.setup.GameFactory;
import engine.ui.cli.CliController;
import engine.ui.cli.InputHandler;
import java.io.File;
import java.util.List;
import java.util.OptionalLong;
import java.util.Random;

public class Main {
    public static void main(String[] args) {
        long seed;
        try {
            seed = seedFromArgs(args).orElseGet(() -> new Random().nextLong());
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println("Usage: Main [--seed <number>] [--fast]");
            System.exit(2);
            return;
        }

        // The only reader on System.in: everything that asks the player something gets this one
        InputHandler input = new InputHandler(System.in, System.out);
        try {
            play(input, seed, fastFromArgs(args));
        } catch (InputHandler.InputEndedException e) {
            System.out.println();
            System.out.println("Input ended, so the game stopped.");
            System.exit(1);
        }
    }

    private static void play(InputHandler input, long seed, boolean fast) {
        System.out.println("=== One Piece TCG ===");
        System.out.println("Select a deck:");
        for (int i = 0; i < GameFactory.DECK_NAMES.length; i++) {
            System.out.println("  " + GameFactory.DECK_NAMES[i]); // names already carry their number
        }
        int builtIn = GameFactory.DECK_NAMES.length;

        // The preset decks are real cards, so they need the compiled card data, which isn't in the repo
        List<DeckList> presets = hasCardData() ? DeckListReader.readAll(ProjectPaths.presetDecks()) : List.of();
        for (int i = 0; i < presets.size(); i++) {
            System.out.printf("  %2d. %s (real cards)%n", builtIn + i + 1, presets.get(i).name());
        }
        if (!hasCardData() && !DeckListReader.readAll(ProjectPaths.presetDecks()).isEmpty()) {
            System.out.println("  (The preset decks of real cards need the card data: see documentation/card-pipeline.md)");
        }

        int decks = builtIn + presets.size();
        int p1 = input.readInt("Player 1 deck (1-" + decks + "): ", 1, decks);
        int p2 = input.readInt("Player 2 deck (1-" + decks + "): ", 1, decks);

        CardDatabase cards = p1 > builtIn || p2 > builtIn ? new CardDatabase() : null;
        GameState gameState = GameFactory.createGame(choice(p1, builtIn, presets, cards),
                choice(p2, builtIn, presets, cards), seed);
        // Printed so a bug report can name the seed: the same seed, decks and choices replay the game
        System.out.println("Game seed: " + seed + " (replay the same shuffles with --seed " + seed + ")");
        GameEngine engine = new GameEngine(gameState, input,
                fast ? 0 : CliController.DEFAULT_AUTO_PHASE_DELAY_MS);
        engine.run();
    }

    /** Menu number {@code n} (1-based) as a deck: built-in decks first, then the presets. */
    private static DeckChoice choice(int n, int builtIn, List<DeckList> presets, CardDatabase cards) {
        return n <= builtIn ? new DeckChoice.BuiltIn(n - 1) : new DeckChoice.Listed(presets.get(n - builtIn - 1), cards);
    }

    /** Whether the compiled card data is on this machine (the card scraper and compiler have been run). */
    private static boolean hasCardData() {
        File[] sets = ProjectPaths.compiledData().resolve("sets").toFile().listFiles((d, name) -> name.endsWith(".json"));
        return sets != null && sets.length > 0;
    }

    /** Whether {@code --fast} was given: no pause after automatic phases, for piped input and replays. */
    static boolean fastFromArgs(String[] args) {
        for (String arg : args) {
            if (arg.equals("--fast")) return true;
        }
        return false;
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
}
