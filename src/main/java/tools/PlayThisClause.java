package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles "play this card" (audit C11), mostly on a [Trigger].
 *
 * <p>The word-level parser wrote a {@code PLAY_CARD} with no target, or one that looked in
 * the Life area, so the effect played nothing. {@link #patch} gives the first such play the
 * target {@code THIS_CARD} (adding one if the parser wrote none). When the play's own
 * sentence has a count condition {@link ConditionClause} reads ("Then, if you have 2 or
 * less Life cards, play this card") and the play has no condition yet, it gets that one,
 * so the draw before it doesn't depend on it.
 */
public final class PlayThisClause {

    private PlayThisClause() {}

    private static final Pattern PLAY_THIS = Pattern.compile("play this card", Pattern.CASE_INSENSITIVE);

    /** @return whether the effects changed */
    public static boolean patch(String text, ArrayNode effects, ObjectMapper mapper) {
        if (text == null) return false;
        Matcher m = PLAY_THIS.matcher(text);
        if (!m.find()) return false;

        ObjectNode play = null;
        for (JsonNode e : effects) {
            if (!"PLAY_CARD".equals(e.path("type").asText())) continue;
            JsonNode t = e.path("target");
            if (!t.isObject() || "LIFE".equals(t.path("zone").asText()) || t.path("player").isNull()
                    || t.path("player").isMissingNode()) {
                play = (ObjectNode) e;
                break;
            }
        }
        if (play == null) {
            play = mapper.createObjectNode();
            play.put("type", "PLAY_CARD");
            play.put("value", 0);
            play.putNull("condition");
            play.putNull("subtype");
            play.putNull("duration");
            effects.add(play);
        }
        ObjectNode t = mapper.createObjectNode();
        t.put("player", "THIS_CARD");
        t.putNull("zone");
        t.putNull("cardType");
        t.put("max", 1);
        play.set("target", t);

        // The count condition of the play's own sentence
        String before = text.substring(0, m.start());
        int start = Math.max(before.lastIndexOf(". "), before.lastIndexOf(": "));
        String sentence = before.substring(start < 0 ? 0 : start + 2);
        List<ConditionClause.Read> reads = ConditionClause.read(sentence + ",");
        boolean noCondition = play.path("condition").isNull() || play.path("condition").isMissingNode()
                || "IF_YOU_DO".equals(play.path("condition").asText());
        if (reads.size() == 1 && noCondition) {
            play.put("condition", reads.get(0).condition());
            play.put("conditionValue", reads.get(0).value());
        }
        return true;
    }
}
