package engine.setup;

import engine.cards.Card;
import engine.cards.types.CardType;
import engine.core.GameState;
import engine.player.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class GameFactoryTest {

    private GameState gameState;
    private Player p1;
    private Player p2;

    @BeforeEach
    void setUp() {
        gameState = GameFactory.createTestGame();
        p1 = gameState.getPlayer1();
        p2 = gameState.getPlayer2();
    }

    @Test
    void testBothDecksHave50Cards() {
        assertEquals(50, p1.getDeck().size(), "Player 1 deck should have 50 cards");
        assertEquals(50, p2.getDeck().size(), "Player 2 deck should have 50 cards");
    }

    @Test
    void copiesOfACard_shareOneCardId_likeRealCards() {
        // Copies are told apart by instance id; the card id is the set number, so the
        // main phase can offer "Play X" once for all copies in hand
        for (int deck = 0; deck < 12; deck++) {
            GameState game = GameFactory.createGame(deck, deck, 1L);
            long names = game.getPlayer1().getDeck().getCards().stream().map(c -> c.getData().name()).distinct().count();
            long ids = game.getPlayer1().getDeck().getCards().stream().map(c -> c.getData().getId()).distinct().count();
            assertEquals(names, ids, "deck " + (deck + 1) + ": one card id per distinct card");
        }
    }

    @Test
    void testBothDonDecksHave10Cards() {
        assertEquals(10, p1.getDonDeck().size(), "Player 1 Don deck should have 10 cards");
        assertEquals(10, p2.getDonDeck().size(), "Player 2 Don deck should have 10 cards");
    }

    @Test
    void testLeadersAssignedWithCorrectStats() {
        assertNotNull(p1.getLeader(), "Player 1 should have a leader");
        assertNotNull(p2.getLeader(), "Player 2 should have a leader");
        assertEquals(5000, p1.getLeader().getBasePower());
        assertEquals(5000, p2.getLeader().getBasePower());
        assertEquals(5, p1.getLeader().getLifePoints());
        assertEquals(5, p2.getLeader().getLifePoints());
    }

    @Test
    void testDeckContainsCharacterCards() {
        List<Card> deck = p1.getDeck().getCards();
        long count = deck.stream()
                .filter(c -> c.getData() != null && c.getData().cardType() == CardType.CHARACTER)
                .count();
        assertTrue(count > 0, "Deck should contain at least one Character card");
    }

    @Test
    void testDeckContainsEventCards() {
        List<Card> deck = p1.getDeck().getCards();
        long count = deck.stream()
                .filter(c -> c.getData() != null && c.getData().cardType() == CardType.EVENT)
                .count();
        assertTrue(count > 0, "Deck should contain at least one Event card");
    }

    @Test
    void testDeckContainsStageCards() {
        List<Card> deck = p1.getDeck().getCards();
        long count = deck.stream()
                .filter(c -> c.getData() != null && c.getData().cardType() == CardType.STAGE)
                .count();
        assertTrue(count > 0, "Deck should contain at least one Stage card");
    }

    @Test
    void testDeckCardTypeBreakdown() {
        List<Card> deck = p1.getDeck().getCards();
        long characters = deck.stream()
                .filter(c -> c.getData() != null && c.getData().cardType() == CardType.CHARACTER)
                .count();
        long events = deck.stream()
                .filter(c -> c.getData() != null && c.getData().cardType() == CardType.EVENT)
                .count();
        long stages = deck.stream()
                .filter(c -> c.getData() != null && c.getData().cardType() == CardType.STAGE)
                .count();
        assertEquals(42, characters, "Deck should have 42 Character cards");
        assertEquals(5, events,      "Deck should have 5 Event cards");
        assertEquals(3, stages,      "Deck should have 3 Stage cards");
    }

    @Test
    void testAllDeckCardsOwnedByCorrectPlayer() {
        for (Card card : p1.getDeck().getCards()) {
            assertSame(p1, card.getOwner(), "All p1 deck cards should be owned by p1");
        }
        for (Card card : p2.getDeck().getCards()) {
            assertSame(p2, card.getOwner(), "All p2 deck cards should be owned by p2");
        }
    }

    @Test
    void testPlayersDoNotShareCards() {
        List<Card> p1Cards = p1.getDeck().getCards();
        List<Card> p2Cards = p2.getDeck().getCards();
        for (Card card : p1Cards) {
            assertFalse(p2Cards.contains(card), "p1 and p2 should not share card instances");
        }
    }

    // -------------------------------------------------------------------------
    // Seeds
    // -------------------------------------------------------------------------

    /** Sets up a factory game and returns both players' hands and decks, in order, as card IDs. */
    private static List<List<String>> dealtCards(GameState gs) {
        new GameSetup(gs).initializeGame();
        return List.of(
                ids(gs.getPlayer1().getHand().getCards()), ids(gs.getPlayer1().getDeck().getCards()),
                ids(gs.getPlayer2().getHand().getCards()), ids(gs.getPlayer2().getDeck().getCards()));
    }

    private static List<String> ids(List<Card> cards) {
        return cards.stream().map(Card::getCardId).toList();
    }

    @Test
    void createGame_recordsTheGivenSeed() {
        assertEquals(42L, GameFactory.createGame(0, 1, 42L).getSeed());
        assertEquals(42L, GameFactory.createTestGame(42L).getSeed());
    }

    @Test
    void createGame_sameSeed_dealsTheSameCards() {
        assertEquals(dealtCards(GameFactory.createGame(0, 1, 42L)), dealtCards(GameFactory.createGame(0, 1, 42L)),
                "Same decks and seed must deal the same hands and deck order");
        assertEquals(dealtCards(GameFactory.createTestGame(42L)), dealtCards(GameFactory.createTestGame(42L)));
    }

    @Test
    void createGame_differentSeeds_dealDifferentCards() {
        assertNotEquals(dealtCards(GameFactory.createGame(0, 1, 1L)), dealtCards(GameFactory.createGame(0, 1, 2L)),
                "Seeds 1 and 2 should shuffle the decks differently");
    }
}
