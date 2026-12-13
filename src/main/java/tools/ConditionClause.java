package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles the number in a count condition, such as "If you have 2 or less Life cards,".
 *
 * <p>The word-level parser finds the kind of condition (Life, hand, DON!!, Characters)
 * but not its number, so the engine read the number as 0, and a condition with 0 is
 * always true. It also can't tell whose count it is: "If your opponent has 5 or more
 * cards in their hand" became a check on your own hand.
 *
 * <p>{@link #patch} runs after the parser, on the compiled JSON. It reads each
 * "If ... ," clause it knows from the ability's text, and writes the condition and
 * {@code conditionValue} (negative N for "N or less", N for "N or more") onto the
 * effects whose condition is the same kind and has no number yet. A clause must end at
 * its comma, so a condition joined to another ("... and your Leader is ...") is left
 * alone. So is an exact count ("If you have 3 Life cards") and "0 or less", which the
 * engine's number can't express. Those stay flagged by {@code CardReadinessReport}.
 */
public final class ConditionClause {

    private ConditionClause() {}

    /** A condition read from the text: its name and value. */
    record Read(String condition, int value) {}

    private static final String WHO = "(you|your opponent) ha(?:s|ve) ";
    private static final String COUNT = "(\\d+) or (less|fewer|more) ";
    /** The clause must end here: at its comma. */
    private static final String END = "\\s*,";

    private record Rule(Pattern pattern, String self, String opponent) {}

    private static final List<Rule> RULES = List.of(
            rule(WHO + COUNT + "Life cards?" + END, "IF_LIFE_COUNT", "IF_OPPONENT_LIFE_COUNT"),
            rule(WHO + COUNT + "cards? in (?:your|their) hand" + END, "IF_HAND_COUNT", "IF_OPPONENT_HAND_COUNT"),
            rule(WHO + COUNT + "DON!! cards? on (?:your|their) field" + END, "IF_DON_COUNT", "IF_OPPONENT_DON_COUNT"),
            rule(WHO + COUNT + "rested Characters?" + END, "IF_RESTED_CHARACTER_COUNT", "IF_OPPONENT_RESTED_CHARACTER_COUNT"),
            rule(WHO + COUNT + "Characters?" + END, "IF_CHARACTER_COUNT", "IF_OPPONENT_CHARACTER_COUNT"),
            rule(WHO + "a Character with a cost of (\\d+) or (less|fewer|more)" + END,
                    "IF_FIELD_CHARACTER_COST", "IF_OPPONENT_FIELD_CHARACTER_COST"),
            rule("(?:there are|(you) have) " + COUNT + "cards in your trash" + END, "IF_TRASH_COUNT", null),
            rule("(?:there are|(you) have) " + COUNT + "cards in your deck" + END, "IF_DECK_COUNT", null));

    private static Rule rule(String regex, String self, String opponent) {
        return new Rule(Pattern.compile("\\bif " + regex, Pattern.CASE_INSENSITIVE), self, opponent);
    }

    /** Conditions this pass may fill in, each with its kind. */
    private static final Set<String> COUNTS = Set.of(
            "IF_LIFE_COUNT", "IF_OPPONENT_LIFE_COUNT", "IF_HAND_COUNT", "IF_OPPONENT_HAND_COUNT",
            "IF_DON_COUNT", "IF_OPPONENT_DON_COUNT", "IF_CHARACTER_COUNT", "IF_OPPONENT_CHARACTER_COUNT",
            "IF_RESTED_CHARACTER_COUNT", "IF_OPPONENT_RESTED_CHARACTER_COUNT", "IF_FIELD_CHARACTER_COST",
            "IF_OPPONENT_FIELD_CHARACTER_COST", "IF_TRASH_COUNT", "IF_DECK_COUNT");

    /** The kind of count: LIFE, HAND, DON, CHARACTER, TRASH or DECK. */
    static String kind(String condition) {
        if (condition.contains("LIFE")) return "LIFE";
        if (condition.contains("HAND")) return "HAND";
        if (condition.contains("DON")) return "DON";
        if (condition.contains("CHARACTER")) return "CHARACTER";
        if (condition.contains("TRASH")) return "TRASH";
        return "DECK";
    }

    /** Every count condition the text states, in order. */
    static List<Read> read(String text) {
        List<int[]> spans = new ArrayList<>();
        List<Read> found = new ArrayList<>();
        if (text == null) return found;
        for (Rule r : RULES) {
            Matcher m = r.pattern().matcher(text);
            while (m.find()) {
                int start = m.start();
                // "rested Characters" also matches the plain Characters rule: keep the first.
                if (spans.stream().anyMatch(s -> s[0] <= start && start < s[1])) continue;
                boolean opponent = m.group(1) != null && m.group(1).toLowerCase().contains("opponent");
                String condition = opponent ? r.opponent() : r.self();
                int n = Integer.parseInt(m.group(2));
                boolean less = !m.group(3).equalsIgnoreCase("more");
                if (condition == null || (less && n == 0)) continue;
                spans.add(new int[] {start, m.end()});
                found.add(new Read(condition, less ? -n : n));
            }
        }
        return found;
    }

    /**
     * Writes the numbers into the compiled effects of one ability.
     *
     * @param text    the ability's text
     * @param effects the ability's compiled effects, changed in place
     */
    public static void patch(String text, ArrayNode effects) {
        List<Read> reads = read(text);
        if (reads.isEmpty()) return;
        for (JsonNode e : effects) {
            String condition = e.path("condition").asText(null);
            if (condition == null || !COUNTS.contains(condition) || e.path("conditionValue").asInt(0) != 0)
                continue;
            String kind = kind(condition);
            List<Read> same = reads.stream().filter(r -> kind(r.condition()).equals(kind)).distinct().toList();
            if (same.size() != 1) continue; // none, or more than one of this kind: can't tell which
            ObjectNode node = (ObjectNode) e;
            node.put("condition", same.get(0).condition());
            node.put("conditionValue", same.get(0).value());
        }
    }
}
