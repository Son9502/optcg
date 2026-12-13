package engine.cards.abilities;

import engine.cards.Card;
import engine.player.Player;

import java.util.List;

/**
 * Asks a player whether to pay the cost of an ability that fired on its own, such as
 * an Event's {@code [Main]} with "you may rest 3 DON!!:" or an {@code [On Play]} with
 * a cost. Paying is the player's choice: declining skips the ability. The engine only
 * asks when the cost can be paid.
 *
 * <p>Activated abilities ({@code [Activate: Main]}) don't use this: choosing to
 * activate one is already choosing to pay.
 *
 * <p>In a game, {@code engine.core.EffectChoices} asks through {@code Decider}. The
 * default stored on {@link engine.core.GameState}, used when no game engine is running
 * (unit tests), always pays.
 */
@FunctionalInterface
public interface CostConfirmer {
    /**
     * @param chooser the player who would pay
     * @param source  the card whose ability it is
     * @param ability the ability, for its trigger and costs
     * @return whether to pay and resolve the ability
     */
    boolean pay(Player chooser, Card source, Ability ability);
}
