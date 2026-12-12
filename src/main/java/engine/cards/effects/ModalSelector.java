package engine.cards.effects;

import engine.player.Player;

import java.util.List;

/**
 * Asks a player which branch of a "choose one" ({@code MODAL}) effect to resolve.
 *
 * <p>In a game, {@code engine.core.EffectChoices} asks the chooser through
 * {@code Decider}. The default stored on {@link engine.core.GameState}, used when no
 * game engine is running (unit tests), always picks branch 0.
 */
@FunctionalInterface
public interface ModalSelector {
    /**
     * Ask {@code chooser} to choose one branch.
     *
     * @param chooser the player whose effect this is
     * @param choices the branches (each branch is a list of effects)
     * @param prompt  human-readable description of the choice
     * @return the 0-based index of the chosen branch
     */
    int select(Player chooser, List<List<EffectData>> choices, String prompt);
}
