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
 * wording whole. Revealing or trashing hand cards with a filter ("reveal 1 Character card with 8000
 * power from your hand", "trash 1 Event from your hand") keeps the filter, read as a search's
 * filters are ({@link SearchClause#filtersOf}). A filter that doesn't fit one target, or a cost
 * the engine has no type for, is left out, and {@link #unread} names it so the readiness report
 * can flag it.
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
            rule("rest (\\d+) of your (?:active )?don!! cards?", "DON_REST", 0),
            rule("return (\\d+) don!! cards? from your field to your don!! deck", "DON_MINUS", 0),
            rule("k\\.o\\. " + SELF, "KO_SELF", 1),
            rule("rest (\\d+) of your cards", "REST_ANY", 0),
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

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** "reveal 1 character card with 8000 power from your hand", "trash 1 event from your hand". */
    private static final Pattern FROM_HAND = Pattern.compile("(reveal|trash) (\\d+) (.+?) from your hand");

    /** A reveal or a filtered hand trash, or null if the part is neither or its filter doesn't fit one target. */
    private static ObjectNode fromHand(ObjectMapper mapper, String part) {
        Matcher m = FROM_HAND.matcher(part);
        if (!m.matches()) return null;
        String what = m.group(3);
        // Phrases with another cost in them ("... and rest ...") were split before; a bare "card(s)" has no filter
        if (what.matches("cards?") && m.group(1).equals("trash")) return null; // the plain TRASH rule
        if (what.matches(".*\\bwith (?:a |an )?\\[.*")) return null; // "with a [Trigger]": an ability, not a name
        SearchClause.Filters f = SearchClause.filtersOf(what, 0, 0);
        if (f.open() || f.excludeName() != null) return null;
        ObjectNode n = mapper.createObjectNode();
        n.put("type", m.group(1).equals("reveal") ? "REVEAL" : "TRASH");
        n.put("amount", Integer.parseInt(m.group(2)));
        if (f.cardType() == null && f.subtype() == null && f.nameFilter() == null && f.color() == null
                && f.minCost() + f.maxCost() + f.minPower() + f.maxPower() == 0) {
            return what.matches("cards?") ? n : null; // a filter word this reader doesn't know
        }
        ObjectNode t = n.putObject("filter");
        t.put("zone", "HAND");
        if (f.cardType() != null) t.put("cardType", f.cardType());
        if (f.subtype() != null) t.put("subtype", f.subtype());
        if (f.nameFilter() != null) t.put("nameFilter", f.nameFilter());
        if (f.color() != null) t.putArray("colors").add(f.color());
        t.put("minCost", f.minCost());
        t.put("maxCost", f.maxCost());
        t.put("minPower", f.minPower());
        t.put("maxPower", f.maxPower());
        return n;
    }

    /** The cost nodes for every part that matches a wording, in order. */
    static ArrayNode parse(ObjectMapper mapper, String cost) {
        ArrayNode costArray = mapper.createArrayNode();
        for (String part : parts(cost)) {
            ObjectNode hand = fromHand(mapper, part);
            if (hand != null) {
                costArray.add(hand);
                continue;
            }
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
            if (fromHand(MAPPER, part) == null && RULES.stream().noneMatch(r -> r.pattern().matcher(part).matches()))
                out.add(part);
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
