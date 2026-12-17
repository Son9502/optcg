package engine.core;

import engine.cards.Card;
import engine.cards.abilities.Ability;
import engine.cards.abilities.Condition;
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
            if (ability.getTriggerType() != Trigger.PASSIVE || ability.isNegated()) continue;
            if (ability.getDonRequired() > 0 && (inHand || source.countDon() < ability.getDonRequired())) continue;
            if (!turnMatches(ability.getCondition(), gs, owner)) continue;
            for (EffectData e : ability.getEffects()) {
                if (!appliesAlways(e)) continue;
                if (!turnMatches(e.condition(), gs, owner)) continue;
                if (!EffectFactory.conditionHolds(e, gs, owner, source)) continue;
                for (Card target : targets(gs, owner, source, e, inHand)) apply(e, target);
            }
        }
    }

    /** [Your Turn] and [Opponent's Turn]; any other condition is checked with the effect. */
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
