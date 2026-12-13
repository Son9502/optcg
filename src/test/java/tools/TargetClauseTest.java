package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Made-up card wordings; no real card text. */
class TargetClauseTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** The targets after the patch, for effects given as compiled JSON. */
    private static ArrayNode patched(String text, String effectsJson) throws Exception {
        ArrayNode e = (ArrayNode) MAPPER.readTree(effectsJson);
        TargetClause.patch(text, e);
        return e;
    }

    private static JsonNode target(ArrayNode effects, int i) {
        return effects.get(i).get("target");
    }

    @Test
    void aReturnWithNoOwner_takesAnyPlayersCharacter_fromTheField() throws Exception {
        ArrayNode e = patched("Return up to 1 Character with a cost of 3 or less to the owner's hand.",
                "[{\"type\":\"RETURN_TO_HAND\",\"target\":{\"player\":\"OPPONENT\",\"zone\":\"HAND\",\"max\":1,\"maxCost\":3}}]");

        assertEquals("ALL", target(e, 0).get("player").asText());
        assertTrue(target(e, 0).get("zone").isNull());
        assertEquals("CHARACTER", target(e, 0).get("cardType").asText());
        assertEquals(3, target(e, 0).get("maxCost").asInt());
    }

    @Test
    void aPlaceFromYourTrash_isYoursFromTheTrash() throws Exception {
        ArrayNode e = patched("Place up to 2 Character cards with a cost of 4 or more from your trash at the bottom of your deck.",
                "[{\"type\":\"MOVE_TO_BOTTOM_DECK\",\"target\":{\"player\":\"OPPONENT\",\"zone\":\"DECK\",\"minCost\":4}}]");

        assertEquals("SELF", target(e, 0).get("player").asText());
        assertEquals("TRASH", target(e, 0).get("zone").asText());
    }

    @Test
    void aConditionsWords_dontLeakIntoTheTarget() throws Exception {
        ArrayNode e = patched("Up to 1 of your Characters gains +1000 power. Then, if your opponent has a Character "
                        + "with 6000 power or more, up to 1 of your Leader or Character cards gains +2000 power.",
                "[{\"type\":\"POWER_BOOST\",\"target\":{\"player\":\"SELF\",\"cardType\":\"CHARACTER\",\"max\":1}},"
                        + "{\"type\":\"POWER_BOOST\",\"target\":{\"player\":\"OPPONENT\",\"cardType\":\"CHARACTER\",\"max\":1,\"minPower\":6000}}]");

        JsonNode second = target(e, 1);
        assertEquals("SELF", second.get("player").asText());
        assertEquals("LEADER_OR_CHARACTER", second.get("cardType").asText());
        assertEquals(0, second.get("minPower").asInt());
    }

    @Test
    void aLeakedLimit_givesWayToThePhrasesOwn() throws Exception {
        ArrayNode e = patched("K.O. up to 1 of your opponent's Characters with a cost of 2 or less. If you have 3 Characters, "
                        + "choose one with a cost of 5 or less instead.",
                "[{\"type\":\"KO\",\"target\":{\"player\":\"SELF\",\"max\":1,\"maxCost\":5}}]");

        assertEquals("OPPONENT", target(e, 0).get("player").asText());
        assertEquals(2, target(e, 0).get("maxCost").asInt());
    }

    @Test
    void thisCharacter_afterAnotherVerb_isThisCard() throws Exception {
        ArrayNode e = patched("Rest up to 1 of your opponent's Characters and this Character gains +1000 power.",
                "[{\"type\":\"REST\",\"target\":{\"player\":\"OPPONENT\"}},"
                        + "{\"type\":\"POWER_BOOST\",\"target\":{\"player\":\"OPPONENT\"}}]");

        assertEquals("THIS_CARD", target(e, 1).get("player").asText());
    }

    @Test
    void aPhraseThatPointsBack_orACountThatDoesntMatch_isLeftAlone() throws Exception {
        ArrayNode back = patched("Look at 3 cards. Place the rest at the bottom of your deck.",
                "[{\"type\":\"MOVE_TO_BOTTOM_DECK\",\"target\":{\"player\":\"SELF\",\"zone\":\"DECK\"}}]");
        assertEquals("DECK", target(back, 0).get("zone").asText());

        ArrayNode mismatch = patched("Return up to 1 Character to the owner's hand.",
                "[{\"type\":\"RETURN_TO_HAND\",\"target\":{\"player\":\"OPPONENT\"}},"
                        + "{\"type\":\"RETURN_TO_HAND\",\"target\":{\"player\":\"OPPONENT\"}}]");
        assertEquals("OPPONENT", target(mismatch, 0).get("player").asText());
    }
}
