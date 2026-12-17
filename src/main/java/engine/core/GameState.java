package engine.core;

import engine.cards.Card;
import engine.cards.abilities.Ability;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
import engine.cards.types.CardType;
import engine.cards.abilities.CostSelector;
import engine.cards.effects.ModalSelector;
import engine.control.DecisionType;
import engine.cards.effects.TargetSelector;
import engine.player.Player;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.zones.Zone;
import engine.zones.ZoneType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class GameState {
    private Player player1;
    private Player player2;

    private boolean gameOver;
    private Player winner;

    private AbilityManager abilityManager;

    public AbilityManager getAbilityManager() {
        return abilityManager;
    }

    public void setAbilityManager(AbilityManager am) {
        this.abilityManager = am;
    }

    /** Default: auto-select first N candidates (deterministic, no player input). */
    private TargetSelector targetSelector = (chooser, candidates, count, prompt) -> candidates.subList(0,
            Math.min(count, candidates.size()));

    public TargetSelector getTargetSelector() {
        return targetSelector;
    }

    public void setTargetSelector(TargetSelector ts) {
        this.targetSelector = ts;
    }

    /** Default: always pick branch 0 (deterministic, no player input). */
    private ModalSelector modalSelector = (chooser, choices, prompt) -> 0;

    public ModalSelector getModalSelector() {
        return modalSelector;
    }

    public void setModalSelector(ModalSelector ms) {
        this.modalSelector = ms;
    }

    /** Default: the first N candidates pay (deterministic, no player input). */
    private CostSelector costSelector = (type, chooser, candidates, count, prompt) -> candidates.subList(0,
            Math.min(count, candidates.size()));

    private engine.cards.abilities.CostConfirmer costConfirmer = (chooser, source, ability) -> true;

    /** Whose turn it is, for [Your Turn] / [Opponent's Turn] always-on effects; set by TurnManager. */
    private Player activePlayer;

    public Player getActivePlayer() {
        return activePlayer;
    }

    public void setActivePlayer(Player player) {
        this.activePlayer = player;
        refreshContinuous();
    }

    /** Reapplies every always-on effect ({@link ContinuousEffects}) from the current state. */
    public void refreshContinuous() {
        ContinuousEffects.refresh(this);
    }

    /** Asks whether to pay the cost of an ability that fired on its own; the default always pays. */
    public engine.cards.abilities.CostConfirmer getCostConfirmer() {
        return costConfirmer;
    }

    public void setCostConfirmer(engine.cards.abilities.CostConfirmer confirmer) {
        this.costConfirmer = confirmer;
    }

    public CostSelector getCostSelector() {
        return costSelector;
    }

    public void setCostSelector(CostSelector cs) {
        this.costSelector = cs;
    }

    /** Seed for every shuffle in this game; recorded so the game can be replayed. */
    private final long seed;
    private final Random random;

    /**
     * Creates a game with a fresh random seed. The seed is still recorded and
     * available from {@link #getSeed()}.
     */
    public GameState(Player player1, Player player2) {
        this(player1, player2, new Random().nextLong());
    }

    /**
     * Creates a game whose shuffles are fully determined by {@code seed}: the same
     * seed and the same decisions produce the same game.
     */
    public GameState(Player player1, Player player2, long seed) {
        this.player1 = player1;
        this.player2 = player2;
        this.gameOver = false;
        this.winner = null;
        this.seed = seed;
        this.random = new Random(seed);
        assignInstanceIds(player1);
        assignInstanceIds(player2);
    }

    // -------------------------------------------------------------------------
    // Card instance ids
    // -------------------------------------------------------------------------

    // Lookup only, never iterated, so its order can't leak into option lists or logs
    private final Map<Integer, Card> cardsByInstanceId = new HashMap<>();
    private int nextInstanceId = 1;

    /**
     * Numbers every card the player starts with, in a fixed order (Leader, deck,
     * DON!! deck, then the other zones as listed), so the same decks always get
     * the same ids whatever the seed. Ids are assigned before any shuffle.
     */
    private void assignInstanceIds(Player player) {
        if (player == null)
            return;
        if (player.getLeader() != null)
            register(player.getLeader());
        for (Zone zone : List.of(player.getDeck(), player.getDonDeck(), player.getHand(), player.getField(),
                player.getStage(), player.getLife(), player.getCost(), player.getTrash())) {
            for (Card card : zone.getCards())
                register(card);
        }
    }

    /** Gives {@code card} the next instance id if it has none, and makes it findable by id. */
    private void register(Card card) {
        if (!card.hasInstanceId())
            card.assignInstanceId(nextInstanceId++);
        else // a card numbered elsewhere: keep new ids above it so none collide
            nextInstanceId = Math.max(nextInstanceId, card.getInstanceId() + 1);
        cardsByInstanceId.putIfAbsent(card.getInstanceId(), card);
    }

    /**
     * The card in this game with the given instance id, or {@code null} if there
     * is none. This is how a {@code Move} is turned back into a card.
     */
    public Card getCardByInstanceId(int instanceId) {
        return cardsByInstanceId.get(instanceId);
    }

    /** The seed this game's shuffles were derived from. */
    public long getSeed() {
        return seed;
    }

    /** The game's single random source. Use this for anything random in a game. */
    public Random getRandom() {
        return random;
    }

    /**
     * Moving the card from one Zone to another
     * 
     * @param card   The card to be moved. This is the card that will be removed
     *               from the origin zone
     *               and added to the target zone.
     * @param origin The zone from which the card will be moved. This is the current
     *               location of the card
     *               before it is moved.
     * @param target The zone to which the card will be moved. This is the new
     *               location of the card after it is moved.
     */
    public void moveCard(Card card, Zone target) {
        register(card); // a card created after the game started gets its id on first entry
        Zone origin = card.getZone();
        boolean fromLife = origin != null && origin.getType() == ZoneType.LIFE && target.getType() != ZoneType.LIFE;
        if (origin != null) {
            origin.remove(card);
            if (origin.getType() == ZoneType.CHARACTER && target.getType() != ZoneType.CHARACTER) {
                card.clearWhileInPlayBuffs();
            }
        }
        target.add(card);
        card.setZone(target);
        refreshContinuous();
        if (fromLife && abilityManager != null) abilityManager.lifeRemoved(card.getOwner());
    }

    /**
     * Moving the card from one Zone to another, but placing it on the bottom of the
     * target zone instead of the top.
     * 
     * @param card   The card to be moved. This is the card that will be removed
     *               from the origin zone and added to the target zone.
     * @param target The zone to which the card will be moved. This is the new
     *               location of the card after it is moved.
     */
    public void moveCardtoBottom(Card card, Zone target) {
        register(card);
        Zone origin = card.getZone();
        if (origin != null) {
            origin.remove(card);
        }
        target.addBottom(card);
        card.setZone(target);
        refreshContinuous();
    }

    /**
     * Draws a card from the top of the deck and adds it to the player's hand.
     * 
     * be drawn from and whose hand will receive the drawn card.
     * 
     * @param player The player who is drawing the card. This is the player whose
     *               deck will
     *               be drawn from and whose hand will receive the drawn card.
     */
    public void draw(Player player) {
        if (player.getDeck().getCards().isEmpty()) {
            System.out.println(player.getName() + " has no more cards to draw.");
            System.out.println((player == player1 ? player2.getName() : player1.getName()) + " wins the game!");
            gameOver = true;
            winner = (player == player1) ? player2 : player1;
            return;
        }
        Card drawnCard = player.getDeck().draw();
        if (drawnCard != null) {
            moveCard(drawnCard, player.getHand());
        }

    }

    /**
     * Draws multiple cards from the top of the deck and adds them to the player's
     * hand.
     * 
     * @param player The player who is drawing the cards. This is the player whose
     *               deck will be drawn from and whose hand will receive the drawn
     *               cards.
     * @param count  The number of cards to draw.
     */
    public void draw(Player player, int count) {
        for (int i = 0; i < count; i++) {
            draw(player);
            if (gameOver) {
                break; // Stop drawing if the game is over
            }
        }
    }

    /**
     * Shuffles the player's deck. This method will randomize the order of the cards
     * in the player's deck.
     *
     * @param player The player whose deck will be shuffled. This is the player
     *               whose deck will be randomized.
     */
    public void shuffle(Player player) {
        player.getDeck().shuffle(random);
    }

    /**
     * Draws a card from the top of the don deck and adds it to the player's hand.
     * 
     * @param player The player who is drawing the Don cards. This is the player
     *               whose Don deck will be drawn from and whose hand will receive
     *               the drawn cards.
     * @param count  The number of Don cards to draw.
     */
    public void drawDon(Player player, int count) {
        for (int i = 0; i < count; i++) {
            if (player.getDonDeck().getCards().isEmpty()) {
                System.out.println(player.getName() + " has no more Don cards to draw.");
                break;
            }
            DonCard drawnCard = player.getDonDeck().drawDon();
            if (drawnCard != null) {
                moveCard(drawnCard, player.getCost());
            }
        }
    }

    /**
     * Trashes a card. This method will move the specified card to the trash zone.
     * 
     * @param player The player who is trashing the card. This is the player whose
     *               trash zone will receive the trashed card.
     * @param card   The card to be trashed. The card will be removed from its
     *               current
     *               zone
     *               and added to the trash zone.
     */
    /**
     * K.O.s {@code card} by an effect of {@code byPlayer}: it's trashed ({@link #trash}, which fires
     * [On K.O.]), then "when this Character is K.O.'d by an effect" fires, and "by your opponent's
     * effect" when {@code byPlayer} isn't its owner. A card not on the field is only trashed.
     */
    public void koByEffect(Card card, Player byPlayer) {
        Player owner = card.getOwner();
        boolean wasOnField = card.getZone() != null && card.getZone().getType() == ZoneType.CHARACTER;
        if (wasOnField && abilityManager != null && abilityManager.replaceRemoval(card, true, false, byPlayer)) return;
        trash(owner, card);
        if (!wasOnField || abilityManager == null) return;
        abilityManager.dispatch(Trigger.KO_BY_EFFECT, card, owner);
        if (byPlayer != null && byPlayer != owner) abilityManager.dispatch(Trigger.KO_BY_OPPONENT_EFFECT, card, owner);
    }

    /**
     * Takes a Character off the field by an effect of {@code byPlayer} that isn't a K.O. (return to
     * hand, place in the deck, trash), unless a replacement effect applies instead. A card that
     * isn't on the field is just moved.
     */
    public void removeByEffect(Card card, Player byPlayer, Runnable removal) {
        boolean onField = card.getZone() != null && card.getZone().getType() == ZoneType.CHARACTER;
        if (onField && abilityManager != null && abilityManager.replaceRemoval(card, false, false, byPlayer)) return;
        removal.run();
    }

    public void trash(Player player, Card card) {
        boolean wasOnField = card.getZone() != null
                && card.getZone().getType() == ZoneType.CHARACTER;
        moveCard(card, player.getTrash());
        if (wasOnField && abilityManager != null) {
            abilityManager.dispatch(Trigger.ON_KO, card, player);
            card.detachDonCards(); // Detach any Dons from the card as it leaves the field
        }
    }

    /**
     * Play a card from the hand to the appropriate zone based on its type.
     * This method will move the specified card from the hand to the field, stage,
     * or trash zone depending on its type.
     * 
     * @param card The card to be played. The card must be in the player's hand
     *             and
     *             will be moved to the appropriate zone based on its type.
     */
    public void playCard(Player player, Card card) {
        if (!player.getHand().getCards().contains(card)) {
            System.out.println(player.getName() + " cannot play " + card.getData().name()
                    + " because it is not in their hand.");
            return;
        }
        // Pay the Don cost before moving the card (use effective cost to respect
        // COST_MODIFY)
        int cardCost = card.getEffectiveCost();
        if (cardCost > 0) {
            Cost cost = new Cost();
            cost.type = Cost.CostType.DON;
            cost.amount = cardCost;
            if (!payCost(player, cost)) {
                return;
            }
        }
        // Determine the target zone based on the card type
        Zone targetZone;
        switch (card.getData().cardType()) {
            case CHARACTER:
                if (player.getField().getCards().size() >= 5) {
                    System.out.println("Field is full (5/5). " + card.getData().name() + " cannot be played.");
                    return;
                }
                targetZone = player.getField();
                card.setSummonSick(true); // played this turn; Rush is checked when it attacks
                break;
            case EVENT:
                targetZone = player.getTrash();
                break;
            case STAGE:
                if (!player.getStage().isEmpty()) {
                    System.out.println("Stage zone is occupied. " + card.getData().name() + " cannot be played.");
                    return;
                }
                targetZone = player.getStage();
                break;
            default:
                System.out.println("Unknown card type for " + card.getData().name());
                return;
        }
        moveCard(card, targetZone);
        if (abilityManager != null) {
            // An Event's effect is its [Main]; other cards have [On Play]
            Trigger played = card.getData().cardType() == CardType.EVENT ? Trigger.MAIN : Trigger.ON_PLAY;
            abilityManager.dispatch(played, card, player);
        }
        card.flipFaceUp(); // Cards are played face-up by default
    }

    /**
     * Plays a card for free (no cost payment). Used by effect-driven plays such as
     * PLAY_CARD effects. Follows the same zone-routing and ON_PLAY dispatch as
     * {@link #playCard}, but skips cost payment and the hand-membership check
     * (the caller's {@code resolveTargets} already located the card).
     *
     * @param player The player playing the card.
     * @param card   The card to play.
     */
    public void playCardFree(Player player, Card card) {
        if (card.getData() == null || card.getData().cardType() == null)
            return;
        // A card already in play can't be played again (an effect playing its own source would loop)
        ZoneType from = card.getZone() == null ? null : card.getZone().getType();
        if (from == ZoneType.CHARACTER || from == ZoneType.STAGE)
            return;
        Zone targetZone;
        switch (card.getData().cardType()) {
            case CHARACTER:
                if (player.getField().getCards().size() >= 5)
                    return;
                targetZone = player.getField();
                card.setSummonSick(true); // played this turn; Rush is checked when it attacks
                break;
            case EVENT:
                targetZone = player.getTrash();
                break;
            case STAGE:
                if (!player.getStage().isEmpty())
                    return;
                targetZone = player.getStage();
                break;
            default:
                return;
        }
        moveCard(card, targetZone);
        if (abilityManager != null) {
            // An Event's effect is its [Main]; other cards have [On Play]
            Trigger played = card.getData().cardType() == CardType.EVENT ? Trigger.MAIN : Trigger.ON_PLAY;
            abilityManager.dispatch(played, card, player);
        }
        card.flipFaceUp(); // Cards are played face-up by default
    }

    /**
     * Pay the cost to play a card. This method will check if the player has enough
     * resources to pay the cost of the card and, if so, will move the appropriate
     * number of cards from the hand to the cost zone and decrease the player's
     * active
     * Don count accordingly. If the player does not have enough resources to pay
     * the cost,
     * it will print a message indicating that the cost cannot be paid.
     * 
     * @param cost The cost to be paid, typically represented as an integer value.
     *             The method will check if the player has enough resources to pay
     *             this cost
     *             and will handle the payment process accordingly.
     * 
     * @return true if the cost was successfully paid, false otherwise.
     */
    public boolean payCost(Player player, Cost cost) {
        if (cost.type != Cost.CostType.DON) {
            System.out.println("Unsupported cost type: " + cost.type);
            return false;
        }
        List<DonCard> available = new ArrayList<>();
        for (Card c : player.getCost().getCards()) {
            if (c instanceof DonCard don && !don.isRested() && !don.isAttached()) {
                available.add(don);
            }
        }
        if (available.size() < cost.amount) {
            System.out.println(player.getName() + " cannot afford this card (needs " + cost.amount
                    + " Don, has " + available.size() + " available).");
            return false;
        }
        for (int i = 0; i < cost.amount; i++) {
            available.get(i).rest();
        }
        return true;
    }

    /**
     * Returns true if the player can currently afford the given activation cost
     * without modifying any game state. Used to filter the activate-ability menu.
     *
     * @param player     the player who would pay
     * @param cost       the cost to check (null = compound cost, not yet supported
     *                   → false)
     * @param sourceCard the card bearing the ability (needed for SELF-type costs)
     */
    public boolean canAffordActivation(Player player, List<Cost> costs, Card sourceCard) {

        if (costs == null || costs.isEmpty())
            return true;
        int donToRest = 0;
        for (Cost cost : costs) {
            if (!canAffordSingleCost(player, cost, sourceCard)) {
                return false;
            }
            if (cost.type == Cost.CostType.DON || cost.type == Cost.CostType.DON_REST) {
                donToRest += Math.max(0, cost.amount);
            }
        }
        return activeDonInCostZone(player) >= donToRest;
    }

    /**
     * Returns true if the player can afford a single cost without modifying any
     * game state. Used for checking individual costs within a compound cost.
     *
     * @param player     the player who would pay
     * @param cost       the cost to check
     * @param sourceCard the card bearing the ability (needed for SELF-type costs)
     * @return true if the player can afford the cost, false otherwise
     */
    public boolean canAffordSingleCost(Player player, Cost cost, Card sourceCard) {
        return switch (cost.type) {
            case DON, DON_REST -> activeDonInCostZone(player) >= cost.amount;
            case DON_MINUS -> player.getCost().getCards().stream()
                    .filter(c -> c instanceof DonCard).count() >= cost.amount;
            case TRASH, REVEAL -> payingHandCards(player, cost, sourceCard).size() >= cost.amount;
            case TRASH_SELF, RETURN_SELF, PLACE_BOTTOM_SELF -> true;
            case KO_SELF -> sourceCard != null && sourceCard.getZone() != null
                    && sourceCard.getZone().getType() == ZoneType.CHARACTER;
            case REST_SELF -> sourceCard != null && !sourceCard.isRested();
            case REST_NAMED, REST_CHARACTER, REST_ANY ->
                player.getField().getCards().stream().anyMatch(c -> !c.isRested());
            case LIFE_TO_HAND, LIFE_TO_TRASH -> player.getLife().size() >= cost.amount;
            case LIFE_FACE_UP -> player.getLife().size() >= cost.amount
                    && player.getLife().getCards().subList(0, cost.amount).stream().noneMatch(Card::isFaceUp);
        };
    }

    /**
     * Pays the activation cost of an [Activate:Main] ability. Mutates game state.
     * Call {@link #canAffordActivation} first to guard.
     *
     * @param player     the player paying
     * @param cost       the cost to pay (null = compound cost, not supported →
     *                   false)
     * @param sourceCard the card bearing the ability (needed for SELF-type costs)
     * @return true if cost was paid successfully
     */
    public boolean payActivationCost(Player player, List<Cost> costs, Card sourceCard) {
        if (!canAffordActivation(player, costs, sourceCard))
            return false;
        for (Cost cost : costs) {
            switch (cost.type) {
                case DON, DON_REST -> restActiveDonInCostZone(player, cost.amount);

                case DON_MINUS -> {
                    int returned = 0;
                    List<Card> toReturn = new ArrayList<>();
                    for (Card c : player.getCost().getCards()) {
                        if (returned >= cost.amount)
                            break;
                        if (c instanceof DonCard) {
                            toReturn.add(c);
                            returned++;
                        }
                    }
                    toReturn.forEach(c -> moveCard(c, player.getDonDeck()));
                }
                case TRASH -> {
                    for (Card c : costCards(DecisionType.COST_TRASH, player, payingHandCards(player, cost, sourceCard),
                            cost.amount, "Pay the cost: choose a card from your hand to trash"))
                        trash(player, c);
                }
                case REVEAL -> {
                    List<Card> shown = costCards(DecisionType.COST_REVEAL, player, payingHandCards(player, cost, sourceCard),
                            cost.amount, "Pay the cost: choose a card from your hand to reveal");
                    // Revealed cards are shown to both players and stay in the hand
                    System.out.println(player.getName() + " reveals " + String.join(", ",
                            shown.stream().map(c -> c.getData() != null ? c.getData().name() : "a card").toList()));
                }
                case TRASH_SELF, KO_SELF -> trash(player, sourceCard); // trash() fires [On K.O.] for a Character
                case REST_SELF -> sourceCard.rest();
                case REST_NAMED, REST_CHARACTER, REST_ANY -> {
                    List<Card> active = player.getField().getCards().stream().filter(c -> !c.isRested()).toList();
                    for (Card c : costCards(DecisionType.COST_REST, player, active, cost.amount,
                            "Pay the cost: choose a Character to rest"))
                        c.rest();
                }
                case RETURN_SELF -> moveCard(sourceCard, player.getHand());
                case PLACE_BOTTOM_SELF -> moveCardtoBottom(sourceCard, player.getDeck());
                case LIFE_TO_HAND -> {
                    List<Card> life = new ArrayList<>(player.getLife().getCards());
                    for (int i = 0; i < cost.amount && i < life.size(); i++)
                        moveCard(life.get(i), player.getHand());
                }
                case LIFE_TO_TRASH -> {
                    List<Card> life = new ArrayList<>(player.getLife().getCards());
                    for (int i = 0; i < cost.amount && i < life.size(); i++)
                        moveCard(life.get(i), player.getTrash());
                }
                // Index 0 is the top of the Life area.
                case LIFE_FACE_UP -> player.getLife().getCards().subList(0, cost.amount).forEach(Card::flipFaceUp);
            }
        }
        return true;
    }

    // ── Activation cost helpers ──────────────────────────────────────────────

    /** The hand cards that can pay a TRASH or REVEAL: those matching its filter, never the source itself. */
    private List<Card> payingHandCards(Player player, Cost cost, Card sourceCard) {
        List<Card> out = new ArrayList<>();
        for (Card c : player.getHand().getCards()) {
            if (c == sourceCard) continue;
            if (cost.filter == null || engine.cards.effects.EffectFactory.matches(c, cost.filter)) out.add(c);
        }
        return out;
    }

    /** The cards that pay a cost of {@code count}: asked of {@code player} only when there's a choice. */
    private List<Card> costCards(DecisionType type, Player player, List<Card> candidates, int count, String prompt) {
        if (candidates.size() <= count) return candidates;
        List<Card> chosen = costSelector.select(type, player, candidates, count, prompt);
        if (chosen.size() != count || !candidates.containsAll(chosen))
            throw new IllegalStateException("A cost needs " + count + " of the offered cards, got " + chosen.size());
        return chosen;
    }

    private int activeDonInCostZone(Player player) {
        int count = 0;
        for (Card c : player.getCost().getCards())
            if (c instanceof DonCard don && !don.isRested() && !don.isAttached())
                count++;
        return count;
    }

    private void restActiveDonInCostZone(Player player, int amount) {
        int rested = 0;
        for (Card c : player.getCost().getCards()) {
            if (rested >= amount)
                break;
            if (c instanceof DonCard don && !don.isRested() && !don.isAttached()) {
                don.rest();
                rested++;
            }
        }
    }

    /**
     * Attach a Don card to a target card. This method will check if the specified
     * Don card
     * is in the cost zone and is not already rested, and if the target card is
     * valid for attachment
     * (e.g., a Character card). If the conditions are met, it will attach the Don
     * card to the
     * target card and remove it from the cost zone.
     * If the conditions are not met, it will print a message
     * indicating that the Don card cannot be attached.
     * 
     * @param card    The target card to which the Don card will be attached. This
     *                is typically
     *                a Character card that can have Don cards attached to it.
     * @param donCard The Don card to be attached. This card must be in the cost
     *                zone and not rested.
     * @return true if the Don card was successfully attached, false otherwise.
     */
    public void attachDon(Card card, DonCard don) {
        card.attachDonCard(don);
        don.setAttached(true);
        refreshContinuous();
    }

    /**
     * Detach a Don card from a target card. This method will check if the specified
     * target card has any attached Don cards and if the player has enough resources
     * to pay the cost of detaching the Don card. If the conditions are met,
     * it will detach the Don card from the target card and move it to the cost zone
     * If the conditions are not met, it will print a message indicating that the
     * Don
     * card cannot be detached.
     * 
     * @param card The target card from which the Don card will be detached.
     *             This is typically a Character card that has Don cards attached
     *             to it.
     */
    public void detachDon(Card card) {
        DonCard don = card.detachDonCard();
        if (don != null) {
            don.setAttached(false);
        }
        refreshContinuous();
    }

    /**
     * Detach all Don cards from a target card. This method will check if the
     * specified
     * target card has any attached Don cards and if the player has enough resources
     * to pay the cost of detaching the Don cards. If the conditions are met,
     * it will detach all Don cards from the target card and move them to the cost
     * zone
     * If the conditions are not met, it will print a message indicating that the
     * Don
     * cards cannot be detached.
     * 
     * @param card The target card from which all Don cards will be detached. This
     *             is typically a Character card that has multiple Don cards
     *             attached to it.
     */
    public void detachDonCards(Card card) {
        int attachedDons = card.getAttachedDons().size();
        for (int i = 0; i < attachedDons; i++) {
            detachDon(card);
        }
    }

    /**
     * Gain a life point. This method will increase the player's life points by one
     * and move a card from the hand to the life zone.
     * 
     * and who will move a card from their hand to their life zone.
     * 
     * @param card The card to be moved from the hand to the life zone.
     * 
     */
    public void addLife(Player player, Card card) {
        moveCard(card, player.getLife());
    }

    /**
     * Lose a life point. This method will decrease the player's life points by one
     * and move a card from the life zone to the hand.
     * If the player has no more life points,
     * it will print a message indicating that the player has been defeated.
     * 
     * @return The card that was moved from the life zone to the hand, or null if
     *         the player has no more life points.
     */
    public Card removeLife(Player player) {
        if (player.getLife().isEmpty()) {
            System.out.println(player.getName() + " has no more life points and has been defeated.");
            System.out.println((player == player1 ? player2.getName() : player1.getName()) + " wins the game!");
            gameOver = true;
            winner = (player == player1) ? player2 : player1;
            return null;
        }
        Card cardToRemove = player.getLife().draw(); // draw() clears its zone, so moveCard can't tell it was Life
        moveCard(cardToRemove, player.getHand());
        Leader leader = player.getLeader();
        if (leader != null)
            leader.takeLife();
        if (abilityManager != null) abilityManager.lifeRemoved(player);
        return cardToRemove;
    }

    /**
     * Lose a life point with BANISH — the life card goes to trash instead of hand.
     * Game-over logic is identical to removeLife().
     */
    public void banishLife(Player player) {
        if (player.getLife().isEmpty()) {
            gameOver = true;
            winner = (player == player1) ? player2 : player1;
            return;
        }
        Card cardToRemove = player.getLife().draw();
        moveCard(cardToRemove, player.getTrash());
        Leader leader = player.getLeader();
        if (leader != null)
            leader.takeLife();
        if (abilityManager != null) abilityManager.lifeRemoved(player);
    }

    /**
     * Refresh the Dons card in the cost area by refreshing them.
     * 
     */
    public void refreshDon(Player player) {
        for (Card don : player.getCost().getCards()) {
            don.activate();
        }
    }

    /**
     * Activating the Character hands at the start of a turn and also returning the
     * Don cards attached back to the cost area(just deattaching them)
     * If the target card has no attached
     * Don cards, it will simply be activated if necessary.
     */
    public void refreshField(Player player) {
        for (Card card : player.getField().getCards()) {
            card.setSummonSick(false); // Clear summon sickness at the start of each new turn
            card.clearPowerBoosts(); // Clear end-of-turn power modifications
            card.clearCostModifiers(); // Clear end-of-turn cost modifications
            card.clearGrantedKeywords(); // Clear temporarily granted keywords

            for (Ability ability : card.getAbilities())
                ability.resetTurn(); // Reset once-per-turn gate
            if (card.isRested()) {
                card.activate();
            } else {
                detachDonCards(card);
            }
        }
    }

    /**
     * Refresh the leader at the start of a turn by activating it if it is rested,
     * or
     * detaching all attached Don cards if it is already active. The leader is a
     * special card that can have Don cards attached to it, and this method ensures
     * that
     * it is properly refreshed at the start of each turn. If the leader is rested,
     * it will be activated. If the leader is already active, all attached Don cards
     * will be detached and returned to the cost area. If the leader has no attached
     * Don cards, it will simply be activated if necessary.
     * 
     * @param player The player whose leader will be refreshed. This is the player
     *               whose leader card will be checked and refreshed at the start of
     *               their turn.
     */
    public void refreshLeader(Player player) {
        Leader leader = player.getLeader();
        if (leader == null)
            return;
        leader.clearPowerBoosts(); // Clear end-of-turn power modifications
        leader.clearCostModifiers(); // Clear end-of-turn cost modifications
        for (Ability ability : leader.getAbilities())
            ability.resetTurn(); // Reset once-per-turn gate
        if (leader.isRested()) {
            leader.activate();
        }
        detachDonCards(leader);
    }

    public void resolveBattle(Card attacker, Card defender) {
        // Implement battle resolution logic (e.g., compare power, apply effects)
    }

    public int playCounter(Player player, Card counterCard, Card targetCard) {
        // Implement counter play logic (e.g., check if counter can be played, apply
        // effects)
        // For now, this is a placeholder that simply returns 0 as the counter boost
        // value.
        // The actual implementation will depend on the specific mechanics of counter
        // cards and their effects, which will be developed once we have the card
        // effects system in place.
        return 0; // Placeholder return value
    }

    /**
     * Flip a card in the player's life zone at the specified index. This method
     * will
     * check if the player has any life points and if the specified index is valid.
     * If the conditions are met, it will flip the card at the specified index in
     * the
     * life zone. If the player has no more life points, it will print a message
     * indicating there are no more cards to flip.
     * 
     * @param player The player whose life card will be flipped.
     * @param index  The index of the life card to flip.
     */
    public void flipLife(Player player, int index) {
        if (player.getLife().isEmpty()) {
            System.out.println(player.getName() + " has no more life points and has been defeated.");
        }
        Card cardToFlip = player.getLife().getCards().get(index);
        cardToFlip.flip();
    }

    /**
     * Get the list of visible cards in the player's life zone. This method will
     * return a list of cards in the player's life zone that are currently face-up.
     * If the player has no life points, it will return an empty list.
     * 
     * @param owner The player whose life cards will be checked for visibility. This
     *              is the player whose life zone will be accessed to retrieve the
     *              list of visible cards.
     * @return A list of cards in the player's life zone that are currently face-up.
     *         If the player has no life points, it will return an empty list.
     */
    public List<Card> getVisibleLifeCards(Player owner) {
        List<Card> visibleCards = new ArrayList<>();
        for (Card card : owner.getLife().getCards()) {
            if (card.isFaceUp()) {
                visibleCards.add(card);
            }
        }
        return visibleCards;
    }

    public boolean isGameOver() {
        return gameOver;
    }

    public Player getWinner() {
        return winner;
    }

    public Player getPlayer1() {
        return player1;
    }

    public Player getPlayer2() {
        return player2;
    }

    /** The other player in this game. */
    public Player getOpponent(Player player) {
        if (player == player1) return player2;
        if (player == player2) return player1;
        throw new IllegalArgumentException(player.getName() + " isn't a player in this game");
    }
}
