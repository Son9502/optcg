package engine.cards;

import engine.zones.Zone;
import engine.zones.ZoneType;
import engine.player.Player;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

import engine.cards.abilities.Ability;
import engine.cards.abilities.Trigger;
import engine.cards.keywords.Keyword;

public class Card {
    protected String card_id;
    protected CardData data;
    protected Player owner;
    protected Player controller;
    protected Zone zone;
    protected boolean rested;
    protected boolean summonSick;
    protected List<DonCard> attachedDons;
    protected List<Ability> abilities;
    protected int bonusPower;
    protected int bonusCost;
    protected int bonusBattlePower;
    protected int bonusPowerOpponentTurn; // cleared at end of each turn on the OTHER player's cards
    protected int bonusCostOpponentTurn;
    protected int bonusPowerWhileInPlay; // never cleared
    protected int bonusCostWhileInPlay; // never cleared
    private boolean faceUp;
    protected List<Keyword> grantedKeywords;
    // Always-on effects ([Your Turn] +2000 power, "gains [Rush]", "-3 cost in your hand"):
    // recomputed from scratch by ContinuousEffects whenever the game changes, never added to.
    protected int continuousPower;
    protected int continuousCost;
    protected final List<Keyword> continuousKeywords = new ArrayList<>();
    // "Base power becomes N": -1 when unset. The turn-long one clears with the turn's power boosts,
    // the other at the end of the opponent's next turn, and the always-on one is recomputed.
    protected int basePowerThisTurn = -1;
    protected int basePowerOpponentTurn = -1;
    protected int continuousBasePower = -1;
    // Turn-long battle facts and restrictions, cleared at the end of every turn
    private boolean battledCharacter;
    private int noAttackOnCharactersUpToBaseCost = -1;

    /** {@link #getInstanceId()} before the card has joined a game. */
    public static final int UNASSIGNED_INSTANCE_ID = -1;

    /**
     * Unique within one game, unlike {@link #card_id} (the set number, shared by every copy).
     * Assigned by {@code GameState}; moves and the decision log name cards by it.
     */
    private int instanceId = UNASSIGNED_INSTANCE_ID;

    public Card(String card_id, CardData data, Player owner) {
        this(card_id, data, owner, null);
    }

    public Card(String card_id, CardData data, Player owner, Zone zone) {
        this.card_id = card_id;
        this.data = data;
        this.owner = owner;
        this.controller = owner;
        this.zone = zone;
        this.rested = false;
        this.summonSick = false;
        this.attachedDons = new ArrayList<DonCard>();
        this.abilities = new ArrayList<Ability>();
        this.bonusPower = 0;
        this.bonusCost = 0;
        this.bonusPowerOpponentTurn = 0;
        this.bonusCostOpponentTurn = 0;
        this.bonusPowerWhileInPlay = 0;
        this.bonusCostWhileInPlay = 0;
        this.grantedKeywords = new ArrayList<>();
        this.faceUp = false; // Cards are face-down by default until played or flipped face-up
    }

    // Accessor methods
    public String getCardId() {
        return card_id;
    }

    /**
     * This card's id within its game, or {@link #UNASSIGNED_INSTANCE_ID} if it
     * hasn't joined one. Not the set number: see {@link #getCardId()}.
     */
    public int getInstanceId() {
        return instanceId;
    }

    public boolean hasInstanceId() {
        return instanceId != UNASSIGNED_INSTANCE_ID;
    }

    /**
     * Gives the card its per-game id. Called by {@code GameState} only, once: an
     * id never changes, so a logged move keeps naming the same card.
     *
     * @throws IllegalStateException    if the card already has an id
     * @throws IllegalArgumentException if {@code id} is not positive
     */
    public void assignInstanceId(int id) {
        if (hasInstanceId())
            throw new IllegalStateException(card_id + " already has instance id " + instanceId);
        if (id <= 0)
            throw new IllegalArgumentException("instance id must be positive, was " + id);
        this.instanceId = id;
    }

    public CardData getData() {
        return data;
    }

    public Player getOwner() {
        return owner;
    }

    public Player getController() {
        return controller;
    }

    public Zone getZone() {
        return zone;
    }

    public boolean isRested() {
        return rested;
    }

    public boolean isFaceUp() {
        return faceUp;
    }

    public void flipFaceUp() {
        this.faceUp = true;
    }

    public void flipFaceDown() {
        this.faceUp = false;
    }

    /**
     * Flips the card face-up or face-down.
     */
    public void flip() {
        this.faceUp = !this.faceUp;
    }

    /**
     * Returns true if this card was played this turn and cannot yet attack.
     * Cleared automatically during the REFRESH phase of the next turn.
     * Note: the Rush keyword bypasses this flag (not yet implemented).
     */
    public boolean isSummonSick() {
        return summonSick;
    }

    public void setSummonSick(boolean summonSick) {
        this.summonSick = summonSick;
    }

    public List<DonCard> getAttachedDons() {
        return Collections.unmodifiableList(attachedDons);
    }

    public List<Ability> getAbilities() {
        return Collections.unmodifiableList(abilities);
    }

    public void addAbility(Ability ability) {
        abilities.add(ability);
    }

    public void addAbilities(List<Ability> newAbilities) {
        abilities.addAll(newAbilities);
    }

    /**
     * Returns true if this card has a KEYWORD ability matching {@code k}, or was
     * granted it temporarily.
     */
    public boolean hasKeyword(Keyword k) {
        return grantedKeywords.contains(k) || continuousKeywords.contains(k)
                || abilities.stream()
                        .anyMatch(a -> a.getTriggerType() == Trigger.KEYWORD && k == a.getKeyword() && !a.isNegated());
    }

    /**
     * Temporarily grants a keyword to this card (cleared each turn via
     * clearGrantedKeywords).
     */
    public void grantKeyword(Keyword k) {
        if (!grantedKeywords.contains(k)) {
            grantedKeywords.add(k);
        }
    }

    /**
     * Removes all temporarily granted keywords. Permanent keywords (in abilities)
     * are unaffected.
     */
    public void clearGrantedKeywords() {
        grantedKeywords.clear();
    }

    // Mutator methods
    public void setZone(Zone zone) {
        this.zone = zone;
    }

    public void setController(Player controller) {
        this.controller = controller;
    }

    public boolean canPlay() {
        // Implement logic to determine if the card can be played
        return true;
    }

    /**
     * Rest this card. This is used for cards that can be rested, such as monsters.
     * Resting a card typically means it cannot be used until it is activated again.
     */
    public void rest() {
        this.rested = true;
    }

    /**
     * Activate this card. This is used for cards that can be activated, such as
     * monsters. Activating a card typically means it can be used until it is rested
     * again.
     */
    public void activate() {
        this.rested = false;
    }

    /**
     * Attach a Don card to this card. This is used for cards that can have Don
     * cards attached to them, such as monsters.
     * 
     * @param don The Don card to attach to this card.
     */
    public void attachDonCard(DonCard don) {
        attachedDons.add(don);
    }

    /**
     * Detach a Don card from this card.
     */
    public DonCard detachDonCard() {
        if (attachedDons.isEmpty()) {
            System.out.println("No Don cards to detach from " + card_id);
            return null;
        }
        DonCard don = attachedDons.remove(attachedDons.size() - 1);
        don.rest(); // Rest the Don card as it is detached
        return don;
    }

    /**
     * Detach all Don cards from this card.
     */
    public void detachDonCards() {
        if (attachedDons.isEmpty()) {
            return; // normal: most cards leave the field with no DON!! attached
        }
        for (DonCard don : attachedDons) {
            don.rest(); // Rest the Don card as it is detached
        }
        attachedDons.clear();
    }

    /**
     * Get the base power of this card, which is defined in its CardData. This does
     * not include any power boosts from attached Don cards. For the total power
     * including attached Don cards, use getTotalPower() instead.
     * 
     * @return The base power of this card.
     */
    public int getBasePower() {
        if (basePowerThisTurn >= 0) return basePowerThisTurn;
        if (basePowerOpponentTurn >= 0) return basePowerOpponentTurn;
        if (continuousBasePower >= 0) return continuousBasePower;
        return data.power();
    }

    /** "Base power becomes N" until the end of the turn, or of the opponent's next turn. */
    public void setBasePower(int n, boolean untilOpponentsNextTurn) {
        if (untilOpponentsNextTurn) basePowerOpponentTurn = n;
        else basePowerThisTurn = n;
    }

    /** Whether this card battled an opponent's Character during this turn. */
    public boolean battledCharacterThisTurn() { return battledCharacter; }

    public void markBattledCharacter() { battledCharacter = true; }

    /** "Cannot attack your opponent's Characters with a base cost of N or less during this turn". */
    public void forbidAttackOnCharactersUpToBaseCost(int n) {
        noAttackOnCharactersUpToBaseCost = Math.max(noAttackOnCharactersUpToBaseCost, n);
    }

    /** Whether a restriction this turn stops this card attacking {@code target}, a Character. */
    public boolean mayNotAttackCharacter(Card target) {
        if (noAttackOnCharactersUpToBaseCost < 0 || target.getData() == null || target.getData().cost() == null)
            return false;
        return target.getData().cost() <= noAttackOnCharactersUpToBaseCost;
    }

    /** Clears this turn's battle facts and restrictions. Called as every turn ends. */
    public void clearTurnRestrictions() {
        battledCharacter = false;
        noAttackOnCharactersUpToBaseCost = -1;
    }

    /** "Base power becomes N" from an always-on effect. */
    public void setContinuousBasePower(int n) { continuousBasePower = n; }

    /** Returns the play cost after all modifications (floor: 0). */
    public int getEffectiveCost() {
        if (data == null || data.cost() == null)
            return 0;
        return Math.max(0, data.cost() + bonusCost + bonusCostOpponentTurn + bonusCostWhileInPlay + continuousCost);
    }

    /**
     * Adds a temporary power modification (positive or negative). Lasts until turn
     * start.
     */
    public void addPowerBoost(int n) {
        this.bonusPower += n;
    }

    /** Clears all temporary power boosts. Called at the start of each turn. */
    public void clearPowerBoosts() {
        this.bonusPower = 0;
        this.basePowerThisTurn = -1;
    }

    /**
     * Adds a battle-scoped power boost (THIS_BATTLE duration). Cleared at end of
     * each battle.
     */
    public void addBattlePowerBoost(int n) {
        this.bonusBattlePower += n;
    }

    /**
     * Clears battle-scoped power boosts. Called at the end of each battle in
     * BattleSystem.resolve().
     */
    public void clearBattlePowerBoosts() {
        this.bonusBattlePower = 0;
    }

    /**
     * Adds a temporary cost modification (negative = cheaper, positive = more
     * expensive).
     */
    public void addCostModifier(int n) {
        this.bonusCost += n;
    }

    /**
     * Clears all temporary cost modifications. Called at the start of each turn.
     */
    public void clearCostModifiers() {
        this.bonusCost = 0;
    }
    /**
     * Adds a temporary power boost that only applies during the opponent's turn. Cleared at the start of the player's turn.
     * @param n the amount of the power boost to add
     */
    public void addBonusPowerOpponentTurn(int n) {
        this.bonusPowerOpponentTurn += n;
    }
    /**
     * Adds a temporary cost modification that only applies during the opponent's turn. Cleared
     * @param n the amount of the cost modification to add (negative = cheaper, positive = more expensive)
     */
    public void addBonusCostOpponentTurn(int n) {
        this.bonusCostOpponentTurn += n;
    }
    /**
     * Clears temporary power boosts that only apply during the opponent's turn. Called at the start of the player's turn.
     */
    public void clearBonusPowerOpponentTurn() {
        this.bonusPowerOpponentTurn = 0;
        this.basePowerOpponentTurn = -1;
    }
    /**
     * Clears temporary cost modifications that only apply during the opponent's turn. Called at the start of the player's turn.
     */
    public void clearBonusCostOpponentTurn() {
        this.bonusCostOpponentTurn = 0;
    }

    /** Adds a WHILE_IN_PLAY power boost (never cleared by refreshField). Cleared when card leaves the field. */
    public void addPowerBoostWhileInPlay(int n) { this.bonusPowerWhileInPlay += n; }

    /** Adds a WHILE_IN_PLAY cost modifier (never cleared by refreshField). Cleared when card leaves the field. */
    public void addCostModifierWhileInPlay(int n) { this.bonusCostWhileInPlay += n; }

    // ── Always-on effects (set only by ContinuousEffects) ───────────────────

    /** Removes every always-on effect, before they're all applied again. */
    public void clearContinuous() {
        continuousPower = 0;
        continuousCost = 0;
        continuousBasePower = -1;
        continuousKeywords.clear();
    }

    /** Adds power from an always-on effect, such as "[Your Turn] this Character gains +2000 power". */
    public void addContinuousPower(int n) { continuousPower += n; }

    /** Adds a cost change from an always-on effect, such as "give this card in your hand -3 cost". */
    public void addContinuousCost(int n) { continuousCost += n; }

    /** Adds a keyword from an always-on effect, such as "[DON!! x2] this Character gains [Rush]". */
    public void addContinuousKeyword(Keyword k) {
        if (!continuousKeywords.contains(k)) continuousKeywords.add(k);
    }

    /** Power from always-on effects only. */
    public int getContinuousPower() { return continuousPower; }

    /** Clears all WHILE_IN_PLAY buffs. Called when the card leaves the CHARACTER zone. */
    public void clearWhileInPlayBuffs() {
        this.bonusPowerWhileInPlay = 0;
        this.bonusCostWhileInPlay = 0;
        this.basePowerThisTurn = -1;
        this.basePowerOpponentTurn = -1;
    }

    /**
     * Returns power including all effect-based boosts but excluding DON!! card
     * attachments.
     * Used for the defending player's cards in battle — DON!! boosts only apply to
     * the active player, but counter/turn-effect boosts apply to both sides.
     *
     * @return base power + all bonus buckets (excludes DON!! attachments)
     */
    public int getPowerWithEffects() {
        return getBasePower() + bonusPower + bonusBattlePower + bonusPowerOpponentTurn + bonusPowerWhileInPlay
                + continuousPower;
    }

    /**
     * Calculate the total power of this card, including all temporary boosts and
     * any attached Don cards.
     *
     * @return The total power of this card.
     */
    public int getTotalPower() {
        int totalPower = getBasePower() + bonusPower + bonusBattlePower + bonusPowerOpponentTurn + bonusPowerWhileInPlay
                + continuousPower;
        for (DonCard don : attachedDons) {
            totalPower += don.getBoost();
        }
        return totalPower;
    }

    /**
     * Count the number of rested Don cards attached to this card. This is used for
     * cards that can have Don cards attached to them, such as monsters.
     * 
     * @return The number of rested Don cards attached to this card.
     */
    public int countRestedDon() {
        int count = 0;
        for (DonCard don : attachedDons) {
            if (don.isRested()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Count the total number of Don cards attached to this card. This is used for
     * cards that can have Don cards attached to them, such as monsters.
     * 
     * @return The total number of Don cards attached to this card.
     */
    public int countDon() {
        return attachedDons.size();
    }

    @Override
    public String toString() {
        String card = "Card: [Name=" + data.name() + "\n" + "Power=" + getTotalPower() + "\n" + "Cost=" + data.cost()
                + "\n" + "Description=" + data.description();
        if (zone != null && zone.getType() == ZoneType.CHARACTER) {
            card += "\n" + "Rested=" + rested;
            if (!attachedDons.isEmpty()) {
                card += "\n" + "Attached Dons: " + attachedDons.size();
            }
        }
        card += "]";
        return card;
    }
}