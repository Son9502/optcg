package engine.core;

import engine.TestUtils;
import engine.cards.Card;
import engine.player.Player;
import engine.setup.GameFactory;
import engine.setup.GameSetup;
import engine.zones.Zone;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class InstanceIdTest {

    private static List<Card> allCards(GameState gs) {
        List<Card> cards = new ArrayList<>();
        for (Player p : List.of(gs.getPlayer1(), gs.getPlayer2())) {
            cards.add(p.getLeader());
            for (Zone z : List.of(p.getDeck(), p.getDonDeck(), p.getHand(), p.getField(), p.getStage(),
                    p.getLife(), p.getCost(), p.getTrash()))
                cards.addAll(z.getCards());
        }
        return cards;
    }

    /** Instance id → set number, for every card in the game. */
    private static Map<Integer, String> idMap(GameState gs) {
        Map<Integer, String> map = new TreeMap<>();
        for (Card c : allCards(gs))
            map.put(c.getInstanceId(), c.getCardId());
        return map;
    }

    @Test
    void newGame_everyCardHasAUniquePositiveId() {
        GameState gs = GameFactory.createGame(0, 1, 1L);
        List<Card> cards = allCards(gs);
        assertEquals(2 * (1 + 50 + 10), cards.size(), "Leader, 50-card deck and 10 DON!! per player");
        HashSet<Integer> ids = new HashSet<>();
        for (Card c : cards) {
            assertTrue(c.getInstanceId() > 0, c.getCardId() + " has no instance id");
            assertTrue(ids.add(c.getInstanceId()), "Duplicate instance id " + c.getInstanceId());
            assertSame(c, gs.getCardByInstanceId(c.getInstanceId()));
        }
    }

    @Test
    void copiesOfTheSameCard_getDifferentIds() {
        Player p1 = new Player("p1");
        Player p2 = new Player("p2");
        List<Card> copies = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Card copy = new Card("OP01-001", TestUtils.makeCardData(1000), p1);
            copies.add(copy);
            p1.getDeck().add(copy);
        }

        new GameState(p1, p2, 1L);

        HashSet<Integer> ids = new HashSet<>();
        for (Card c : copies)
            assertTrue(ids.add(c.getInstanceId()), "Four copies of one set number need four ids");
        assertFalse(ids.contains(Card.UNASSIGNED_INSTANCE_ID));
    }

    @Test
    void sameDecks_getTheSameIds_whateverTheSeed() {
        GameState a = GameFactory.createGame(0, 1, 1L);
        GameState b = GameFactory.createGame(0, 1, 2L);
        new GameSetup(a).initializeGame();
        new GameSetup(b).initializeGame();
        assertEquals(idMap(a), idMap(b), "Ids are assigned before shuffling, so the seed doesn't change them");
    }

    @Test
    void idsSurviveShufflingAndMoves() {
        GameState gs = GameFactory.createGame(0, 1, 1L);
        Map<Integer, String> before = idMap(gs);
        new GameSetup(gs).initializeGame(); // shuffles and deals
        Card top = gs.getPlayer1().getDeck().getCards().get(0);
        int id = top.getInstanceId();
        gs.moveCard(top, gs.getPlayer1().getTrash());
        assertEquals(id, top.getInstanceId());
        assertEquals(before, idMap(gs));
    }

    @Test
    void cardAddedAfterTheGameStarts_getsTheNextIdOnItsFirstMove() {
        GameState gs = GameFactory.createGame(0, 1, 1L);
        int highest = idMap(gs).keySet().stream().max(Integer::compare).orElseThrow();
        Card late = TestUtils.makeCard(gs.getPlayer1(), 1000);
        assertFalse(late.hasInstanceId());

        gs.moveCard(late, gs.getPlayer1().getHand());

        assertEquals(highest + 1, late.getInstanceId());
        assertSame(late, gs.getCardByInstanceId(highest + 1));
        gs.moveCardtoBottom(late, gs.getPlayer1().getDeck());
        assertEquals(highest + 1, late.getInstanceId(), "Moving again keeps the id");
    }

    @Test
    void cardsAlreadyNumbered_newIdsStayAboveThem() {
        GameState first = GameFactory.createGame(0, 1, 1L);
        int highest = idMap(first).keySet().stream().max(Integer::compare).orElseThrow();
        GameState second = new GameState(first.getPlayer1(), first.getPlayer2(), 2L); // same, already-numbered cards

        Card late = TestUtils.makeCard(second.getPlayer1(), 1000);
        second.moveCard(late, second.getPlayer1().getHand());

        assertEquals(highest + 1, late.getInstanceId());
        assertEquals(idMap(first), idMap(second), "Existing ids are kept");
    }

    @Test
    void unknownId_findsNothing() {
        GameState gs = GameFactory.createGame(0, 1, 1L);
        assertNull(gs.getCardByInstanceId(0));
        assertNull(gs.getCardByInstanceId(100_000));
    }

    @Test
    void anIdIsAssignedOnlyOnce() {
        Card card = TestUtils.makeCard(new Player("p"), 1000);
        assertEquals(Card.UNASSIGNED_INSTANCE_ID, card.getInstanceId());
        assertThrows(IllegalArgumentException.class, () -> card.assignInstanceId(0));
        card.assignInstanceId(5);
        assertThrows(IllegalStateException.class, () -> card.assignInstanceId(6));
        assertEquals(5, card.getInstanceId());
    }
}
