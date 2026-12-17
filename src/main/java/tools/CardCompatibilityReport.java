package tools;

import engine.data.ProjectPaths;
import engine.cards.CardData;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectType;
import engine.data.CardDatabase;
import engine.cards.effects.Duration;
import java.io.*;
import java.util.*;
import static java.util.stream.Collectors.*;

public class CardCompatibilityReport {

    // Sets of values currently handled by the engine
    private static final Set<EffectType> IMPLEMENTED_EFFECTS = Set.of(
            EffectType.DRAW, EffectType.TRASH, EffectType.REST, EffectType.KO,
            EffectType.RETURN_TO_HAND, EffectType.POWER_BOOST, EffectType.COST_MODIFY,
            EffectType.GRANT_KEYWORD, EffectType.PLAY_CARD, EffectType.ADD_DON,
            EffectType.SET_DON_ACTIVE, EffectType.ATTACH_DON, EffectType.SEARCH_DECK, EffectType.SEARCH_PLAY,
            EffectType.SHUFFLE_DECK, EffectType.MOVE_TO_TOP_DECK, EffectType.MOVE_TO_BOTTOM_DECK,
            EffectType.PREVENT_ATTACK, EffectType.PREVENT_KO, EffectType.PREVENT_BLOCK,
            EffectType.ADD_LIFE, EffectType.FLIP_LIFE, EffectType.NEGATE,
            EffectType.UNREST, EffectType.MODAL, EffectType.POWER_REDUCE, EffectType.ACTIVATE_MAIN,
            EffectType.REPLACE, EffectType.SET_BASE_POWER);

    private static final Set<Condition> IMPLEMENTED_CONDITIONS = EnumSet.allOf(Condition.class);

    private static final Set<Cost.CostType> IMPLEMENTED_COSTS = Set.of(
            Cost.CostType.DON, Cost.CostType.DON_MINUS, Cost.CostType.DON_REST,
            Cost.CostType.TRASH, Cost.CostType.TRASH_SELF, Cost.CostType.REST_SELF,
            Cost.CostType.REST_NAMED, Cost.CostType.REST_CHARACTER, Cost.CostType.REST_ANY,
            Cost.CostType.RETURN_SELF, Cost.CostType.PLACE_BOTTOM_SELF,
            Cost.CostType.LIFE_TO_HAND, Cost.CostType.LIFE_TO_TRASH, Cost.CostType.LIFE_FACE_UP, Cost.CostType.REVEAL, Cost.CostType.KO_SELF);

    private static final Set<Trigger> UNIMPLEMENTED_TRIGGERS = Set.of(
            Trigger.ON_BLOCK);

    public enum Flag {
        UNIMPLEMENTED_TRIGGER,
        UNIMPLEMENTED_EFFECT,
        UNIMPLEMENTED_COST,
        UNIMPLEMENTED_CONDITION,
        COMPOUND_COST, // costs.size() > 1 (informational — engine supports compound costs)
        WHILE_IN_PLAY_DURATION, // Future Rescoping — source-dependent continuous
        NO_ABILITIES, // non-blank card_text but abilities list is empty
        EMPTY_ABILITY, // ability parsed with no effects (and not a pure keyword like Blocker)
        UNKNOWN_TOKENS // EffectLexer left words it could not classify (same check as card_checklist.csv)
    }

    private static final Set<Flag> INFORMATIONAL_FLAGS = Set.of(Flag.COMPOUND_COST);

    static boolean isInformationalFlag(Flag flag) {
        return flag != null && INFORMATIONAL_FLAGS.contains(flag);
    }

    static Set<String> issueCardIds(List<Row> rows) {
        return rows.stream()
                .filter(row -> !isInformationalFlag(row.flag()))
                .map(Row::cardId)
                .collect(toSet());
    }

    record Row(
            String cardId, String cardName, String cardType,
            Flag flag, String detail) {
    }

    public static void main(String[] args) throws IOException {
        CardDatabase db = new CardDatabase(ProjectPaths.compiledData() + "/");
        generate(db);
    }

    /**
     * Generates a report on card compatibility with the current engine
     * implementation, based on the cards in {@code db}.
     * 
     * @param db the CardDatabase to analyze
     * @throws IOException
     */
    public static void generate(CardDatabase db) throws IOException {
        List<Row> rows = collectRows(db);
        int totalCards = db.getAllCards().size();
        printSummary(rows, totalCards);
        writeCsv(rows, totalCards);

    }

    /**
     * Collects rows of card data for cards with compatibility issues or informational flags.
     * Criteria for inclusion:
     * - Card has non-blank description but no abilities (likely missing parsing of
     * abilities)
     * - Card has at least one ability with an unimplemented trigger, effect, cost,
     * or condition
     * - Card has at least one ability with a compound cost (costs.size() > 1 —
     * emitted as informational; excluded from failure counts)
     * - Card has at least one ability with a "while in play" continuous effect
     * (duration
     * of CONTINUOUS and a trigger other than KEYWORD or PASSIVE)
     * 
     * @param db the CardDatabase to analyze
     * @return a list of collected report rows
     */
    private static List<Row> collectRows(CardDatabase db) {
        List<Row> rows = new ArrayList<>();
        for (CardData card : db.getAllCards()) {
            collectCardRows(card, rows);
        }
        return rows;
    }

    static List<Row> collectRows(CardData card) {
        List<Row> rows = new ArrayList<>();
        collectCardRows(card, rows);
        return rows;
    }

    private static void collectCardRows(CardData card, List<Row> rows) {
        if (card.abilities().isEmpty() && card.description() != null && !card.description().isBlank()) {
            rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.NO_ABILITIES,
                    truncate(card.description(), 60)));
        }

        for (AbilityData ability : card.abilities()) {
            if (UNIMPLEMENTED_TRIGGERS.contains(ability.triggerType())) {
                rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.UNIMPLEMENTED_TRIGGER,
                        "Trigger: " + ability.triggerType().name()));
            }

            if (ability.costs() != null && ability.costs().size() > 1) {
                rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.COMPOUND_COST,
                        "Costs: " + ability.costs().size()));
            }
            if (ability.costs() != null) {
                for (Cost cost : ability.costs()) {
                    if (cost.type == null || !IMPLEMENTED_COSTS.contains(cost.type)) {
                        rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.UNIMPLEMENTED_COST,
                                "Cost: " + (cost.type != null ? cost.type.name() : "NULL")));
                    }
                }
            }
            // Condition and effect checks apply whether or not the ability has costs.
            checkCondition(card, ability.condition(), rows);

            boolean pureKeyword = ability.triggerType() == Trigger.KEYWORD && ability.keyword() != null;
            if (ability.effects() == null || ability.effects().isEmpty()) {
                if (!pureKeyword) {
                    rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.EMPTY_ABILITY,
                            "Trigger: " + ability.triggerType().name()));
                }
            } else {
                checkEffects(card, ability.effects(), rows);
            }
        }

        List<String> unknowns = CardChecklistCsvGenerator.collectUnknownTokens(
                CardChecklistCsvGenerator.stripDisclaimer(card.description()));
        if (!unknowns.isEmpty()) {
            rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.UNKNOWN_TOKENS,
                    truncate(String.join(" | ", unknowns), 60)));
        }
    }

    /**
     * Checks if the given card has any abilities with unimplemented triggers,
     * effects, costs, or conditions, and adds corresponding rows to the report.
     * Also checks for compound costs and "while in play" continuous effects.
     * 
     * @param card    the CardData to check
     * @param effects the list of EffectData to check for unimplemented effects and
     *                "while in play" continuous effects
     * @param rows    the list of rows to add to if any issues are found
     */
    private static void checkEffects(CardData card, List<EffectData> effects, List<Row> rows) {
        for (EffectData effect : effects) {
            if (!IMPLEMENTED_EFFECTS.contains(effect.type())) {
                rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.UNIMPLEMENTED_EFFECT,
                        "Effect: " + effect.type().name()));
            }
            if (effect.duration() == Duration.WHILE_IN_PLAY) {
                rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.WHILE_IN_PLAY_DURATION,
                        "Effect: " + effect.type().name()));
            }
            checkCondition(card, effect.condition(), rows);
            if (effect.choices() != null) {
                for (List<EffectData> branch : effect.choices()) {
                    checkEffects(card, branch, rows);
                }
            }
        }
    }

    /**
     * Checks if the given card has any abilities with unimplemented triggers,
     * effects, costs, or conditions, and adds corresponding rows to the report.
     * Also checks for compound costs and "while in play" continuous effects.
     * 
     * @param card the CardData to check
     * @param c    the Condition to check for unimplemented conditions
     * @param rows the list of rows to add to if any issues are found
     */
    private static void checkCondition(CardData card, Condition c, List<Row> rows) {
        if (c != null && !IMPLEMENTED_CONDITIONS.contains(c)) {
            rows.add(new Row(card.id(), card.name(), card.cardType().name(), Flag.UNIMPLEMENTED_CONDITION,
                    "Condition: " + c.name()));
        }
    }

    /**
     * Prints a console summary of the compatibility report, including the total
     * number of cards analyzed and the number/percentage of cards with each flag,
     * grouped by flag type.
     * 
     * @param rows       the rows representing cards with compatibility issues
     * @param totalCards the total number of cards analyzed (for summary statistics)
     */
    private static void printSummary(List<Row> rows, int totalCards) {
        System.out.print(formatSummary(rows, totalCards));
    }

    static String formatSummary(List<Row> rows, int totalCards) {
        StringBuilder sb = new StringBuilder();
        sb.append("Card Compatibility Report Summary:\n");
        sb.append("Total cards analyzed: ").append(totalCards).append("\n");
        int distinctCardIds = issueCardIds(rows).size();
        sb.append("Distinct cards with issues: ").append(distinctCardIds).append("\n");
        int passing = totalCards - distinctCardIds;
        double passPct = totalCards > 0 ? 100.0 * passing / totalCards : 0.0;
        sb.append(String.format("Cards passing the static check: %d (%.1f%%)%n", passing, passPct));
        sb.append("  (static check only: no flags raised; does not execute cards or verify parse correctness)\n");
        Map<Flag, Set<String>> cardsByFlag = rows.stream()
                .collect(groupingBy(Row::flag, () -> new EnumMap<>(Flag.class), mapping(Row::cardId, toSet())));
        cardsByFlag.forEach((flag, ids) -> {
            if (!isInformationalFlag(flag)) {
                sb.append(String.format("  %-28s %d cards%n", flag, ids.size()));
            }
        });
        cardsByFlag.forEach((flag, ids) -> {
            if (isInformationalFlag(flag)) {
                sb.append(String.format("  %-28s %d cards (informational)%n", flag, ids.size()));
            }
        });
        sb.append("Report written to csv/card_compatibility_report.csv\n");
        return sb.toString();
    }

    /**
     * Writes the collected rows to a CSV file, along with a summary of the total
     * number of cards analyzed and the number/percentage of cards with each flag.
     * 
     * @param rows       the rows to write to the CSV
     * @param totalCards the total number of cards analyzed (for summary statistics)
     */
    private static void writeCsv(List<Row> rows, int totalCards) {
        // Write csv/card_compatibility_report.csv
        try (PrintWriter writer = new PrintWriter(ProjectPaths.csv().resolve("card_compatibility_report.csv").toFile())) {
            StringBuilder sb = new StringBuilder();
            sb.append("card_id,card_name,card_type,flag,detail\n");
            for (Row row : rows) {
                sb.append(csvQuote(row.cardId)).append(",")
                        .append(csvQuote(row.cardName)).append(",")
                        .append(csvQuote(row.cardType)).append(",")
                        .append(csvQuote(row.flag.name())).append(",")
                        .append(csvQuote(row.detail)).append("\n");
            }
            writer.write(sb.toString());
        } catch (FileNotFoundException e) {
            System.out.println(e.getMessage());
        }
    }

    /**
     * Truncates a string to a maximum length, adding "..." if it was truncated.
     * 
     * @param s         the string to truncate
     * @param maxLength the maximum length of the returned string, including "..."
     *                  if truncation occurs
     * @return the truncated string
     */
    private static String truncate(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max - 3) + "...";
    }

    /**
     * Quotes a string for CSV output, escaping quotes as needed.
     * 
     * @param s the string to quote
     * @return the quoted string
     */
    private static String csvQuote(String s) {
        if (s.contains("\"") || s.contains(",") || s.contains("\n")) {
            s = s.replace("\"", "\"\"");
            return "\"" + s + "\"";
        }
        return s;
    }

}
