package engine.core;

import engine.cards.Card;
import engine.cards.types.CardType;
import engine.control.Move;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LegalMovesTest {

    @Test
    void endPhaseIsAlwaysLast() {
        MainPhaseBoard b = new MainPhaseBoard(11L);
        List<Move> moves = b.moves(b.p1);
        assertEquals(new Move.EndPhase(), moves.get(moves.size() - 1));
    }

    @Test
    void onlyAffordableCardsCanBePlayed() {
        MainPhaseBoard b = new MainPhaseBoard(11L);
        Card cheap = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 1, 2000, "CHEAP");
        Card dear = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 2, 3000, "DEAR");

        List<Move> moves = b.moves(b.p1); // 1 active DON!! on turn 1
        assertTrue(moves.contains(new Move.PlayCard(cheap.getInstanceId())));
        assertFalse(moves.contains(new Move.PlayCard(dear.getInstanceId())), "Costs 2 with 1 DON!!: not offered");
        for (Move m : moves) {
            if (m instanceof Move.PlayCard p) {
                assertTrue(b.gs.getCardByInstanceId(p.card()).getEffectiveCost() <= 1);
            }
        }
    }

    @Test
    void copiesOfOneCardInHandAreOfferedOnce() {
        MainPhaseBoard b = new MainPhaseBoard(11L);
        Card first = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 0, 1000, "SAME");
        Card second = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 0, 1000, "SAME");

        List<Move> moves = b.moves(b.p1);
        long offered = moves.stream().filter(m -> m.equals(new Move.PlayCard(first.getInstanceId()))
                || m.equals(new Move.PlayCard(second.getInstanceId()))).count();
        assertEquals(1, offered);
    }

    @Test
    void donCanBeGivenToARestedLeader() {
        MainPhaseBoard b = new MainPhaseBoard(11L);
        b.p1.getLeader().rest();
        assertTrue(b.moves(b.p1).contains(new Move.AttachDon(b.p1.getLeader().getInstanceId())));
    }

    @Test
    void noDonGivingWithoutAnActiveDon() {
        MainPhaseBoard b = new MainPhaseBoard(11L);
        b.p1.getCost().getCards().forEach(Card::rest);
        assertTrue(b.moves(b.p1).stream().noneMatch(m -> m instanceof Move.AttachDon));
    }

    @Test
    void noAttacksBeforeTurn3_thenLeaderCanAttackLeader() {
        MainPhaseBoard b = new MainPhaseBoard(11L);
        assertTrue(b.moves(b.p1).stream().noneMatch(m -> m instanceof Move.Attack), "Turn 1");

        b.toTurn3Main();
        assertTrue(b.moves(b.p1).contains(
                new Move.Attack(b.p1.getLeader().getInstanceId(), b.p2.getLeader().getInstanceId())));
    }

    @Test
    void sameBoardGivesTheSameListTwice() {
        MainPhaseBoard b = new MainPhaseBoard(11L);
        b.toTurn3Main();
        assertEquals(b.legal.mainPhase(b.p1), b.legal.mainPhase(b.p1));
    }
}
