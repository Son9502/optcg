package engine.core;

import engine.control.Move;
import engine.control.ScriptedController;
import engine.setup.GameFactory;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.*;

/** The mulligan is asked through Decider: scripted players start a game with no input at all. */
class ScriptedStartTest {

    @Test
    void start_asksBothMulligansThroughTheControllers_andReadsNoInput() {
        GameState gs = GameFactory.createGame(0, 1, 5L);
        ScriptedController p1 = new ScriptedController(new Move.Confirm(true));
        ScriptedController p2 = new ScriptedController(new Move.Confirm(false));

        new GameEngine(gs, p1, p2).start(); // this constructor takes no input reader at all

        assertTrue(p1.isFinished(), "Player 1 was asked");
        assertTrue(p2.isFinished(), "Player 2 was asked");
        assertEquals(5, gs.getPlayer1().getHand().size());
        assertEquals(5, gs.getPlayer2().getHand().size());
        assertTrue(gs.getPlayer2().getLife().size() > 0, "Life is set up after both answers");
    }
}
