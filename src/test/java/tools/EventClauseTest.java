package tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Made-up event wordings at the start of an ability; no real card text. */
class EventClauseTest {

    @Test
    void eachEvent_givesItsTrigger_andTheTextAfterIt() {
        EventClause.Event e = EventClause.read(
                "This effect can be activated when a card is removed from your or your opponent's Life cards. "
                        + "If you have 3 or less cards in your hand, draw 1 card.");
        assertEquals("LIFE_REMOVED", e.trigger());
        assertEquals("If you have 3 or less cards in your hand, draw 1 card.", e.rest());

        assertEquals("OPPONENT_LIFE_REMOVED",
                EventClause.read("When a card is removed from your opponent's Life cards, draw 1 card.").trigger());
        assertEquals("KO_BY_OPPONENT_EFFECT",
                EventClause.read("When this Character is K.O.'d by your opponent's effect, draw 2 cards.").trigger());
        EventClause.Event ko = EventClause.read("When this Character is K.O.'d by an effect, your Leader gains +1000 power.");
        assertEquals("KO_BY_EFFECT", ko.trigger());
        assertEquals("Your Leader gains +1000 power.", ko.rest());
        assertEquals("OPPONENTS_ATTACK",
                EventClause.read("This effect can be activated when your opponent attacks. Draw 1 card.").trigger());
    }

    @Test
    void anotherEvent_orNone_isNotRead() {
        assertNull(EventClause.read("When this Character becomes rested, draw 1 card."));
        assertNull(EventClause.read("This Character gains +1000 power."));
        assertNull(EventClause.read(null));
    }
}
