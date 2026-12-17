package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles the turn-long restrictions and battle facts of audit E9.
 *
 * <p>{@link #patch} runs after the parser, on the compiled JSON. Wordings it reads:
 * <ul>
 *   <li>"If this Leader battles your opponent's Character during this turn, …": the
 *       condition {@code IF_BATTLED_CHARACTER} on the first effect, in place of the count
 *       condition the parser guessed</li>
 *   <li>"this Leader cannot attack your opponent's Characters with a base cost of N or less
 *       during this turn": a {@code RESTRICT NO_ATTACK_ON_CHARACTERS} of N on this card</li>
 *   <li>"you cannot set DON!! cards as active using Character effects during this turn": a
 *       {@code RESTRICT NO_DON_ACTIVE_BY_CHARACTERS}</li>
 *   <li>"Select up to N of your {X} type Characters with P power or more. If the selected
 *       Character attacks during this turn, your opponent cannot activate [Blocker]": the
 *       chosen Character can't be blocked this turn, a {@code PREVENT_BLOCK}. It is the
 *       whole effect, so it replaces what the parser wrote.</li>
 * </ul>
 */
public final class RestrictionClause {

    private RestrictionClause() {}

    private static final Pattern BATTLED = Pattern.compile(
            "^\\s*if this (?:leader|character) battles your opponent's character during this turn,",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NO_ATTACK = Pattern.compile(
            "this (?:leader|character) cannot attack your opponent's characters with a base cost of (\\d+) or less"
                    + " during this turn", Pattern.CASE_INSENSITIVE);
    private static final Pattern NO_DON_ACTIVE = Pattern.compile(
            "you cannot set don!! cards as active using character effects during this turn",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SELECTED_UNBLOCKABLE = Pattern.compile(
            "^\\s*select up to (\\d+) of your \\{([^}]+)\\} type characters(?: with (\\d+) power or more)?\\."
                    + " if the selected character attacks during this turn, your opponent cannot activate \\[blocker\\]\\.?\\s*$",
            Pattern.CASE_INSENSITIVE);

    /** Whether {@code text} is the whole "select …, it can't be blocked" effect, which takes no condition. */
    static boolean selectsUnblockable(String text) {
        return text != null && SELECTED_UNBLOCKABLE.matcher(text).find();
    }

    /** @return whether the effects changed */
    public static boolean patch(String text, ArrayNode effects, ObjectMapper mapper) {
        if (text == null) return false;
        boolean changed = false;

        Matcher sel = SELECTED_UNBLOCKABLE.matcher(text);
        if (sel.find()) {
            effects.removeAll();
            ObjectNode e = effect(mapper, "PREVENT_BLOCK", 0, null, "THIS_TURN");
            ObjectNode t = target(mapper, "SELF", "CHARACTER", Integer.parseInt(sel.group(1)));
            t.put("subtype", sel.group(2).toLowerCase());
            if (sel.group(3) != null) t.put("minPower", Integer.parseInt(sel.group(3)));
            e.set("target", t);
            effects.add(e);
            return true;
        }

        if (BATTLED.matcher(text).find() && !effects.isEmpty()) {
            ObjectNode first = (ObjectNode) effects.get(0);
            first.put("condition", "IF_BATTLED_CHARACTER");
            first.remove("conditionValue");
            changed = true;
        }
        Matcher na = NO_ATTACK.matcher(text);
        if (na.find() && !has(effects, "NO_ATTACK_ON_CHARACTERS")) {
            ObjectNode e = effect(mapper, "RESTRICT", Integer.parseInt(na.group(1)), "NO_ATTACK_ON_CHARACTERS", "THIS_TURN");
            e.set("target", target(mapper, "THIS_CARD", null, 1));
            effects.add(e);
            changed = true;
        }
        if (NO_DON_ACTIVE.matcher(text).find() && !has(effects, "NO_DON_ACTIVE_BY_CHARACTERS")) {
            effects.add(effect(mapper, "RESTRICT", 0, "NO_DON_ACTIVE_BY_CHARACTERS", "THIS_TURN"));
            changed = true;
        }
        return changed;
    }

    private static boolean has(ArrayNode effects, String subtype) {
        for (JsonNode e : effects)
            if ("RESTRICT".equals(e.path("type").asText()) && subtype.equals(e.path("subtype").asText())) return true;
        return false;
    }

    private static ObjectNode effect(ObjectMapper mapper, String type, int value, String subtype, String duration) {
        ObjectNode e = mapper.createObjectNode();
        e.put("type", type);
        e.put("value", value);
        e.putNull("target");
        e.putNull("condition");
        if (subtype != null) e.put("subtype", subtype);
        else e.putNull("subtype");
        e.put("duration", duration);
        return e;
    }

    private static ObjectNode target(ObjectMapper mapper, String player, String cardType, int max) {
        ObjectNode t = mapper.createObjectNode();
        t.put("player", player);
        t.putNull("zone");
        if (cardType != null) t.put("cardType", cardType);
        else t.putNull("cardType");
        t.put("max", max);
        return t;
    }
}
