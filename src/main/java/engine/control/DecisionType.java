package engine.control;

/**
 * The kinds of question the engine asks a player. Numbers refer to the decision
 * points in documentation/planning/controller-layer.md §1.
 */
public enum DecisionType {
    /** Keep or redraw the opening hand (#1). */
    MULLIGAN,
    /** The active player's next main-phase move: play, attach DON!!, attack, activate or end (#2–4, #8, #9, #12). */
    MAIN_ACTION,
    /** Pick a blocker, or pass (#5). */
    BLOCK,
    /** Play one counter, or pass; asked again after each counter (#6). */
    COUNTER,
    /** Activate a revealed life card's [Trigger] or not (#7). */
    TRIGGER,
    /** Which Character to trash to make room on a full field (#10). */
    REPLACE_CHARACTER,
    /** Replace the current Stage or not (#11). */
    REPLACE_STAGE,
    /** One target for an effect; "up to N" asks this N times, with pass to stop (#13). */
    EFFECT_TARGET,
    /** Which branch of a "choose one" effect (#14). */
    MODAL,
    /** Which hand card pays a trash cost. */
    COST_TRASH,
    /** Which card pays a rest cost. */
    COST_REST,
    /** Which hand card pays a reveal cost. */
    COST_REVEAL,
    PAY_COST
}
