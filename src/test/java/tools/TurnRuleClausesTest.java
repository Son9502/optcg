package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** {@link BasePowerClause}, {@link CountBoundClause} and {@link RestrictionClause}. Made-up wordings; no real card text. */
class TurnRuleClausesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ObjectNode effect(String type, int value, String player, String zone, String cardType) {
        ObjectNode e = MAPPER.createObjectNode();
        e.put("type", type);
        e.put("value", value);
        e.putNull("condition");
        ObjectNode t = MAPPER.createObjectNode();
        t.put("player", player);
        if (zone != null) t.put("zone", zone);
        else t.putNull("zone");
        t.put("cardType", cardType);
        t.put("max", 1);
        e.set("target", t);
        return e;
    }

    private static JsonNode only(ArrayNode effects, String type) {
        List<JsonNode> found = new java.util.ArrayList<>();
        effects.forEach(e -> { if (type.equals(e.path("type").asText())) found.add(e); });
        assertEquals(1, found.size(), type + " in " + effects);
        return found.get(0);
    }

    // ── BasePowerClause ──────────────────────────────────────────────────────

    @Test
    void basePower_ofATypedLeader_untilTheOpponentsNextTurn_replacesTheStrayNumber() {
        ArrayNode effects = MAPPER.createArrayNode().add(effect("TRASH", 6000, "SELF", null, "LEADER"));
        assertTrue(BasePowerClause.patch(
                "Your {Test Crew} type Leader's base power becomes 6000 until the end of your opponent's next End Phase.",
                effects, MAPPER));
        assertEquals(1, effects.size(), "the TRASH of 6000 was the parser's misreading");
        JsonNode e = only(effects, "SET_BASE_POWER");
        assertEquals(6000, e.get("value").asInt());
        assertEquals("OPPONENTS_NEXT_TURN", e.get("duration").asText());
        assertEquals("LEADER", e.at("/target/cardType").asText());
        assertEquals("test crew", e.at("/target/subtype").asText());
    }

    @Test
    void basePower_ofTheLeaderAndThisCharacter_givesTwoEffects_andAnOpponentsCharacterGoesToZero() {
        ArrayNode both = MAPPER.createArrayNode();
        BasePowerClause.patch("Your Leader and this Character's base power becomes 6000 during this turn.", both, MAPPER);
        assertEquals(2, both.size());
        assertEquals("THIS_TURN", both.get(1).get("duration").asText());
        assertEquals("THIS_CARD", both.get(1).at("/target/player").asText());

        ArrayNode zero = MAPPER.createArrayNode();
        BasePowerClause.patch("Then, up to 1 of your opponent's Characters' base power becomes 0 during this turn.", zero, MAPPER);
        assertEquals("OPPONENT", only(zero, "SET_BASE_POWER").at("/target/player").asText());
        assertEquals(0, zero.get(0).get("value").asInt());
    }

    @Test
    void basePower_afterAnIf_takesTheCountCondition_orIsLeftAloneWithoutOne() {
        ArrayNode counted = MAPPER.createArrayNode();
        assertTrue(BasePowerClause.patch(
                "If you have 8 or more cards in your trash, your Leader's base power becomes 6000 during this turn.",
                counted, MAPPER));
        JsonNode e = only(counted, "SET_BASE_POWER");
        assertEquals("IF_TRASH_COUNT", e.get("condition").asText());
        assertEquals(8, e.get("conditionValue").asInt());

        ArrayNode unread = MAPPER.createArrayNode();
        assertFalse(BasePowerClause.patch(
                "If your Leader is wearing a hat, your Leader's base power becomes 6000 during this turn.", unread, MAPPER));
        assertFalse(BasePowerClause.patch("This Character's base power becomes the same as your Leader's.", unread, MAPPER));
        assertFalse(BasePowerClause.patch("Your multicolored Leader's base power becomes 6000.", unread, MAPPER));
    }

    @Test
    void readsWhole_onlyForOneUnconditionalSentence() {
        assertTrue(BasePowerClause.readsWhole("Your {Test Crew} type Leader's base power becomes 6000."));
        assertFalse(BasePowerClause.readsWhole("If you have 2 or less Life cards, your Leader's base power becomes 6000."));
        assertFalse(BasePowerClause.readsWhole("Your Leader's base power becomes 6000. Draw 1 card."));
    }

    // ── CountBoundClause ─────────────────────────────────────────────────────

    @Test
    void countedBound_movesTheTargetBackFromTheLifeArea() {
        ArrayNode effects = MAPPER.createArrayNode().add(effect("KO", 0, "OPPONENT", "LIFE", "CHARACTER"));
        assertTrue(CountBoundClause.patch("K.O. up to 1 of your opponent's Characters with a cost equal to or less "
                + "than the number of your opponent's Life cards.", effects));
        JsonNode t = effects.get(0).get("target");
        assertEquals("OPPONENT_LIFE", t.get("maxCostOf").asText());
        assertTrue(t.get("zone").isNull(), "the field, not the Life area");
    }

    @Test
    void countedBound_onAPlay_choosesFromYourHand_andKeepsOtherThanAsAnExclusion() {
        ObjectNode play = effect("PLAY_CARD", 0, "OPPONENT", "CHARACTER", "DON");
        ((ObjectNode) play.get("target")).put("nameFilter", "test captain");
        ArrayNode effects = MAPPER.createArrayNode().add(play);
        CountBoundClause.patch("Play up to 1 {Test Crew} type Character card with a cost equal to or less than the number "
                + "of DON!! cards on your opponent's field other than [Test Captain] from your hand.", effects);
        JsonNode t = effects.get(0).get("target");
        assertEquals("OPPONENT_DON_FIELD", t.get("maxCostOf").asText());
        assertEquals("SELF", t.get("player").asText());
        assertEquals("HAND", t.get("zone").asText());
        assertEquals("CHARACTER", t.get("cardType").asText());
        assertTrue(t.get("nameFilter").isNull());
        assertEquals("Test Captain", t.get("excludeName").asText());

        assertEquals("DON_FIELD", CountBoundClause.read("a cost equal to or less than the number of DON!! cards on your field"));
        assertNull(CountBoundClause.read("a cost of 3 or less"));
    }

    // ── RestrictionClause ────────────────────────────────────────────────────

    @Test
    void battledCondition_andAnAttackLimit() {
        ArrayNode effects = MAPPER.createArrayNode().add(effect("UNREST", 0, "THIS_CARD", null, "LEADER"));
        ((ObjectNode) effects.get(0)).put("condition", "IF_CHARACTER_COUNT");
        assertTrue(RestrictionClause.patch("If this Leader battles your opponent's Character during this turn, set this "
                + "Leader as active. Then, this Leader cannot attack your opponent's Characters with a base cost of 5 or "
                + "less during this turn.", effects, MAPPER));
        assertEquals("IF_BATTLED_CHARACTER", effects.get(0).get("condition").asText());
        JsonNode r = only(effects, "RESTRICT");
        assertEquals("NO_ATTACK_ON_CHARACTERS", r.get("subtype").asText());
        assertEquals(5, r.get("value").asInt());
        assertEquals("THIS_CARD", r.at("/target/player").asText());
    }

    @Test
    void noDonActiveByCharacters_isAddedOnce() {
        ArrayNode effects = MAPPER.createArrayNode().add(effect("SET_DON_ACTIVE", 0, "SELF", null, "DON"));
        String text = "Set up to 1 of your DON!! cards as active. Then, you cannot set DON!! cards as active using "
                + "Character effects during this turn.";
        RestrictionClause.patch(text, effects, MAPPER);
        RestrictionClause.patch(text, effects, MAPPER);
        assertEquals("NO_DON_ACTIVE_BY_CHARACTERS", only(effects, "RESTRICT").get("subtype").asText());
    }

    @Test
    void selectedCharacterAttacks_cantBeBlocked_andReplacesTheParsersGuess() {
        String text = "Select up to 1 of your {Test Crew} type Characters with 5000 power or more. If the selected "
                + "Character attacks during this turn, your opponent cannot activate [Blocker].";
        ArrayNode effects = MAPPER.createArrayNode().add(effect("DRAW", 1, "SELF", null, "CHARACTER"));
        assertTrue(RestrictionClause.selectsUnblockable(text));
        RestrictionClause.patch(text, effects, MAPPER);
        assertEquals(1, effects.size());
        JsonNode e = only(effects, "PREVENT_BLOCK");
        assertEquals("THIS_TURN", e.get("duration").asText());
        assertEquals("test crew", e.at("/target/subtype").asText());
        assertEquals(5000, e.at("/target/minPower").asInt());
        assertFalse(RestrictionClause.patch("Draw 1 card.", MAPPER.createArrayNode(), MAPPER));
    }
}
