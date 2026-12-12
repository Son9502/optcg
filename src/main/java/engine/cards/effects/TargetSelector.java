package engine.cards.effects;

import engine.cards.Card;
import engine.player.Player;

import java.util.List;

/**
 * Asks a player to pick cards for an effect from a filtered candidate pool:
 * targets, cards found by a deck search, life cards to flip.
 *
 * <p>In a game, {@code engine.core.EffectChoices} asks the chooser through
 * {@code Decider}, one card at a time with a pass option. The default stored on
 * {@link engine.core.GameState}, used when no game engine is running (unit tests),
 * picks the first {@code count} candidates without asking.
 *
 * <p>{@link EffectFactory} only calls it when there is a choice to make:
 * {@code candidates.size() > count}. When every candidate fits, all are taken.
 */
@FunctionalInterface
public interface TargetSelector {
    /**
     * Ask {@code chooser} to choose up to {@code count} cards from {@code candidates}.
     *
     * @param chooser    the player whose effect this is
     * @param candidates pre-filtered list of valid cards (size &gt; count)
     * @param count      the most cards to choose
     * @param prompt     human-readable description of the choice
     * @return the chosen cards; shorter than {@code count} if the player stops early
     */
    List<Card> select(Player chooser, List<Card> candidates, int count, String prompt);
}
