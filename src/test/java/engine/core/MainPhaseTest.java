package engine.core;

import engine.cards.Card;
import engine.cards.types.CardType;
import engine.control.Move;
import engine.control.ScriptedController;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Main-phase moves played by ScriptedControllers through Decider, with no keyboard. */
class MainPhaseTest {

    private static final ScriptedController NOBODY = new ScriptedController();

    @Test
    void playingACard_paysItsCost_andEndPhaseMovesOn() {
        MainPhaseBoard b = new MainPhaseBoard(21L);
        Card card = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 1, 2000, "PLAYME");
        ScriptedController p1 = new ScriptedController(new Move.PlayCard(card.getInstanceId()), new Move.EndPhase());

        b.mainPhase(p1, NOBODY, "").run(b.p1);

        assertTrue(b.p1.getField().getCards().contains(card));
        assertEquals(0, LegalMoves.activeDon(b.p1), "The one DON!! paid for it");
        assertEquals(Phase.END, b.tm.getCurrentPhase());
        assertTrue(p1.isFinished());
    }

    @Test
    void anUnaffordableCardIsntOffered() {
        MainPhaseBoard b = new MainPhaseBoard(21L);
        Card dear = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 5, 6000, "DEAR");
        ScriptedController p1 = new ScriptedController(new Move.PlayCard(dear.getInstanceId()));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> b.mainPhase(p1, NOBODY, "").run(b.p1));
        assertTrue(e.getMessage().contains("isn't offered"), e.getMessage());
    }

    @Test
    void donGoesOntoARestedLeader() {
        MainPhaseBoard b = new MainPhaseBoard(21L);
        b.p1.getLeader().rest();
        ScriptedController p1 = new ScriptedController(
                new Move.AttachDon(b.p1.getLeader().getInstanceId()), new Move.EndPhase());

        b.mainPhase(p1, NOBODY, "").run(b.p1);

        assertEquals(1, b.p1.getLeader().countDon());
    }

    @Test
    void playingIntoAFullField_asksWhichCharacterToTrash() {
        MainPhaseBoard b = new MainPhaseBoard(21L);
        List<Card> field = new ArrayList<>();
        for (int i = 0; i < 5; i++) field.add(b.add(b.p1, b.p1.getField(), CardType.CHARACTER, 1, 1000, "F" + i));
        Card newcomer = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 1, 4000, "NEW");
        Card trashed = field.get(2);
        ScriptedController p1 = new ScriptedController(new Move.PlayCard(newcomer.getInstanceId()),
                new Move.PickCard(trashed.getInstanceId()), new Move.EndPhase());

        b.mainPhase(p1, NOBODY, "").run(b.p1);

        assertTrue(b.p1.getTrash().getCards().contains(trashed));
        assertTrue(b.p1.getField().getCards().contains(newcomer));
        assertEquals(5, b.p1.getField().size());
    }

    @Test
    void playingAStageReplacesTheOldOne() {
        MainPhaseBoard b = new MainPhaseBoard(21L);
        Card old = b.add(b.p1, b.p1.getStage(), CardType.STAGE, 1, 0, "OLDSTAGE");
        Card fresh = b.add(b.p1, b.p1.getHand(), CardType.STAGE, 1, 0, "NEWSTAGE");
        ScriptedController p1 = new ScriptedController(new Move.PlayCard(fresh.getInstanceId()), new Move.EndPhase());

        b.mainPhase(p1, NOBODY, "").run(b.p1);

        assertEquals(List.of(fresh), b.p1.getStage().getCards());
        assertTrue(b.p1.getTrash().getCards().contains(old));
    }

    @Test
    void anAttackOnTheLeaderTakesALife() {
        MainPhaseBoard b = new MainPhaseBoard(21L);
        b.toTurn3Main();
        int life = b.p2.getLife().size();
        ScriptedController p1 = new ScriptedController(
                new Move.Attack(b.p1.getLeader().getInstanceId(), b.p2.getLeader().getInstanceId()), new Move.EndPhase());

        // The defender's block, counter and trigger windows still read the keyboard (step 3.3): decline each
        b.mainPhase(p1, NOBODY, "n\nn\nn\nn\n").run(b.p1);

        assertTrue(b.p2.getLife().size() < life, "5000 attacks 5000: the attacker wins ties");
        assertTrue(b.p1.getLeader().isRested());
    }

    @Test
    void theMainPhaseStopsWhenTheGameIsWon() {
        MainPhaseBoard b = new MainPhaseBoard(21L);
        b.toTurn3Main();
        for (Card c : List.copyOf(b.p2.getLife().getCards())) b.gs.moveCard(c, b.p2.getTrash()); // no life left
        // No EndPhase scripted: if the phase asked again after the winning attack, the script would run out
        ScriptedController p1 = new ScriptedController(
                new Move.Attack(b.p1.getLeader().getInstanceId(), b.p2.getLeader().getInstanceId()));

        b.mainPhase(p1, NOBODY, "n\nn\nn\n").run(b.p1);

        assertTrue(b.gs.isGameOver());
        assertSame(b.p1, b.gs.getWinner());
        assertEquals(Phase.MAIN, b.tm.getCurrentPhase(), "Not advanced: the game is over");
    }
}
