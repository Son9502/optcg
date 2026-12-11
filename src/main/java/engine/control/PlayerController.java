package engine.control;

/**
 * Anything that can play: the terminal player, a scripted test, a random player,
 * the AI. The engine asks every question through this one method.
 *
 * <p>Rules for implementations (controller-layer.md §3):
 * <ul>
 *   <li>Contain no rules logic: pick from the options given, never build moves.</li>
 *   <li>Decide from the {@link PlayerView} only, never from {@code GameState}.</li>
 * </ul>
 */
@FunctionalInterface
public interface PlayerController {
    /**
     * Picks one option.
     *
     * @return an index into {@code decision.options()}
     */
    int choose(Decision decision, PlayerView view);
}
