package engine.cards.abilities;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import engine.cards.Card;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.Target;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.types.Attribute;
import engine.core.GameState;
import engine.player.Player;
import engine.zones.Zone;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One thing that must be true for an effect to happen: "if you have 2 or less Life cards",
 * "if your Leader has the {X} type", "if you have 3 or more Characters with 5000 power or more".
 * An effect's requirements must all hold.
 *
 * <p>Every requirement counts something and compares the count: {@code whose} cards, {@code compare}
 * against {@code value}. Kinds that are true or false count 1 or 0 (the Leader matches, this card
 * is rested, it's your turn), so "is" is {@code AT_LEAST 1} and "is not" is {@code EXACTLY 0}.
 * Leaving out {@code compare} and {@code value} means "at least 1".
 *
 * @param kind    what is counted
 * @param whose   whose cards: SELF (yours, the default), OPPONENT, or ALL (both players' added up)
 * @param compare how the count is compared with {@code value}
 * @param value   the number to compare with
 * @param filter  for CARDS and LEADER, which cards count. Its {@code zone} is where CARDS counts
 *                (the Character area if left out). Its {@code nameFilter} is a whole name, or names
 *                joined with {@code |} for any of them, unlike an effect target's, which is part of a name
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Requirement(
        @JsonProperty("kind")    Kind kind,
        @JsonProperty("whose")   TargetPlayer whose,
        @JsonProperty("compare") Compare compare,
        @JsonProperty("value")   int value,
        @JsonProperty("filter")  Target filter) {

    public enum Kind {
        LIFE,              // Life cards
        HAND,              // cards in hand
        TRASH,             // cards in trash
        DECK,              // cards in deck
        DON,               // DON!! cards on the field: active, rested and given
        CARDS,             // cards matching the filter, in the filter's zone (Characters by default)
        LEADER,            // 1 if the Leader matches the filter
        LEADER_COLORS,     // how many colors the Leader has (2 or more: multicolored)
        RESTED,            // 1 if this card is rested
        BATTLED_CHARACTER, // 1 if this card battled an opponent's Character this turn
        TURN,              // 1 if it's whose turn
        ATTACKER,          // 1 if the attacker in the battle being checked matches the filter; 0 outside
                           // a battle check (only "cannot be K.O.'d in battle by …" passes one)
        IF_YOU_DO,         // "if you do": always 1 for now, since effects resolve in order
        UNMET              // a condition the data names without its subject (no Leader name, an
                           // unknown attribute): never holds, as before requirements
    }

    public enum Compare { AT_LEAST, AT_MOST, EXACTLY }

    public Requirement {
        if (kind == null) throw new IllegalArgumentException("a requirement needs a kind");
        if (whose == null) whose = TargetPlayer.SELF;
        if (whose == TargetPlayer.THIS_CARD) throw new IllegalArgumentException("whose is SELF, OPPONENT or ALL");
        if (compare == null) {
            compare = Compare.AT_LEAST;
            if (value == 0) value = 1;
        }
    }

    public static Requirement of(Kind kind, TargetPlayer whose, Compare compare, int value) {
        return new Requirement(kind, whose, compare, value, null);
    }

    // ── Checking ────────────────────────────────────────────────────────────

    /** Whether every requirement holds for {@code source}, the player who controls {@code sourceCard}. */
    public static boolean allHold(List<Requirement> requirements, GameState gs, Player source, Card sourceCard) {
        return allHold(requirements, gs, source, sourceCard, null);
    }

    /** As {@link #allHold(List, GameState, Player, Card)}, during a battle that {@code attacker} is attacking in. */
    public static boolean allHold(List<Requirement> requirements, GameState gs, Player source, Card sourceCard,
                                  Card attacker) {
        if (requirements == null) return true;
        for (Requirement r : requirements) if (!r.holds(gs, source, sourceCard, attacker)) return false;
        return true;
    }

    public boolean holds(GameState gs, Player source, Card sourceCard) {
        return holds(gs, source, sourceCard, null);
    }

    public boolean holds(GameState gs, Player source, Card sourceCard, Card attacker) {
        if (kind == Kind.UNMET) return false;
        int count = kind == Kind.ATTACKER
                ? (attacker != null && matches(attacker) ? 1 : 0)
                : count(gs, source, sourceCard);
        return switch (compare) {
            case AT_LEAST -> count >= value;
            case AT_MOST -> count <= value;
            case EXACTLY -> count == value;
        };
    }

    private int count(GameState gs, Player source, Card sourceCard) {
        switch (kind) {
            case RESTED: return sourceCard != null && sourceCard.isRested() ? 1 : 0;
            case BATTLED_CHARACTER: return sourceCard != null && sourceCard.battledCharacterThisTurn() ? 1 : 0;
            case IF_YOU_DO: return 1;
            case TURN: {
                Player active = gs.getActivePlayer();
                return switch (whose) {
                    case OPPONENT -> active != null && active != source ? 1 : 0;
                    case ALL -> 1;
                    default -> active == source ? 1 : 0;
                };
            }
            default: break;
        }
        int total = 0;
        for (Player p : players(gs, source)) if (p != null) total += countFor(p);
        return total;
    }

    private List<Player> players(GameState gs, Player source) {
        Player opponent = gs.getPlayer1() == source ? gs.getPlayer2() : gs.getPlayer1();
        return switch (whose) {
            case OPPONENT -> Arrays.asList(opponent);
            case ALL -> Arrays.asList(source, opponent);
            default -> Arrays.asList(source);
        };
    }

    private int countFor(Player p) {
        return switch (kind) {
            case LIFE -> p.getLife().size();
            case HAND -> p.getHand().size();
            case TRASH -> p.getTrash().size();
            case DECK -> p.getDeck().size();
            case DON -> p.getCost().getTotalCount();
            case CARDS -> (int) zone(p).getCards().stream().filter(this::matches).count();
            case LEADER -> p.getLeader() != null && matches(p.getLeader()) ? 1 : 0;
            case LEADER_COLORS -> p.getLeader() == null || p.getLeader().getData() == null
                    || p.getLeader().getData().colors() == null ? 0 : p.getLeader().getData().colors().size();
            default -> 0;
        };
    }

    private Zone zone(Player p) {
        if (filter == null || filter.zone() == null) return p.getField();
        return switch (filter.zone()) {
            case HAND -> p.getHand();
            case DECK -> p.getDeck();
            case LIFE -> p.getLife();
            case TRASH -> p.getTrash();
            case STAGE -> p.getStage();
            case COST -> p.getCost();
            default -> p.getField();
        };
    }

    /** The filter's checks, with its name as a whole name (or any of several). */
    private boolean matches(Card card) {
        if (filter == null) return true;
        String names = filter.nameFilter();
        if (names != null && !names.isBlank() && (card.getData() == null
                || Arrays.stream(names.split("\\|")).noneMatch(n -> card.getData().name().equalsIgnoreCase(n.trim())))) {
            return false;
        }
        Target t = filter;
        Target rest = new Target(t.player(), t.zone(), t.cardType(), t.max(), t.maxCost(), t.minCost(), t.maxPower(),
                t.minPower(), t.subtype(), null, t.attribute(), t.colors(), t.excludeName(), t.rested(),
                t.baseCost(), t.basePower(), t.noEffect(), t.maxCostOf(), t.anyOf());
        return EffectFactory.matches(card, rest);
    }

    // ── From the old condition fields ───────────────────────────────────────

    /**
     * The requirements a compiled {@link Condition} meant, with its {@code conditionValue}
     * (−N "N or less", +N "N or more") and, for names, types and attributes, the effect's
     * {@code subtype}. Empty when the condition is always true where effects are checked
     * (none, [Once Per Turn], a Leader type or attribute left blank).
     */
    public static List<Requirement> fromCondition(Condition c, int conditionValue, String subtype) {
        if (c == null) return List.of();
        TargetPlayer you = TargetPlayer.SELF, them = TargetPlayer.OPPONENT;
        boolean blank = subtype == null || subtype.isBlank();
        List<Requirement> out = new ArrayList<>();
        switch (c) {
            case YOUR_TURN -> out.add(of(Kind.TURN, you, Compare.AT_LEAST, 1));
            case OPPONENTS_TURN -> out.add(of(Kind.TURN, them, Compare.AT_LEAST, 1));
            case ONCE_PER_TURN -> { } // the ability's, not the effect's
            case IF_YOU_DO -> out.add(of(Kind.IF_YOU_DO, you, Compare.AT_LEAST, 1));
            case IF_RESTED -> out.add(of(Kind.RESTED, you, Compare.AT_LEAST, 1));
            case IF_BATTLED_CHARACTER -> out.add(of(Kind.BATTLED_CHARACTER, you, Compare.AT_LEAST, 1));

            case IF_LIFE_COUNT -> out.add(threshold(Kind.LIFE, you, conditionValue));
            case IF_HAND_COUNT -> out.add(threshold(Kind.HAND, you, conditionValue));
            case IF_DON_COUNT -> out.add(threshold(Kind.DON, you, conditionValue));
            case IF_TRASH_COUNT -> out.add(threshold(Kind.TRASH, you, conditionValue));
            case IF_DECK_COUNT -> out.add(threshold(Kind.DECK, you, conditionValue));
            case IF_CHARACTER_COUNT -> out.add(cards(you, conditionValue, characters(false)));
            case IF_RESTED_CHARACTER_COUNT -> out.add(cards(you, conditionValue, characters(true)));
            case IF_OPPONENT_LIFE_COUNT -> out.add(threshold(Kind.LIFE, them, conditionValue));
            case IF_OPPONENT_HAND_COUNT -> out.add(threshold(Kind.HAND, them, conditionValue));
            case IF_OPPONENT_DON_COUNT -> out.add(threshold(Kind.DON, them, conditionValue));
            case IF_OPPONENT_CHARACTER_COUNT -> out.add(cards(them, conditionValue, characters(false)));
            case IF_OPPONENT_RESTED_CHARACTER_COUNT -> out.add(cards(them, conditionValue, characters(true)));

            case IF_LEADER_NAME -> out.add(blank ? unmet() : leader(you, filter(null, subtype, null)));
            case IF_LEADER_TYPE -> { if (!blank) out.add(leader(you, filter(subtype, null, null))); }
            case IF_LEADER_ATTRIBUTE -> { if (!blank) out.add(attribute(you, subtype)); }
            case IF_OPPONENT_ATTRIBUTE -> out.add(blank ? unmet() : attribute(them, subtype));
            case IF_LEADER_MULTICOLORED -> out.add(of(Kind.LEADER_COLORS, you, Compare.AT_LEAST, 2));

            // "a Character with …": at least one on the field
            case IF_FIELD_CHARACTER_TYPE -> { if (!blank) out.add(any(you, filter(subtype, null, null))); }
            case IF_FIELD_CHARACTER_POWER -> out.add(any(you, power(conditionValue, null, false)));
            case IF_OPPONENT_FIELD_CHARACTER_POWER -> out.add(any(them, power(conditionValue, null, false)));
            case IF_FIELD_CHARACTER_COST -> out.add(any(you, cost(conditionValue)));
            case IF_OPPONENT_FIELD_CHARACTER_COST -> out.add(any(them, cost(conditionValue)));
            case IF_FIELD_CHARACTER_NAME -> out.add(blank ? unmet() : any(you, power(conditionValue, subtype, false)));
            case IF_FIELD_CHARACTER_NAME_RESTED -> out.add(blank ? unmet() : any(you, power(0, subtype, true)));
            // "there is no [Name] Character": on either field
            case IF_NOT_FIELD_CHARACTER_NAME -> { if (!blank) out.add(new Requirement(Kind.CARDS, TargetPlayer.ALL,
                    Compare.EXACTLY, 0, filter(null, subtype, null))); }
            // "N or more Characters with a cost of C or more": value N, subtype C
            case IF_FIELD_CHARACTER_COST_COUNT -> out.add(new Requirement(Kind.CARDS, you, Compare.AT_LEAST,
                    conditionValue, minCost(subtype)));
        }
        return List.copyOf(out);
    }

    /** −N is "N or less"; anything else "N or more" (0 or more: always true, as before). */
    private static Requirement threshold(Kind kind, TargetPlayer whose, int v) {
        return v < 0 ? of(kind, whose, Compare.AT_MOST, -v) : of(kind, whose, Compare.AT_LEAST, v);
    }

    private static Requirement cards(TargetPlayer whose, int v, Target filter) {
        Requirement r = threshold(Kind.CARDS, whose, v);
        return new Requirement(Kind.CARDS, whose, r.compare(), r.value(), filter);
    }

    private static Requirement any(TargetPlayer whose, Target filter) {
        return new Requirement(Kind.CARDS, whose, Compare.AT_LEAST, 1, filter);
    }

    private static Requirement leader(TargetPlayer whose, Target filter) {
        return new Requirement(Kind.LEADER, whose, Compare.AT_LEAST, 1, filter);
    }

    private static Requirement unmet() {
        return of(Kind.UNMET, TargetPlayer.SELF, Compare.AT_LEAST, 1);
    }

    private static Requirement attribute(TargetPlayer whose, String name) {
        for (Attribute a : Attribute.values()) {
            if (a.name().equalsIgnoreCase(name.trim())) return leader(whose, filter(null, null, a));
        }
        return unmet();
    }

    /** Only rested Characters; null (no filter) counts the whole Character area. */
    private static Target characters(boolean rested) {
        return rested ? new Target(null, null, null, 0, 0, 0, 0, 0, null, null, null, null, null,
                true, false, false, false) : null;
    }

    private static Target filter(String type, String names, Attribute attribute) {
        return new Target(null, null, null, 0, 0, 0, 0, 0, type, names, attribute, null);
    }

    /** Base power {@code v} or more (0 or less: any), with names and rested if given. */
    private static Target power(int v, String names, boolean rested) {
        return new Target(null, null, null, 0, 0, 0, 0, Math.max(v, 0), null, names, null, null, null,
                rested, false, true, false);
    }

    /** The cost after changes: −N "N or less", +N "N or more". */
    private static Target cost(int v) {
        return new Target(null, null, null, 0, v < 0 ? -v : 0, Math.max(v, 0), 0, 0, null, null, null, null);
    }

    private static Target minCost(String subtype) {
        int c = 0;
        try { if (subtype != null && !subtype.isBlank()) c = Integer.parseInt(subtype.trim()); }
        catch (NumberFormatException ignored) { }
        return new Target(null, null, null, 0, 0, Math.max(c, 0), 0, 0, null, null, null, null);
    }
}
