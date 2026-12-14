package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles always-on abilities whose whole text is one statement about the card itself or
 * your Leader, with an optional "If ..., " in front:
 * <ul>
 *   <li>"this Character cannot attack" (the card gains {@code CANNOT_ATTACK});</li>
 *   <li>"this Character can attack Characters on the turn in which it is played"
 *       ({@code RUSH_CHARACTER});</li>
 *   <li>"this Character gains [Double Attack] and +1000 power", "Your Leader gains +2000
 *       power" (a keyword, power, or both);</li>
 *   <li>"this Character gains +4 cost", "give this Leader -1000 power";</li>
 *   <li>"give this card in your hand -3 cost" (lower its cost while it's in your hand).</li>
 * </ul>
 * The word-level parser gives these no effect, a play effect, the keyword without the power,
 * or a cost change to every card in your hand, and it often reads the "If" as a different
 * condition. {@link #patch} replaces the ability's effects with what the text says.
 *
 * <p>The "If" must be one {@link #readIf} knows, a count ("If you have 5 or more cards in
 * your hand") or your Leader's type or name; otherwise the ability is left alone, so a wrong
 * condition is never made to look right. {@code CardReadinessReport} flags those as
 * {@code CONDITION_UNREAD}, from {@link #unreadIf}. An always-on ability that isn't one of the
 * shapes keeps what the parser wrote, which is often wrong ("+1000 power for every 5 cards"
 * becomes +5); the report flags it as {@code ALWAYS_ON_UNREAD}, from {@link #reads}.
 */
public final class PassiveClause {

    private PassiveClause() {}

    /** A condition read from an "If" clause. */
    record Cond(String condition, int value, String subtype) {}

    private static final String SUBJECT = "(this Character|this card|this Leader|your Leader)";

    private static final Pattern SHAPE = Pattern.compile(
            "^(?:if (?<cond>[^,]+), )?(?<body>.+?)\\.?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CANNOT_ATTACK = Pattern.compile(
            "^" + SUBJECT + " cannot attack$", Pattern.CASE_INSENSITIVE);
    private static final Pattern RUSH_CHARACTER = Pattern.compile(
            "^this (?:Character|card) can attack Characters on the turn in which it is played$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern GAINS = Pattern.compile(
            "^" + SUBJECT + " gains? (?:\\[([^\\]]+)\\])?(?: and )?(?:([+-]\\d+) (power|cost))?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern GIVE = Pattern.compile(
            "^give " + SUBJECT + " ([+-]?\\d+) power$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HAND_COST = Pattern.compile(
            "^give this card in your hand ([+-]\\d+) cost$", Pattern.CASE_INSENSITIVE);

    private static final Pattern LEADER_TYPE = Pattern.compile(
            "^your Leader (?:has the \\{([^}]+)\\} type|has a type including \"([^\"]+)\"|'s type includes \"([^\"]+)\")$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADER_NAME = Pattern.compile(
            "^your Leader is \\[([^\\]]+)\\]$", Pattern.CASE_INSENSITIVE);

    /** Reminder text in parentheses ("(This card deals 2 damage.)"); an attribute like "(Slash)" has no space. */
    private static final Pattern REMINDER = Pattern.compile("\\s*\\([^()]*\\s[^()]*\\)");

    /** The ability's text without reminders, line breaks or the trailing period. */
    static String plain(String text) {
        return REMINDER.matcher(text).replaceAll("").replaceAll("\\s+", " ").trim();
    }

    /** The condition an "If" clause states (without "If" and the comma), or null if it isn't one this pass reads. */
    static Cond readIf(String clause) {
        String c = clause.trim();
        List<ConditionClause.Read> counts = ConditionClause.read("if " + c + ",");
        if (counts.size() == 1) return new Cond(counts.get(0).condition(), counts.get(0).value(), null);
        Matcher m = LEADER_TYPE.matcher(c);
        if (m.matches()) {
            String type = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
            return new Cond("IF_LEADER_TYPE", 0, type);
        }
        m = LEADER_NAME.matcher(c);
        if (m.matches()) return new Cond("IF_LEADER_NAME", 0, m.group(1));
        return null;
    }

    /** One effect the body states, before the condition is added. */
    private record Part(String type, int value, String keyword, String player, String cardType, String zone) {}

    /** The effects the body states, or null if it isn't one of the shapes this pass reads. */
    static List<Part> body(String body) {
        Matcher m = CANNOT_ATTACK.matcher(body);
        if (m.matches()) return List.of(grant("CANNOT_ATTACK", m.group(1)));
        if (RUSH_CHARACTER.matcher(body).matches()) return List.of(grant("RUSH_CHARACTER", "this Character"));
        m = HAND_COST.matcher(body);
        if (m.matches()) return List.of(new Part("COST_MODIFY", Integer.parseInt(m.group(1)), null, "THIS_CARD", null, "HAND"));
        m = GIVE.matcher(body);
        if (m.matches()) return List.of(power(m.group(1), Integer.parseInt(m.group(2))));
        m = GAINS.matcher(body);
        if (m.matches() && (m.group(2) != null || m.group(3) != null)) {
            String keyword = m.group(2) == null ? null : KeywordClause.keywordOf(m.group(2));
            if (m.group(2) != null && keyword == null) return null; // a keyword the engine doesn't have
            List<Part> parts = new ArrayList<>();
            if (keyword != null) parts.add(grant(keyword, m.group(1)));
            if (m.group(3) != null) {
                int n = Integer.parseInt(m.group(3));
                Part who = grant(null, m.group(1));
                parts.add(m.group(4).equalsIgnoreCase("cost")
                        ? new Part("COST_MODIFY", n, null, who.player(), who.cardType(), null)
                        : power(m.group(1), n));
            }
            return parts;
        }
        return null;
    }

    private static Part power(String subject, int n) {
        Part who = grant(null, subject);
        return new Part(n >= 0 ? "POWER_BOOST" : "POWER_REDUCE", Math.abs(n), null, who.player(), who.cardType(), null);
    }

    private static Part grant(String keyword, String subject) {
        boolean leader = subject.toLowerCase().startsWith("your leader");
        return new Part("GRANT_KEYWORD", 0, keyword, leader ? "SELF" : "THIS_CARD", leader ? "LEADER" : null, null);
    }

    /** Whether this pass compiles the ability: one of the shapes, with its "If" (if any) read. */
    public static boolean reads(String text) {
        if (text == null) return false;
        Matcher m = SHAPE.matcher(plain(text));
        if (!m.matches() || body(m.group("body")) == null) return false;
        return m.group("cond") == null || readIf(m.group("cond")) != null;
    }

    /**
     * The "If" clause of an always-on ability this pass would compile but for its condition,
     * or null when the ability has no "If", the condition is read, or the body isn't one of
     * the shapes.
     */
    public static String unreadIf(String text) {
        if (text == null) return null;
        Matcher m = SHAPE.matcher(plain(text));
        if (!m.matches() || m.group("cond") == null || body(m.group("body")) == null) return null;
        return readIf(m.group("cond")) == null ? m.group("cond") : null;
    }

    /**
     * Replaces a passive ability's effects with the ones its text states, when it's one of
     * the shapes and its "If" (if any) is read.
     *
     * @param text    the ability's text
     * @param effects the ability's compiled effects, replaced in place
     * @param mapper  makes the new nodes
     */
    public static void patch(String text, ArrayNode effects, ObjectMapper mapper) {
        if (text == null) return;
        Matcher m = SHAPE.matcher(plain(text));
        if (!m.matches()) return;
        List<Part> parts = body(m.group("body"));
        if (parts == null) return;
        Cond cond = null;
        if (m.group("cond") != null) {
            cond = readIf(m.group("cond"));
            if (cond == null) return;
        }
        effects.removeAll();
        for (Part p : parts) {
            ObjectNode e = effects.addObject();
            e.put("type", p.type());
            e.put("value", p.value());
            ObjectNode t = e.putObject("target");
            t.put("player", p.player());
            if (p.zone() != null) t.put("zone", p.zone()); else t.putNull("zone");
            if (p.cardType() != null) t.put("cardType", p.cardType()); else t.putNull("cardType");
            t.put("max", 1);
            if (cond != null) e.put("condition", cond.condition()); else e.putNull("condition");
            if (cond != null && cond.subtype() != null) e.put("subtype", cond.subtype()); else e.putNull("subtype");
            e.putNull("duration");
            if (p.keyword() != null) e.put("keyword", p.keyword()); else e.putNull("keyword");
            if (cond != null && cond.value() != 0) e.put("conditionValue", cond.value());
        }
    }
}
