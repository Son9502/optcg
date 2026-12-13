package engine.setup;

import engine.data.CardDatabase;

import java.util.Objects;

/** The deck a player brings: one of the built-in synthetic decks, or a deck list of real cards. */
public sealed interface DeckChoice {

    /** One of {@link GameFactory#DECK_NAMES}, 0-based. Needs no card data. */
    record BuiltIn(int index) implements DeckChoice {}

    /** A deck list, its card IDs looked up in {@code cards} (the compiled card data). */
    record Listed(DeckList list, CardDatabase cards) implements DeckChoice {
        public Listed {
            Objects.requireNonNull(list, "list");
            Objects.requireNonNull(cards, "cards");
        }
    }
}
