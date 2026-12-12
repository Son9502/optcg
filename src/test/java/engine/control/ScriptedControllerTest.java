package engine.control;

import engine.player.Player;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScriptedControllerTest {

    private static final Player P1 = new Player("p1");

    private static final Decision BLOCK = new Decision(DecisionType.BLOCK, P1, "Block?", List.of(
            new Option(new Move.PickCard(12), "Block with card 12"),
            new Option(new Move.PickCard(15), "Block with card 15"),
            new Option(new Move.Pass(), "Don't block")));

    @Test
    void choose_returnsTheIndexOfEachScriptedMoveInTurn() {
        ScriptedController script = new ScriptedController(new Move.Pass(), new Move.PickCard(15));

        assertEquals(2, script.choose(BLOCK, null));
        assertEquals(1, script.remaining());
        assertEquals(1, script.choose(BLOCK, null));
        assertTrue(script.isFinished());
    }

    @Test
    void choose_failsWhenTheScriptedMoveIsntOffered() {
        ScriptedController script = new ScriptedController(new Move.PickCard(99));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> script.choose(BLOCK, null));
        assertTrue(e.getMessage().contains("PickCard[card=99]"), e.getMessage());
        assertTrue(e.getMessage().contains("BLOCK"), e.getMessage());
        assertTrue(e.getMessage().contains("Pass[]"), "Names what was offered: " + e.getMessage());
        assertEquals(1, script.remaining(), "A move that wasn't played stays in the script");
    }

    @Test
    void choose_failsWhenTheScriptRunsOut() {
        ScriptedController script = new ScriptedController();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> script.choose(BLOCK, null));
        assertTrue(e.getMessage().contains("ran out"), e.getMessage());
    }
}
