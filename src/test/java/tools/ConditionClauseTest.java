package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Made-up card wordings; no real card text. */
class ConditionClauseTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ConditionClause.Read read(String condition, int value) {
        return new ConditionClause.Read(condition, value);
    }

    @Test
    void readsLessAsNegativeAndMoreAsPositive() {
        assertEquals(List.of(read("IF_LIFE_COUNT", -2)),
                ConditionClause.read("If you have 2 or less Life cards, draw 1 card."));
        assertEquals(List.of(read("IF_DON_COUNT", 8)),
                ConditionClause.read("If you have 8 or more DON!! cards on your field, K.O. up to 1 Character."));
    }

    @Test
    void readsWhoseCountItIs() {
        assertEquals(List.of(read("IF_OPPONENT_HAND_COUNT", 5)),
                ConditionClause.read("If your opponent has 5 or more cards in their hand, trash 1 card."));
        assertEquals(List.of(read("IF_OPPONENT_LIFE_COUNT", -3)),
                ConditionClause.read("If your opponent has 3 or less Life cards, draw 1 card."));
        assertEquals(List.of(read("IF_OPPONENT_FIELD_CHARACTER_COST", 6)),
                ConditionClause.read("If your opponent has a Character with a cost of 6 or more, draw 1 card."));
    }

    @Test
    void readsCharactersTrashAndDeck() {
        assertEquals(List.of(read("IF_RESTED_CHARACTER_COUNT", 2)),
                ConditionClause.read("If you have 2 or more rested Characters, draw 1 card."));
        assertEquals(List.of(read("IF_CHARACTER_COUNT", -1)),
                ConditionClause.read("If you have 1 or less Characters, play this card."));
        assertEquals(List.of(read("IF_TRASH_COUNT", 10)),
                ConditionClause.read("If there are 10 or more cards in your trash, draw 1 card."));
    }

    @Test
    void leavesJoinedExactAndZeroOrLessConditionsAlone() {
        assertTrue(ConditionClause.read("If you have 2 or less Life cards and your Leader is red, draw 1.").isEmpty());
        assertTrue(ConditionClause.read("If you have 3 Life cards, draw 1 card.").isEmpty());
        assertTrue(ConditionClause.read("If you have 0 or less Life cards, draw 1 card.").isEmpty());
    }

    @Test
    void patch_writesTheNumberAndOwnerOntoEffectsOfTheSameKind() throws Exception {
        ArrayNode effects = (ArrayNode) MAPPER.readTree("["
                + "{\"type\":\"TRASH\",\"value\":1,\"condition\":\"IF_HAND_COUNT\"},"
                + "{\"type\":\"DRAW\",\"value\":1,\"condition\":\"IF_YOU_DO\"}]");

        ConditionClause.patch("If your opponent has 5 or more cards in their hand, trash 1. Then, draw 1.", effects);

        assertEquals("IF_OPPONENT_HAND_COUNT", effects.get(0).get("condition").asText());
        assertEquals(5, effects.get(0).get("conditionValue").asInt());
        assertEquals("IF_YOU_DO", effects.get(1).get("condition").asText());
        assertTrue(effects.get(1).path("conditionValue").isMissingNode());
    }

    @Test
    void patch_leavesOtherKindsAndKnownNumbersAlone() throws Exception {
        ArrayNode effects = (ArrayNode) MAPPER.readTree("["
                + "{\"type\":\"KO\",\"condition\":\"IF_CHARACTER_COUNT\"},"
                + "{\"type\":\"DRAW\",\"condition\":\"IF_LIFE_COUNT\",\"conditionValue\":-4}]");

        ConditionClause.patch("If you have 2 or less Life cards, K.O. it.", effects);

        assertEquals("IF_CHARACTER_COUNT", effects.get(0).get("condition").asText());
        assertTrue(effects.get(0).path("conditionValue").isMissingNode());
        assertEquals(-4, effects.get(1).get("conditionValue").asInt());
    }
}
