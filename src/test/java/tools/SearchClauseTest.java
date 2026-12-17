package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The search sentence, on invented wording in the shape real cards use. */
class SearchClauseTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TAIL = " and add it to your hand. Then, place the rest at the bottom of your deck in any order.";

    private static String search(int look, String reveal) {
        return "Look at " + look + " cards from the top of your deck; reveal up to 1 " + reveal + TAIL;
    }

    /** What the word-level parser writes for the sentence: a count-less search, an ADD_DON and a MOVE_TO_BOTTOM_DECK. */
    private static ArrayNode parserOutput(String condition) throws Exception {
        String cond = condition == null ? "null" : "\"" + condition + "\"";
        return (ArrayNode) MAPPER.readTree("""
                [{"type":"SEARCH_DECK","value":0,"condition":%s,"target":{"player":"SELF","zone":"DECK","max":1}},
                 {"type":"ADD_DON","value":0,"target":{"player":"SELF","zone":"HAND"}},
                 {"type":"MOVE_TO_BOTTOM_DECK","value":0,"condition":"IF_YOU_DO","target":{"player":"SELF","zone":"DECK"}}]
                """.formatted(cond));
    }

    @Test
    void theSearch_getsItsCountAndFilters_andLosesTheParsersExtraSteps() throws Exception {
        ArrayNode effects = parserOutput(null);

        assertTrue(SearchClause.patch(search(4, "\"Test Crew\" or \"Other Crew\" type card with a cost of 2 or more"), effects, MAPPER));

        assertEquals(1, effects.size(), "only the search is left");
        JsonNode s = effects.get(0);
        assertEquals(4, s.path("value").asInt());
        JsonNode t = s.path("target");
        assertEquals("Test Crew|Other Crew", t.path("subtype").asText());
        assertEquals(2, t.path("minCost").asInt());
        assertEquals(1, t.path("max").asInt());
        assertEquals("DECK", t.path("zone").asText());
    }

    @Test
    void aConditionTheParserFound_isKept() throws Exception {
        ArrayNode effects = parserOutput("IF_LEADER_MULTICOLORED");

        SearchClause.patch("If your Leader is multicolored, " + search(5, "\"Test Crew\" type card"), effects, MAPPER);

        assertEquals("IF_LEADER_MULTICOLORED", effects.get(0).path("condition").asText());
    }

    @Test
    void aLimitsOrMore_isntAnOrBetweenFilters() {
        SearchClause.Filters f = SearchClause.read(search(5, "{Test Crew} type Character card with 4000 power or more"));

        assertFalse(f.open());
        assertEquals("Test Crew", f.subtype());
        assertEquals("CHARACTER", f.cardType());
        assertEquals(4000, f.minPower());
    }

    @Test
    void otherThanAName_isAnExclusion_notANameFilter() {
        SearchClause.Filters f = SearchClause.read(search(5, "{Test Crew} type card other than [Test Navigator]"));

        assertEquals("Test Crew", f.subtype());
        assertEquals("Test Navigator", f.excludeName());
        assertNull(f.nameFilter());
    }

    @Test
    void aTypeInSquareBrackets_isStillAType() {
        SearchClause.Filters f = SearchClause.read(search(5, "[Test Crew] type card other than [Test Navigator]"));

        assertEquals("Test Crew", f.subtype());
        assertNull(f.nameFilter());
    }

    @Test
    void listsOfTypes_withCommasOrBrackets_areOneEitherFilter() {
        assertEquals("A Crew|B Crew|C Crew",
                SearchClause.read(search(5, "\"A Crew\", \"B Crew\", or \"C Crew\" type card")).subtype());
        SearchClause.Filters f = SearchClause.read(search(5, "[A Crew] or [B Crew] type card other than [Test Cook]"));
        assertEquals("A Crew|B Crew", f.subtype());
        assertNull(f.nameFilter());
        assertFalse(f.open());
    }

    @Test
    void theOtherWordings_ofTheCountAndTheTake_areRead() {
        SearchClause.Filters top = SearchClause.read("Look at the top 5 cards of your deck; reveal up to 1 [Test Crew] type card" + TAIL);
        assertEquals(5, top.look());
        assertEquals("Test Crew", top.subtype());

        SearchClause.Filters any = SearchClause.read("Look at 3 cards from the top of your deck and add up to 1 card to your hand. "
                + "Then, place the rest at the bottom of your deck in any order.");
        assertEquals(3, any.look());
        assertEquals(1, any.max());
        assertNull(any.subtype());
        assertFalse(any.open());
    }

    @Test
    void aListOfCardNames_leavesTheFilterOpen() {
        assertTrue(SearchClause.read(search(5, "[Test Cook], [Test Captain], or [Test Navigator] with a cost of 5 or less")).open());
    }

    @Test
    void cardTypeAndColor_areRead_butNotFromInsideATypeName() {
        SearchClause.Filters f = SearchClause.read(search(5, "\"Red-Haired Test Crew\" type Character card"));
        assertEquals("CHARACTER", f.cardType());
        assertNull(f.color(), "\"Red\" in a type name isn't a color");

        SearchClause.Filters g = SearchClause.read(search(5, "green Event"));
        assertEquals("EVENT", g.cardType());
        assertEquals("Green", g.color());
    }

    @Test
    void filtersJoinedByOr_fixTheCount_butLeaveTheFilterOpen() throws Exception {
        ArrayNode effects = parserOutput(null);

        SearchClause.patch(search(5, "\"Test Crew\" type card or green Event"), effects, MAPPER);

        JsonNode t = effects.get(0).path("target");
        assertEquals(5, effects.get(0).path("value").asInt());
        assertTrue(t.path("subtype").isNull());
        assertTrue(t.path("cardType").isNull());
        assertEquals(1, effects.size());
    }

    @Test
    void otherSearchWording_isLeftAlone() throws Exception {
        ArrayNode effects = parserOutput(null);
        String playIt = "Look at 5 cards from the top of your deck and play up to 1 Character card. Then, trash the rest.";

        assertFalse(SearchClause.patch(playIt, effects, MAPPER));
        assertEquals(3, effects.size());
    }

    @Test
    void aMissingSearchEffect_isAdded() throws Exception {
        ArrayNode effects = MAPPER.createArrayNode();

        SearchClause.patch(search(3, "Character card"), effects, MAPPER);

        assertEquals("SEARCH_DECK", effects.get(0).path("type").asText());
        assertEquals(3, effects.get(0).path("value").asInt());
    }

    @Test
    void thePatchedJson_readsBackAsAnEngineTarget() throws Exception {
        ArrayNode effects = parserOutput(null);
        SearchClause.patch(search(4, "{Test Crew} type card other than [Test Navigator]"), effects, MAPPER);

        engine.cards.effects.EffectData e = MAPPER.treeToValue(effects.get(0), engine.cards.effects.EffectData.class);

        assertEquals(4, e.value());
        assertEquals("Test Navigator", e.target().excludeName());
        assertEquals("Test Crew", e.target().subtype());
    }
}
