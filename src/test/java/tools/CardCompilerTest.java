package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests exercising {@link CardCompiler}'s compound-cost splitting
 * ({@code "and"}) using synthetic card texts.
 */
public class CardCompilerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ObjectNode compileCard(String id, String cardText) {
        ObjectNode raw = MAPPER.createObjectNode();
        raw.put("card_set_id", id);
        raw.put("card_name", "Synthetic Test Card");
        raw.put("card_type", "Character");
        raw.put("card_color", "Red");
        raw.put("card_text", cardText);
        return CardCompiler.buildCompiledCard(MAPPER, raw);
    }

    private static void assertCostNode(JsonNode node, String expectedType, int expectedAmount) {
        assertEquals(expectedType, node.get("type").asText());
        assertEquals(expectedAmount, node.get("amount").asInt());
    }

    @Test
    void buildCompiledCard_syntheticCompoundCost_twoClauses() {
        ObjectNode card = compileCard(
                "SYNTH-001",
                "[Activate: Main] You may rest this Character and trash 2 cards from hand: Draw 1 card.");

        JsonNode abilities = card.get("abilities");
        assertEquals(1, abilities.size());
        JsonNode ability = abilities.get(0);
        assertEquals("ACTIVATED_MAIN", ability.get("triggerType").asText());
        assertFalse(ability.get("isOncePerTurn").asBoolean());
        assertTrue(ability.get("condition").isNull());

        JsonNode costs = ability.get("costs");
        assertEquals(2, costs.size());
        assertCostNode(costs.get(0), "REST_SELF", 0);
        assertCostNode(costs.get(1), "TRASH", 2);

        JsonNode effects = ability.get("effects");
        assertEquals(1, effects.size());
        assertEquals("DRAW", effects.get(0).get("type").asText());
        assertEquals(1, effects.get(0).get("value").asInt());
    }

    @Test
    void buildCompiledCard_syntheticCompoundCost_threeClauses() {
        ObjectNode card = compileCard(
                "SYNTH-002",
                "[On Play] You may rest 1 of your DON!! cards and trash 1 card from hand and place this Character at the bottom of your deck: Draw 2 cards.");

        JsonNode abilities = card.get("abilities");
        assertEquals(1, abilities.size());
        JsonNode ability = abilities.get(0);
        assertEquals("ON_PLAY", ability.get("triggerType").asText());

        JsonNode costs = ability.get("costs");
        assertEquals(3, costs.size());
        assertCostNode(costs.get(0), "DON_REST", 1);
        assertCostNode(costs.get(1), "TRASH", 1);
        assertCostNode(costs.get(2), "PLACE_BOTTOM_SELF", 1);

        JsonNode effects = ability.get("effects");
        assertEquals(1, effects.size());
        assertEquals("DRAW", effects.get(0).get("type").asText());
        assertEquals(2, effects.get(0).get("value").asInt());
    }

    @Test
    void buildCompiledCard_syntheticCompoundCost_caseInsensitiveAnd() {
        ObjectNode card = compileCard(
                "SYNTH-003",
                "[When Attacking] You may return this Character to your hand AND add 1 card from the top of your Life cards to your hand: Draw 1 card.");

        JsonNode abilities = card.get("abilities");
        assertEquals(1, abilities.size());
        JsonNode ability = abilities.get(0);
        assertEquals("WHEN_ATTACKING", ability.get("triggerType").asText());

        JsonNode costs = ability.get("costs");
        assertEquals(2, costs.size());
        assertCostNode(costs.get(0), "RETURN_SELF", 1);
        assertCostNode(costs.get(1), "LIFE_TO_HAND", 1);

        JsonNode effects = ability.get("effects");
        assertEquals(1, effects.size());
        assertEquals("DRAW", effects.get(0).get("type").asText());
    }

    @Test
    void buildCompiledCard_syntheticCompoundCost_withOncePerTurnAndCondition() {
        ObjectNode card = compileCard(
                "SYNTH-004",
                "[Activate: Main] [Once Per Turn] You may rest 2 of your DON!! cards and trash 1 card from the top of your Life cards: If you have 2 or less Life cards, draw 1 card.");

        JsonNode abilities = card.get("abilities");
        assertEquals(1, abilities.size());
        JsonNode ability = abilities.get(0);
        assertEquals("ACTIVATED_MAIN", ability.get("triggerType").asText());
        assertTrue(ability.get("isOncePerTurn").asBoolean());
        assertEquals("IF_LIFE_COUNT", ability.get("condition").asText());

        JsonNode costs = ability.get("costs");
        assertEquals(2, costs.size());
        assertCostNode(costs.get(0), "DON_REST", 2);
        assertCostNode(costs.get(1), "LIFE_TO_TRASH", 1);

        JsonNode effects = ability.get("effects");
        assertEquals(1, effects.size());
        assertEquals("DRAW", effects.get(0).get("type").asText());
        assertEquals(1, effects.get(0).get("value").asInt());
    }

    @Test
    void buildCompiledCard_trashFromYourHand_andDonMinus_areCosts() {
        JsonNode costs = compileCard("SYNTH-005",
                "[On Play] DON!! -1 (You may return the specified number of DON!! cards from your field to your DON!! deck.): "
                        + "Draw 1 card.\n[When Attacking] You may trash 1 card from your hand: Draw 1 card.")
                .get("abilities");

        assertCostNode(costs.get(0).get("costs").get(0), "DON_MINUS", 1);
        assertCostNode(costs.get(1).get("costs").get(0), "TRASH", 1);
    }
}
