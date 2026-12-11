package engine.ui.cli;

import engine.core.GameState;
import engine.core.TurnManager;
import engine.setup.GameFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CliControllerDelayTest {

    private static CliController controller(long delayMillis) {
        GameState gs = GameFactory.createTestGame(1L);
        return new CliController(gs, new TurnManager(gs), InputHandlerTest.reader(""), delayMillis);
    }

    @Test
    void defaultDelay_isOneSecond() {
        GameState gs = GameFactory.createTestGame(1L);
        assertEquals(1000, new CliController(gs, new TurnManager(gs), InputHandlerTest.reader("")).getAutoPhaseDelayMillis());
    }

    @Test
    void zeroDelay_doesNotPause() {
        CliController cli = controller(0);
        long start = System.nanoTime();
        for (int i = 0; i < 100; i++)
            cli.pauseAfterAutomaticPhase();
        assertTrue(System.nanoTime() - start < 500_000_000L, "100 pauses with no delay should take well under 0.5 s");
    }

    @Test
    void negativeDelay_isRejected() {
        assertThrows(IllegalArgumentException.class, () -> controller(-1));
    }
}
