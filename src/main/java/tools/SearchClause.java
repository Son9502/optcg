package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles the deck search that most search cards use:
 *
 * <pre>
 *   look at N cards from the top of your deck; reveal up to M &lt;filters&gt; and add
 *   it to your hand. Then, place the rest at the bottom of your deck in any order.
 * </pre>
 *
 * <p>The word-level parser splits that sentence into three effects: a SEARCH_DECK
 * with no count, an ADD_DON (from "add"), and a MOVE_TO_BOTTOM_DECK (from "place the
 * rest"). The engine then looked at the whole deck and gave a DON!! card besides.
 * {@link #patch} runs after the parser, on the compiled JSON. It writes N, M and the
 * filters onto the SEARCH_DECK effect and removes the two extra effects, because the
 * engine's SEARCH_DECK already puts the rest at the bottom. Any condition the parser
 * found on the SEARCH_DECK ("If your Leader is multicolored, ...") is kept.
 *
 * <p>When the reveal phrase has filters one target can't hold, such as different kinds
 * joined by "or" or an attribute, the count is still fixed but no filter is kept, so
 * any card can be taken (still far closer than the whole deck).
 *
 * <p>A search that plays the card ("look at N cards …; play up to M &lt;filters&gt;. Then,
 * place the rest at the bottom …", audit C9) is read the same way into a
 * {@code SEARCH_PLAY}: the engine plays the chosen card instead of adding it to the hand.
 * One played rested is left alone.
 *
 * <p>It only touches text that matches the whole sentence with the rest going to the
 * bottom. Other searches (trash the rest, place them at the top) are left as the parser
 * wrote them, and {@code CardReadinessReport} still flags them.
 */
public final class SearchClause {

    private SearchClause() {}

    static final Pattern SEARCH = Pattern.compile(
            "look at (?:(?:up to )?(\\d+) cards? from the top of your deck|the top (\\d+) cards? of your deck)[;,]? ?"
                    + "(?:reveal up to (\\d+) (.+?) and add (?:it|them) to your hand|(?:and )?add up to (\\d+) cards? to your hand)\\. ?"
                    + "Then, place the rest at the bottom of your deck in any order",
            Pattern.CASE_INSENSITIVE);

    /** A search that plays the card: "look at N cards from the top of your deck; play up to M …". */
    static final Pattern SEARCH_PLAY = Pattern.compile(
            "look at (\\d+) cards? from the top of your deck(?:;| and) play up to (\\d+) (.+?)(?<! rested)\\. ?"
                    + "Then, place the rest at the bottom of your deck in any order",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern QUOTED_TYPE = Pattern.compile("[\"“{]([^\"”}]+)[\"”}]");
    private static final Pattern OTHER_THAN = Pattern.compile("other than \\[([^\\]]+)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME = Pattern.compile("\\[([^\\]]+)\\]");
    /** A bracketed name that belongs to a list ending in "type": "[A] or [B] type". */
    private static final String BRACKET_TYPE = "\\[([^\\]]+)\\](?=(?:,?\\s+(?:or\\s+)?\\[[^\\]]+\\])*\\s+type)";
    /** The joins in a list of types: "A" or "B", "A", "B", or "C". */
    private static final String TYPE_JOIN = "[\"\u201d}],?\\s+(?:or\\s+)?[\"\u201c{]";
    private static final Pattern MIN_COST = Pattern.compile("cost of (\\d+) or more", Pattern.CASE_INSENSITIVE);
    private static final Pattern MAX_COST = Pattern.compile("cost of (\\d+) or less", Pattern.CASE_INSENSITIVE);
    private static final Pattern MIN_POWER = Pattern.compile("(\\d+) power or more", Pattern.CASE_INSENSITIVE);
    private static final Pattern MAX_POWER = Pattern.compile("(\\d+) power or less", Pattern.CASE_INSENSITIVE);
    /** "with 8000 power": exactly that power. */
    private static final Pattern EXACT_POWER = Pattern.compile("with (\\d+) power(?! or)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLOR = Pattern.compile("\\b(red|blue|green|yellow|purple|black)\\b", Pattern.CASE_INSENSITIVE);

    /**
     * What the reveal phrase lets you take. Numeric bounds use 0 for none.
     *
     * @param open true if the phrase has filters one target can't hold (different kinds
     *             joined by "or", or an attribute), so none are kept: any card can be taken
     */
    record Filters(int look, int max, String cardType, String subtype, String nameFilter, String excludeName,
                   String color, int minCost, int maxCost, int minPower, int maxPower, boolean open) {}

    /**
     * The search in {@code text}, or null if the text has none in this form.
     */
    static Filters read(String text) {
        if (text == null) return null;
        Matcher play = SEARCH_PLAY.matcher(text);
        if (play.find()) return filtersOf(play.group(3), Integer.parseInt(play.group(1)), Integer.parseInt(play.group(2)));
        Matcher m = SEARCH.matcher(text);
        if (!m.find()) return null;
        // Two wordings of the count ("N cards from the top", "the top N cards"), and
        // two of the take ("reveal up to M <filters> and add it", "add up to M cards" with no filter)
        int look = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
        int max = Integer.parseInt(m.group(3) != null ? m.group(3) : m.group(5));
        String what = m.group(4) != null ? m.group(4) : "card";
        return filtersOf(what, look, max);
    }

    /**
     * The filters a card phrase states ("Character card with 8000 power", "{Navy} type card with a
     * cost of 3 or less"), with {@code look} and {@code max} as given. Also read for costs
     * ("reveal 1 … from your hand"), by {@code CostClause}.
     */
    static Filters filtersOf(String what, int look, int max) {
        String excludeName = null;
        Matcher other = OTHER_THAN.matcher(what);
        if (other.find()) excludeName = other.group(1).trim();
        // "[Straw Hat Crew] type" (or "[A] or [B] type") is a type, written like a card name
        String rest = OTHER_THAN.matcher(what).replaceAll("").replaceAll(BRACKET_TYPE, "\"$1\"");

        Set<String> types = new LinkedHashSet<>();
        Matcher q = QUOTED_TYPE.matcher(rest);
        while (q.find()) types.add(q.group(1).trim());
        String names = QUOTED_TYPE.matcher(rest).replaceAll("");
        List<String> named = new ArrayList<>();
        Matcher n = NAME.matcher(names);
        while (n.find()) named.add(n.group(1).trim());

        // Card types and colors are read with the type and card names taken out ("Red-Haired Pirates")
        String plain = NAME.matcher(names).replaceAll("");
        String lower = plain.toLowerCase(Locale.ROOT);
        Set<String> cardTypes = new LinkedHashSet<>();
        if (lower.contains("character")) cardTypes.add("CHARACTER");
        if (lower.contains("event")) cardTypes.add("EVENT");
        if (lower.contains("stage")) cardTypes.add("STAGE");
        Set<String> colors = new LinkedHashSet<>();
        Matcher c = COLOR.matcher(plain);
        while (c.find()) colors.add(c.group(1).substring(0, 1).toUpperCase(Locale.ROOT) + c.group(1).substring(1).toLowerCase(Locale.ROOT));

        // An "or" between two types ("A" or "B" type) fits one target; any other "or" between filters doesn't
        boolean otherOr = QUOTED_TYPE.matcher(rest.replaceAll(TYPE_JOIN, "|")).replaceAll("")
                .toLowerCase(Locale.ROOT).replaceAll(" or (?:more|less|fewer)\\b", "")
                .contains(" or ");
        int kinds = (types.isEmpty() ? 0 : 1) + (named.isEmpty() ? 0 : 1) + (cardTypes.isEmpty() ? 0 : 1)
                + (colors.isEmpty() ? 0 : 1);
        boolean tooMany = named.size() > 1 || cardTypes.size() > 1 || colors.size() > 1;
        if ((otherOr && (kinds > 1 || tooMany)) || lower.contains("attribute")) {
            return new Filters(look, max, null, null, null, excludeName, null, 0, 0, 0, 0, true);
        }

        return new Filters(look, max,
                cardTypes.size() == 1 ? cardTypes.iterator().next() : null,
                types.isEmpty() ? null : String.join("|", types),
                named.size() == 1 ? named.get(0) : null,
                excludeName,
                colors.size() == 1 ? colors.iterator().next() : null,
                intOf(MIN_COST, rest), intOf(MAX_COST, rest),
                Math.max(intOf(MIN_POWER, rest), intOf(EXACT_POWER, rest)),
                Math.max(intOf(MAX_POWER, rest), intOf(EXACT_POWER, rest)), false);
    }

    private static int intOf(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /**
     * Rewrites one ability's compiled effects for the search in {@code text}: count,
     * filters, and no ADD_DON or MOVE_TO_BOTTOM_DECK after it. Adds a SEARCH_DECK if
     * the parser wrote none. Does nothing if the text has no search in this form.
     *
     * @return whether the effects changed
     */
    public static boolean patch(String text, ArrayNode effects, ObjectMapper mapper) {
        Filters f = read(text);
        if (f == null) return false;

        int at = -1;
        for (int i = 0; i < effects.size(); i++) {
            if ("SEARCH_DECK".equals(effects.get(i).path("type").asText())) {
                at = i;
                break;
            }
        }
        ObjectNode search;
        if (at < 0) {
            search = mapper.createObjectNode();
            search.put("type", "SEARCH_DECK");
            search.putNull("condition");
            search.putNull("subtype");
            search.putNull("duration");
            effects.insert(0, search);
            at = 0;
        } else {
            search = (ObjectNode) effects.get(at);
        }
        search.put("value", f.look());
        search.set("target", target(f, mapper));
        boolean plays = SEARCH_PLAY.matcher(text).find();
        if (plays) search.put("type", "SEARCH_PLAY");

        // The parser's pieces of the same sentence: "add it to your hand" (or "play"), "place the rest at the bottom"
        for (int i = effects.size() - 1; i > at; i--) {
            String type = effects.get(i).path("type").asText();
            if (type.equals("ADD_DON") || type.equals("MOVE_TO_BOTTOM_DECK") || (plays && type.equals("PLAY_CARD")))
                effects.remove(i);
        }
        return true;
    }

    private static ObjectNode target(Filters f, ObjectMapper mapper) {
        ObjectNode t = mapper.createObjectNode();
        t.put("player", "SELF");
        t.put("zone", "DECK");
        putOrNull(t, "cardType", f.cardType());
        putOrNull(t, "subtype", f.subtype());
        putOrNull(t, "nameFilter", f.nameFilter());
        putOrNull(t, "excludeName", f.excludeName());
        t.putNull("attribute");
        if (f.color() != null) t.set("colors", mapper.createArrayNode().add(f.color()));
        t.put("max", f.max());
        t.put("maxCost", f.maxCost());
        t.put("minCost", f.minCost());
        t.put("maxPower", f.maxPower());
        t.put("minPower", f.minPower());
        return t;
    }

    private static void putOrNull(ObjectNode n, String field, String value) {
        if (value != null) n.put(field, value);
        else n.putNull(field);
    }

    /** For tests: the SEARCH_DECK node after patching, or null. */
    static JsonNode searchOf(ArrayNode effects) {
        for (JsonNode e : effects) if ("SEARCH_DECK".equals(e.path("type").asText())) return e;
        return null;
    }
}
