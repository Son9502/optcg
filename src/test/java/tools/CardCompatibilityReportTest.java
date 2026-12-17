package tools;

import engine.data.ProjectPaths;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import engine.cards.CardData;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
import engine.cards.effects.Duration;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectType;
import engine.cards.types.CardType;
import engine.cards.types.Color;
import engine.data.CardDatabase;
import org.junit.jupiter.api.Test;
import tools.CardCompatibilityReport.Flag;
import tools.CardCompatibilityReport.Row;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests for {@link CardCompatibilityReport}: verifies {@code COMPOUND_COST}
 * remains reported as an informational flag while excluded from failure counts,
 * and ensures all non-informational compatibility checks are preserved.
 */
public class CardCompatibilityReportTest {

    private static final ObjectMapper DB_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL, true);

    private static CardData compileToCardData(String id, String name, String cardType, String cardText) {
        ObjectNode raw = DB_MAPPER.createObjectNode();
        raw.put("card_set_id", id);
        raw.put("card_name", name);
        raw.put("card_type", cardType);
        raw.put("card_color", "Green");
        raw.put("card_text", cardText);
        ObjectNode compiled = CardCompiler.buildCompiledCard(DB_MAPPER, raw);
        try {
            return DB_MAPPER.treeToValue(compiled, CardData.class);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Cost cost(Cost.CostType type, int amount) {
        Cost c = new Cost();
        c.type = type;
        c.amount = amount;
        return c;
    }

    private static CardData makeCard(String id, String description, List<AbilityData> abilities) {
        return new CardData(
                id, "SET", "Test Card", description, "", "Set",
                null, CardType.CHARACTER, null, List.of(Color.Red),
                2, 2000, null, 1000, 0.0, abilities);
    }

    private static boolean hasFlag(List<Row> rows, Flag flag) {
        return rows.stream().anyMatch(r -> r.flag() == flag);
    }

    @Test
    void collectRows_compoundCost_stillEmitsInformationalFlag() {
        EffectData draw = new EffectData(EffectType.DRAW, 1, null, null, null, null, null, null, 0);
        AbilityData compoundAbility = new AbilityData(
                Trigger.ACTIVATED_MAIN, 0,
                List.of(cost(Cost.CostType.DON_REST, 2), cost(Cost.CostType.TRASH_SELF, 1)),
                false, null, null, List.of(draw));
        CardData card = makeCard(
                "INFO-001",
                "[Activate: Main] You may rest 2 of your DON!! cards and trash this Character: Draw 1 card.",
                List.of(compoundAbility));

        List<Row> rows = CardCompatibilityReport.collectRows(card);
        assertTrue(CardCompatibilityReport.isInformationalFlag(Flag.COMPOUND_COST));
        assertTrue(hasFlag(rows, Flag.COMPOUND_COST), rows.toString());
        assertFalse(hasFlag(rows, Flag.UNIMPLEMENTED_COST), rows.toString());
        assertTrue(rows.stream().anyMatch(r ->
                r.flag() == Flag.COMPOUND_COST && "Costs: 2".equals(r.detail())), rows.toString());
    }

    @Test
    void issueCardIds_compoundCostOnly_excludedFromFailureTotals() {
        EffectData draw = new EffectData(EffectType.DRAW, 1, null, null, null, null, null, null, 0);
        AbilityData c1 = new AbilityData(
                Trigger.ACTIVATED_MAIN, 0,
                List.of(cost(Cost.CostType.DON_REST, 1), cost(Cost.CostType.TRASH_SELF, 1)),
                false, null, null, List.of(draw));
        AbilityData c2 = new AbilityData(
                Trigger.ON_PLAY, 0,
                List.of(cost(Cost.CostType.TRASH_SELF, 1), cost(Cost.CostType.LIFE_TO_HAND, 1)),
                false, null, null, List.of(draw));
        CardData card1 = makeCard("CC-ONLY-1", "[Activate: Main] Draw 1 card.", List.of(c1));
        CardData card2 = makeCard("CC-ONLY-2", "[On Play] Draw 1 card.", List.of(c2));

        List<Row> rows = new ArrayList<>();
        rows.addAll(CardCompatibilityReport.collectRows(card1));
        rows.addAll(CardCompatibilityReport.collectRows(card2));

        assertEquals(2, rows.stream().filter(r -> r.flag() == Flag.COMPOUND_COST).count(), rows.toString());
        assertTrue(CardCompatibilityReport.issueCardIds(rows).isEmpty(),
                "COMPOUND_COST-only cards must not count as failures: " + rows);

        String summary = CardCompatibilityReport.formatSummary(rows, 2);
        assertTrue(summary.contains("Distinct cards with issues: 0"), summary);
        assertTrue(summary.contains("Cards passing the static check: 2 (100.0%)"), summary);
        assertTrue(summary.contains("COMPOUND_COST                2 cards (informational)"), summary);
    }

    @Test
    void issueCardIds_compoundCostWithRealIssue_countsAsFailureCard() {
        EffectData draw = new EffectData(EffectType.DRAW, 1, null, null, null, null, null, null, 0);
        AbilityData compoundClean = new AbilityData(
                Trigger.ACTIVATED_MAIN, 0,
                List.of(cost(Cost.CostType.DON_REST, 1), cost(Cost.CostType.TRASH_SELF, 1)),
                false, null, null, List.of(draw));
        AbilityData compoundWithUnimplementedTrigger = new AbilityData(
                Trigger.ON_BLOCK, 0,
                List.of(cost(Cost.CostType.DON_REST, 1), cost(Cost.CostType.TRASH_SELF, 1)),
                false, null, null, List.of(draw));

        CardData cleanCompound = makeCard("CC-CLEAN", "[Activate: Main] Draw 1 card.", List.of(compoundClean));
        CardData brokenCompound = makeCard("CC-FAIL", "[On Block] Draw 1 card.",
                List.of(compoundWithUnimplementedTrigger));

        List<Row> rows = new ArrayList<>();
        rows.addAll(CardCompatibilityReport.collectRows(cleanCompound));
        rows.addAll(CardCompatibilityReport.collectRows(brokenCompound));

        assertTrue(hasFlag(rows, Flag.COMPOUND_COST));
        assertTrue(hasFlag(rows, Flag.UNIMPLEMENTED_TRIGGER));
        assertEquals(Set.of("CC-FAIL"), CardCompatibilityReport.issueCardIds(rows));

        String summary = CardCompatibilityReport.formatSummary(rows, 2);
        assertTrue(summary.contains("Distinct cards with issues: 1"), summary);
        assertTrue(summary.contains("Cards passing the static check: 1 (50.0%)"), summary);
        assertTrue(summary.contains("UNIMPLEMENTED_TRIGGER        1 cards"), summary);
        assertTrue(summary.contains("COMPOUND_COST                2 cards (informational)"), summary);
    }

    @Test
    void collectRows_existingFailureFlags_preserved() {
        // Clean card
        CardData clean = compileToCardData(
                "OP01-033", "Izo", "Character",
                "[On Play] Rest up to 1 of your opponent's Characters with a cost of 4 or less.");
        List<Row> cleanRows = CardCompatibilityReport.collectRows(clean);
        assertTrue(cleanRows.isEmpty(), cleanRows.toString());

        // NO_ABILITIES
        CardData noAbilities = makeCard("UNREL-NA", "Some card text.", List.of());
        List<Row> naRows = CardCompatibilityReport.collectRows(noAbilities);
        assertTrue(hasFlag(naRows, Flag.NO_ABILITIES));
        assertEquals(Set.of("UNREL-NA"), CardCompatibilityReport.issueCardIds(naRows));

        // EMPTY_ABILITY
        AbilityData empty = new AbilityData(Trigger.ON_PLAY, 0, List.of(), false, null, null, List.of());
        CardData emptyCard = makeCard("UNREL-EA", "[On Play] Draw 1 card.", List.of(empty));
        List<Row> eaRows = CardCompatibilityReport.collectRows(emptyCard);
        assertTrue(hasFlag(eaRows, Flag.EMPTY_ABILITY));
        assertEquals(Set.of("UNREL-EA"), CardCompatibilityReport.issueCardIds(eaRows));

        // UNIMPLEMENTED_TRIGGER
        EffectData draw = new EffectData(EffectType.DRAW, 1, null, null, null, null, null, null, 0);
        AbilityData mainTrig = new AbilityData(Trigger.ON_BLOCK, 0, List.of(), false, null, null, List.of(draw));
        CardData mainCard = makeCard("UNREL-UT", "[On Block] Draw 1 card.", List.of(mainTrig));
        List<Row> utRows = CardCompatibilityReport.collectRows(mainCard);
        assertTrue(hasFlag(utRows, Flag.UNIMPLEMENTED_TRIGGER));
        assertEquals(Set.of("UNREL-UT"), CardCompatibilityReport.issueCardIds(utRows));

        // Null CostType -> UNIMPLEMENTED_COST
        AbilityData nullCostType = new AbilityData(
                Trigger.ON_PLAY, 0, List.of(cost(null, 1)), false, null, null, List.of(draw));
        CardData nullCostCard = makeCard("UNREL-NC", null, List.of(nullCostType));
        List<Row> ncRows = CardCompatibilityReport.collectRows(nullCostCard);
        assertTrue(hasFlag(ncRows, Flag.UNIMPLEMENTED_COST));
        assertEquals(Set.of("UNREL-NC"), CardCompatibilityReport.issueCardIds(ncRows));

        // WHILE_IN_PLAY_DURATION
        EffectData continuousBoost = new EffectData(
                EffectType.POWER_BOOST, 1000, null, null, null, Duration.WHILE_IN_PLAY, null, null, 0);
        AbilityData passive = new AbilityData(
                Trigger.PASSIVE, 0, List.of(), false, null, null, List.of(continuousBoost));
        CardData whileInPlay = makeCard("UNREL-WIP", "This Character gains +1000 power.", List.of(passive));
        List<Row> wipRows = CardCompatibilityReport.collectRows(whileInPlay);
        assertTrue(hasFlag(wipRows, Flag.WHILE_IN_PLAY_DURATION));
        assertEquals(Set.of("UNREL-WIP"), CardCompatibilityReport.issueCardIds(wipRows));
    }

    @Test
    void compiledDatabase_issue32SixCards_expectedFlags() {
        CardDatabase db = new CardDatabase(ProjectPaths.compiledData() + "/");
        assumeTrue(!db.getAllCards().isEmpty(), "Compiled card data not present — skipping DB integration check.");

        for (String id : List.of("OP10-028", "OP15-100", "EB02-060", "OP09-099")) {
            List<Row> rows = CardCompatibilityReport.collectRows(db.getCardData(id));
            assertTrue(hasFlag(rows, Flag.COMPOUND_COST), id + " should emit COMPOUND_COST: " + rows);
            assertFalse(hasFlag(rows, Flag.UNIMPLEMENTED_COST), id + " should not emit UNIMPLEMENTED_COST: " + rows);
            assertTrue(CardCompatibilityReport.issueCardIds(rows).isEmpty(),
                    id + " should have no failure flags: " + rows);
        }

        List<Row> eb05Rows = CardCompatibilityReport.collectRows(db.getCardData("EB05-017"));
        assertTrue(hasFlag(eb05Rows, Flag.COMPOUND_COST));
        // Its [On Your Opponent's Attack] is fired since E5
        assertFalse(hasFlag(eb05Rows, Flag.UNIMPLEMENTED_TRIGGER), eb05Rows.toString());
        assertTrue(CardCompatibilityReport.issueCardIds(eb05Rows).isEmpty(), eb05Rows.toString());

        List<Row> op11Rows = CardCompatibilityReport.collectRows(db.getCardData("OP11-022"));
        assertTrue(hasFlag(op11Rows, Flag.COMPOUND_COST));
        // Its always-on "cannot attack" used to compile to nothing; it's a keyword now
        assertFalse(hasFlag(op11Rows, Flag.EMPTY_ABILITY), op11Rows.toString());
        assertTrue(CardCompatibilityReport.issueCardIds(op11Rows).isEmpty(), op11Rows.toString());
    }
}
