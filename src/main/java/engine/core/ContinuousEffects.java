package engine.core;

import engine.cards.Card;
import engine.cards.abilities.Ability;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Requirement;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.types.CardType;
import engine.player.Player;
import engine.zones.ZoneType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Always-on effects: abilities with no trigger that hold while their card is in play, such
 * as "[Opponent's Turn] This Character gains +2000 power", "[DON!! x2] This Character gains
 * [Rush]" or "Your Leader gains [Double Attack]", and "give this card in your hand -3 cost",
 * which holds while the card is in its owner's hand.
 *
 * <p>{@link #refresh} clears every card's always-on power, cost and keywords and applies them
 * again from the current state, so an effect ends as soon as its condition stops holding: no
 * effect has to be undone. {@code GameState} calls it whenever a card moves or is given DON!!,
 * and before anything reads power, cost or keywords to decide: each decision, each battle's
 * power and each phase.
 *
 * <p>An ability applies when it's {@link Trigger#PASSIVE}, not negated, its [DON!! xN] is met,
 * its [Your Turn] / [Opponent's Turn] matches whose turn it is, and each effect's own
 * condition holds. Only power, keyword and cost effects are always-on; other effects on a
 * passive ability ("when a card is removed …", "would be K.O.'d … instead") fire on events and
 * aren't applied here. An always-on effect takes every card that matches its target, not a
 * chosen few: there's no one to choose.
 */
public final class ContinuousEffects {

    private ContinuousEffects() {}

    /** Effect types that hold continuously; the rest of a passive ability fires on events. */
    private static final Set<EffectType> ALWAYS_ON = EnumSet.of(
            EffectType.POWER_BOOST, EffectType.POWER_REDUCE, EffectType.GRANT_KEYWORD, EffectType.COST_MODIFY,
            EffectType.SET_BASE_POWER);

    /**
     * Whether {@link #refresh} applies this effect of a passive ability: a power, keyword or
     * cost effect, and in the hand only to the card itself ("give this card in your hand -3 cost").
     */
    public static boolean appliesAlways(EffectData e) {
        if (e == null || !ALWAYS_ON.contains(e.type())) return false;
        Target t = e.target();
        return t == null || t.zone() != ZoneType.HAND || t.player() == Target.TargetPlayer.THIS_CARD;
    }

    /**
     * Whether the engine acts on this effect of a passive ability: always-on effects, a battle
     * K.O. protection ({@link #protectedInBattle}) and "cannot be played by effects"
     * ({@link #cannotBePlayedByEffects}).
     */
    public static boolean handled(EffectData e) {
        return appliesAlways(e) || isBattleProtection(e) || isPlayRestriction(e);
    }

    /**
     * The PREVENT_KO subtype for "cannot be K.O.'d in battle [by …]". The compiler writes a passive
     * PREVENT_KO for other protections too ("cannot be K.O.'d by effects"), which the engine doesn't
     * act on yet, so only one marked this way protects in battle.
     */
    public static final String IN_BATTLE = "IN_BATTLE";

    static boolean isBattleProtection(EffectData e) {
        return e != null && e.type() == EffectType.PREVENT_KO && IN_BATTLE.equals(e.subtype());
    }

    /** The restriction subtype for "this card in your hand cannot be played by effects". */
    public static final String NOT_PLAYED_BY_EFFECTS = "NOT_PLAYED_BY_EFFECTS";

    static boolean isPlayRestriction(EffectData e) {
        return e != null && e.type() == EffectType.RESTRICT && NOT_PLAYED_BY_EFFECTS.equals(e.subtype());
    }

    /**
     * Whether a passive "cannot be K.O.'d in battle" covers {@code defender} against {@code attacker}.
     * The passive is a PREVENT_KO with subtype {@value #IN_BATTLE} on one of the defender's owner's
     * cards in play; its target says
     * which cards it covers (this card if left out), and an {@code ATTACKER} requirement says which
     * attackers it holds against ("by (Slash) attribute cards"). Its other requirements, its
     * [DON!! xN] and its turn are checked as for any always-on effect.
     */
    public static boolean protectedInBattle(GameState gs, Card defender, Card attacker) {
        Player owner = defender == null ? null : defender.getOwner();
        if (owner == null) return false;
        for (Card source : inPlay(owner)) {
            for (Ability ability : source.getAbilities()) {
                if (!applies(ability, gs, owner, source, false)) continue;
                for (EffectData e : ability.getEffects()) {
                    if (!isBattleProtection(e)) continue;
                    if (!Requirement.allHold(e.requirements(), gs, owner, source, attacker)) continue;
                    if (targets(gs, owner, source, e, false).contains(defender)) return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether "this card in your hand cannot be played by effects" holds for {@code card}: it's in
     * its owner's hand and has a passive RESTRICT {@value #NOT_PLAYED_BY_EFFECTS} whose requirements hold.
     */
    public static boolean cannotBePlayedByEffects(GameState gs, Card card) {
        if (card == null || card.getZone() == null || card.getZone().getType() != ZoneType.HAND) return false;
        Player owner = card.getOwner();
        for (Ability ability : card.getAbilities()) {
            if (!applies(ability, gs, owner, card, true)) continue;
            for (EffectData e : ability.getEffects()) {
                if (isPlayRestriction(e) && EffectFactory.conditionHolds(e, gs, owner, card)) return true;
            }
        }
        return false;
    }

    /** A passive ability that is on: not negated, its [DON!! xN] met, its turn matching. */
    private static boolean applies(Ability ability, GameState gs, Player owner, Card source, boolean inHand) {
        if (ability.getTriggerType() != Trigger.PASSIVE || ability.isNegated()) return false;
        if (ability.getDonRequired() > 0 && (inHand || source.countDon() < ability.getDonRequired())) return false;
        return turnMatches(ability.getCondition(), gs, owner);
    }

    /** Clears and reapplies every always-on effect in the game. */
    public static void refresh(GameState gs) {
        List<Player> players = new ArrayList<>(2);
        if (gs.getPlayer1() != null) players.add(gs.getPlayer1());
        if (gs.getPlayer2() != null) players.add(gs.getPlayer2());
        for (Player p : players) {
            inPlay(p).forEach(Card::clearContinuous);
            p.getHand().getCards().forEach(Card::clearContinuous);
        }
        for (Player p : players) {
            for (Card source : inPlay(p)) applyAbilities(gs, p, source, false);
            for (Card source : p.getHand().getCards()) applyAbilities(gs, p, source, true);
        }
    }

    /** A player's Leader, Characters and Stage. */
    static List<Card> inPlay(Player p) {
        List<Card> cards = new ArrayList<>();
        if (p.getLeader() != null) cards.add(p.getLeader());
        cards.addAll(p.getField().getCards());
        cards.addAll(p.getStage().getCards());
        return cards;
    }

    private static void applyAbilities(GameState gs, Player owner, Card source, boolean inHand) {
        for (Ability ability : source.getAbilities()) {
            if (!applies(ability, gs, owner, source, inHand)) continue;
            for (EffectData e : ability.getEffects()) {
                if (!appliesAlways(e)) continue;
                if (!EffectFactory.conditionHolds(e, gs, owner, source)) continue; // its turn too
                for (Card target : targets(gs, owner, source, e, inHand)) apply(e, target);
            }
        }
    }

    /** An ability's [Your Turn] or [Opponent's Turn]; an effect's are among its requirements. */
    private static boolean turnMatches(Condition c, GameState gs, Player owner) {
        if (c == Condition.YOUR_TURN) return gs.getActivePlayer() == owner;
        if (c == Condition.OPPONENTS_TURN) return gs.getActivePlayer() != null && gs.getActivePlayer() != owner;
        return true;
    }

    private static List<Card> targets(GameState gs, Player owner, Card source, EffectData e, boolean inHand) {
        Target t = e.target();
        // "this card in your hand" holds only there; "this Character" only in play
        boolean handOnly = t != null && t.zone() == ZoneType.HAND;
        if (handOnly != inHand) return List.of();
        if (t == null || t.player() == Target.TargetPlayer.THIS_CARD) return List.of(source);
        Player opponent = owner == gs.getPlayer1() ? gs.getPlayer2() : gs.getPlayer1();
        List<Player> whose = switch (t.player() == null ? Target.TargetPlayer.SELF : t.player()) {
            case OPPONENT -> List.of(opponent);
            case ALL -> List.of(owner, opponent);
            default -> List.of(owner);
        };
        List<Card> out = new ArrayList<>();
        for (Player p : whose) {
            if (p == null) continue;
            if (t.zone() == null && t.cardType() != CardType.CHARACTER && p.getLeader() != null
                    && EffectFactory.matches(p.getLeader(), t)) {
                out.add(p.getLeader());
            }
            List<Card> zone = t.zone() == ZoneType.STAGE ? p.getStage().getCards() : p.getField().getCards();
            for (Card c : zone) if (EffectFactory.matches(c, t)) out.add(c);
        }
        return out;
    }

    private static void apply(EffectData e, Card target) {
        switch (e.type()) {
            case POWER_BOOST -> target.addContinuousPower(e.value());
            case POWER_REDUCE -> target.addContinuousPower(-e.value());
            case COST_MODIFY -> target.addContinuousCost(e.value());
            case SET_BASE_POWER -> target.setContinuousBasePower(e.value());
            case GRANT_KEYWORD -> { if (e.keyword() != null) target.addContinuousKeyword(e.keyword()); }
            default -> { }
        }
    }
}
