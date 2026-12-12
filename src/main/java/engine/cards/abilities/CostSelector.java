package engine.cards.abilities;

import engine.cards.Card;
import engine.control.DecisionType;
import engine.player.Player;

import java.util.List;

/**
 * Asks a player which cards pay part of an activation cost: which hand cards to
 * trash ({@link DecisionType#COST_TRASH}) or which Characters to rest
 * ({@link DecisionType#COST_REST}). Unlike effect targets, a cost can't be
 * declined: exactly {@code count} cards are chosen.
 *
 * <p>In a game, {@code engine.core.EffectChoices} asks through {@code Decider}. The
 * default stored on {@link engine.core.GameState}, used when no game engine is
 * running (unit tests), picks the first {@code count} candidates.
 *
 * <p>{@code GameState.payActivationCost} only calls it when
 * {@code candidates.size() > count}; otherwise every candidate pays.
 */
@FunctionalInterface
public interface CostSelector {
    /**
     * @param type       {@code COST_TRASH} or {@code COST_REST}
     * @param chooser    the player paying
     * @param candidates the cards that could pay (size &gt; count)
     * @param count      how many must pay
     * @param prompt     human-readable description of the choice
     * @return exactly {@code count} cards from {@code candidates}
     */
    List<Card> select(DecisionType type, Player chooser, List<Card> candidates, int count, String prompt);
}
