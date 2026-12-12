package engine.setup;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A deck as a list of card IDs, the form decks are stored and shared in: a name, the
 * Leader's card ID and how many copies of each other card. It holds no card data
 * or text; {@link GameFactory} looks each ID up in the compiled card data when a game
 * is built. The format is the JSON that {@link DeckListReader} reads:
 *
 * <pre>{ "name": "Red Luffy", "leaderId": "ST21-001", "cards": { "OP01-016": 4, … } }</pre>
 *
 * @param cards card ID → number of copies, in the order the file lists them
 */
public record DeckList(String name, String leaderId, Map<String, Integer> cards) {

    public DeckList {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(leaderId, "leaderId");
        cards = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(cards, "cards")));
    }

    /** The number of cards in the main deck, not counting the Leader. */
    public int size() {
        return cards.values().stream().mapToInt(Integer::intValue).sum();
    }
}
