package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles "give up to N rested DON!! cards to …" with its recipient (audit C11, C12).
 *
 * <p>The word-level parser stored the DON!! count as the target's count and no recipient,
 * so the engine gave the DON!! to your Leader, and "up to 2 … to 1 of your Characters"
 * gave 1. {@link #patch} rewrites the first {@code ATTACH_DON}: {@code value} is how many
 * rested DON!! are given, and the target is who gets them, which the player chooses.
 *
 * <p>Recipients it reads: your Leader (optionally named, "your [Name] Leader", or typed,
 * "your {X} type Leader"), this Leader or Character, N of your Characters, your Leader or
 * N of your Characters, and N of your (optionally {X} type) Leader or Character cards.
 * Others ("its owner's Leader", an attribute, a card name alone) are left alone.
 */
public final class GiveDonClause {

    private GiveDonClause() {}

    private static final String TYPE = "(?:\\{([^}]+)\\}|\"([^\"]+)\") type ";
    private static final Pattern GIVE = Pattern.compile(
            "give (?:up to )?(\\d+) rested DON!! cards? to "
                    + "(your Leader or (?:\\d+|up to \\d+) of your Characters"
                    + "|(?:\\d+|up to \\d+) of your (?:" + TYPE + ")?Leader or Character cards"
                    + "|(?:\\d+|up to \\d+) of your Characters"
                    + "|(?:1 of )?your (?:\\[([^\\]]+)\\] |" + TYPE + ")?Leader"
                    + "|this (?:Leader|Character))"
                    + "(?=[.,]| during| and|$)",
            Pattern.CASE_INSENSITIVE);

    /** @return whether the effects changed */
    public static boolean patch(String text, ArrayNode effects, ObjectMapper mapper) {
        if (text == null) return false;
        Matcher m = GIVE.matcher(text);
        if (!m.find()) return false;
        String to = m.group(2).toLowerCase();

        ObjectNode t = mapper.createObjectNode();
        t.putNull("zone");
        t.put("max", 1);
        t.putNull("subtype");
        t.putNull("nameFilter");
        if (to.startsWith("this ")) {
            t.put("player", "THIS_CARD");
            t.putNull("cardType");
        } else {
            t.put("player", "SELF");
            if (to.startsWith("your leader or")) t.put("cardType", "LEADER_OR_CHARACTER");
            else if (to.endsWith("leader or character cards")) t.put("cardType", "LEADER_OR_CHARACTER");
            else if (to.endsWith("characters")) t.put("cardType", "CHARACTER");
            else t.put("cardType", "LEADER");
            String type = first(m, 3, 4, 6, 7);
            if (type != null) t.put("subtype", type.toLowerCase());
            if (m.group(5) != null) t.put("nameFilter", m.group(5).toLowerCase());
        }
        if ("THIS_CARD".equals(t.path("player").asText())) {
            // the engine's old shape already gives to the source card
            t.put("cardType", "RESTED_DON");
        }

        ObjectNode give = null;
        for (JsonNode e : effects)
            if ("ATTACH_DON".equals(e.path("type").asText())) { give = (ObjectNode) e; break; }
        if (give == null) {
            give = mapper.createObjectNode();
            give.put("type", "ATTACH_DON");
            give.putNull("condition");
            give.putNull("subtype");
            give.putNull("duration");
            effects.add(give);
        }
        give.put("value", Integer.parseInt(m.group(1)));
        if ("THIS_CARD".equals(t.path("player").asText())) t.put("max", Integer.parseInt(m.group(1)));
        give.set("target", t);
        return true;
    }

    private static String first(Matcher m, int... groups) {
        for (int g : groups) if (m.group(g) != null) return m.group(g);
        return null;
    }
}
