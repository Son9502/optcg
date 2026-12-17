package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles a cost bound counted from the game, such as "K.O. up to 1 of your opponent's
 * Characters with a cost equal to or less than the number of your opponent's Life cards"
 * (audit E10).
 *
 * <p>The word-level parser read "Life cards" as the zone to choose from, so the effect
 * looked for Characters in the Life area and found none. {@link #patch} runs after the
 * parser, on the compiled JSON. It writes {@code maxCostOf} on the first effect that
 * chooses a card, and puts its zone back: the field for a K.O. or rest, the hand for a
 * play "from your hand". The engine counts the bound when the effect resolves.
 *
 * <p>Counts it reads: your or your opponent's Life cards, and DON!! cards on your or your
 * opponent's field.
 */
public final class CountBoundClause {

    private CountBoundClause() {}

    private static final Pattern BOUND = Pattern.compile(
            "cost equal to or less than the number of (your opponent's Life cards|your Life cards"
                    + "|DON!! cards on your opponent's field|DON!! cards on your field)",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> CHOOSES = Set.of(
            "KO", "REST", "PLAY_CARD", "RETURN_TO_HAND", "TRASH", "MOVE_TO_BOTTOM_DECK", "MOVE_TO_TOP_DECK");

    /** The bound in {@code text} as a {@code Target.CostBound} name, or null. */
    static String read(String text) {
        if (text == null) return null;
        Matcher m = BOUND.matcher(text);
        if (!m.find()) return null;
        String what = m.group(1).toLowerCase();
        if (what.equals("your opponent's life cards")) return "OPPONENT_LIFE";
        if (what.equals("your life cards")) return "LIFE";
        if (what.contains("opponent's field")) return "OPPONENT_DON_FIELD";
        return "DON_FIELD";
    }

    /** @return whether the effects changed */
    public static boolean patch(String text, ArrayNode effects) {
        String bound = read(text);
        if (bound == null) return false;
        for (JsonNode e : effects) {
            if (!CHOOSES.contains(e.path("type").asText()) || !e.path("target").isObject()) continue;
            ObjectNode t = (ObjectNode) e.get("target");
            t.put("maxCostOf", bound);
            t.put("maxCost", 0);
            boolean play = "PLAY_CARD".equals(e.path("type").asText());
            if (play) {
                // "Play up to 1 … from your hand": your own Character card, never a DON!!
                t.put("player", "SELF");
                if (text.toLowerCase().contains("from your hand")) t.put("zone", "HAND");
                if ("DON".equals(t.path("cardType").asText())) t.put("cardType", "CHARACTER");
                Matcher other = Pattern.compile("other than \\[([^\\]]+)\\]").matcher(text);
                if (other.find() && other.group(1).equalsIgnoreCase(t.path("nameFilter").asText())) {
                    t.putNull("nameFilter");
                    t.put("excludeName", other.group(1));
                }
            } else if ("LIFE".equals(t.path("zone").asText())) {
                t.putNull("zone"); // the field
            }
            return true;
        }
        return false;
    }
}
