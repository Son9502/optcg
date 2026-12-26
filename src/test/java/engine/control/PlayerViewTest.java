package engine.control;

import engine.cards.Card;
import engine.core.GameState;
import engine.player.Player;
import engine.setup.GameFactory;
import engine.setup.GameSetup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlayerViewTest {

    private GameState gs;
    private Player p1;
    private Player p2;

    @BeforeEach
    void setUp() {
        gs = GameFactory.createGame(0, 1, 1L);
        GameSetup setup = new GameSetup(gs);
        setup.initializeGame(); // shuffle and deal 5 cards each
        p1 = gs.getPlayer1();
        p2 = gs.getPlayer2();
        setup.setUpLife(p1);
        setup.setUpLife(p2);
    }

    @Test
    void viewerSeesOwnHand_andOnlyTheOpponentsHandSize() {
        PlayerView view = PlayerView.of(gs, p1);
        assertEquals(p1.getHand().getCards(), view.hand());
        assertEquals(p2.getHand().size(), view.opponent().handSize());
        // The record has no field for the opponent's cards in hand or either deck's order
        for (var c : PlayerView.class.getRecordComponents())
            assertFalse(c.getName().toLowerCase().contains("deck"), c.getName());
        for (var c : PlayerView.Side.class.getRecordComponents())
            if (c.getName().contains("eck"))
                assertEquals(int.class, c.getType(), c.getName() + " must be a count, not cards");
    }

    @Test
    void aDecisionsOfferedCards_areInTheView_onlyIfTheChooserMaySeeThem() {
        Card fromDeck = p1.getDeck().getCards().get(0);           // e.g. revealed by a search
        Card inTheirHand = p2.getHand().getCards().get(0);
        Card faceDownLife = p1.getLife().getCards().get(0);
        Card inMyHand = p1.getHand().getCards().get(0);           // shown already: not repeated
        Decision pick = new Decision(DecisionType.EFFECT_TARGET, p1, "Choose a card", java.util.List.of(
                new Option(new Move.PickCard(fromDeck.getInstanceId()), "a"),
                new Option(new Move.PickCard(inTheirHand.getInstanceId()), "b"),
                new Option(new Move.PickCard(faceDownLife.getInstanceId()), "c"),
                new Option(new Move.PickCard(inMyHand.getInstanceId()), "d"),
                new Option(new Move.Pass(), "Choose none")));

        assertEquals(java.util.List.of(fromDeck), PlayerView.of(gs, pick).offered());
        assertEquals(java.util.List.of(), PlayerView.of(gs, p1).offered());

        faceDownLife.flip(); // face up: anyone may see it, and the view shows it already
        assertTrue(PlayerView.canSee(faceDownLife, p2));
        assertTrue(PlayerView.canSee(inTheirHand, p2));
        assertFalse(PlayerView.canSee(inTheirHand, p1));
    }

    @Test
    void eachPlayer_getsTheirOwnView() {
        assertEquals(p2.getHand().getCards(), PlayerView.of(gs, p2).hand());
        assertEquals(p1.getName(), PlayerView.of(gs, p2).opponent().name());
        assertThrows(IllegalArgumentException.class, () -> PlayerView.of(gs, new Player("stranger")));
    }

    @Test
    void lifeCards_onlyFaceUpOnesAreShown() {
        int life = p2.getLife().size();
        assertTrue(life > 0);
        assertTrue(PlayerView.of(gs, p1).opponent().faceUpLife().isEmpty());

        Card top = p2.getLife().getCards().get(0);
        top.flipFaceUp();
        PlayerView.Side opp = PlayerView.of(gs, p1).opponent();
        assertEquals(life, opp.lifeCount());
        assertEquals(java.util.List.of(top), opp.faceUpLife());
    }

    @Test
    void countsMatchTheGame() {
        PlayerView.Side self = PlayerView.of(gs, p1).self();
        assertEquals(p1.getDeck().size(), self.deckSize());
        assertEquals(p1.getDonDeck().size(), self.donDeckSize());
        assertEquals(p1.getCost().getActive(), self.activeDon());
        assertSame(p1.getLeader(), self.leader());
        assertTrue(self.stage().isEmpty());
    }

    @Test
    void viewIsASnapshot() {
        PlayerView view = PlayerView.of(gs, p1);
        int handSize = view.hand().size();
        gs.draw(p1);
        assertEquals(handSize, view.hand().size(), "A view taken earlier doesn't change");
        assertThrows(UnsupportedOperationException.class, () -> view.hand().clear());
    }
}
