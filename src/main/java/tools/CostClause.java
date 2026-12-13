package tools;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Turns the cost {@link Parser} found ("(2) DON, DON!! -1, Optional: rest this Character and
 * trash 1 card from your hand") into cost nodes, one per part.
 *
 * <p>Parts are split at commas and at "and". A part with no verb takes the one before it, so
 * "rest 1 of your DON!! cards and this Character" is two rests. Each part must match one
 * wording whole: a part with a filter ("trash 1 Event from your hand") or a cost the engine has
 * no type for is left out, and {@link #unread} names it so the readiness report can flag it.
 */
final class CostClause {
    private CostClause() {
    }

    private record Rule(Pattern pattern, String type, int amount) {
        /** The amount: the first group if the pattern has one, else the fixed amount. */
        int amountOf(Matcher m) {
            return m.groupCount() > 0 ? Integer.parseInt(m.group(1)) : amount;
        }
    }

    private static final String SELF = "this (?:character|stage|leader|card)";
    private static final String LIFE = "(?:the top (?:or bottom )?of your life cards|your life area)";

    private static final List<Rule> RULES = List.of(
            rule("\\((\\d+)\\) don", "DON", 0),
            rule("don!! [-−](\\d+)", "DON_MINUS", 0),
            rule("rest " + SELF, "REST_SELF", 0),
            rule("trash " + SELF, "TRASH_SELF", 1),
            rule("return " + SELF + " to (?:the owner's|your) hand", "RETURN_SELF", 1),
            rule("place " + SELF + " at the bottom of (?:the owner's|your) deck", "PLACE_BOTTOM_SELF", 1),
            rule("trash (\\d+) cards? from (?:your )?hand", "TRASH", 0),
            rule("rest (\\d+) of your don!! cards?", "DON_REST", 0),
            rule("rest (\\d+) of your characters", "REST_CHARACTER", 0),
            rule("add (\\d+) cards? from " + LIFE + " to your hand", "LIFE_TO_HAND", 0),
            rule("trash (\\d+) cards? from " + LIFE, "LIFE_TO_TRASH", 0),
            // A stand-in until turning a Life card face-up is its own cost (audit E12).
            rule("turn (\\d+) cards? from " + LIFE + " face-up", "LIFE_TO_TRASH", 0));

    private static final Set<String> VERBS = Set.of(
            "rest", "trash", "return", "place", "add", "turn", "reveal", "give", "k.o.");

    private static Rule rule(String regex, String type, int amount) {
        return new Rule(Pattern.compile(regex), type, amount);
    }

    /** The cost nodes for every part that matches a wording, in order. */
    static ArrayNode parse(ObjectMapper mapper, String cost) {
        ArrayNode costArray = mapper.createArrayNode();
        for (String part : parts(cost)) {
            for (Rule r : RULES) {
                Matcher m = r.pattern().matcher(part);
                if (m.matches()) {
                    ObjectNode n = mapper.createObjectNode();
                    n.put("type", r.type());
                    n.put("amount", r.amountOf(m));
                    costArray.add(n);
                    break;
                }
            }
        }
        return costArray;
    }

    /** The parts of {@code cost} that match no wording, so the compiled ability leaves them out. */
    static List<String> unread(String cost) {
        List<String> out = new ArrayList<>();
        for (String part : parts(cost)) {
            if (RULES.stream().noneMatch(r -> r.pattern().matcher(part).matches())) out.add(part);
        }
        return out;
    }

    /** Lower case parts, each with its verb: "rest 1 of your don!! cards", "rest this character". */
    static List<String> parts(String cost) {
        List<String> out = new ArrayList<>();
        if (cost == null || cost.isBlank()) return out;
        String verb = null;
        for (String piece : cost.split(",\\s*")) {
            String p = piece.trim().replaceFirst("^(?i)optional:\\s*", "");
            for (String part : p.split("(?i)\\s+and\\s+")) {
                String s = part.trim().toLowerCase(Locale.ROOT).replaceAll("[.\\s]+$", "");
                if (s.isEmpty()) continue;
                String first = s.split("\\s+")[0];
                if (VERBS.contains(first)) verb = first;
                else if (verb != null && !s.startsWith("(") && !s.startsWith("don!!")) s = verb + " " + s;
                out.add(s);
            }
        }
        return out;
    }
}
