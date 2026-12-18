package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import engine.cards.CardData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static tools.CardReadinessReport.Check.*;

/** The report's checks, on made-up cards (invented text, no real card's wording). */
class CardReadinessReportTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> NAMES = Set.of("test captain", "test cook", "test navigator");

    /** A Character with this text and these abilities (a JSON array, compiled-data shape). */
    private static CardData card(String text, String abilitiesJson) throws Exception {
        String json = """
                {"card_set_id":"TST-001","card_name":"Test Captain","card_type":"Character",
                 "card_cost":2,"card_power":3000,"sub_types":"Test Crew",
                 "card_text":%s,"abilities":%s}
                """.formatted(MAPPER.writeValueAsString(text), abilitiesJson);
        return MAPPER.readValue(json, CardData.class);
    }

    private static String ability(String trigger, String effectsJson) {
        return "{\"triggerType\":\"" + trigger + "\",\"donRequired\":0,\"isOncePerTurn\":false,"
                + "\"costs\":[],\"condition\":null,\"keyword\":null,\"effects\":" + effectsJson + "}";
    }

    private static String effect(String type, int value, String targetJson) {
        return "{\"type\":\"" + type + "\",\"value\":" + value + ",\"target\":" + targetJson + "}";
    }

    private static Set<CardReadinessReport.Check> checks(CardData card) {
        return CardReadinessReport.checkData(card, NAMES).stream()
                .map(CardReadinessReport.Finding::check)
                .collect(java.util.stream.Collectors.toSet());
    }

    private static final String SEARCH_TEXT = "[On Play] Look at 3 cards from the top of your deck; reveal up to 1 "
            + "\"Test Crew\" type card with a cost of 2 or more and add it to your hand. "
            + "Then, place the rest at the bottom of your deck in any order.";

    @Test
    void aSearchWithoutItsCount_filtersOrWithAStrayAddDon_isFlagged() throws Exception {
        CardData c = card(SEARCH_TEXT, "[" + ability("ON_PLAY", "["
                + effect("SEARCH_DECK", 0, "{\"player\":\"SELF\",\"zone\":\"DECK\",\"max\":1}") + ","
                + effect("ADD_DON", 0, "{\"player\":\"SELF\",\"zone\":\"HAND\"}") + "]") + "]");

        assertEquals(Set.of(SEARCH_COUNT, SEARCH_FILTER, STRAY_ADD_DON), checks(c));
    }

    @Test
    void aGrantWithNoKeyword_andAKeywordStoredAsAName_areFlagged() throws Exception {
        CardData c = card("[Main] Up to 1 of your Characters gains [Rush] during this turn. K.O. up to 1 Character with [Blocker].",
                "[" + ability("MAIN", "["
                        + effect("GRANT_KEYWORD", 0, "{\"player\":\"SELF\",\"max\":1}") + ","
                        + effect("KO", 0, "{\"player\":\"OPPONENT\",\"max\":1,\"nameFilter\":\"blocker\"}") + "]") + "]");

        assertEquals(Set.of(KEYWORD_MISSING, KEYWORD_AS_NAME), checks(c));
    }

    @Test
    void aPowerStoredAsTheCount_isFlagged() throws Exception {
        CardData c = card("[On Play] K.O. up to 1 of your opponent's Characters with 2000 power or less.",
                "[" + ability("ON_PLAY", "[" + effect("KO", 0, "{\"player\":\"OPPONENT\",\"max\":2000}") + "]") + "]");

        assertEquals(Set.of(TARGET_COUNT), checks(c));
    }

    @Test
    void theTopNCardsWording_isASearchToo() throws Exception {
        CardData c = card("[On Play] Look at the top 5 cards of your deck; reveal up to 1 card and add it to your hand.",
                "[" + ability("ON_PLAY", "[" + effect("SEARCH_DECK", 0, "{\"player\":\"SELF\",\"zone\":\"DECK\",\"max\":1}") + "]") + "]");

        assertEquals(Set.of(SEARCH_COUNT), checks(c));
    }

    @Test
    void aSearchThatMatchesItsText_isReady() throws Exception {
        CardData c = card(SEARCH_TEXT, "[" + ability("ON_PLAY", "["
                + effect("SEARCH_DECK", 3, "{\"player\":\"SELF\",\"zone\":\"DECK\",\"max\":1,"
                        + "\"subtype\":\"Test Crew\",\"minCost\":2}") + "]") + "]");

        assertEquals(List.of(), CardReadinessReport.checkData(c, NAMES));
    }

    @Test
    void otherThanStoredAsTheName_isInverted_andANonNameFilterIsUnknown() throws Exception {
        CardData c = card("[On Play] Play up to 1 Character card other than [Test Cook] from your hand.",
                "[" + ability("ON_PLAY", "["
                        + effect("PLAY_CARD", 0, "{\"player\":\"SELF\",\"zone\":\"HAND\",\"nameFilter\":\"test cook\"}") + ","
                        + effect("KO", 0, "{\"player\":\"OPPONENT\",\"nameFilter\":\"no such crew\"}") + "]") + "]");

        assertEquals(Set.of(OTHER_THAN_INVERTED, UNKNOWN_NAME_FILTER), checks(c));
    }

    @Test
    void countConditionsWithoutANumber_andTriggersTheEngineSkips_areFlagged() throws Exception {
        String conditional = "{\"type\":\"DRAW\",\"value\":1,\"target\":{\"player\":\"SELF\"},"
                + "\"condition\":\"IF_HAND_COUNT\",\"conditionValue\":0}";
        CardData c = card("[On Block] If you have 3 or less cards in your hand, draw 1 card.",
                "[" + ability("ON_BLOCK", "[" + conditional + "]") + "]");

        assertEquals(Set.of(CONDITION_NUMBER, NOT_DISPATCHED), checks(c));
    }

    @Test
    void aTriggerWithNoAbility_anEmptyAbility_andAMissingCost_areFlagged() throws Exception {
        CardData c = card("[On Play] You may trash 1 card from your hand: Draw 2 cards. [Trigger] Draw 1 card.",
                "[" + ability("ON_PLAY", "[]") + "]");

        assertEquals(Set.of(TRIGGER_MISSING, EMPTY_ABILITY, COST_MISSING, CATEGORY_UNREAD), checks(c));
    }

    @Test
    void aDonMinusMissingFromTheData_andACostTheCompilerCantRead_areFlagged() throws Exception {
        CardData c = card("[On Play] DON!! -1 (You may return the specified number of DON!! cards from your field "
                + "to your DON!! deck.): Draw 1 card. [When Attacking] You may place 2 cards from your trash at the bottom of your deck: Draw 1 card.",
                "[" + ability("ON_PLAY", "[" + effect("DRAW", 1, "null") + "]") + ","
                        + ability("WHEN_ATTACKING", "[" + effect("DRAW", 1, "null") + "]") + "]");

        List<CardReadinessReport.Finding> found = CardReadinessReport.checkData(c, NAMES);
        assertEquals(Set.of(COST_MISSING, COST_UNREAD, CATEGORY_UNREAD), checks(c));
        assertTrue(found.stream().anyMatch(f -> f.check() == COST_UNREAD
                && f.detail().equals("place 2 cards from your trash at the bottom of your deck")));
    }

    @Test
    void alwaysOnAbilities_areApplied_butAnUnreadWordingOrIfIsFlagged() throws Exception {
        String boost = effect("POWER_BOOST", 1000, "{\"player\":\"THIS_CARD\"}");
        CardData read = card("[Your Turn] This Character gains +1000 power.", "[" + ability("PASSIVE", "[" + boost + "]") + "]");
        assertEquals(Set.of(), checks(read));

        CardData perCount = card("This Character gains +1000 power for every 4 cards in your trash.",
                "[" + ability("PASSIVE", "[" + effect("POWER_BOOST", 4, "{\"player\":\"THIS_CARD\"}") + "]") + "]");
        assertEquals(Set.of(ALWAYS_ON_UNREAD), checks(perCount));

        CardData unreadIf = card("If your Leader is tired, this Character gains +1000 power.",
                "[" + ability("PASSIVE", "[" + boost + "]") + "]");
        assertEquals(Set.of(CONDITION_UNREAD), checks(unreadIf));

        CardData event = card("When one of your Characters is trashed, draw 1 card.",
                "[" + ability("PASSIVE", "[" + effect("DRAW", 1, "null") + "]") + "]");
        assertEquals(Set.of(NOT_DISPATCHED), checks(event));
    }

    @Test
    void aReturnFromTheHand_isFlaggedAsAZoneThatIsTheDestination() throws Exception {
        CardData c = card("[On Play] Return up to 1 Character with a cost of 3 or less to the owner's hand.",
                "[" + ability("ON_PLAY", "[" + effect("RETURN_TO_HAND", 0,
                        "{\"player\":\"OPPONENT\",\"zone\":\"HAND\",\"cardType\":\"CHARACTER\",\"max\":1,\"maxCost\":3}") + "]") + "]");

        assertEquals(Set.of(TARGET_ZONE), checks(c));
    }

    @Test
    void aRestedOrBaseCostFilterMissingFromTheData_isFlagged() throws Exception {
        CardData c = card("[On Play] K.O. up to 1 of your opponent's rested Characters with a base cost of 2 or less.",
                "[" + ability("ON_PLAY", "[" + effect("KO", 0,
                        "{\"player\":\"OPPONENT\",\"cardType\":\"CHARACTER\",\"max\":1,\"maxCost\":2}") + "]") + "]");

        assertEquals(Set.of(FILTER_LOST), checks(c));
        assertEquals(2, CardReadinessReport.checkData(c, NAMES).size());
    }

    @Test
    void reminderTextInParentheses_isntReadAsATrigger() throws Exception {
        CardData c = card("[Blocker] (After your opponent declares an attack, you may rest this card. [Trigger] isn't here.)",
                "[{\"triggerType\":\"KEYWORD\",\"donRequired\":0,\"isOncePerTurn\":false,\"costs\":[],"
                        + "\"condition\":null,\"keyword\":\"BLOCKER\",\"effects\":[]}]");

        assertEquals(List.of(), CardReadinessReport.checkData(c, NAMES));
    }

    @Test
    void playingACardThatDraws_keepsEveryCard() throws Exception {
        CardData c = card("[On Play] Draw 1 card.",
                "[" + ability("ON_PLAY", "[" + effect("DRAW", 1, "{\"player\":\"SELF\"}") + "]") + "]");

        assertEquals(List.of(), CardReadinessReport.checkPlay(c, 1L));
    }

    @Test
    void aCardWithNothingTheEngineFires_isntPlayed() throws Exception {
        CardData c = card("[Main] Draw 1 card.",
                "[" + ability("MAIN", "[" + effect("DRAW", 1, "{\"player\":\"SELF\"}") + "]") + "]");

        assertEquals(List.of(), CardReadinessReport.checkPlay(c, 1L));
    }

    @Test
    void anUnreadBasePower_countedBound_orRestriction_isFlagged_andTheirEffectsClearIt() throws Exception {
        String text = "[On Play] K.O. up to 1 of your opponent's Characters with a cost equal to or less than the number "
                + "of your opponent's Life cards. Then, this Character's base power becomes 6000 during this turn, and "
                + "you cannot set DON!! cards as active using Character effects during this turn.";
        CardData unread = card(text, "[" + ability("ON_PLAY", "["
                + effect("KO", 0, "{\"player\":\"OPPONENT\",\"zone\":\"LIFE\",\"max\":1}") + "]") + "]");
        assertEquals(Set.of(BASE_POWER_UNREAD, COUNT_BOUND_UNREAD, RESTRICTION_UNREAD), checks(unread));

        CardData read = card(text, "[" + ability("ON_PLAY", "["
                + effect("KO", 0, "{\"player\":\"OPPONENT\",\"max\":1,\"maxCostOf\":\"OPPONENT_LIFE\"}") + ","
                + effect("SET_BASE_POWER", 6000, "{\"player\":\"THIS_CARD\",\"max\":1}") + ","
                + "{\"type\":\"RESTRICT\",\"value\":0,\"target\":null,\"subtype\":\"NO_DON_ACTIVE_BY_CHARACTERS\"}"
                + "]") + "]");
        assertEquals(Set.of(), checks(read));
    }

    @Test
    void anOverriddenCard_skipsTheDataChecks_butNotTheEngineChecks() throws Exception {
        CardData c = card("[On Play] K.O. up to 1 of your opponent's Characters with 2000 power or less.",
                "[" + ability("ON_PLAY", "[" + effect("KO", 0, "{\"player\":\"OPPONENT\",\"max\":2000}") + "]") + ","
                        + ability("ON_BLOCK", "[" + effect("DRAW", 1, "{\"player\":\"SELF\"}") + "]") + "]");

        assertTrue(CardReadinessReport.check(c, NAMES, false).stream().anyMatch(f -> f.check() == TARGET_COUNT));
        var overridden = CardReadinessReport.check(c, NAMES, true);
        assertTrue(overridden.stream().noneMatch(f -> f.check().kind == CardReadinessReport.Kind.DATA));
        assertTrue(overridden.stream().anyMatch(f -> f.check() == NOT_DISPATCHED), "[On Block] still isn't fired");
    }

    @Test
    void aCategoryNoCompiledEffectDoes_isFlagged_andAnEquivalentEffectClearsIt() throws Exception {
        String text = "[On Play] Draw 1 card. Then, play this Character card from your trash.";
        CardData drawOnly = card(text,
                "[" + ability("ON_PLAY", "[" + effect("DRAW", 1, "{\"player\":\"SELF\"}") + "]") + "]");
        var findings = CardReadinessReport.checkData(drawOnly, NAMES);
        assertEquals(Set.of(CATEGORY_UNREAD), checks(drawOnly));
        assertTrue(findings.stream().allMatch(f -> f.detail().startsWith("Recursion") || f.detail().startsWith("Deploy")),
                findings.toString());

        CardData both = card(text, "[" + ability("ON_PLAY", "["
                + effect("DRAW", 1, "{\"player\":\"SELF\"}") + ","
                + effect("PLAY_CARD", 0, "{\"player\":\"THIS_CARD\",\"zone\":\"TRASH\"}") + "]") + "]");
        assertEquals(Set.of(), checks(both));
    }

    @Test
    void aReductionStoredAsANegativeBoost_isDisruption_notBoost() throws Exception {
        String text = "[On Play] Give up to 1 of your opponent's Characters -2000 power during this turn.";
        CardData c = card(text, "[" + ability("ON_PLAY", "["
                + effect("POWER_BOOST", -2000, "{\"player\":\"OPPONENT\",\"max\":1}") + "]") + "]");
        assertEquals(Set.of(), checks(c));

        CardData boost = card("[On Play] This Character gains +2000 power during this turn.", "[" + ability("ON_PLAY", "["
                + effect("POWER_BOOST", -2000, "{\"player\":\"THIS_CARD\",\"max\":1}") + "]") + "]");
        assertEquals(Set.of(CATEGORY_UNREAD), checks(boost), "a gain stored below 0 isn't a boost");
    }

    @Test
    void aCardWithNoText_mustHaveNoEffects() throws Exception {
        assertEquals(Set.of(), checks(card("", "[]")));
        CardData stray = card("", "[" + ability("ON_PLAY", "[" + effect("DRAW", 1, "{\"player\":\"SELF\"}") + "]") + "]");
        assertTrue(checks(stray).contains(CATEGORY_UNREAD));
    }

    @Test
    void status_isTheFirstKindAmongTheFindings() {
        var engine = new CardReadinessReport.Finding("X", "x", NOT_DISPATCHED, "");
        var data = new CardReadinessReport.Finding("X", "x", SEARCH_COUNT, "");
        assertEquals("READY", CardReadinessReport.status(List.of()));
        assertEquals("ENGINE", CardReadinessReport.status(List.of(engine)));
        assertEquals("DATA", CardReadinessReport.status(List.of(engine, data)));
    }
}
