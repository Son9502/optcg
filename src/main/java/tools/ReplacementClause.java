package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a replacement effect: "If your {Navy} type Character would be removed from the field by
 * your opponent's effect, you may trash 1 card from your hand instead."
 *
 * <p>{@code Parser} files these as passive (always-on) abilities, and the word-level parser reads
 * them as a condition and an effect that happen at once. {@link #read} gives:
 * <ul>
 *   <li>the trigger for the removal it replaces ({@code WOULD_BE_KO}, {@code WOULD_BE_KO_BY_EFFECT},
 *       {@code WOULD_BE_KO_BY_OPPONENT_EFFECT}, {@code WOULD_BE_KO_IN_BATTLE}, {@code WOULD_BE_REMOVED},
 *       {@code WOULD_BE_REMOVED_BY_OPPONENT}, {@code WOULD_BE_REMOVED_BY_OPPONENT_EFFECT});</li>
 *   <li>the action done instead, as the ability's costs, read by {@link CostClause};</li>
 *   <li>one {@code REPLACE} effect whose target is the cards it protects: this card, or your
 *       Characters with the phrase's filters (value 1 for "other than this Character").</li>
 * </ul>
 * The engine offers it to the player before the removal and skips the removal if they pay. A
 * replacement whose protected cards, removal or action this can't read is left as passive; the
 * readiness report flags it ({@code NOT_DISPATCHED} or {@code EMPTY_ABILITY}).
 */
public final class ReplacementClause {

    private ReplacementClause() {}

    /** A replacement read from the text: its trigger, its action as costs, and its REPLACE effect. */
    public record Replacement(String trigger, ArrayNode costs, ObjectNode effect) {}

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Pattern SHAPE = Pattern.compile(
            "^if (?<who>.+?) would be (?<what>k\\.o\\.?'?d|removed from the field)"
                    + "(?<by> by an effect| by your opponent's effect| by your opponent| in battle)?"
                    + ", you may (?<action>.+?) instead\\.?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern THIS_CARD = Pattern.compile("^this (?:character|card)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern YOURS = Pattern.compile("^(?:one of |any of )?your ", Pattern.CASE_INSENSITIVE);
    private static final Pattern OTHER_THAN_SELF = Pattern.compile("\\s*other than this character", Pattern.CASE_INSENSITIVE);

    /** The replacement {@code text} states, or null if it isn't one in a form this reads. */
    public static Replacement read(String text) {
        if (text == null) return null;
        Matcher m = SHAPE.matcher(PassiveClause.plain(text));
        if (!m.matches()) return null;

        String trigger = trigger(m.group("what").toLowerCase(Locale.ROOT).startsWith("k"),
                m.group("by") == null ? "" : m.group("by").trim().toLowerCase(Locale.ROOT));
        if (trigger == null) return null;

        String action = "Optional: " + m.group("action");
        if (!CostClause.unread(action).isEmpty()) return null;
        ArrayNode costs = CostClause.parse(MAPPER, action);
        if (costs.isEmpty()) return null;

        ObjectNode effect = MAPPER.createObjectNode();
        effect.put("type", "REPLACE");
        effect.putNull("condition");
        effect.putNull("subtype");
        effect.putNull("duration");
        String who = m.group("who").trim();
        if (THIS_CARD.matcher(who).matches()) {
            effect.put("value", 0);
            effect.putObject("target").put("player", "THIS_CARD");
        } else {
            ObjectNode target = protectedCards(who);
            if (target == null) return null;
            effect.put("value", OTHER_THAN_SELF.matcher(who).find() ? 1 : 0);
            effect.set("target", target);
        }
        return new Replacement(trigger, costs, effect);
    }

    /** The trigger for a K.O. or a removal, with how it's done ("by your opponent's effect", "in battle" …). */
    private static String trigger(boolean ko, String by) {
        if (ko) {
            return switch (by) {
                case "" -> "WOULD_BE_KO";
                case "by an effect" -> "WOULD_BE_KO_BY_EFFECT";
                case "by your opponent's effect" -> "WOULD_BE_KO_BY_OPPONENT_EFFECT";
                case "in battle" -> "WOULD_BE_KO_IN_BATTLE";
                default -> null;
            };
        }
        return switch (by) {
            case "" -> "WOULD_BE_REMOVED";
            case "by your opponent" -> "WOULD_BE_REMOVED_BY_OPPONENT";
            case "by your opponent's effect" -> "WOULD_BE_REMOVED_BY_OPPONENT_EFFECT";
            default -> null;
        };
    }

    /**
     * The target for "your {X} type Character with 6000 base power or more", "one of your
     * Characters", "your [Name]": your Characters with the phrase's filters, read as a search's
     * filters are. Null if it isn't your Characters or its filters don't fit one target.
     */
    static ObjectNode protectedCards(String who) {
        Matcher yours = YOURS.matcher(who);
        if (!yours.find()) return null;
        String phrase = OTHER_THAN_SELF.matcher(who.substring(yours.end())).replaceAll("");
        String lower = phrase.toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\b(rested|active)\\b.*")) return null; // a filter the search reader doesn't keep
        boolean basePower = lower.contains("base power");
        boolean baseCost = lower.contains("base cost");
        String plain = phrase.replaceAll("(?i)\\bbase (power|cost)", "$1");
        SearchClause.Filters f = SearchClause.filtersOf(plain, 0, 0);
        if (f.open() || (f.cardType() != null && !f.cardType().equals("CHARACTER"))) return null;
        if (f.cardType() == null && f.nameFilter() == null) return null; // "your cards", "your Leader"

        ObjectNode t = MAPPER.createObjectNode();
        t.put("player", "SELF");
        t.put("cardType", "CHARACTER");
        if (f.subtype() != null) t.put("subtype", f.subtype());
        if (f.nameFilter() != null) t.put("nameFilter", f.nameFilter());
        if (f.excludeName() != null) t.put("excludeName", f.excludeName());
        if (f.color() != null) t.putArray("colors").add(f.color());
        t.put("minCost", f.minCost());
        t.put("maxCost", f.maxCost());
        t.put("minPower", f.minPower());
        t.put("maxPower", f.maxPower());
        if (basePower) t.put("basePower", true);
        if (baseCost) t.put("baseCost", true);
        return t;
    }
}
