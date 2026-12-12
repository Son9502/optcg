package engine.control;

import java.util.Random;

/**
 * Picks uniformly among the offered options with its own seeded {@link Random}.
 * The easiest AI, and the player for whole-game tests: with the game's seed and
 * each controller's seed fixed, a game plays out the same way every time.
 *
 * <p>Like every controller it holds no rules: anything it can pick is legal,
 * because the engine only offers legal moves.
 */
public final class RandomController implements PlayerController {

    private final Random random;

    public RandomController(long seed) {
        this.random = new Random(seed);
    }

    @Override
    public int choose(Decision decision, PlayerView view) {
        return random.nextInt(decision.options().size());
    }
}
