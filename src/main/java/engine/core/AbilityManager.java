package engine.core;

import engine.cards.Card;
import engine.cards.abilities.Ability;
import engine.cards.abilities.Trigger;
import engine.cards.effects.Effect;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.player.Player;

import java.util.List;

/**
 * Dispatches triggered abilities from cards to {@link EffectFactory} for resolution.
 *
 * <p>AbilityManager is the single choke-point between "an event happened" and
 * "effects fire." It is stored on {@link GameState} and set once by the game setup.
 *
 * <p>Dispatch points:
 * <ul>
 *   <li>{@link Trigger#ON_PLAY}               — {@code GameState.playCard()}, after card enters zone</li>
 *   <li>{@link Trigger#WHEN_ATTACKING}         — {@code BattleSystem.declareAttack()}, before attacker rests</li>
 *   <li>{@link Trigger#OPPONENTS_ATTACK}       — {@code BattleSystem.declareAttack()}, the defender's cards, after WHEN_ATTACKING</li>
 *   <li>{@link Trigger#KO_BY_EFFECT}, {@link Trigger#KO_BY_OPPONENT_EFFECT} — {@code GameState.koByEffect()}, after ON_KO</li>
 *   <li>{@link Trigger#LIFE_REMOVED}, {@link Trigger#OPPONENT_LIFE_REMOVED} — {@link #lifeRemoved}, when a card leaves a Life area</li>
 *   <li>Replacement effects ({@code WOULD_BE_…}) — not dispatched: {@link #replaceRemoval} offers them before a removal</li>
 *   <li>{@link Trigger#ON_KO}                  — {@code GameState.trash()}, when card was in CHARACTER zone</li>
 *   <li>{@link Trigger#END_OF_YOUR_TURN}       — {@code TurnManager.advancePhase(END)}, active player's cards</li>
 *   <li>{@link Trigger#END_OF_OPPONENTS_TURN}  — {@code TurnManager.advancePhase(END)}, opponent's cards</li>
 *   <li>{@link Trigger#TRIGGER}               — {@code BattleSystem.resolveTrigger(Player, Card)}, called by {@code Battle} when the life card's owner chooses to activate it; card trashed post-effect</li>
 * </ul>
 *
 * <p>{@link Trigger#KEYWORD} abilities are never dispatched here — they are
 * enforced directly by {@code BattleSystem} and {@code CliController}.
 */
public class AbilityManager {

    private final GameState gameState;
    private java.util.function.BiConsumer<Ability, Card> onFire = (ability, card) -> {};

    public AbilityManager(GameState gameState) {
        this.gameState = gameState;
    }

    /**
     * Calls {@code listener} each time an ability fires, before its effects resolve, and
     * each time a replacement effect is paid: for tests and tools that check which
     * abilities a game actually used. Replaces any earlier listener.
     */
    public void setFireListener(java.util.function.BiConsumer<Ability, Card> listener) {
        this.onFire = java.util.Objects.requireNonNull(listener, "listener");
    }

    // ── Public API ───────────────────────────────────────────────────────────

    /**
     * Fires all abilities on {@code card} whose trigger matches {@code trigger}.
     *
     * <p>Skips KEYWORD abilities, abilities blocked by the once-per-turn gate,
     * abilities whose [DON!! xX] passive requirement is not met, and abilities
     * whose effects are currently negated.
     *
     * @param trigger      the game event that occurred
     * @param card         the card whose abilities are checked
     * @param actingPlayer the player who controls the card (effects target relative to them)
     */
    public void dispatch(Trigger trigger, Card card, Player actingPlayer) {
        if (card == null || trigger == Trigger.KEYWORD) return;
        for (Ability ability : card.getAbilities()) {
            if (ability.getTriggerType() != trigger) continue;
            if (!turnMatches(ability, card)) continue;               // [Your Turn] / [Opponent's Turn]
            if (!ability.canActivate()) continue;                    // once-per-turn gate
            if (!meetsDonRequirement(ability, card)) continue;       // [DON!! xX] passive check
            if (ability.isNegated()) continue;                       // effect negation check
            if (card.getOwner().isOnPlayNegated()) continue;        // on-play negation check
            if (!payIfChosen(ability, card, actingPlayer)) continue; // "you may <cost>:" not paid
            fireAbility(ability, card, actingPlayer);
        }
    }

    /**
     * Fires {@code trigger} for every card on {@code player}'s field and Leader.
     * Used for turn-boundary triggers ({@link Trigger#END_OF_YOUR_TURN},
     * {@link Trigger#END_OF_OPPONENTS_TURN}).
     *
     * <p>Iterates over a snapshot of the field so that abilities that move cards
     * (e.g. TRASH) do not cause {@code ConcurrentModificationException}.
     *
     * @param trigger      the turn-boundary trigger to fire
     * @param player       the player whose cards are checked
     * @param actingPlayer the player whose turn is ending
     */
    public void dispatchAll(Trigger trigger, Player player, Player actingPlayer) {
        for (Card card : List.copyOf(player.getField().getCards())) {
            dispatch(trigger, card, actingPlayer);
        }
        if (player.getLeader() != null) {
            dispatch(trigger, player.getLeader(), actingPlayer);
        }
    }

    /**
     * Fires {@code trigger} for every card {@code player} has in play (Leader, Characters,
     * Stage), each as its owner's: for events that any of their cards can respond to, such as
     * the opponent's attack or a Life card being removed.
     */
    public void dispatchInPlay(Trigger trigger, Player player) {
        for (Card card : ContinuousEffects.inPlay(player)) {
            dispatch(trigger, card, player);
        }
    }

    /**
     * Fires the events a card leaving a Life area sets off: {@link Trigger#LIFE_REMOVED} on
     * both players' cards, and {@link Trigger#OPPONENT_LIFE_REMOVED} on the other player's.
     *
     * @param lifeOwner whose Life card was removed
     */
    public void lifeRemoved(Player lifeOwner) {
        Player other = lifeOwner == gameState.getPlayer1() ? gameState.getPlayer2() : gameState.getPlayer1();
        dispatchInPlay(Trigger.LIFE_REMOVED, lifeOwner);
        if (other != null) {
            dispatchInPlay(Trigger.LIFE_REMOVED, other);
            dispatchInPlay(Trigger.OPPONENT_LIFE_REMOVED, other);
        }
    }

    /**
     * Whether {@code ability} on {@code card} would fire if activated now: not used up this
     * turn, its [DON!! xX] requirement met, and not negated. The same checks as
     * {@link #dispatch}, so the engine never offers an ability that would do nothing.
     * Costs are checked separately ({@link GameState#canAffordActivation}).
     */
    public boolean isUsable(Ability ability, Card card) {
        return ability.canActivate()
                && meetsDonRequirement(ability, card)
                && !ability.isNegated()
                && !card.getOwner().isOnPlayNegated();
    }

    /**
     * Fires one chosen ability, such as the [Activate: Main] a player picked. Unlike
     * {@link #dispatch}, which fires every ability on the card with the trigger, this
     * fires only {@code ability}. Does nothing if it isn't {@linkplain #isUsable usable}.
     */
    public void activate(Ability ability, Card card, Player actingPlayer) {
        if (isUsable(ability, card)) {
            fireAbility(ability, card, actingPlayer);
        }
    }

    // ── Replacement effects ──────────────────────────────────────────────────

    /** Triggers of replacement effects ("If … would be K.O.'d, you may … instead"). */
    private static final java.util.Set<Trigger> REPLACEMENTS = java.util.EnumSet.of(
            Trigger.WOULD_BE_KO, Trigger.WOULD_BE_KO_BY_EFFECT, Trigger.WOULD_BE_KO_BY_OPPONENT_EFFECT,
            Trigger.WOULD_BE_KO_IN_BATTLE, Trigger.WOULD_BE_REMOVED, Trigger.WOULD_BE_REMOVED_BY_OPPONENT,
            Trigger.WOULD_BE_REMOVED_BY_OPPONENT_EFFECT);

    /** Cards whose removal is being replaced right now, so a replacement's cost can't set off another for them. */
    private final java.util.Set<Card> replacing = new java.util.HashSet<>();

    /** Whether a replacement with {@code trigger} covers this removal. */
    static boolean covers(Trigger trigger, boolean ko, boolean battle, boolean byOpponent) {
        return switch (trigger) {
            case WOULD_BE_KO -> ko;
            case WOULD_BE_KO_BY_EFFECT -> ko && !battle;
            case WOULD_BE_KO_BY_OPPONENT_EFFECT -> ko && !battle && byOpponent;
            case WOULD_BE_KO_IN_BATTLE -> ko && battle;
            case WOULD_BE_REMOVED -> true;
            case WOULD_BE_REMOVED_BY_OPPONENT -> byOpponent;
            case WOULD_BE_REMOVED_BY_OPPONENT_EFFECT -> byOpponent && !battle;
            default -> false;
        };
    }

    /**
     * Before {@code card}, a Character on the field, is removed: offers its owner each replacement
     * effect on their cards in play that covers this removal and protects this card, and whose
     * cost they can pay. The first one they accept is paid instead, and the removal doesn't happen.
     *
     * @param ko     a K.O. (in battle or by an effect); otherwise another removal by an effect
     * @param battle K.O.'d in battle
     * @param by     the player whose effect or attack removes it
     * @return true if a replacement was paid, so the card stays
     */
    public boolean replaceRemoval(Card card, boolean ko, boolean battle, Player by) {
        Player owner = card.getOwner();
        if (owner == null || !replacing.add(card)) return false;
        try {
            boolean byOpponent = by != null && by != owner;
            for (Card source : ContinuousEffects.inPlay(owner)) {
                for (Ability ability : source.getAbilities()) {
                    if (!REPLACEMENTS.contains(ability.getTriggerType())) continue;
                    if (!covers(ability.getTriggerType(), ko, battle, byOpponent)) continue;
                    if (!turnMatches(ability, source) || !isUsable(ability, source)) continue;
                    if (!protects(ability, source, card)) continue;
                    if (!gameState.canAffordActivation(owner, ability.getCosts(), source)) continue;
                    if (!gameState.getCostConfirmer().pay(owner, source, ability)) continue;
                    if (!gameState.payActivationCost(owner, ability.getCosts(), source)) continue;
                    onFire.accept(ability, source);
                    if (ability.isOncePerTurn()) ability.markUsed();
                    gameState.refreshContinuous();
                    return true;
                }
            }
            return false;
        } finally {
            replacing.remove(card);
        }
    }

    /** Whether the ability's REPLACE effect covers {@code card}: the source itself, or a card its target matches. */
    private static boolean protects(Ability ability, Card source, Card card) {
        for (EffectData e : ability.getEffects()) {
            if (e.type() != engine.cards.effects.EffectType.REPLACE) continue;
            engine.cards.effects.Target t = e.target();
            if (t == null || t.player() == engine.cards.effects.Target.TargetPlayer.THIS_CARD) return card == source;
            if (e.value() == 1 && card == source) return false; // "other than this Character"
            if (card.getOwner() != source.getOwner()) return false;
            if (t.cardType() == null || t.cardType() == engine.cards.types.CardType.CHARACTER) {
                return card.getData() != null && card.getData().cardType() == engine.cards.types.CardType.CHARACTER
                        && EffectFactory.matches(card, t);
            }
            return EffectFactory.matches(card, t);
        }
        return false;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** [Your Turn] / [Opponent's Turn] on the ability; true when nothing tracks whose turn it is. */
    private boolean turnMatches(Ability ability, Card card) {
        Player active = gameState.getActivePlayer();
        if (active == null || ability.getCondition() == null) return true;
        return switch (ability.getCondition()) {
            case YOUR_TURN -> active == card.getOwner();
            case OPPONENTS_TURN -> active != card.getOwner();
            default -> true;
        };
    }

    /**
     * For an ability that fired on its own: true if it has no cost, or the player can
     * pay, chooses to and pays. A cost the player can't pay skips the ability without
     * asking.
     */
    private boolean payIfChosen(Ability ability, Card card, Player actingPlayer) {
        if (ability.getCosts() == null || ability.getCosts().isEmpty()) return true;
        if (!gameState.canAffordActivation(actingPlayer, ability.getCosts(), card)) return false;
        if (!gameState.getCostConfirmer().pay(actingPlayer, card, ability)) return false;
        return gameState.payActivationCost(actingPlayer, ability.getCosts(), card);
    }

    private void fireAbility(Ability ability, Card card, Player actingPlayer) {
        onFire.accept(ability, card);
        for (EffectData effectData : ability.getEffects()) {
            Effect effect = EffectFactory.build(effectData, card);
            effect.apply(gameState, actingPlayer);
        }
        gameState.refreshContinuous(); // an effect may have switched an always-on condition
        if (ability.isOncePerTurn()) {
            ability.markUsed();
        }
    }

    /**
     * Returns {@code true} if the card satisfies the [DON!! xX] passive requirement.
     * A {@code donRequired} of 0 always passes.
     */
    private boolean meetsDonRequirement(Ability ability, Card card) {
        return ability.getDonRequired() <= 0 || card.countDon() >= ability.getDonRequired();
    }
}
