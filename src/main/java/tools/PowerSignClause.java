package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Repairs power numbers the scraped text got wrong or the parser can't hold (audit C10).
 *
 * <p><b>A lost minus sign.</b> The scraped text dropped the minus from many power
 * reductions: "give up to 1 of your opponent's Characters 2000 power" means −2000. A boost
 * is always printed with its "+", so a power change after "give" with no sign is a
 * reduction. {@link #patch} turns the matching {@code POWER_BOOST} of that number into a
 * {@code POWER_REDUCE}.
 *
 * <p><b>"0 power or less".</b> A power limit of 0 means "no limit", so "K.O. all of your
 * opponent's Characters with 0 power or less" took every Character. The target of that
 * phrase gets {@code maxPower} {@code Target.ZERO_OR_LESS}.
 */
public final class PowerSignClause {

    private PowerSignClause() {}

    /** "give … 2000 power" with no sign before the number, up to the end of the sentence. */
    private static final Pattern UNSIGNED = Pattern.compile(
            "\\bgive\\b[^.:]*?(?<![+\\-−\\d])(\\d{3,5}) power", Pattern.CASE_INSENSITIVE);
    private static final Pattern ZERO_OR_LESS = Pattern.compile(
            "(up to \\d+ of |all of )?your opponent's (?:Leader or )?Characters? with 0 power or less",
            Pattern.CASE_INSENSITIVE);

    /** The numbers of the unsigned power changes in {@code text}. */
    static List<Integer> unsigned(String text) {
        List<Integer> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = UNSIGNED.matcher(text);
        while (m.find()) out.add(Integer.parseInt(m.group(1)));
        return out;
    }

    /** @return whether the effects changed */
    public static boolean patch(String text, ArrayNode effects) {
        if (text == null) return false;
        boolean changed = false;
        for (int n : unsigned(text)) {
            for (JsonNode e : effects) {
                if ("POWER_BOOST".equals(e.path("type").asText()) && e.path("value").asInt() == n) {
                    ((ObjectNode) e).put("type", "POWER_REDUCE");
                    changed = true;
                    break;
                }
            }
        }
        if (ZERO_OR_LESS.matcher(text).find()) {
            for (JsonNode e : effects) {
                JsonNode t = e.path("target");
                if (t.isObject() && "OPPONENT".equals(t.path("player").asText())
                        && t.path("maxPower").asInt() == 0 && !"POWER_REDUCE".equals(e.path("type").asText())
                        && !"POWER_BOOST".equals(e.path("type").asText())) {
                    ((ObjectNode) t).put("maxPower", engine.cards.effects.Target.ZERO_OR_LESS);
                    changed = true;
                    break;
                }
            }
        }
        return changed;
    }
}
