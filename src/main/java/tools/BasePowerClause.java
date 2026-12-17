package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles "… base power becomes N" into a {@code SET_BASE_POWER} effect (audit E11).
 *
 * <p>The word-level parser has no such effect: it stored the number on whatever verb was
 * nearby (a TRASH of 7000 cards) or nothing at all. {@link #patch} runs after the other
 * passes, on the compiled JSON. For each phrase it reads, it drops the effects that hold
 * the same number and adds a {@code SET_BASE_POWER} with the subject's target.
 *
 * <p>Subjects it reads: "your Leader" (with an optional {X} or "X" type), "this
 * Character", "your Leader and this Character", "up to N of your opponent's Characters",
 * "up to N of your Leader or Character cards" and "all of your [Name] cards". Others, such
 * as "your monocolored Leader", and "becomes the same as …" are left alone.
 *
 * <p>Duration: "during this turn" is THIS_TURN, "until the end of your opponent's next
 * End Phase" (or turn) is OPPONENTS_NEXT_TURN, and none is always-on (a [Your Turn] or
 * [Opponent's Turn] passive). A phrase after "If …" keeps the condition the parser and
 * {@link ConditionClause} wrote, or else takes the one count condition ConditionClause
 * reads in its sentence; if there is neither, the phrase is left alone.
 */
public final class BasePowerClause {

    private BasePowerClause() {}

    private static final String TYPE = "(?:\\{([^}]+)\\}|\"([^\"]+)\") type ";
    private static final Pattern PHRASE = Pattern.compile(
            "(your (?:" + TYPE + ")?Leader and this Character|your (?:" + TYPE + ")?Leader|this Character"
                    + "|up to (\\d+) of your opponent's Characters|up to (\\d+) of your Leader or Character cards"
                    + "|all of your \\[([^\\]]+)\\] cards)"
                    + "'s? base power becomes (\\d+)"
                    + "( during this turn| until the end of your opponent's next (?:End Phase|turn))?",
            Pattern.CASE_INSENSITIVE);

    /** A target and its count, read from the subject. */
    record Read(String player, String cardType, int max, String subtype, String nameFilter, int power,
                String duration, int at) {}

    /** The phrases in {@code text}, one per target ("your Leader and this Character" gives two). */
    static List<Read> read(String text) {
        List<Read> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = PHRASE.matcher(text);
        while (m.find()) {
            String subject = m.group(1).toLowerCase();
            int power = Integer.parseInt(m.group(9));
            String tail = m.group(10);
            String duration = tail == null ? null
                    : tail.contains("this turn") ? "THIS_TURN" : "OPPONENTS_NEXT_TURN";
            if (subject.endsWith("leader and this character")) {
                out.add(new Read("SELF", "LEADER", 1, type(m, 2), null, power, duration, m.start()));
                out.add(new Read("THIS_CARD", null, 1, null, null, power, duration, m.start()));
            } else if (subject.endsWith("leader")) {
                out.add(new Read("SELF", "LEADER", 1, type(m, 4), null, power, duration, m.start()));
            } else if (subject.equals("this character")) {
                out.add(new Read("THIS_CARD", null, 1, null, null, power, duration, m.start()));
            } else if (m.group(6) != null) {
                out.add(new Read("OPPONENT", "CHARACTER", Integer.parseInt(m.group(6)), null, null, power, duration, m.start()));
            } else if (m.group(7) != null) {
                out.add(new Read("SELF", "LEADER_OR_CHARACTER", Integer.parseInt(m.group(7)), null, null, power, duration, m.start()));
            } else {
                out.add(new Read("SELF", "CHARACTER", 0, null, m.group(8), power, duration, m.start()));
            }
        }
        return out;
    }

    /** Whether {@code text} is one "… base power becomes N" sentence this pass reads, with no "If". */
    public static boolean readsWhole(String text) {
        if (text == null) return false;
        Matcher m = PHRASE.matcher(text);
        return m.find() && text.substring(0, m.start()).isBlank()
                && text.substring(m.end()).replaceAll("[.\\s]", "").isEmpty();
    }

    private static String type(Matcher m, int group) {
        String t = m.group(group) != null ? m.group(group) : m.group(group + 1);
        return t == null ? null : t.toLowerCase();
    }

    /** The sentence holding {@code at}, up to {@code at}. */
    private static String sentenceBefore(String text, int at) {
        String before = text.substring(0, at);
        int start = Math.max(Math.max(before.lastIndexOf(". "), before.lastIndexOf(": ")), before.lastIndexOf("] "));
        return before.substring(start < 0 ? 0 : start + 2).trim();
    }

    /** Whether the sentence holding {@code at} starts with "If". */
    private static boolean conditional(String text, int at) {
        String sentence = sentenceBefore(text, at).toLowerCase();
        return sentence.startsWith("if ") || sentence.contains(", if ") || sentence.contains(" and if ");
    }

    /** The one count condition {@link ConditionClause} reads in the sentence holding {@code at}, or null. */
    private static ConditionClause.Read countIn(String text, int at) {
        List<ConditionClause.Read> reads = ConditionClause.read(sentenceBefore(text, at));
        return reads.size() == 1 ? reads.get(0) : null;
    }

    /** @return whether the effects changed */
    public static boolean patch(String text, ArrayNode effects, ObjectMapper mapper) {
        List<Read> reads = read(text);
        if (reads.isEmpty()) return false;

        JsonNode kept = null;
        for (JsonNode e : effects) if (!e.path("condition").isNull() && !e.path("condition").isMissingNode()) { kept = e; break; }
        for (Read r : reads)
            if (conditional(text, r.at()) && kept == null && countIn(text, r.at()) == null) return false;

        // The parser's stray pieces: an effect holding the same number (7000 cards trashed)
        for (int i = effects.size() - 1; i >= 0; i--) {
            int v = effects.get(i).path("value").asInt();
            for (Read r : reads) if (v == r.power() && v > 0) { effects.remove(i); break; }
        }
        for (Read r : reads) {
            ObjectNode e = mapper.createObjectNode();
            e.put("type", "SET_BASE_POWER");
            e.put("value", r.power());
            if (conditional(text, r.at()) && kept == null) {
                // The parser wrote no condition: the count ConditionClause reads ("If you have 10 or more …")
                ConditionClause.Read c = countIn(text, r.at());
                e.put("condition", c.condition());
                e.put("conditionValue", c.value());
            } else if (conditional(text, r.at())) {
                e.set("condition", kept.get("condition"));
                if (kept.has("conditionValue")) e.set("conditionValue", kept.get("conditionValue"));
            } else {
                e.putNull("condition");
            }
            e.putNull("subtype");
            if (r.duration() != null) e.put("duration", r.duration());
            else e.putNull("duration");
            ObjectNode t = mapper.createObjectNode();
            t.put("player", r.player());
            if (r.cardType() != null) t.put("cardType", r.cardType());
            else t.putNull("cardType");
            if (r.subtype() != null) t.put("subtype", r.subtype());
            else t.putNull("subtype");
            if (r.nameFilter() != null) t.put("nameFilter", r.nameFilter().toLowerCase());
            else t.putNull("nameFilter");
            t.put("max", r.max());
            e.set("target", t);
            effects.add(e);
        }
        return true;
    }
}
