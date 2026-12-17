package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles "other than [Name]" as an exclusion on any effect (audit C4).
 *
 * <p>The word-level parser stored the bracketed name as the target's name filter, so
 * "play up to 1 red Character card other than [Name]" could play only that card.
 * {@link SearchClause} already fixed this for searches. {@link #patch} runs after the
 * other passes, on the compiled JSON: a target whose name filter is a name the text
 * excludes gets that name as {@code excludeName} and no name filter.
 */
public final class OtherThanClause {

    private OtherThanClause() {}

    private static final Pattern OTHER_THAN = Pattern.compile("other than \\[([^\\]]+)\\]", Pattern.CASE_INSENSITIVE);

    /** @return whether the effects changed */
    public static boolean patch(String text, ArrayNode effects) {
        if (text == null) return false;
        boolean changed = false;
        Matcher m = OTHER_THAN.matcher(text);
        while (m.find()) {
            String name = m.group(1).trim();
            for (JsonNode e : effects) {
                if (!e.path("target").isObject()) continue;
                ObjectNode t = (ObjectNode) e.get("target");
                if (name.equalsIgnoreCase(t.path("nameFilter").asText("").trim())) {
                    t.putNull("nameFilter");
                    t.put("excludeName", name);
                    changed = true;
                }
            }
        }
        return changed;
    }
}
