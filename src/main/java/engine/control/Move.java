package engine.control;

/**
 * One choice a player can make. Cards are named by their per-game instance id
 * ({@link engine.cards.Card#getInstanceId()}), never by object reference, so a
 * move still means the same thing in a copied game and can be written to a log.
 *
 * <p>Main-phase moves are complete: "attack with X at Y" is one move, so the main
 * phase is one decision with no Cancel. Everything else picks a card, a branch,
 * yes/no, or passes.
 */
public sealed interface Move {

    // Main phase

    /** Play a card from hand. */
    record PlayCard(int card) implements Move {}

    /** Give one active DON!! to the Leader or a Character. */
    record AttachDon(int target) implements Move {}

    /** Attack {@code target} with {@code attacker}. */
    record Attack(int attacker, int target) implements Move {}

    /** Use an [Activate: Main] ability: {@code abilityIndex} indexes {@code card}'s abilities, in card-text order. */
    record ActivateAbility(int card, int abilityIndex) implements Move {}

    /** End the main phase. */
    record EndPhase() implements Move {}

    // Every other decision

    /** Pick one card: a blocker, a counter, a target, a card to pay a cost. */
    record PickCard(int card) implements Move {}

    /** Pick a branch of a "choose one" effect, by index. */
    record PickBranch(int index) implements Move {}

    /** Answer a yes/no question: mulligan, activate a trigger, replace the Stage. */
    record Confirm(boolean yes) implements Move {}

    /** Decline: no blocker, no (more) counters, no more targets. */
    record Pass() implements Move {}
}
