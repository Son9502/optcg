package engine.core;

import engine.control.Decision;
import engine.control.DecisionRecord;
import engine.control.PlayerController;
import engine.control.PlayerView;
import engine.control.RandomController;
import engine.setup.GameFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.Iterator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Whole games played by two {@link RandomController}s, start to finish, with no
 * input: the engine has to survive every legal move, every game has to end, and the
 * decision log has to replay the game exactly (test-plan.md levels 3 and 4).
 */
class RandomGameTest {

    /** One finished game: its engine, and everything it printed. */
    record Played(GameEngine engine, GameState state, String printed) {}

    private static Played play(int deck1, int deck2, long gameSeed, PlayerController p1, PlayerController p2) {
        return play(GameFactory.createGame(deck1, deck2, gameSeed), p1, p2);
    }

    /** Plays {@code state} to the end with the two controllers, without printing to the console. */
    static Played play(GameState state, PlayerController p1, PlayerController p2) {
        GameEngine engine = new GameEngine(state, p1, p2);
        PrintStream original = System.out;
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        System.setOut(new PrintStream(printed)); // a whole game prints thousands of lines
        try {
            engine.run();
        } finally {
            System.setOut(original);
        }
        return new Played(engine, state, printed.toString());
    }

    /**
     * More decisions than any finished game needs: a deck runs out by about turn 45. A
     * game past this is stuck in a loop, so the test fails instead of hanging.
     */
    static final int DECISION_CAP = 20_000;

    private static Played random(int deck1, int deck2, long seed) {
        return random(GameFactory.createGame(deck1, deck2, seed), seed);
    }

    /** Plays {@code state} to the end with two capped RandomControllers seeded from {@code seed}. */
    static Played random(GameState state, long seed) {
        int[] asked = {0}; // shared by both players
        return play(state, capped(new RandomController(seed * 31 + 1), asked),
                capped(new RandomController(seed * 31 + 2), asked));
    }

    private static PlayerController capped(PlayerController inner, int[] asked) {
        return (decision, view) -> {
            if (++asked[0] > DECISION_CAP)
                throw new AssertionError("Over " + DECISION_CAP + " decisions: the game isn't ending (last: "
                        + decision.type() + " for " + decision.chooser().getName() + ")");
            return inner.choose(decision, view);
        };
    }

    /** Answers with the indices a log recorded, in order, whichever player is asked. */
    private static final class Replay implements PlayerController {
        private final Iterator<DecisionRecord> records;
        Replay(Iterator<DecisionRecord> records) { this.records = records; }
        public int choose(Decision decision, PlayerView view) { return records.next().chosen(); }
    }

    @Test
    void aRandomGame_runsToAWinner() {
        Played game = random(0, 1, 1L);

        assertTrue(game.state().isGameOver());
        assertNotNull(game.state().getWinner());
        assertFalse(game.engine().getDecisionLog().isEmpty());
    }

    @Test
    void theSameSeeds_giveTheSameDecisionLog() {
        List<DecisionRecord> first = random(2, 3, 7L).engine().getDecisionLog();
        List<DecisionRecord> second = random(2, 3, 7L).engine().getDecisionLog();

        assertEquals(first, second);
    }

    @Test
    void theLogsChosenIndices_replayTheGame() {
        Played original = random(4, 5, 11L);
        List<DecisionRecord> log = List.copyOf(original.engine().getDecisionLog());
        Iterator<DecisionRecord> records = log.iterator();
        Replay replay = new Replay(records); // one shared iterator: the log interleaves both players

        Played replayed = play(4, 5, 11L, replay, replay);

        assertEquals(log, replayed.engine().getDecisionLog());
        assertSame(original.state().getWinner() == original.state().getPlayer1(),
                replayed.state().getWinner() == replayed.state().getPlayer1());
        assertFalse(records.hasNext(), "Every recorded decision was asked again");
    }

    @Test
    void theLog_recordsTurnPhaseAndChooser() {
        List<DecisionRecord> log = random(0, 1, 3L).engine().getDecisionLog();

        DecisionRecord first = log.get(0);
        assertEquals(0, first.index());
        assertEquals(engine.control.DecisionType.MULLIGAN, first.type());
        assertEquals(1, first.chooser());
        assertEquals(2, log.get(1).chooser(), "Then player 2's mulligan");
        for (int i = 0; i < log.size(); i++) assertEquals(i, log.get(i).index());
        assertTrue(log.stream().anyMatch(r -> r.phase() == Phase.MAIN && r.turn() >= 3));
    }

    @Test
    void everyBuiltInDeck_survivesRandomGames() {
        int decks = GameFactory.DECK_NAMES.length;
        for (int d = 0; d < decks; d++) {
            for (long seed = 1; seed <= 3; seed++) {
                int deck = d, opponent = (d + 1) % decks;
                long s = seed;
                Played game = assertDoesNotThrow(() -> random(deck, opponent, s),
                        "deck " + (deck + 1) + " vs " + (opponent + 1) + ", seed " + s);
                assertTrue(game.state().isGameOver(), "deck " + (deck + 1) + " vs " + (opponent + 1) + ", seed " + s);
            }
        }
    }
}
