package engine.setup;

import engine.cards.Card;
import engine.control.Decider;
import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.ScriptedController;
import engine.core.GameState;
import engine.player.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MulliganDecisionTest {

    private GameState gs;
    private GameSetup setup;
    private Player p1;

    @BeforeEach
    void setUp() {
        gs = GameFactory.createGame(0, 1, 3L);
        setup = new GameSetup(gs);
        setup.initializeGame();
        p1 = gs.getPlayer1();
    }

    private static List<Integer> ids(List<Card> cards) {
        return cards.stream().map(Card::getInstanceId).toList();
    }

    @Test
    void decision_isKeepThenMulligan_forThatPlayer() {
        Decision d = GameSetup.mulliganDecision(p1);
        assertEquals(DecisionType.MULLIGAN, d.type());
        assertSame(p1, d.chooser());
        assertEquals(List.of(new Move.Confirm(false), new Move.Confirm(true)),
                d.options().stream().map(o -> o.move()).toList());
    }

    @Test
    void keeping_leavesHandAndDeckAlone() {
        List<Integer> hand = ids(p1.getHand().getCards());
        List<Integer> deck = ids(p1.getDeck().getCards());
        ScriptedController keep = new ScriptedController(new Move.Confirm(false));

        assertFalse(setup.offerMulligan(p1, new Decider(gs, keep, new ScriptedController())));

        assertEquals(hand, ids(p1.getHand().getCards()));
        assertEquals(deck, ids(p1.getDeck().getCards()));
        assertTrue(keep.isFinished());
    }

    @Test
    void mulliganing_drawsAFreshFive_fromTheSameCards() {
        List<Integer> hand = ids(p1.getHand().getCards());
        int total = p1.getHand().size() + p1.getDeck().size();

        assertTrue(setup.offerMulligan(p1, new Decider(gs, new ScriptedController(new Move.Confirm(true)),
                new ScriptedController())));

        assertEquals(5, p1.getHand().size());
        assertEquals(total, p1.getHand().size() + p1.getDeck().size(), "No card is lost or added");
        assertNotEquals(hand, ids(p1.getHand().getCards()), "Seed 3 deals a different hand after the shuffle");
    }
}
