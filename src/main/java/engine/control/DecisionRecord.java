package engine.control;

import engine.core.Phase;

import java.util.List;

/**
 * One line of the decision log that {@link Decider} keeps: what was asked, of whom,
 * what could be chosen, and what was. The game's seed, the two decks and the
 * {@code chosen} indices in order are enough to replay a game exactly
 * (controller-layer.md §2.5); keeping {@code options} lets a later tool compare a
 * player's choice with the advisor's.
 *
 * @param index   0 for the game's first decision, then 1, 2, …
 * @param turn    the turn number when it was asked (1 for the mulligans)
 * @param phase   the phase when it was asked
 * @param type    the kind of question
 * @param chooser 1 or 2: which player answered
 * @param options the moves that were offered, in order
 * @param chosen  the index of the move picked
 */
public record DecisionRecord(int index, int turn, Phase phase, DecisionType type, int chooser,
                             List<Move> options, int chosen) {

    public DecisionRecord {
        options = List.copyOf(options);
    }

    /** The move that was picked. */
    public Move move() {
        return options.get(chosen);
    }
}
