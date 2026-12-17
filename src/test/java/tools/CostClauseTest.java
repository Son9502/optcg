package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Made-up cost wordings, in the shape {@link Parser} hands over; no real card text. */
class CostClauseTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** "TYPE amount" for each cost node. */
    private static List<String> costs(String cost) {
        ArrayNode a = CostClause.parse(MAPPER, cost);
        return java.util.stream.StreamSupport.stream(a.spliterator(), false)
                .map(n -> n.get("type").asText() + " " + n.get("amount").asInt())
                .toList();
    }

    @Test
    void trashFromYourHand_isATrashCost() {
        assertEquals(List.of("TRASH 2"), costs("Optional: trash 2 cards from your hand"));
        assertEquals(List.of("TRASH 1"), costs("Optional: trash 1 card from hand"));
    }

    @Test
    void donMinus_isReturnedDon() {
        assertEquals(List.of("DON_MINUS 2", "TRASH_SELF 1"), costs("DON!! -2, Optional: trash this Character"));
    }

    @Test
    void everyCommaPart_isRead() {
        assertEquals(List.of("DON 1", "REST_SELF 0"), costs("(1) DON, Optional: rest this Stage"));
    }

    @Test
    void aPartWithNoVerb_takesTheVerbBeforeIt() {
        assertEquals(List.of("DON_REST 1", "REST_SELF 0"), costs("Optional: rest 1 of your DON!! cards and this Character"));
    }

    @Test
    void lifeCards_fromTheTopOrBottom_takeTheirCount() {
        assertEquals(List.of("LIFE_TO_HAND 1"), costs("Optional: add 1 card from the top or bottom of your Life cards to your hand"));
        assertEquals(List.of("LIFE_TO_TRASH 2"), costs("Optional: trash 2 cards from the top of your Life cards"));
        assertEquals(List.of("LIFE_FACE_UP 1"), costs("Optional: turn 1 card from the top of your Life cards face-up"));
    }

    @Test
    void revealingOrTrashingHandCards_keepsTheirFilter() {
        ArrayNode reveal = CostClause.parse(MAPPER, "Optional: reveal 2 Character cards with 7000 power from your hand");
        assertEquals("REVEAL", reveal.get(0).get("type").asText());
        assertEquals(2, reveal.get(0).get("amount").asInt());
        assertEquals("CHARACTER", reveal.get(0).at("/filter/cardType").asText());
        assertEquals(7000, reveal.get(0).at("/filter/minPower").asInt());
        assertEquals(7000, reveal.get(0).at("/filter/maxPower").asInt());

        ArrayNode trash = CostClause.parse(MAPPER, "Optional: trash 1 {Test Crew} type Event from your hand");
        assertEquals("TRASH", trash.get(0).get("type").asText());
        assertEquals("EVENT", trash.get(0).at("/filter/cardType").asText());
        assertEquals("test crew", trash.get(0).at("/filter/subtype").asText());
        assertEquals(List.of(), CostClause.unread("Optional: trash 1 {Test Crew} type Event from your hand"));

        assertEquals(List.of("TRASH 1"), costs("Optional: trash 1 card from your hand"));
        assertTrue(CostClause.parse(MAPPER, "Optional: trash 1 card from your hand").get(0).path("filter").isMissingNode());
    }

    @Test
    void koThisCharacter_restingYourCards_andReturningDon() {
        assertEquals(List.of("KO_SELF 1"), costs("Optional: K.O. this Character"));
        assertEquals(List.of("REST_ANY 2"), costs("Optional: rest 2 of your cards"));
        assertEquals(List.of("DON_MINUS 1"), costs("Optional: return 1 DON!! card from your field to your DON!! deck"));
        assertEquals(List.of("DON_REST 2"), costs("Optional: rest 2 of your active DON!! cards"));
    }

    @Test
    void aFilteredOrUnknownCost_isLeftOut_andNamedAsUnread() {
        String cost = "Optional: trash 1 card with a [Trigger] from your hand and rest this Character";
        assertEquals(List.of("REST_SELF 0"), costs(cost));
        assertEquals(List.of("trash 1 card with a [trigger] from your hand"), CostClause.unread(cost));
        assertEquals(List.of("place 1 card from your hand at the bottom of your deck"),
                CostClause.unread("Optional: place 1 card from your hand at the bottom of your deck"));
    }

    @Test
    void noCost_hasNoParts() {
        assertEquals(List.of(), costs(null));
        assertEquals(List.of(), CostClause.unread(""));
    }
}
