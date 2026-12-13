package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Made-up card wordings; no real card text. */
class PowerClauseTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode patched(String text, int max) throws Exception {
        ArrayNode e = (ArrayNode) MAPPER.readTree(
                "[{\"type\":\"KO\",\"target\":{\"player\":\"OPPONENT\",\"cardType\":\"CHARACTER\",\"max\":" + max + "}}]");
        PowerClause.patch(text, e);
        return e.get(0).get("target");
    }

    @Test
    void basePowerOrLess_isAnUpperLimit_andTheCountComesFromUpTo() throws Exception {
        JsonNode t = patched("[On Play] K.O. up to 2 of your opponent's Characters with 3000 base power or less.", 3000);
        assertEquals(2, t.get("max").asInt());
        assertEquals(3000, t.get("maxPower").asInt());
        assertNull(t.get("minPower"));
    }

    @Test
    void aPowerOfNOrMore_isALowerLimit() throws Exception {
        JsonNode t = patched("[Main] Rest up to 1 of your opponent's Characters with a power of 5000 or more.", 5000);
        assertEquals(1, t.get("max").asInt());
        assertEquals(5000, t.get("minPower").asInt());
    }

    @Test
    void aRange_andAnExactPower() throws Exception {
        JsonNode range = patched("[Main] Play up to 1 Character card with 2000 to 4000 power from your trash.", 4000);
        assertEquals(2000, range.get("minPower").asInt());
        assertEquals(4000, range.get("maxPower").asInt());

        JsonNode exact = patched("[On Play] Return up to 1 Character with 6000 base power to the owner's hand.", 6000);
        assertEquals(6000, exact.get("minPower").asInt());
        assertEquals(6000, exact.get("maxPower").asInt());
    }

    @Test
    void noCountInTheSentence_meansAll() throws Exception {
        JsonNode t = patched("[Your Turn] Your Characters with 6000 base power or less gain +1000 power.", 6000);
        assertEquals(0, t.get("max").asInt());
    }

    @Test
    void aPowerChangeOrBoost_isNotALimit() throws Exception {
        // "give ... 1000 power" lost its minus sign; "+2000 power" is a boost from another clause
        assertEquals(1000, patched("[Main] Give up to 1 of your opponent's Characters 1000 power during this turn.", 1000).get("max").asInt());
        assertEquals(2000, patched("[Counter] Your Leader gains +2000 power during this battle.", 2000).get("max").asInt());
    }

    @Test
    void anOrdinaryCount_isLeftAlone() throws Exception {
        JsonNode t = patched("[On Play] K.O. up to 1 of your opponent's Characters with 3000 power or less.", 1);
        assertEquals(1, t.get("max").asInt());
        assertNull(t.get("maxPower"));
    }
}
