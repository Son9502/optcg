package tools;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the event at the start of an ability with no timing bracket, such as "When this
 * Character is K.O.'d by your opponent's effect, draw 1 card" or "This effect can be
 * activated when a card is removed from your or your opponent's Life cards. If …".
 *
 * <p>{@code Parser} files these as passive (always-on) abilities, and the word-level parser
 * reads "activated" as setting DON!! active. {@link #read} gives the trigger the engine fires
 * for the event and the text after it, which the compiler parses as the ability's effects.
 * Events it doesn't know are left as passive; the readiness report flags their effects as
 * never fired ({@code NOT_DISPATCHED}).
 */
public final class EventClause {

    private EventClause() {}

    /** An event and the ability's text after it. */
    public record Event(String trigger, String rest) {}

    private record Rule(Pattern pattern, String trigger) {}

    private static final String LEAD = "^(?:when|this effect can be activated when) ";
    private static final String END = "\\s*[.,]\\s*";

    private static final List<Rule> RULES = List.of(
            rule("a card is removed from your or your opponent's Life cards", "LIFE_REMOVED"),
            rule("a card is removed from your opponent's Life cards", "OPPONENT_LIFE_REMOVED"),
            rule("this Character is K\\.O\\.'?d by your opponent's effect", "KO_BY_OPPONENT_EFFECT"),
            rule("this Character is K\\.O\\.'?d by an effect", "KO_BY_EFFECT"),
            rule("your opponent attacks", "OPPONENTS_ATTACK"));

    private static Rule rule(String event, String trigger) {
        return new Rule(Pattern.compile(LEAD + event + END, Pattern.CASE_INSENSITIVE), trigger);
    }

    /** The event that starts {@code text} and the rest of it, or null if it starts with none this reads. */
    public static Event read(String text) {
        if (text == null) return null;
        String t = text.trim();
        for (Rule r : RULES) {
            Matcher m = r.pattern().matcher(t);
            if (m.find()) {
                String rest = t.substring(m.end()).trim();
                if (rest.isEmpty()) return null;
                return new Event(r.trigger(), Character.toUpperCase(rest.charAt(0)) + rest.substring(1));
            }
        }
        return null;
    }
}
