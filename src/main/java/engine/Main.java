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

    static final String USAGE = "Usage: Main [--test-decks] [--seed <number>] [--fast]";

    public static void main(String[] args) {
        long seed;
        try {
            seed = seedFromArgs(args).orElseGet(() -> new Random().nextLong());
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }

        // The only reader on System.in: everything that asks the player something gets this one
        InputHandler input = new InputHandler(System.in, System.out);
        try {
            boolean started = testDecksFromArgs(args)
                    ? playTestDecks(input, seed, fastFromArgs(args))
                    : playStarterDecks(input, seed, fastFromArgs(args));
            if (!started) System.exit(1);
        } catch (InputHandler.InputEndedException e) {
            System.out.println();
            System.out.println("Input ended, so the game stopped.");
            System.exit(1);
        }
    }

    /**
     * A game between the 12 built-in test decks. They aren't real cards: they exist to
     * check the engine's rules, with simple made-up effects.
     */
    private static boolean playTestDecks(InputHandler input, long seed, boolean fast) {
        System.out.println("=== One Piece TCG: test decks (made-up cards for checking the rules) ===");
        System.out.println("Select a deck:");
        for (String name : GameFactory.DECK_NAMES) {
            System.out.println("  " + name); // names already carry their number
        }
        int decks = GameFactory.DECK_NAMES.length;
        int p1 = input.readInt("Player 1 deck (1-" + decks + "): ", 1, decks);
        int p2 = input.readInt("Player 2 deck (1-" + decks + "): ", 1, decks);
        run(input, GameFactory.createGame(new DeckChoice.BuiltIn(p1 - 1), new DeckChoice.BuiltIn(p2 - 1), seed), seed, fast);
        return true;
    }

    /**
     * A game between the starter decks: real cards, read from {@code decks/preset} and
     * dealt from the compiled card data.
     *
     * @return false, with a message, if there is no card data or no starter deck
     */
    private static boolean playStarterDecks(InputHandler input, long seed, boolean fast) {
        if (!hasCardData()) {
            System.out.println("The starter decks are real cards, so they need the card data, which isn't in the repo.");
            System.out.println("See documentation/card-pipeline.md to fetch and compile it, or start with --test-decks");
            System.out.println("for the made-up decks that check the rules.");
            return false;
        }
        List<DeckList> starters = DeckListReader.readAll(ProjectPaths.presetDecks());
        if (starters.isEmpty()) {
            System.out.println("No starter decks in " + ProjectPaths.presetDecks() + ".");
            return false;
        }
        System.out.println("=== One Piece TCG ===");
        System.out.println("Select a deck:");
        for (int i = 0; i < starters.size(); i++) {
            System.out.printf("  %2d. %s%n", i + 1, starters.get(i).name());
        }
        int decks = starters.size();
        int p1 = input.readInt("Player 1 deck (1-" + decks + "): ", 1, decks);
        int p2 = input.readInt("Player 2 deck (1-" + decks + "): ", 1, decks);
        CardDatabase cards = new CardDatabase();
        run(input, GameFactory.createGame(new DeckChoice.Listed(starters.get(p1 - 1), cards),
                new DeckChoice.Listed(starters.get(p2 - 1), cards), seed), seed, fast);
        return true;
    }

    private static void run(InputHandler input, GameState gameState, long seed, boolean fast) {
        // Printed so a bug report can name the seed: the same seed, decks and choices replay the game
        System.out.println("Game seed: " + seed + " (replay the same shuffles with --seed " + seed + ")");
        new GameEngine(gameState, input, fast ? 0 : CliController.DEFAULT_AUTO_PHASE_DELAY_MS).run();
    }

    /** Whether the compiled card data is on this machine (the card scraper and compiler have been run). */
    private static boolean hasCardData() {
        File[] sets = ProjectPaths.compiledData().resolve("sets").toFile().listFiles((d, name) -> name.endsWith(".json"));
        return sets != null && sets.length > 0;
    }

    /** Whether {@code --test-decks} was given: the made-up decks that check the rules, instead of the starters. */
    static boolean testDecksFromArgs(String[] args) {
        for (String arg : args) {
            if (arg.equals("--test-decks")) return true;
        }
        return false;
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
