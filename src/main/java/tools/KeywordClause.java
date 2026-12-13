package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles keyword grants, such as "Up to 1 of your Characters gains [Rush] during this turn."
 *
 * <p>The word-level parser reads the bracketed keyword as a card name: it writes a
 * {@code GRANT_KEYWORD} with no keyword and a name filter of "rush". The engine grants
 * nothing when there's no keyword, and the name filter would only find cards named
 * "Rush". {@link #patch} runs after the parser, on the compiled JSON:
 * <ul>
 *   <li>it writes the keyword from the text's "gains [X]" onto each {@code GRANT_KEYWORD};</li>
 *   <li>it removes a name filter that is only a keyword from {@code GRANT_KEYWORD} and
 *       {@code PREVENT_BLOCK} effects, where it never means a card's name;</li>
 *   <li>"This Character gains [X]" targets the card itself.</li>
 * </ul>
 * Other effects with a keyword in the name filter ("K.O. a Character with [Blocker]") mean
 * a card that has the keyword, which a target can't express yet. They are left alone, and
 * {@code CardReadinessReport} flags them as {@code KEYWORD_AS_NAME}.
 */
public final class KeywordClause {

    private KeywordClause() {}

    /** Keyword names as the text writes them, lower case, to the engine's keyword. */
    static final Map<String, String> KEYWORDS = Map.of(
            "rush: character", "RUSH_CHARACTER",
            "rush", "RUSH",
            "blocker", "BLOCKER",
            "double attack", "DOUBLE_ATTACK",
            "banish", "BANISH",
            "unblockable", "UNBLOCKABLE");

    private static final Pattern GRANT = Pattern.compile(
            "(this (?:Character|card) )?gains? \\[(Rush: ?Character|Rush|Blocker|Double Attack|Banish|Unblockable)\\]",
            Pattern.CASE_INSENSITIVE);

    /** One "gains [X]" in the text. */
    record Grant(String keyword, boolean thisCard) {}

    /** The keyword a name filter stands for, or null if it's a real name. */
    static String keywordOf(String nameFilter) {
        if (nameFilter == null) return null;
        String n = nameFilter.toLowerCase(Locale.ROOT).replaceAll("\\s*:\\s*", ": ").replaceAll("\\s+", " ").trim();
        return KEYWORDS.get(n);
    }

    /** Every "gains [X]" in the text, in order. */
    static List<Grant> read(String text) {
        List<Grant> grants = new ArrayList<>();
        if (text == null) return grants;
        Matcher m = GRANT.matcher(text);
        while (m.find()) grants.add(new Grant(keywordOf(m.group(2)), m.group(1) != null));
        return grants;
    }

    /**
     * Writes the keywords into the compiled effects of one ability.
     *
     * @param text    the ability's text
     * @param effects the ability's compiled effects, changed in place
     */
    public static void patch(String text, ArrayNode effects) {
        List<ObjectNode> grantEffects = new ArrayList<>();
        for (JsonNode e : effects) {
            String type = e.path("type").asText();
            ObjectNode target = e.path("target").isObject() ? (ObjectNode) e.get("target") : null;
            boolean keywordName = target != null && keywordOf(target.path("nameFilter").asText(null)) != null;
            if (keywordName && (type.equals("GRANT_KEYWORD") || type.equals("PREVENT_BLOCK")))
                target.putNull("nameFilter");
            if (type.equals("GRANT_KEYWORD") && e.path("keyword").asText(null) == null)
                grantEffects.add((ObjectNode) e);
        }
        if (grantEffects.isEmpty()) return;

        List<Grant> grants = read(text);
        if (grants.isEmpty()) return;
        boolean oneKeyword = grants.stream().map(Grant::keyword).distinct().count() == 1;
        if (grants.size() != grantEffects.size() && !oneKeyword) return; // can't tell which goes where
        for (int i = 0; i < grantEffects.size(); i++) {
            Grant g = grants.get(grants.size() == grantEffects.size() ? i : 0);
            ObjectNode e = grantEffects.get(i);
            e.put("keyword", g.keyword());
            if (g.thisCard()) {
                ObjectNode target = e.path("target").isObject() ? (ObjectNode) e.get("target") : e.putObject("target");
                target.put("player", "THIS_CARD");
            }
        }
    }
}
