package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles a power limit on a target, such as "K.O. up to 1 of your opponent's
 * Characters with 2000 base power or less."
 *
 * <p>The word-level parser stored the power as the target's count: {@code max} 2000 and
 * no power limit, so the effect took every Character, whatever its power. {@link #patch}
 * runs after the parser, on the compiled JSON. For each target whose count is too large
 * to be a count (100 or more), it finds that number in a power phrase in the text and
 * writes the power limit, then sets the count from the same sentence: "up to N" or
 * "N of", and 0 (all of them) when there's neither.
 *
 * <p>Phrases it reads ({@code P} is the number; "base" may come before "power"):
 * <ul>
 *   <li>"P power or less", "a power of P or less": at most P</li>
 *   <li>"P power or more", "a power of P or more": at least P</li>
 *   <li>"Q to P power": from Q to P</li>
 *   <li>"with P power", no "or": exactly P</li>
 * </ul>
 * A count with no such phrase (often a "+P power" from another clause) is left alone, and
 * {@code CardReadinessReport} flags it as {@code TARGET_COUNT}.
 *
 * <p>The engine compares the limit with a card's current power, so "base power" is read
 * as power for now.
 */
public final class PowerClause {

    private PowerClause() {}

    /** Counts at or above this are a power or cost stored by mistake: no field holds 100 cards. */
    static final int IMPOSSIBLE_COUNT = 100;

    private static final String BASE = "(?:base )?";
    /** The start of a sentence: after a full stop (not the one in "K.O."), a colon or a tag. */
    private static final Pattern SENTENCE_START = Pattern.compile("(?<!K\\.O)\\.\\s|:\\s|\\]\\s?");
    private static final Pattern UP_TO = Pattern.compile("\\bup to (\\d+)|\\b(\\d+) of\\b", Pattern.CASE_INSENSITIVE);

    /** A power limit read from the text. 0 means no bound on that side. */
    record Limit(int min, int max, int at) {}

    /** The power limit in the text that uses {@code p}, or null if no phrase uses it. */
    static Limit read(String text, int p) {
        if (text == null) return null;
        String n = "(?<![+\\-−\\d])" + p;
        Matcher m;
        if ((m = find(text, n + " " + BASE + "power or less|" + BASE + "power of " + n + " or less")) != null)
            return new Limit(0, p, m.start());
        if ((m = find(text, n + " " + BASE + "power or more|" + BASE + "power of " + n + " or more")) != null)
            return new Limit(p, 0, m.start());
        if ((m = find(text, "(\\d+) to " + p + " " + BASE + "power")) != null)
            return new Limit(Integer.parseInt(m.group(1)), p, m.start());
        // exactly P needs "with": "give ... 1000 power" is a power change that lost its sign (C10)
        if ((m = find(text, "with " + p + " " + BASE + "power(?! or)")) != null)
            return new Limit(p, p, m.start());
        return null;
    }

    private static Matcher find(String text, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text);
        return m.find() ? m : null;
    }

    /** The count in the sentence before {@code at}: "up to N" or "N of", else 0 (all). */
    static int count(String text, int at) {
        String before = text.substring(0, at);
        Matcher start = SENTENCE_START.matcher(before);
        int from = 0;
        while (start.find()) from = start.end();
        Matcher m = UP_TO.matcher(before.substring(from));
        int count = 0;
        while (m.find()) count = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
        return count;
    }

    /**
     * Writes the power limits into the compiled effects of one ability.
     *
     * @param text    the ability's text
     * @param effects the ability's compiled effects, changed in place
     */
    public static void patch(String text, ArrayNode effects) {
        for (JsonNode e : effects) {
            if (!e.path("target").isObject()) continue;
            ObjectNode target = (ObjectNode) e.get("target");
            int p = target.path("max").asInt(0);
            if (p < IMPOSSIBLE_COUNT) continue;
            Limit limit = read(text, p);
            if (limit == null) continue;
            if (limit.min() > 0) target.put("minPower", limit.min());
            if (limit.max() > 0) target.put("maxPower", limit.max());
            target.put("max", count(text, limit.at()));
        }
    }
}
