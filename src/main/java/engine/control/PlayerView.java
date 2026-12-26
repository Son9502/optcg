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
 * @param offered  cards the decision being asked offers that the viewer may see but no zone
 *                 above shows, such as the cards a search revealed from the deck
 */
public record PlayerView(List<Card> hand, Side self, Side opponent, List<Card> offered) {

    public PlayerView {
        hand = List.copyOf(hand);
        Objects.requireNonNull(self, "self");
        Objects.requireNonNull(opponent, "opponent");
        offered = List.copyOf(offered);
    }

    /** A view with no offered cards. */
    public PlayerView(List<Card> hand, Side self, Side opponent) {
        this(hand, self, opponent, List.of());
    }

    /**
     * Whether {@code viewer} may see what {@code card} is when it's offered to them: not a
     * face-down Life card, and not a card in the other player's hand. Choice labels and card
     * details both follow this rule.
     */
    public static boolean canSee(Card card, Player viewer) {
        Zone zone = card.getZone();
        engine.zones.ZoneType type = zone == null ? null : zone.getType();
        if (type == engine.zones.ZoneType.LIFE && !card.isFaceUp()) return false;
        return !(type == engine.zones.ZoneType.HAND && card.getOwner() != null && card.getOwner() != viewer);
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

    /**
     * The view {@code decision}'s chooser has of {@code state}, with the cards its options
     * name that they {@linkplain #canSee may see}, so they can read a card before choosing it.
     */
    public static PlayerView of(GameState state, Decision decision) {
        PlayerView base = of(state, decision.chooser());
        java.util.Set<Card> shown = new java.util.HashSet<>(base.hand());
        for (Side side : List.of(base.self(), base.opponent())) {
            if (side.leader() != null) shown.add(side.leader());
            shown.addAll(side.field());
            side.stage().ifPresent(shown::add);
            shown.addAll(side.trash());
            shown.addAll(side.faceUpLife());
        }
        java.util.List<Card> offered = new java.util.ArrayList<>();
        for (Option o : decision.options()) {
            for (int id : cards(o.move())) {
                Card c = state.getCardByInstanceId(id);
                if (c != null && !shown.contains(c) && !offered.contains(c) && canSee(c, decision.chooser())) offered.add(c);
            }
        }
        return new PlayerView(base.hand(), base.self(), base.opponent(), offered);
    }

    /** The instance ids of the cards a move names. */
    private static List<Integer> cards(Move move) {
        return switch (move) {
            case Move.PlayCard m -> List.of(m.card());
            case Move.AttachDon m -> List.of(m.target());
            case Move.Attack m -> List.of(m.attacker(), m.target());
            case Move.ActivateAbility m -> List.of(m.card());
            case Move.PickCard m -> List.of(m.card());
            default -> List.of();
        };
    }
}
