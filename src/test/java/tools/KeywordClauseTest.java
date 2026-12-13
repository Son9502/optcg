package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Made-up card wordings; no real card text. */
class KeywordClauseTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ArrayNode effects(String json) throws Exception {
        return (ArrayNode) MAPPER.readTree(json);
    }

    @Test
    void keywordOf_readsTheTextsKeywordNames() {
        assertEquals("RUSH", KeywordClause.keywordOf("rush"));
        assertEquals("RUSH_CHARACTER", KeywordClause.keywordOf("rush : character"));
        assertEquals("DOUBLE_ATTACK", KeywordClause.keywordOf("Double Attack"));
        assertNull(KeywordClause.keywordOf("test captain"));
    }

    @Test
    void aGrant_getsItsKeyword_andLosesTheKeywordNameFilter() throws Exception {
        ArrayNode e = effects("[{\"type\":\"GRANT_KEYWORD\",\"target\":{\"player\":\"SELF\",\"max\":1,\"nameFilter\":\"rush\"},\"duration\":\"THIS_TURN\"}]");

        KeywordClause.patch("Up to 1 of your Characters gains [Rush] during this turn.", e);

        assertEquals("RUSH", e.get(0).get("keyword").asText());
        assertTrue(e.get(0).get("target").get("nameFilter").isNull());
        assertEquals("SELF", e.get(0).get("target").get("player").asText());
    }

    @Test
    void thisCharacterGains_targetsTheCardItself() throws Exception {
        ArrayNode e = effects("[{\"type\":\"GRANT_KEYWORD\",\"target\":{\"cardType\":\"CHARACTER\",\"nameFilter\":\"blocker\"}}]");

        KeywordClause.patch("This Character gains [Blocker].", e);

        assertEquals("BLOCKER", e.get(0).get("keyword").asText());
        assertEquals("THIS_CARD", e.get(0).get("target").get("player").asText());
    }

    @Test
    void aRealName_staysAsTheFilter() throws Exception {
        ArrayNode e = effects("[{\"type\":\"GRANT_KEYWORD\",\"target\":{\"player\":\"SELF\",\"nameFilter\":\"test captain\"}}]");

        KeywordClause.patch("Your [Test Captain] gains [Double Attack].", e);

        assertEquals("DOUBLE_ATTACK", e.get(0).get("keyword").asText());
        assertEquals("test captain", e.get(0).get("target").get("nameFilter").asText());
    }

    @Test
    void twoGrants_areMatchedInOrder_andOtherEffectsKeepTheirKeywordFilter() throws Exception {
        ArrayNode e = effects("["
                + "{\"type\":\"GRANT_KEYWORD\",\"target\":{\"player\":\"SELF\",\"nameFilter\":\"rush\"}},"
                + "{\"type\":\"KO\",\"target\":{\"player\":\"OPPONENT\",\"nameFilter\":\"blocker\"}},"
                + "{\"type\":\"GRANT_KEYWORD\",\"target\":{\"player\":\"SELF\",\"nameFilter\":\"banish\"}}]");

        KeywordClause.patch("Up to 1 of your Characters gains [Rush]. K.O. a Character with [Blocker]. "
                + "Then, your Leader gains [Banish].", e);

        assertEquals("RUSH", e.get(0).get("keyword").asText());
        assertEquals("blocker", e.get(1).get("target").get("nameFilter").asText());
        assertEquals("BANISH", e.get(2).get("keyword").asText());
    }

    @Test
    void preventBlock_losesTheBlockerNameFilter() throws Exception {
        ArrayNode e = effects("[{\"type\":\"PREVENT_BLOCK\",\"target\":{\"player\":\"OPPONENT\",\"nameFilter\":\"blocker\"}}]");

        KeywordClause.patch("Your opponent cannot activate [Blocker] during this turn.", e);

        assertTrue(e.get(0).get("target").get("nameFilter").isNull());
    }
}
