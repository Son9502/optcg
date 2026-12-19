package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Audit C4, C6, C9–C13: {@link OtherThanClause}, {@link PowerSignClause}, {@link PlayThisClause},
 * {@link GiveDonClause}, the playing search in {@link SearchClause}, and the stat repair in
 * {@link CardCompiler}. Made-up wordings; no real card text.
 */
class CompilerFixesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ObjectNode effect(String type, int value, String targetJson) throws Exception {
        ObjectNode e = MAPPER.createObjectNode();
        e.put("type", type);
        e.put("value", value);
        e.putNull("condition");
        e.set("target", targetJson == null ? MAPPER.nullNode() : MAPPER.readTree(targetJson));
        return e;
    }

    private static ObjectNode compile(String text) {
        ObjectNode raw = MAPPER.createObjectNode();
        raw.put("card_set_id", "TST-001");
        raw.put("card_name", "Test Card");
        raw.put("card_type", "Character");
        raw.put("card_text", text);
        return CardCompiler.buildCompiledCard(MAPPER, raw);
    }

    // ── C4: other than [Name] ────────────────────────────────────────────────

    @Test
    void otherThan_becomesAnExclusion_onAnyEffect() throws Exception {
        ArrayNode effects = MAPPER.createArrayNode()
                .add(effect("PLAY_CARD", 0, "{\"player\":\"SELF\",\"zone\":\"HAND\",\"nameFilter\":\"test captain\"}"));
        assertTrue(OtherThanClause.patch("Play up to 1 red Character card other than [Test Captain] from your hand.", effects));
        JsonNode t = effects.get(0).get("target");
        assertTrue(t.get("nameFilter").isNull());
        assertEquals("Test Captain", t.get("excludeName").asText());

        ArrayNode named = MAPPER.createArrayNode()
                .add(effect("PLAY_CARD", 0, "{\"player\":\"SELF\",\"nameFilter\":\"test cook\"}"));
        assertFalse(OtherThanClause.patch("Play up to 1 [Test Cook] other than [Test Captain].", named));
    }

    // ── C6: two triggers ─────────────────────────────────────────────────────

    @Test
    void twoTriggers_compileToTwoAbilities() {
        ObjectNode card = compile("[On Play] / [On K.O.] K.O. up to 1 of your opponent's rested Characters with a cost of 2 or less.");
        JsonNode abilities = card.get("abilities");
        assertEquals(2, abilities.size());
        assertEquals("ON_PLAY", abilities.get(0).get("triggerType").asText());
        assertEquals("ON_KO", abilities.get(1).get("triggerType").asText());
        assertEquals("KO", abilities.get(1).at("/effects/0/type").asText());
    }

    // ── C9: a search that plays the card ─────────────────────────────────────

    @Test
    void searchThatPlays_isASearchPlay_withItsFilters() throws Exception {
        String text = "look at 4 cards from the top of your deck and play up to 1 {Test Crew} type Character card "
                + "with a cost of 3 or less. Then, place the rest at the bottom of your deck in any order.";
        ArrayNode effects = MAPPER.createArrayNode()
                .add(effect("SEARCH_DECK", 0, "{\"player\":\"SELF\",\"zone\":\"DECK\"}"))
                .add(effect("PLAY_CARD", 0, "{\"cardType\":\"CHARACTER\"}"))
                .add(effect("MOVE_TO_BOTTOM_DECK", 0, "{\"player\":\"SELF\",\"zone\":\"DECK\"}"));
        assertTrue(SearchClause.patch(text, effects, MAPPER));
        assertEquals(1, effects.size());
        JsonNode s = effects.get(0);
        assertEquals("SEARCH_PLAY", s.get("type").asText());
        assertEquals(4, s.get("value").asInt());
        assertEquals("Test Crew", s.at("/target/subtype").asText());
        assertEquals(3, s.at("/target/maxCost").asInt());

        assertNull(SearchClause.read("look at 4 cards from the top of your deck; play up to 1 Character card rested. "
                + "Then, place the rest at the bottom of your deck in any order."), "played rested isn't read");
    }

    // ── C10: a lost minus sign, and "0 power or less" ────────────────────────

    @Test
    void anUnsignedPowerChange_isAReduction_andZeroOrLessIsKept() throws Exception {
        ArrayNode effects = MAPPER.createArrayNode()
                .add(effect("POWER_BOOST", 3000, "{\"player\":\"OPPONENT\",\"cardType\":\"CHARACTER\"}"))
                .add(effect("KO", 0, "{\"player\":\"OPPONENT\",\"cardType\":\"CHARACTER\"}"));
        assertTrue(PowerSignClause.patch("Give all of your opponent's Characters 3000 power during this turn. Then, "
                + "K.O. all of your opponent's Characters with 0 power or less.", effects));
        assertEquals("POWER_REDUCE", effects.get(0).get("type").asText());
        assertEquals(3000, effects.get(0).get("value").asInt());
        assertEquals(engine.cards.effects.Target.ZERO_OR_LESS, effects.get(1).at("/target/maxPower").asInt());

        ArrayNode boost = MAPPER.createArrayNode().add(effect("POWER_BOOST", 2000, "{\"player\":\"SELF\"}"));
        assertFalse(PowerSignClause.patch("Give up to 1 of your Characters +2000 power during this turn.", boost));
        assertEquals("POWER_BOOST", boost.get(0).get("type").asText());
    }

    // ── C11: play this card ──────────────────────────────────────────────────

    @Test
    void playThisCard_targetsTheCard_andTakesItsSentencesCondition() throws Exception {
        ArrayNode effects = MAPPER.createArrayNode()
                .add(effect("DRAW", 1, "{\"player\":\"SELF\"}"))
                .add(effect("PLAY_CARD", 0, null));
        assertTrue(PlayThisClause.patch("Draw 1 card. Then, if you have 1 or less Life cards, play this card.", effects, MAPPER));
        JsonNode play = effects.get(1);
        assertEquals("THIS_CARD", play.at("/target/player").asText());
        assertEquals("IF_LIFE_COUNT", play.get("condition").asText());
        assertEquals(-1, play.get("conditionValue").asInt());
        assertTrue(effects.get(0).get("condition").isNull(), "the draw doesn't depend on it");

        ArrayNode none = MAPPER.createArrayNode();
        PlayThisClause.patch("Play this card.", none, MAPPER);
        assertEquals("PLAY_CARD", none.get(0).get("type").asText(), "added when the parser wrote none");
    }

    // ── C11, C12: giving DON!! ───────────────────────────────────────────────

    @Test
    void givingRestedDon_namesTheRecipient_andTheCountIsTheValue() throws Exception {
        ArrayNode effects = MAPPER.createArrayNode()
                .add(effect("ATTACH_DON", 0, "{\"player\":\"SELF\",\"cardType\":\"RESTED_DON\",\"max\":1}"));
        assertTrue(GiveDonClause.patch("Give up to 2 rested DON!! cards to 1 of your Characters.", effects, MAPPER));
        JsonNode g = effects.get(0);
        assertEquals(2, g.get("value").asInt());
        assertEquals("CHARACTER", g.at("/target/cardType").asText());
        assertEquals(1, g.at("/target/max").asInt());

        ArrayNode named = MAPPER.createArrayNode();
        GiveDonClause.patch("Then, give up to 3 rested DON!! cards to your [Test Captain] Leader.", named, MAPPER);
        assertEquals("LEADER", named.get(0).at("/target/cardType").asText());
        assertEquals("test captain", named.get(0).at("/target/nameFilter").asText());

        ArrayNode either = MAPPER.createArrayNode();
        GiveDonClause.patch("Give up to 1 rested DON!! card to 1 of your {Test Crew} type Leader or Character cards.", either, MAPPER);
        assertEquals("LEADER_OR_CHARACTER", either.get(0).at("/target/cardType").asText());
        assertEquals("test crew", either.get(0).at("/target/subtype").asText());

        assertFalse(GiveDonClause.patch("Give up to 1 rested DON!! card to its owner's Leader.", MAPPER.createArrayNode(), MAPPER));
    }

    // ── C13: scraped stats ───────────────────────────────────────────────────

    @Test
    void shiftedStats_putTheTypesBack_andNullOrUnknownValuesLoad() {
        ObjectNode good = MAPPER.createObjectNode();
        good.put("card_set_id", "TST-777");
        good.put("card_power", "3000");
        CardCompiler.learnStats(good);

        ObjectNode shifted = MAPPER.createObjectNode();
        shifted.put("card_set_id", "TST-777");
        shifted.put("card_power", "Test Crew");
        shifted.put("sub_types", "1000");
        shifted.put("life", "NULL");
        shifted.put("attribute", "Slash Special");
        CardCompiler.fixStats(shifted);
        assertEquals("3000", shifted.get("card_power").asText(), "from the entry with the same ID");
        assertEquals("Test Crew", shifted.get("sub_types").asText());
        assertEquals(1000, shifted.get("counter_amount").asInt());
        assertTrue(shifted.get("life").isNull());
        assertEquals("Slash", shifted.get("attribute").asText(), "a card holds one attribute");

        ObjectNode noAttribute = MAPPER.createObjectNode();
        noAttribute.put("card_set_id", "TST-778");
        noAttribute.put("attribute", "?");
        CardCompiler.fixStats(noAttribute);
        assertTrue(noAttribute.get("attribute").isNull());
        assertNull(CardCompiler.attribute("note: a reprint"));
    }

    // ── Printing labels in names ─────────────────────────────────────────────

    @Test
    void aPrintingsLabel_isTakenOffTheName_butABracketInTheNameStays() {
        for (String printing : new String[]{"Test Captain", "Test Captain (001)", "Test Captain (Alternate Art)",
                "Test Captain - TST-001 (Reprint)", "Test Captain - TST-001", "Test Captain [Serial Number]",
                "Test Captain (Offline Regional 2024)", "Test Captain (TST-009)", "Test Captain (0070)",
                "Test Captain (010) (Example x ONE PIECE)", "Test Captain (SP)", "Test Captain - (Example Season 1)",
                "Test Captain (Example Event Pack (Vol. 2))"}) {
            assertEquals("Test Captain", CardCompiler.baseName(printing), printing);
        }
        assertEquals("Agent.9 (Codename)", CardCompiler.baseName("Agent.9(Codename)"), "an alias is part of the name");
        assertEquals("Agent.9 (Codename)", CardCompiler.baseName("Agent.9 (Codename) (Parallel)"));
        assertEquals("Test-Crew Cook", CardCompiler.baseName("Test-Crew Cook"));

        ObjectNode entry = MAPPER.createObjectNode();
        entry.put("card_set_id", "TST-779");
        entry.put("card_name", "Test Captain (Alternate Art)");
        CardCompiler.fixStats(entry);
        assertEquals("Test Captain", entry.get("card_name").asText());
    }
}
