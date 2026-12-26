package engine.cards.effects;

import engine.cards.CardData;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Requirement;
import engine.cards.abilities.Requirement.Compare;
import engine.cards.abilities.Trigger;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.keywords.Keyword;
import engine.cards.types.CardType;
import engine.cards.types.Color;
import engine.zones.ZoneType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A card's compiled abilities written out as card text: what the engine will do with the
 * card, read from its data and never from its printed text. "[On Play] If you have 2 or less
 * Life cards, K.O. up to 1 of your opponent's Characters with a cost of 3 or less."
 *
 * <p>It says what the data says, in the engine's terms, including what the engine does that
 * the card may not mean: a target with no count acts on every match ("all of …"), and an
 * effect with no player acts on your own cards. Comparing it with the printed text shows
 * where the two differ.
 */
public final class CardText {

    private CardText() {}

    /** Every ability of the card, one line each, in the data's order; empty for a card with none. */
    public static List<String> abilities(CardData card) {
        List<String> lines = new ArrayList<>();
        if (card == null || card.abilities() == null) return lines;
        for (AbilityData a : card.abilities()) {
            String line = ability(a);
            if (!line.isEmpty()) lines.add(line);
        }
        return lines;
    }

    /** One ability: "[Activate: Main] [Once Per Turn] Rest this card: Draw 1 card." */
    public static String ability(AbilityData a) {
        if (a == null) return "";
        if (a.triggerType() == Trigger.KEYWORD) return a.keyword() == null ? "" : EffectText.keyword(a.keyword());
        List<EffectData> effects = a.effects() == null ? List.of() : a.effects();
        if (REPLACEMENTS.contains(a.triggerType())) return replacement(a, effects);

        StringBuilder sb = new StringBuilder();
        if (a.triggerType() != Trigger.PASSIVE && a.triggerType() != null) {
            sb.append('[').append(EffectText.trigger(a.triggerType())).append("] ");
        }
        if (a.condition() == Condition.YOUR_TURN) sb.append("[Your Turn] ");
        if (a.condition() == Condition.OPPONENTS_TURN) sb.append("[Opponent's Turn] ");
        if (a.donRequired() > 0) sb.append("[DON!! x").append(a.donRequired()).append("] ");
        if (a.isOncePerTurn()) sb.append("[Once Per Turn] ");
        String costs = costs(a.costs());
        if (!costs.isEmpty()) {
            // An ability that fires on its own asks whether to pay; an activated one is paid to use it
            boolean asked = a.triggerType() != Trigger.ACTIVATED_MAIN;
            sb.append(capitalize((asked ? "you may " : "") + costs)).append(": ");
        }
        sb.append(effects.isEmpty() ? "(no effect)" : sentences(effects, a.triggerType() == Trigger.PASSIVE));
        return sb.toString().trim();
    }

    /** Effects as sentences: "Draw 1 card. Then, trash 1 card from your hand." */
    public static String sentences(List<EffectData> effects, boolean passive) {
        List<String> parts = new ArrayList<>();
        for (EffectData e : effects) parts.add(effect(e, passive));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            // Always-on effects all apply together; triggered ones resolve in order
            if (i == 0 || passive) sb.append(i == 0 ? "" : " ").append(capitalize(parts.get(i)));
            else sb.append(" Then, ").append(parts.get(i));
            sb.append('.');
        }
        return sb.toString();
    }

    /** One effect with its requirements, uncapitalized and without a full stop. */
    public static String effect(EffectData e, boolean passive) {
        if (e == null || e.type() == null) return "(nothing)";
        String body = body(e, passive);
        String ifs = requirements(e.requirements());
        return ifs.isEmpty() ? body : "if " + ifs + ", " + body;
    }

    // ── Effects ─────────────────────────────────────────────────────────────

    private static String body(EffectData e, boolean passive) {
        Target t = e.target();
        int v = e.value();
        String during = passive ? "" : duration(e.duration());
        return switch (e.type()) {
            case DRAW -> "draw " + plural(Math.max(v, 1), "card");
            case ADD_DON -> "add " + plural(Math.max(v, 1), "DON!! card") + " from your DON!! deck";
            case SET_DON_ACTIVE -> "set " + (v > 0 ? "up to " + v + " of your" : "all of your") + " rested DON!! cards as active";
            case REST -> "rest " + target(e);
            case UNREST -> "set " + target(e) + " as active";
            case KO -> "K.O. " + target(e);
            case TRASH -> "trash " + target(e);
            case RETURN_TO_HAND -> "return " + target(e) + " to the owner's hand";
            case MOVE_TO_TOP_DECK -> "place " + target(e) + " at the top of the owner's deck";
            case MOVE_TO_BOTTOM_DECK -> "place " + target(e) + " at the bottom of the owner's deck";
            case POWER_BOOST -> target(e) + verb(e, " gets ", " get ") + signed(v) + " power" + during;
            case POWER_REDUCE -> target(e) + verb(e, " gets ", " get ") + signed(-v) + " power" + during;
            case COST_MODIFY -> target(e) + verb(e, " gets ", " get ") + signed(v) + " cost" + during;
            case SET_BASE_POWER -> "the base power of " + target(e) + verb(e, " becomes ", " become ") + v + during;
            case GRANT_KEYWORD -> e.keyword() == Keyword.CANNOT_ATTACK ? target(e) + " cannot attack" + during
                    : e.keyword() == Keyword.CANNOT_BLOCK ? target(e) + " cannot block" + during
                    : e.keyword() == Keyword.CANNOT_KO ? target(e) + " cannot be K.O.'d" + during
                    : target(e) + verb(e, " gains ", " gain ")
                            + (e.keyword() == null ? "(no keyword)" : EffectText.keyword(e.keyword())) + during;
            case PREVENT_ATTACK -> target(e) + " cannot attack" + during;
            case PREVENT_BLOCK -> "your opponent cannot activate [Blocker] when " + target(e) + " attacks" + during;
            case PREVENT_KO -> target(e) + " cannot be K.O.'d"
                    + ("IN_BATTLE".equals(e.subtype()) ? " in battle" : "") + during;
            case NEGATE -> "negate the effects of " + target(e);
            case PLAY_CARD -> "play " + target(withZone(e, ZoneType.HAND));
            case SEARCH_DECK, SEARCH_PLAY -> search(e);
            case ATTACH_DON -> attachDon(e);
            case ADD_LIFE -> "add " + plural(Math.max(v, 1), "card") + " from the top of your "
                    + zoneName(t == null || t.zone() == null ? ZoneType.DECK : t.zone()) + " to the top of your Life cards";
            case FLIP_LIFE -> "turn " + Math.max(v, 1) + " of " + whose(t == null ? null : t.player())
                    + " Life cards face-up or face-down";
            case SHUFFLE_DECK -> "shuffle your deck";
            case MODAL -> modal(e);
            case ACTIVATE_MAIN -> "activate this card's [Main] effect";
            case RESTRICT -> restriction(e, during);
            case REPLACE -> "(protects " + protectedCards(e) + ")";
        };
    }

    private static String search(EffectData e) {
        Target t = e.target();
        ZoneType zone = t == null || t.zone() == null ? ZoneType.DECK : t.zone();
        String whose = t != null && t.player() == TargetPlayer.OPPONENT ? "your opponent's " : "your ";
        String look = e.value() > 0 ? "the top " + plural(e.value(), "card") + " of " + whose + zoneName(zone)
                : "all of " + whose + zoneName(zone);
        String take;
        if (t == null) {
            take = "nothing";
        } else {
            int max = t.max();
            String noun = noun(t, max == 1);
            String filters = filters(t);
            take = (max > 0 ? "up to " + max + " " : "every ") + noun + filters;
        }
        String verb = e.type() == EffectType.SEARCH_PLAY ? "play " + take : "reveal " + take + " and add it to your hand";
        return "look at " + look + "; " + verb + ". Then, place the rest at the bottom of the "
                + zoneName(zone) + " in any order";
    }

    private static String attachDon(EffectData e) {
        Target t = e.target();
        int n = Math.max(e.value(), 1);
        if (t != null && t.cardType() != null && Set.of(CardType.LEADER, CardType.CHARACTER,
                CardType.LEADER_OR_CHARACTER).contains(t.cardType())) {
            return "give " + plural(n, "rested DON!! card") + " to " + target(e);
        }
        int count = t != null && t.max() > 0 ? t.max() : n;
        String state = t == null || t.cardType() == null ? ""
                : t.cardType() == CardType.ACTIVE_DON ? " active" : t.cardType() == CardType.RESTED_DON ? " rested" : "";
        String to = t != null && t.player() == TargetPlayer.THIS_CARD ? "this card"
                : t != null && t.player() == TargetPlayer.OPPONENT ? "your opponent's Leader" : "your Leader";
        return "give " + count + state + " DON!! card" + (count == 1 ? "" : "s") + " to " + to;
    }

    private static String modal(EffectData e) {
        if (e.choices() == null || e.choices().isEmpty()) return "choose one: (no choices)";
        List<String> branches = new ArrayList<>();
        for (List<EffectData> branch : e.choices()) {
            List<String> parts = new ArrayList<>();
            for (EffectData sub : branch) parts.add(effect(sub, false));
            branches.add(String.join(", then ", parts));
        }
        return "choose one: " + String.join("; or ", branches);
    }

    private static String restriction(EffectData e, String during) {
        String sub = e.subtype() == null ? "" : e.subtype();
        return switch (sub) {
            case "NO_DON_ACTIVE_BY_CHARACTERS" -> "you cannot set DON!! as active with Character effects during this turn";
            case "NO_ATTACK_ON_CHARACTERS" -> target(e) + " cannot attack Characters with a base cost of "
                    + e.value() + " or less" + during;
            case "NOT_PLAYED_BY_EFFECTS" -> target(e) + " cannot be played by effects";
            default -> "(restriction " + (sub.isEmpty() ? "with no subtype" : sub) + ", not applied)";
        };
    }

    // ── Replacement effects ─────────────────────────────────────────────────

    private static final Set<Trigger> REPLACEMENTS = EnumSet.of(
            Trigger.WOULD_BE_KO, Trigger.WOULD_BE_KO_BY_EFFECT, Trigger.WOULD_BE_KO_BY_OPPONENT_EFFECT,
            Trigger.WOULD_BE_KO_IN_BATTLE, Trigger.WOULD_BE_REMOVED, Trigger.WOULD_BE_REMOVED_BY_OPPONENT,
            Trigger.WOULD_BE_REMOVED_BY_OPPONENT_EFFECT);

    /** "If this card would be K.O.'d by your opponent's effect, you may rest this card instead." */
    private static String replacement(AbilityData a, List<EffectData> effects) {
        EffectData replace = effects.stream().filter(e -> e.type() == EffectType.REPLACE).findFirst().orElse(null);
        String who = replace == null ? "this card" : protectedCards(replace);
        String event = switch (a.triggerType()) {
            case WOULD_BE_KO -> "would be K.O.'d";
            case WOULD_BE_KO_BY_EFFECT -> "would be K.O.'d by an effect";
            case WOULD_BE_KO_BY_OPPONENT_EFFECT -> "would be K.O.'d by your opponent's effect";
            case WOULD_BE_KO_IN_BATTLE -> "would be K.O.'d in battle";
            case WOULD_BE_REMOVED -> "would be removed from the field";
            case WOULD_BE_REMOVED_BY_OPPONENT -> "would be removed from the field by your opponent";
            default -> "would be removed from the field by your opponent's effect";
        };
        StringBuilder sb = new StringBuilder();
        if (a.condition() == Condition.YOUR_TURN) sb.append("[Your Turn] ");
        if (a.condition() == Condition.OPPONENTS_TURN) sb.append("[Opponent's Turn] ");
        if (a.donRequired() > 0) sb.append("[DON!! x").append(a.donRequired()).append("] ");
        if (a.isOncePerTurn()) sb.append("[Once Per Turn] ");
        String costs = costs(a.costs());
        sb.append("If ").append(who).append(' ').append(event).append(", ")
                .append(costs.isEmpty() ? "it stays instead" : "you may " + costs + " instead").append('.');
        for (EffectData e : effects) {
            if (e.type() != EffectType.REPLACE) sb.append(" Then, ").append(effect(e, false)).append('.');
        }
        return sb.toString();
    }

    /** The cards a REPLACE effect protects. */
    private static String protectedCards(EffectData e) {
        Target t = e.target();
        if (t == null || t.player() == TargetPlayer.THIS_CARD) return "this card";
        String base = "your " + noun(t, true) + filters(t);
        return e.value() == 1 ? base + " other than this card" : base;
    }

    // ── Targets ─────────────────────────────────────────────────────────────

    /** Effect types that take a card out of its zone: they never offer a Leader. */
    private static final Set<EffectType> MOVES_A_CARD = EnumSet.of(EffectType.KO, EffectType.TRASH,
            EffectType.RETURN_TO_HAND, EffectType.MOVE_TO_TOP_DECK, EffectType.MOVE_TO_BOTTOM_DECK, EffectType.PLAY_CARD);

    /** Effect types whose value is an amount, not a number of cards. */
    private static final Set<EffectType> VALUE_IS_AMOUNT = EnumSet.of(EffectType.POWER_BOOST, EffectType.POWER_REDUCE,
            EffectType.COST_MODIFY, EffectType.SET_BASE_POWER, EffectType.RESTRICT);

    /**
     * The cards an effect acts on, as the engine picks them: "up to 1 of your opponent's
     * Characters with a cost of 3 or less", "this card", "all of your Characters".
     */
    static String target(EffectData e) {
        Target t = e.target();
        if (t == null) return "(no target)";
        if (t.player() == TargetPlayer.THIS_CARD) {
            return t.zone() == ZoneType.HAND ? "this card in your hand" : "this card";
        }
        // How many: max, else value, else every match (EffectFactory.resolveTargets)
        int limit = t.max() > 0 ? t.max() : e.value();
        boolean all = actsOnAll(e);
        String filters = filters(t);
        TargetPlayer p = t.player() == null ? TargetPlayer.SELF : t.player();
        boolean leaderOnly = t.cardType() == CardType.LEADER && t.zone() == null;
        if (leaderOnly) return whose(p) + " Leader" + filters;
        if (t.zone() != null && t.zone() != ZoneType.CHARACTER) {
            // A zone other than the field: "up to 1 Character card with … from your hand"
            String from = (MOVES_A_CARD.contains(e.type()) ? " from " : " in ")
                    + (p == TargetPlayer.ALL ? "either player's" : whose(p)) + " " + zoneWord(t.zone());
            String noun = noun(t, !all && limit == 1, MOVES_A_CARD.contains(e.type()));
            return (all ? "all " : "up to " + limit + " ") + noun + filters + from;
        }
        String zone = zoneSuffix(t.zone());
        String owner = p == TargetPlayer.ALL ? "" : whose(p) + " ";
        // "up to 1 of your Characters", but "up to 1 Character" with no owner
        String noun = noun(t, owner.isEmpty() && !all && limit == 1, MOVES_A_CARD.contains(e.type()));
        if (all) return (owner.isEmpty() ? "all " : "all of " + owner) + noun + filters + zone;
        return "up to " + limit + (owner.isEmpty() ? " " : " of " + owner) + noun + filters + zone;
    }

    /** {@code one} if the effect's target reads as one card ("up to 2 of …" reads as one at a time), else {@code many}. */
    private static String verb(EffectData e, String one, String many) {
        return actsOnAll(e) ? many : one;
    }

    /** Whether the effect acts on every match: no count in the target, and none in the value. */
    private static boolean actsOnAll(EffectData e) {
        Target t = e.target();
        if (t == null || t.player() == TargetPlayer.THIS_CARD) return false;
        if (t.cardType() == CardType.LEADER && t.zone() == null) return false;
        int limit = t.max() > 0 ? t.max() : e.value();
        return limit <= 0 || (t.max() <= 0 && VALUE_IS_AMOUNT.contains(e.type()) && limit >= 100);
    }

    private static EffectData withZone(EffectData e, ZoneType zone) {
        Target t = e.target();
        // "Play this card" plays the card itself, wherever it is: no zone to add
        if (t == null || t.zone() != null || t.player() == TargetPlayer.THIS_CARD) return e;
        Target z = new Target(t.player(), zone, t.cardType(), t.max(), t.maxCost(), t.minCost(), t.maxPower(),
                t.minPower(), t.subtype(), t.nameFilter(), t.attribute(), t.colors(), t.excludeName(), t.rested(),
                t.baseCost(), t.basePower(), t.noEffect(), t.maxCostOf(), t.anyOf());
        return new EffectData(e.type(), e.value(), z, e.subtype(), e.condition(), e.duration(), e.keyword(),
                e.choices(), e.conditionValue(), e.requirements());
    }

    private static String noun(Target t, boolean one) {
        return noun(t, one, false);
    }

    /** What kind of card: "Character", "Leader or Character", "card". */
    private static String noun(Target t, boolean one, boolean movesACard) {
        String colors = colors(t.colors());
        String base;
        if (t.cardType() == null) {
            boolean inPlay = t.zone() == null || t.zone() == ZoneType.CHARACTER;
            base = inPlay ? (t.zone() == null && !movesACard ? "Leader or Character" : "Character") : "card";
        } else {
            base = switch (t.cardType()) {
                case CHARACTER -> t.zone() == null || t.zone() == ZoneType.CHARACTER ? "Character" : "Character card";
                case LEADER -> "Leader";
                case EVENT -> "Event";
                case STAGE -> "Stage";
                case DON -> "DON!! card";
                case LEADER_OR_CHARACTER -> movesACard ? "Character" : "Leader or Character";
                case CHARACTER_OR_STAGE -> "Character or Stage";
                case RESTED_DON -> "rested DON!! card";
                case ACTIVE_DON -> "active DON!! card";
            };
        }
        if (!one) base = base.equals("Character or Stage") ? "Characters or Stages" : base + "s";
        if (t.rested()) base = "rested " + base;
        if (!colors.isEmpty()) base = colors + " " + base;
        return base;
    }

    /** The filters after the noun: " with a cost of 3 or less", " with the {X} type", " other than [Y]". */
    static String filters(Target t) {
        List<String> parts = new ArrayList<>();
        if (t.subtype() != null && !t.subtype().isBlank()) {
            parts.add("with the " + braced(t.subtype(), "{", "}") + " type");
        }
        if (t.attribute() != null) parts.add("with the (" + t.attribute() + ") attribute");
        if (t.nameFilter() != null && !t.nameFilter().isBlank()) parts.add("with [" + t.nameFilter() + "] in its name");
        String cost = t.baseCost() ? "a base cost of " : "a cost of ";
        if (t.maxCostOf() != null) parts.add("with " + cost + "up to " + bound(t.maxCostOf()));
        if (t.minCost() > 0 && t.minCost() == t.maxCost()) parts.add("with " + cost + t.minCost());
        else if (t.minCost() > 0 && t.maxCost() > 0) parts.add("with " + cost + t.minCost() + " to " + t.maxCost());
        else if (t.maxCost() > 0) parts.add("with " + cost + t.maxCost() + " or less");
        else if (t.minCost() > 0) parts.add("with " + cost + t.minCost() + " or more");
        String power = t.basePower() ? " base power" : " power";
        if (t.maxPower() == Target.ZERO_OR_LESS) parts.add("with 0" + power + " or less");
        else if (t.maxPower() > 0 && t.maxPower() == t.minPower()) parts.add("with exactly " + t.maxPower() + power);
        else if (t.maxPower() > 0) parts.add("with " + t.maxPower() + power + " or less");
        if (t.minPower() > 0 && t.minPower() != t.maxPower()) parts.add("with " + t.minPower() + power + " or more");
        if (t.noEffect()) parts.add("with no effect");
        if (t.excludeName() != null && !t.excludeName().isBlank()) parts.add("other than [" + t.excludeName() + "]");
        if (t.anyOf() != null && !t.anyOf().isEmpty()) {
            List<String> alts = new ArrayList<>();
            for (Target alt : t.anyOf()) {
                if (alt == null) continue;
                String f = filters(alt).trim();
                String n = alt.cardType() != null || (alt.colors() != null && !alt.colors().isEmpty())
                        ? "a " + noun(alt, true) + (f.isEmpty() ? "" : " " + f) : (f.isEmpty() ? "any card" : "one " + f);
                alts.add(n);
            }
            parts.add("that is " + String.join(" or ", alts));
        }
        return parts.isEmpty() ? "" : " " + String.join(" and ", parts);
    }

    private static String bound(Target.CostBound b) {
        return switch (b) {
            case LIFE -> "the number of your Life cards";
            case OPPONENT_LIFE -> "the number of your opponent's Life cards";
            case DON_FIELD -> "the number of DON!! cards on your field";
            case OPPONENT_DON_FIELD -> "the number of DON!! cards on your opponent's field";
        };
    }

    private static String zoneSuffix(ZoneType zone) {
        if (zone == null || zone == ZoneType.CHARACTER) return "";
        return switch (zone) {
            case HAND -> " in hand";
            case TRASH -> " in the trash";
            case DECK -> " in the deck";
            case LIFE -> " in Life";
            case STAGE -> " in the Stage area";
            case COST -> " in the cost area";
            case DON_DECK -> " in the DON!! deck";
            default -> "";
        };
    }

    /** A zone after "your": "hand", "trash", "Life cards". */
    private static String zoneWord(ZoneType zone) {
        return switch (zone) {
            case HAND -> "hand";
            case TRASH -> "trash";
            case DECK -> "deck";
            case LIFE -> "Life cards";
            case STAGE -> "Stage area";
            case COST -> "cost area";
            case DON_DECK -> "DON!! deck";
            default -> "field";
        };
    }

    private static String zoneName(ZoneType zone) {
        return switch (zone) {
            case LIFE -> "Life cards";
            case TRASH -> "trash";
            case HAND -> "hand";
            default -> "deck";
        };
    }

    // ── Requirements ────────────────────────────────────────────────────────

    /** "you have 2 or less Life cards and your Leader has the {X} type"; empty for none. */
    public static String requirements(List<Requirement> requirements) {
        if (requirements == null || requirements.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (Requirement r : requirements) parts.add(requirement(r));
        return String.join(" and ", parts);
    }

    public static String requirement(Requirement r) {
        String has = switch (r.whose()) {
            case OPPONENT -> "your opponent has ";
            case ALL -> "you and your opponent have a total of ";
            default -> "you have ";
        };
        String your = r.whose() == TargetPlayer.OPPONENT ? "your opponent's" : r.whose() == TargetPlayer.ALL ? "both" : "your";
        return switch (r.kind()) {
            case LIFE -> has + count(r) + " Life " + cards(r);
            case HAND -> has + count(r) + " " + cards(r) + " in hand";
            case TRASH -> has + count(r) + " " + cards(r) + " in the trash";
            case DECK -> has + count(r) + " " + cards(r) + " in the deck";
            case DON -> has + count(r) + " DON!! " + cards(r) + " on the field";
            case CARDS -> {
                Target f = r.filter();
                // Counted in the filter's zone, the Character area if none: no Leader
                String what = f == null ? "Characters" : noun(f, false, true) + filters(f) + zoneSuffix(f.zone());
                if (r.compare() == Compare.EXACTLY && r.value() == 0) yield has.replace("have", "have no")
                        .replace(" has ", " has no ") + what;
                if (r.compare() == Compare.AT_LEAST && r.value() == 1) {
                    // "you have a Character with 7000 power or more"
                    String one = f == null ? "Character" : noun(f, true, true) + filters(f) + zoneSuffix(f.zone());
                    yield has + (one.matches("(?i)[aeiou].*") ? "an " : "a ") + one;
                }
                yield has + count(r) + " " + what;
            }
            case LEADER -> {
                boolean not = r.compare() == Compare.EXACTLY && r.value() == 0
                        || r.compare() == Compare.AT_MOST && r.value() == 0;
                yield your + " Leader " + (not ? "doesn't match: " : "") + leader(r.filter());
            }
            case LEADER_COLORS -> r.compare() == Compare.AT_LEAST && r.value() == 2
                    ? your + " Leader is multicolored" : your + " Leader has " + count(r) + " colors";
            case RESTED -> r.value() == 0 && r.compare() != Compare.AT_LEAST ? "this card is active" : "this card is rested";
            case BATTLED_CHARACTER -> "this card battled an opponent's Character during this turn";
            case TURN -> r.whose() == TargetPlayer.OPPONENT ? "it's your opponent's turn" : "it's your turn";
            case ATTACKER -> {
                boolean not = r.value() == 0 && r.compare() != Compare.AT_LEAST;
                Target f = r.filter();
                String what = f == null ? "any card" : (noun(f, true) + filters(f)).trim();
                yield "the attacker " + (not ? "is not " : "is ") + "a " + what;
            }
            case IF_YOU_DO -> "you did";
            case UNMET -> "(a condition the data can't check, so never)";
        };
    }

    /** "is [Name] or [Other]", "has the {X} type", "has the (Slash) attribute", joined with "and". */
    private static String leader(Target f) {
        if (f == null) return "(anything)";
        List<String> parts = new ArrayList<>();
        if (f.nameFilter() != null && !f.nameFilter().isBlank()) parts.add("is " + braced(f.nameFilter(), "[", "]"));
        if (f.subtype() != null && !f.subtype().isBlank()) parts.add("has the " + braced(f.subtype(), "{", "}") + " type");
        if (f.attribute() != null) parts.add("has the (" + f.attribute() + ") attribute");
        String colors = colors(f.colors());
        if (!colors.isEmpty()) parts.add("is " + colors);
        Target rest = new Target(null, null, null, 0, f.maxCost(), f.minCost(), f.maxPower(), f.minPower(), null, null,
                null, null, f.excludeName(), f.rested(), f.baseCost(), f.basePower(), f.noEffect(), f.maxCostOf(), f.anyOf());
        String others = filters(rest).trim();
        if (!others.isEmpty()) parts.add(others);
        return parts.isEmpty() ? "(anything)" : String.join(" and ", parts);
    }

    private static String count(Requirement r) {
        return switch (r.compare()) {
            case AT_LEAST -> r.value() + " or more";
            case AT_MOST -> r.value() + " or less";
            case EXACTLY -> "exactly " + r.value();
        };
    }

    private static String cards(Requirement r) {
        return r.value() == 1 && r.compare() == Compare.EXACTLY ? "card" : "cards";
    }

    // ── Costs ───────────────────────────────────────────────────────────────

    /** "rest 1 DON!! and rest this card"; empty for none. */
    public static String costs(List<Cost> costs) {
        if (costs == null || costs.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (Cost c : costs) parts.add(cost(c));
        return String.join(" and ", parts);
    }

    public static String cost(Cost c) {
        int n = c.amount;
        String which = c.filter == null ? "" : (noun(c.filter, n <= 1) + filters(c.filter)).trim();
        return switch (c.type) {
            case DON, DON_REST -> "rest " + Math.max(n, 1) + " of your active DON!!";
            case DON_MINUS -> "return " + Math.max(n, 1) + " DON!! from your field to your DON!! deck";
            case TRASH -> "trash " + Math.max(n, 1) + " " + (which.isEmpty() ? (n > 1 ? "cards" : "card") : which)
                    + " from your hand";
            case REVEAL -> "reveal " + Math.max(n, 1) + " " + (which.isEmpty() ? (n > 1 ? "cards" : "card") : which)
                    + " from your hand";
            case TRASH_SELF -> "trash this card";
            case KO_SELF -> "K.O. this card";
            case REST_SELF -> "rest this card";
            case REST_NAMED -> "rest 1 of your " + (which.isEmpty() ? "named cards" : which);
            case REST_CHARACTER -> "rest " + Math.max(n, 1) + " of your Characters";
            case REST_ANY -> "rest " + Math.max(n, 1) + " of your cards";
            case RETURN_SELF -> "return this card to your hand";
            case PLACE_BOTTOM_SELF -> "place this card at the bottom of your deck";
            case LIFE_TO_HAND -> "add " + Math.max(n, 1) + " card" + (n > 1 ? "s" : "") + " from the top of your Life cards to your hand";
            case LIFE_TO_TRASH -> "trash " + Math.max(n, 1) + " card" + (n > 1 ? "s" : "") + " from the top of your Life cards";
            case LIFE_FACE_UP -> "turn " + Math.max(n, 1) + " of your Life cards face-up";
        };
    }

    // ── Words ───────────────────────────────────────────────────────────────

    private static String duration(Duration d) {
        if (d == null) return " during this turn";
        return switch (d) {
            case THIS_BATTLE -> " during this battle";
            case THIS_TURN -> " during this turn";
            case OPPONENTS_NEXT_TURN -> " until the end of your opponent's next turn";
            case WHILE_IN_PLAY -> "";
        };
    }

    private static String whose(TargetPlayer p) {
        if (p == TargetPlayer.OPPONENT) return "your opponent's";
        if (p == TargetPlayer.ALL) return "each player's";
        return "your";
    }

    private static String colors(List<Color> colors) {
        if (colors == null || colors.isEmpty()) return "";
        List<String> names = colors.stream().map(c -> c.name().toLowerCase(Locale.ROOT)).toList();
        return String.join(" and ", names);
    }

    /** "A|B" → "{A} or {B}". */
    private static String braced(String names, String open, String close) {
        List<String> out = new ArrayList<>();
        for (String n : names.split("\\|")) if (!n.isBlank()) out.add(open + n.trim() + close);
        return String.join(" or ", out);
    }

    private static String plural(int n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }

    private static String signed(int n) {
        return n >= 0 ? "+" + n : "−" + (-n);
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
