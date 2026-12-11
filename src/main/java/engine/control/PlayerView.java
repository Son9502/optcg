package engine.control;

import engine.cards.Card;
import engine.core.GameState;
import engine.player.Player;
import engine.zones.Zone;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What one player can see, built fresh for each decision. Own hand in full; for
 * the opponent, only public information: field, Stage, trash, face-up life cards
 * and counts. Neither deck's order is included, not even your own.
 *
 * <p>Known limit until the deep-copy work (#41): the {@link Card} objects in a view
 * are the live cards, and a card's owner leads back to the full {@link Player}.
 * Controllers must not follow those references (controller-layer.md §3).
 *
 * @param hand     the viewer's hand
 * @param self     the viewer's public side
 * @param opponent the opponent's public side
 */
public record PlayerView(List<Card> hand, Side self, Side opponent) {

    public PlayerView {
        hand = List.copyOf(hand);
        Objects.requireNonNull(self, "self");
        Objects.requireNonNull(opponent, "opponent");
    }

    /**
     * One player's information that both players can see.
     *
     * @param faceUpLife life cards turned face up, top first; face-down ones are only counted
     * @param activeDon  active, unattached DON!! in the cost area
     */
    public record Side(String name, Card leader, List<Card> field, Optional<Card> stage, List<Card> trash,
                       int handSize, int deckSize, int lifeCount, List<Card> faceUpLife,
                       int activeDon, int restedDon, int donDeckSize) {
        public Side {
            field = List.copyOf(field);
            trash = List.copyOf(trash);
            faceUpLife = List.copyOf(faceUpLife);
            Objects.requireNonNull(stage, "stage");
        }

        static Side of(Player player) {
            Zone stageZone = player.getStage();
            return new Side(
                    player.getName(),
                    player.getLeader(),
                    player.getField().getCards(),
                    stageZone.isEmpty() ? Optional.empty() : Optional.of(stageZone.getCards().get(0)),
                    player.getTrash().getCards(),
                    player.getHand().size(),
                    player.getDeck().size(),
                    player.getLife().size(),
                    player.getLife().getCards().stream().filter(Card::isFaceUp).toList(),
                    player.getCost().getActive(),
                    player.getCost().getRested(),
                    player.getDonDeck().size());
        }
    }

    /** The view {@code viewer} has of {@code state} right now. */
    public static PlayerView of(GameState state, Player viewer) {
        Player opponent;
        if (viewer == state.getPlayer1())
            opponent = state.getPlayer2();
        else if (viewer == state.getPlayer2())
            opponent = state.getPlayer1();
        else
            throw new IllegalArgumentException("Not a player in this game: " + viewer.getName());
        return new PlayerView(viewer.getHand().getCards(), Side.of(viewer), Side.of(opponent));
    }
}
