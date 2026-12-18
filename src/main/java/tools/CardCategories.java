package tools;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sorts cards by what they do (categories), the keywords they have, and when their
 * effects happen (timing).
 *
 * <p>All three are read from the card text, not the compiled data, so they say what
 * the card is meant to do. That keeps the readiness figures honest: a search card the
 * compiler got wrong still counts as a Search card that isn't ready, instead of moving
 * to whatever category its wrong data looks like.
 *
 * <p>A card can be in several categories. The patterns cover common wordings; a card
 * with effects that none of them match is {@link Category#UNIQUE}, which is also the
 * list most likely to need a hand-written fix.
 */
public final class CardCategories {

    private CardCategories() {}

    /** What a card does. */
    public enum Category {
        /** No effect, or keywords only. */
        VANILLA("Vanilla"),
        /** Takes the opponent's cards off the field: K.O., back to hand or deck, trash. */
        REMOVAL("Removal"),
        /** Weakens what stays on the field: rest it, lower its power or cost, stop it acting. */
        DISRUPTION("Disruption"),
        /** Adds power. */
        BOOST("Boost"),
        DRAW("Draw"),
        /** Looks through the deck for a card. */
        SEARCH("Search"),
        /** Plays a card without paying for it the usual way. */
        DEPLOY("Deploy"),
        /** More DON!!: from the DON!! deck, or set active. */
        RAMP("Ramp"),
        /** Gives DON!! to a Leader or Character. */
        GIVE_DON("Give DON!!"),
        /** Sets your rested Characters or Leader active again. */
        REACTIVATE("Reactivate"),
        /** Changes Life cards: adds, moves to hand, turns face-up, trashes. */
        LIFE("Life"),
        /** Keeps your cards on the field: "can't be K.O.'d", "instead". */
        PROTECTION("Protection"),
        /** Gives keywords or other abilities. */
        GRANT("Grant"),
        /** Gets cards back from the trash. */
        RECURSION("Recursion"),
        /** Lowers what your cards cost to play. */
        COST_CUT("Cost cut"),
        /** Makes the opponent trash cards from their hand. */
        HAND_ATTACK("Hand attack"),
        /** Puts cards on top of or under a deck, or shuffles it. */
        DECK_SETUP("Deck setup"),
        /** Has effects that none of the categories above cover. */
        UNIQUE("Unique");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    private static final int I = Pattern.CASE_INSENSITIVE;
    /** Within one sentence. */
    private static final String S = "[^.:]{0,80}";

    private record Rule(Category category, Pattern pattern) {}

    private static final List<Rule> RULES = List.of(
            // "K.O." the verb, not "K.O.'s" (a battle) or "K.O.'d" (protection or an event)
            rule(Category.REMOVAL, "K\\.O\\.(?!['\u2019])" + S + "opponent's"
                    + "|(?:return|place) up to \\d+ (?:of your opponent's )?Characters?" + S + "owner's (?:hand|deck)|opponent's" + S + "will be K\\.O\\.'d"
                    + "|(?:return|place|add)" + S + "opponent's" + S + "(?:hand|deck)"
                    + "|trash" + S + "opponent's (?:Characters?|Stage|Leader)"),
            rule(Category.DISRUPTION, "\\brest\\b" + S + "opponent's"
                    // the scraped text sometimes loses the minus sign (C10): "give ... opponent's ... 2000 power"
                    + "|give" + S + "opponent's[^.:+]{0,60}(?<![+\\d])\\d+ power|opponent's" + S + "[-−]\\d+ (?:power|cost)"
                    + "|opponent(?:'s" + S + ")? (?:cannot|can't)|negate|loses? all (?:of (?:its|their) )?effects"),
            rule(Category.BOOST, "\\+\\d+ power"),
            rule(Category.DRAW, "\\bdraw (?:up to )?\\d+"),
            rule(Category.SEARCH, "look at (?:up to )?\\d+ cards? from the top of|look at the top \\d+"
                    + "|search your deck"),
            rule(Category.DEPLOY, "\\bplay (?:up to|this card|that card|it\\b|them\\b)"),
            // "cannot set ... as active" is a restriction, not ramp
            rule(Category.RAMP, "from your DON!! deck|(?<!cannot )set" + S + "DON!! cards? as active"),
            rule(Category.GIVE_DON, "give" + S + "DON!! cards?"),
            rule(Category.LIFE, "to (?:the top of )?(?:your|their|the owner's) Life"
                    + "|(?<!cannot add )Life (?:cards?|area)" + S + "(?:to|into) (?:your|their|the owner's) hand"
                    + "|from (?:your|the top of your|their) Life|turn" + S + "Life cards?" + S + "face-up"
                    + "|trash" + S + "Life cards?"),
            rule(Category.PROTECTION, "(?:cannot|can't) be (?:K\\.O\\.?'d|removed|rested)"
                    + "|would be (?:K\\.O\\.?'d|removed)" + S + "instead"),
            rule(Category.GRANT, "gains? \\[|gains? \"|gains? the effect|give" + S + "\\[(?:Rush|Blocker|Double Attack|Banish|Unblockable)"),
            rule(Category.RECURSION, "(?:add|play|return)" + S + "from your trash|add this (?:Character )?card to your hand"),
            rule(Category.COST_CUT, "reduc\\w*" + S + "cost|cost" + S + "reduc|in your hand" + S + "[-−]\\d+ cost"),
            rule(Category.HAND_ATTACK, "opponent" + S + "trash(?:es)?" + S + "(?:their|his|her) hand|from your opponent's hand"
                    + "|opponent's hand" + S + "trash|opponent places? \\d+ cards? from their hand"),
            rule(Category.DECK_SETUP, "place (?!the rest)" + S + "(?:top|bottom) of (?:your|their) deck"
                    + "|shuffle|trash \\d+ cards? from the top of"));

    private static Rule rule(Category c, String regex) {
        return new Rule(c, Pattern.compile(regex, I));
    }

    /** Set as active, but not DON!!: Reactivate. Checked separately to exclude DON!!. */
    private static final Pattern SET_ACTIVE = Pattern.compile("set ([^.:]{0,80}?) as active", I);

    private static final String KEYWORD_NAMES = "Rush: Character|Rush|Blocker|Double Attack|Banish|Unblockable";
    /** A keyword the card itself has: at the start, after another tag, or "this Character gains [X]". */
    private static final Pattern OWN_KEYWORD = Pattern.compile(
            "(?:^|\\n|\\]\\s{0,2}|\\.\\s{0,2}|this (?:Character|card|Leader)" + S + "(?:gains|has) )\\[(" + KEYWORD_NAMES + ")\\]", I);

    /** The timing tags, in the order they're listed, with the label for each. */
    private static final List<String[]> TIMINGS = List.of(
            new String[] {"On Play", "On Play"},
            new String[] {"When Attacking", "When Attacking"},
            new String[] {"On Block", "On Block"},
            new String[] {"On K\\.O\\.", "On K.O."},
            new String[] {"Activate: ?Main", "Activate: Main"},
            new String[] {"Main", "Main"},
            new String[] {"Counter", "Counter"},
            new String[] {"Trigger", "Trigger"},
            new String[] {"On Your Opponent's Attack", "On Opponent's Attack"},
            new String[] {"End of Your Turn", "End of Your Turn"},
            new String[] {"End of Your Opponent's Turn", "End of Opponent's Turn"},
            new String[] {"Your Turn", "Your Turn"},
            new String[] {"Opponent's Turn", "Opponent's Turn"},
            new String[] {"DON!! x\\d+", "With DON!!"});

    /** The first tag that says when an effect happens. */
    private static final Pattern FIRST_TIMING = Pattern.compile("\\[(?:"
            + String.join("|", TIMINGS.stream().map(t -> t[0]).toList()) + "|Once Per Turn)\\]", I);

    /** Text in parentheses: keyword reminders, which would match patterns they don't mean. */
    private static final Pattern REMINDER = Pattern.compile("\\([^)]{12,}\\)");
    /** Tags that aren't effects. */
    private static final Pattern TAG = Pattern.compile("\\[[^\\]]*\\]");

    private static String clean(String text) {
        if (text == null || text.equalsIgnoreCase("NULL")) return ""; // the scraped data writes "NULL" for no text
        return REMINDER.matcher(text.replace('\u2019', '\'')).replaceAll("");
    }

    /** The card's categories, in declaration order. */
    public static Set<Category> categories(String text) {
        String t = clean(text);
        Set<Category> found = EnumSet.noneOf(Category.class);
        for (Rule r : RULES) if (r.pattern().matcher(t).find()) found.add(r.category());
        Matcher m = SET_ACTIVE.matcher(t);
        while (m.find()) {
            String what = m.group(1);
            if (!what.contains("DON!!") && Pattern.compile("Characters?|Leader|this card", I).matcher(what).find())
                found.add(Category.REACTIVATE);
        }
        if (found.isEmpty()) {
            String rest = TAG.matcher(t).replaceAll("").replaceAll("[\\s.,:;-]", "");
            found.add(rest.isEmpty() ? Category.VANILLA : Category.UNIQUE);
        }
        return found;
    }

    /** The keywords the card itself has (not ones it gives to other cards). */
    public static Set<String> keywords(String text) {
        Set<String> found = new LinkedHashSet<>();
        Matcher m = OWN_KEYWORD.matcher(clean(text));
        while (m.find()) found.add(canonical(m.group(1)));
        return found;
    }

    private static String canonical(String keyword) {
        for (String k : KEYWORD_NAMES.split("\\|")) if (k.equalsIgnoreCase(keyword)) return k;
        return keyword;
    }

    /** When the card's effects happen. An effect before any timing tag is "Always": it's always on. */
    public static Set<String> timing(String text) {
        String t = clean(text);
        Set<String> found = new LinkedHashSet<>();
        for (String[] timing : TIMINGS) {
            if (Pattern.compile("\\[" + timing[0] + "\\]", I).matcher(t).find()) found.add(timing[1]);
        }
        // An effect written before the first timing tag (keywords aside) is always on.
        Matcher first = FIRST_TIMING.matcher(t);
        String before = first.find() ? t.substring(0, first.start()) : t;
        if (!TAG.matcher(before).replaceAll("").replaceAll("[\\s.,:;-]", "").isEmpty()) found.add("Always");
        return found;
    }

    /** The categories as labels joined with "|", for a CSV cell. */
    public static String joined(Set<Category> categories) {
        return String.join("|", categories.stream().map(c -> c.label).toList());
    }

    /** The set a card belongs to, from its ID: "OP11" from "OP11-041", "P" from "P-053". */
    public static String set(String cardId) {
        int dash = cardId.indexOf('-');
        return (dash > 0 ? cardId.substring(0, dash) : cardId).toUpperCase(Locale.ROOT);
    }
}
