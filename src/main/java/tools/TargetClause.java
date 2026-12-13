package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles whose cards an effect takes, and from where, from the effect's own phrase.
 *
 * <p>The word-level parser picks a target's player, zone and limits from anywhere near the
 * effect, so:
 * <ul>
 *   <li>"Return up to 1 Character … to the owner's hand" (any player's) became the
 *       opponent's only;</li>
 *   <li>the zone of a return or a place was the destination ("hand", "deck"), which the
 *       engine reads as where to take the card from, so the effect did nothing;</li>
 *   <li>a condition's words leaked into the target: "if your opponent has a Character with
 *       7000 power or more, up to 1 of your Leader or Character cards gains +1000" boosted
 *       an opponent's Character with 7000 power or more.</li>
 * </ul>
 *
 * <p>{@link #patch} runs after the parser. For K.O., return, place and power effects it finds
 * each one's phrase in the text, in order; when the ability has as many phrases as effects
 * of that kind, it reads from each phrase:
 * <ul>
 *   <li>the owner, from the words before any "with …": "your opponent's" or "their" is the
 *       opponent, "your" is you, "this Character" is this card, and a Character with no owner
 *       is any player's ({@code ALL});</li>
 *   <li>the zone: "from your trash" and the like, or the field when a return or place names
 *       none;</li>
 *   <li>"Leader or Character", "Leader" or "Character";</li>
 *   <li>and it drops a power or cost limit whose number isn't in the phrase.</li>
 * </ul>
 * A phrase that points back at another card ("it", "the rest", "that card") is left alone.
 *
 * <p>For rests, plays and "set … as active" too, it reads the target's filters: "rested", a
 * color, "Character or Stage", "base cost", "base power", "no base effect", an exact cost and a
 * limit the parser lost. A play keeps its player and zone.
 */
public final class TargetClause {

    private TargetClause() {}

    private record Kind(Set<String> types, Pattern phrase) {}

    private static final String OWNER = "(?:the owner's|its owner's|your|their)";
    /** A phrase: any text that doesn't cross a sentence end. */
    private static final String WORDS = "((?:(?!\\.\\s)[^:])+?)";

    private static final List<Kind> KINDS = List.of(
            new Kind(Set.of("KO"), Pattern.compile("\\bK\\.O\\.\\s+(.+?)(?=\\.\\s|\\.$|$)")),
            new Kind(Set.of("RETURN_TO_HAND"),
                    Pattern.compile("\\breturns?\\s+" + WORDS + "\\s+to\\s+" + OWNER + "\\s+hand")),
            new Kind(Set.of("MOVE_TO_BOTTOM_DECK"),
                    Pattern.compile("\\bplaces?\\s+" + WORDS + "\\s+at the bottom of\\s+" + OWNER + "\\s+deck")),
            new Kind(Set.of("MOVE_TO_TOP_DECK"),
                    Pattern.compile("\\bplaces?\\s+" + WORDS + "\\s+(?:at|on) the top of\\s+" + OWNER + "\\s+deck")),
            new Kind(Set.of("REST"),
                    Pattern.compile("\\brest\\s+(?!at\\b|of\\b)" + WORDS + "(?=\\.\\s|\\.$|$|,|\\s+and\\s)")),
            new Kind(Set.of("UNREST"), Pattern.compile("\\bset\\s+" + WORDS + "\\s+as active")),
            new Kind(Set.of("PLAY_CARD"),
                    Pattern.compile("\\bplay\\s+" + WORDS + "(?=\\.\\s|\\.$|$|,|\\s+rested\\b|\\s+and\\s(?!no base effect))")),
            new Kind(Set.of("POWER_BOOST", "POWER_REDUCE"),
                    Pattern.compile("\\bgive\\s+" + WORDS + "\\s+[+\\-−]?\\d+\\s+power"
                            + "|([^.,:]+?)\\s+gains?\\s+\\+\\d+\\s+power")));

    /** Where a "with …" or similar starts: the owner is named before it. */
    private static final Pattern HEAD_END = Pattern.compile(
            "\\s(?:with|that|other than|whose|who|which)\\s|,");
    private static final Pattern POINTS_BACK = Pattern.compile(
            "^(?:it|them|the|that|those|this card's|such)\\b");
    private static final Pattern THIS_CARD = Pattern.compile("^this (?:character|card|leader|stage)\\b");
    private static final Pattern NOUN = Pattern.compile("\\b(?:characters?|leaders?|stages?)\\b");
    private static final Pattern SOURCE = Pattern.compile(
            "from (?:the (?:top|bottom)(?: or (?:top|bottom))? of )?(?:your opponent's|your|their|the owner's) "
                    + "(trash|hand|life|deck)");
    private static final Pattern LEADING_VERB = Pattern.compile(
            "^(?:rest|k\\.o\\.|return|place|trash|draw|give|add|play|look|reveal|set)\\b");
    /** The phrase's own limits, read when a stored one came from elsewhere. */
    private static final Map<String, Pattern> LIMITS = Map.of(
            "maxCost", Pattern.compile("cost of (\\d+) or less"),
            "minCost", Pattern.compile("cost of (\\d+) or more"),
            "maxPower", Pattern.compile("(\\d+) (?:base )?power or less"),
            "minPower", Pattern.compile("(\\d+) (?:base )?power or more"));
    /** Exactly N: "a cost of 3", "a base cost of 1", with no "or less" / "or more". */
    private static final Pattern EXACT_COST = Pattern.compile("cost of (\\d+)(?!\\d| or)");
    private static final Pattern SECOND_TARGET = Pattern.compile("\\s+and\\s+(?:up to \\d+|all|\\d+ of)\\b");
    private static final Pattern COLOR = Pattern.compile("\\b(red|green|blue|purple|black|yellow)\\b(?!-)");
    /** Names and types, whose words ("Red-Haired", "Black Maria") aren't filters. */
    private static final Pattern NAMES = Pattern.compile("\\{[^}]*\\}|\"[^\"]*\"|\\[[^\\]]*\\]");
    private static final Map<String, String> ZONES = Map.of(
            "trash", "TRASH", "hand", "HAND", "life", "LIFE", "deck", "DECK");
    private static final Set<String> PERSON_TYPES = Set.of("CHARACTER", "LEADER", "LEADER_OR_CHARACTER");

    /**
     * Rewrites the targets of one ability's effects from their phrases.
     *
     * @param text    the ability's text
     * @param effects the ability's compiled effects, changed in place
     */
    public static void patch(String text, ArrayNode effects) {
        if (text == null) return;
        for (Kind kind : KINDS) {
            List<JsonNode> ofKind = new ArrayList<>();
            for (JsonNode e : effects) {
                if (kind.types().contains(e.path("type").asText())) ofKind.add(e);
            }
            List<String> phrases = phrases(kind.phrase(), text);
            if (ofKind.isEmpty() || phrases.size() != ofKind.size()) continue;
            for (int i = 0; i < ofKind.size(); i++) {
                JsonNode e = ofKind.get(i);
                if (e.path("target").isObject()) apply(e.path("type").asText(), (ObjectNode) e.get("target"), phrases.get(i));
            }
        }
    }

    /** The object phrase of each match, lower case, in text order. */
    static List<String> phrases(Pattern p, String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile(p.pattern(), Pattern.CASE_INSENSITIVE).matcher(text);
        while (m.find()) {
            String g = m.group(1) != null ? m.group(1) : m.groupCount() > 1 ? m.group(2) : null;
            out.add(g == null ? "" : g.trim().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    static void apply(String type, ObjectNode target, String phrase) {
        // "rest up to 1 of your opponent's Characters and this Character gains": the subject
        // of "gains" is what follows the last "and"
        if (LEADING_VERB.matcher(phrase).find() && phrase.contains(" and ")) {
            phrase = phrase.substring(phrase.lastIndexOf(" and ") + 5);
        }
        if (POINTS_BACK.matcher(phrase).find()) return;
        String head = phrase.replaceFirst("^up to \\d+ (?:of )?|^all (?:of )?|^\\d+ (?:of )?", "");
        Matcher end = HEAD_END.matcher(head);
        if (end.find()) head = head.substring(0, end.start());

        if (!"PLAY_CARD".equals(type)) whoseAndWhere(type, target, phrase, head);
        filters(target, phrase, head);
    }

    /** The owner, zone and Leader/Character type. Not for a play, which is always yours from a named zone. */
    private static void whoseAndWhere(String type, ObjectNode target, String phrase, String head) {
        Matcher src = SOURCE.matcher(phrase);
        boolean fromZone = src.find();
        String player = owner(head);
        // "Character cards with a cost of 4 or more from your trash": the zone names the owner
        if (fromZone && ("ALL".equals(player) || player == null)) player = owner(src.group());
        if (player != null) target.put("player", player);

        String zone = target.path("zone").asText(null);
        if (fromZone) {
            target.put("zone", ZONES.get(src.group(1)));
        } else if (("RETURN_TO_HAND".equals(type) && "HAND".equals(zone))
                || (type.startsWith("MOVE_TO_") && "DECK".equals(zone))) {
            target.putNull("zone");
        }

        String cardType = target.path("cardType").asText(null);
        if (cardType == null || PERSON_TYPES.contains(cardType)) {
            boolean leader = head.contains("leader");
            boolean character = head.contains("character");
            if (leader && character) target.put("cardType", "LEADER_OR_CHARACTER");
            else if (leader) target.put("cardType", "LEADER");
            else if (character) target.put("cardType", "CHARACTER");
            else if (cardType == null && head.matches(".*\\bstages?\\b.*")) {
                target.put("cardType", "STAGE");
                if (target.path("zone").isNull() || target.path("zone").isMissingNode()) target.put("zone", "STAGE");
            }
        }
    }

    /** Rested, color, "Character or Stage", base cost and power, "no base effect", and the limits. */
    private static void filters(ObjectNode target, String phrase, String head) {
        // "Characters with 3000 power or less and up to 1 of your opponent's Stages with a cost
        // of 1 or less": the second target's filters aren't this one's
        phrase = SECOND_TARGET.split(phrase, 2)[0];
        String plainHead = NAMES.matcher(head).replaceAll("");
        if (plainHead.contains("character or stage")) target.put("cardType", "CHARACTER_OR_STAGE");
        if (plainHead.matches(".*\\brested\\b.*")) target.put("rested", true);
        Matcher color = COLOR.matcher(plainHead);
        if (color.find()) {
            String c = color.group(1);
            if (!color.find()) target.putArray("colors").add(c.substring(0, 1).toUpperCase(Locale.ROOT) + c.substring(1));
        }
        String plain = NAMES.matcher(phrase).replaceAll("");
        if (plain.contains("base cost")) target.put("baseCost", true);
        if (plain.contains("base power")) target.put("basePower", true);
        if (plain.contains("no base effect")) target.put("noEffect", true);

        for (String limit : List.of("minPower", "maxPower", "minCost", "maxCost")) {
            int v = target.path(limit).asInt(0);
            if (v > 0 && !Pattern.compile("(?<![\\d+\\-−])" + v + "(?!\\d)").matcher(phrase).find()) {
                Matcher own = LIMITS.get(limit).matcher(phrase);
                target.put(limit, own.find() ? Integer.parseInt(own.group(1)) : 0);
            } else if (v == 0) {
                // a limit the parser lost: "with 6000 power or less and no base effect"
                Matcher own = LIMITS.get(limit).matcher(plain);
                if (own.find() && Integer.parseInt(own.group(1)) > 0) target.put(limit, Integer.parseInt(own.group(1)));
            }
        }
        Matcher exact = EXACT_COST.matcher(plain);
        if (exact.find() && target.path("minCost").asInt(0) == 0 && target.path("maxCost").asInt(0) == 0) {
            int n = Integer.parseInt(exact.group(1));
            if (n > 0) {
                target.put("minCost", n);
                target.put("maxCost", n);
            }
        }
    }

    /** OPPONENT, SELF, THIS_CARD, ALL (a Character with no owner), or null if the head names no card. */
    static String owner(String head) {
        if (THIS_CARD.matcher(head).find()) return "THIS_CARD";
        if (head.contains("opponent's") || head.matches(".*\\btheir\\b.*")) return "OPPONENT";
        if (head.matches(".*\\byour\\b.*")) return "SELF";
        if (NOUN.matcher(head).find()) return "ALL";
        return null;
    }
}
