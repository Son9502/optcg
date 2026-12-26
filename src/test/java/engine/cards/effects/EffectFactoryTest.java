package engine.cards.effects;

import engine.TestUtils;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Ability;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Trigger;
import engine.cards.types.Attribute;
import engine.cards.types.CardType;
import engine.cards.types.Color;
import engine.core.AbilityManager;
import engine.core.GameState;
import engine.player.Player;
import engine.zones.ZoneType;
import engine.cards.keywords.Keyword;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EffectFactoryTest {

    private Player source;
    private Player opponent;
    private GameState gs;

    @BeforeEach
    void setUp() {
        source = new Player("p1");
        opponent = new Player("p2");
        gs = new GameState(source, opponent);
    }

    // ── local helpers ───────────────────────────────────────────────────────────

    /** Card with CardType.CHARACTER — needed for card-type filters. */
    private Card makeCharCard(Player owner, int power, int cost) {
        CardData data = new CardData("TEST-C", "TEST-SET", "TestCard", "", "", "TestSet",
                null, CardType.CHARACTER, null, null, cost, power, 0, 2000, 0.0, null);
        return new Card("c-char-" + power, data, owner);
    }

    private Card makeNameCard(Player owner, int power, int cost, String name) {
        CardData data = new CardData("TEST-C", "TEST-SET", name, "", "", "TestSet",
                null, CardType.CHARACTER, null, null, cost, power, 0, 2000, 0.0, null);
        return new Card("c-char-" + power, data, owner);
    }

    private Card makeSubtypeCard(Player owner, int power, int cost, String subType) {
        CardData data = new CardData("TEST-C", "TEST-SET", "TestCard", "", subType, "TestSet",
                null, CardType.CHARACTER, null, null, cost, power, 0, 2000, 0.0, null);
        return new Card("c-char-" + power, data, owner);
    }

    private Card makeAttributeCard(Player owner, int power, int cost, Attribute attribute) {
        CardData data = new CardData("TEST-C", "TEST-SET", "TestCard", "", "", "TestSet",
                null, CardType.CHARACTER, attribute, null, cost, power, 0, 2000, 0.0, null);
        return new Card("c-char-" + power, data, owner);
    }

    private Card makeStageCard(Player owner, int cost) {
        CardData data = new CardData("TEST-C", "TEST-SET", "TestCard", "", "", "TestSet",
                null, CardType.STAGE, null, null, cost, 0, 0, 0, 0.0, null);
        return new Card("c-stage-" + cost, data, owner);
    }

    private Card makeColorCard(Player owner, int power, int cost, Color color, CardType type) {
        List<Color> colors = new ArrayList<>();
        colors.add(color);
        CardData data = new CardData("TEST-C", "TEST-SET", "TestCard", "", "", "TestSet",
                null, type, null, colors, cost, power, 0, 2000, 0.0, null);
        return new Card("c-char-" + power, data, owner);
    }

    private Card makeColorCard(Player owner, int power, int cost, List<Color> colors, CardType type) {
        CardData data = new CardData("TEST-C", "TEST-SET", "TestCard", "", "", "TestSet",
                null, type, null, colors, cost, power, 0, 2000, 0.0, null);
        return new Card("c-char-" + power, data, owner);
    }

    private Card makeEventCard(Player owner, int cost) {
        CardData data = new CardData("TEST-C", "TEST-SET", "TestCard", "", "", "TestSet",
                null, CardType.EVENT, null, null, cost, 0, 0, 0, 0.0, null);
        return new Card("c-event-" + cost, data, owner);
    }

    private Leader makeLeader(Player owner, String name, String subType, Attribute attribute, List<Color> colors) {
        CardData data = new CardData("TEST-L", "TEST-SET", name, "", subType, "TestSet",
                null, CardType.LEADER, attribute, colors, 0, 6000, 5, 2000, 0.0, null);
        return new Leader("l-" + name, data, owner);
    }

    private Target tgt(Target.TargetPlayer player, ZoneType zone, CardType cardType,
            int max, int maxCost, int minCost, int maxPower, int minPower, String subtype, String nameFilter,
            Attribute attribute, List<Color> colors) {
        return new Target(player, zone, cardType, max, maxCost, minCost, maxPower, minPower, subtype, nameFilter,
                attribute, colors);
    }

    private EffectData eff(EffectType type, int value, Target target, String subtype,
            Condition condition, Duration duration, Keyword keyword, List<List<EffectData>> choices,
            int conditionValue) {
        return new EffectData(type, value, target, subtype, condition, duration, keyword, choices, conditionValue);
    }

    private EffectData eff(EffectType type, int value, Target target,
            Condition condition, Duration duration, Keyword keyword, List<List<EffectData>> choices,
            int conditionValue) {
        return eff(type, value, target, null, condition, duration, keyword, choices, conditionValue);
    }

    private EffectData eff(EffectType type, int value, Target target,
            Condition condition, Duration duration, Keyword keyword, List<List<EffectData>> choices) {
        return eff(type, value, target, null, condition, duration, keyword, choices, 0);
    }

    private DonCard newDon(Player owner) {
        return new DonCard(owner);
    }

    private void buildDeck(Player player, int count) {
        for (int i = 0; i < count; i++) {
            Card c = TestUtils.makeCard(player, 1000 + i);
            gs.moveCard(c, player.getDeck());
        }
    }

    // ── SHUFFLE
    // ───────────────────────────────────────────────────────────────────
    @Test
    void shuffle_doesNotChangeCardCount() {
        Card c1 = makeCharCard(source, 3000, 0);
        Card c2 = makeCharCard(source, 4000, 0);
        gs.moveCard(c1, source.getDeck());
        gs.moveCard(c2, source.getDeck());

        EffectFactory.build(eff(EffectType.SHUFFLE_DECK, 0, null, null, null, null, null), null)
                .apply(gs, source);

        assertEquals(2, source.getDeck().getCards().size(), "Shuffling should not change number of cards in deck");
    }

    /** Puts 10 distinct cards in a fresh player's deck and shuffles it with a game seeded with {@code seed}. */
    private List<String> deckOrderAfterSeededShuffle(long seed) {
        Player p1 = new Player("p1");
        Player p2 = new Player("p2");
        GameState seeded = new GameState(p1, p2, seed);
        for (int i = 0; i < 10; i++) {
            seeded.moveCard(makeCharCard(p1, 1000 * (i + 1), 0), p1.getDeck());
        }
        EffectFactory.build(eff(EffectType.SHUFFLE_DECK, 0, null, null, null, null, null), null)
                .apply(seeded, p1);
        return p1.getDeck().getCards().stream().map(Card::getCardId).toList();
    }

    @Test
    void shuffle_sameSeed_sameOrder() {
        assertEquals(deckOrderAfterSeededShuffle(42L), deckOrderAfterSeededShuffle(42L),
                "The same seed must always produce the same deck order");
    }

    @Test
    void shuffle_changesCardOrder() {
        // Deterministic: seed 42 is a fixed input, so this either always passes or always
        // fails. With 10 cards an unshuffled deck is 1 order in 3,628,800.
        List<String> unshuffled = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) unshuffled.add("c-char-" + 1000 * (i + 1));

        assertNotEquals(unshuffled, deckOrderAfterSeededShuffle(42L),
                "Shuffling should change the order of cards in the deck");
    }

    @Test
    void shuffle_differentSeeds_differentOrders() {
        assertNotEquals(deckOrderAfterSeededShuffle(1L), deckOrderAfterSeededShuffle(2L),
                "Different seeds should give different deck orders");
    }

    // ── DRAW ────────────────────────────────────────────────────────────────────

    @Test
    void draw_twoCards() {
        buildDeck(source, 3);

        EffectFactory.build(eff(EffectType.DRAW, 2, null, null, null, null, null), null)
                .apply(gs, source);

        assertEquals(2, source.getHand().getCards().size());
        assertEquals(1, source.getDeck().getCards().size());
    }

    @Test
    void draw_zeroValueDefaultsToOne() {
        gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());

        EffectFactory.build(eff(EffectType.DRAW, 0, null, null, null, null, null), null)
                .apply(gs, source);

        assertEquals(1, source.getHand().getCards().size());
    }

    // ── REST ────────────────────────────────────────────────────────────────────

    @Test
    void rest_opponentCharacter() {
        Card c = makeCharCard(opponent, 3000, 0);
        gs.moveCard(c, opponent.getField());
        assertFalse(c.isRested());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.REST, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertTrue(c.isRested());
    }

    @Test
    void rest_maxLimitsTargets() {
        Card c1 = makeCharCard(opponent, 3000, 0);
        Card c2 = makeCharCard(opponent, 4000, 0);
        gs.moveCard(c1, opponent.getField());
        gs.moveCard(c2, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.REST, 0, t, null, null, null, null), null)
                .apply(gs, source);

        long restedCount = opponent.getField().getCards().stream()
                .filter(Card::isRested).count();
        assertEquals(1, restedCount, "max=1 should only rest one character");
    }

    // ── UNREST ──────────────────────────────────────────────────────────────────

    @Test
    void unrest_ownCharacter() {
        Card c = makeCharCard(source, 3000, 0);
        gs.moveCard(c, source.getField());
        c.rest();

        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.UNREST, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertFalse(c.isRested());
    }

    // ── KO ──────────────────────────────────────────────────────────────────────

    @Test
    void ko_opponentCharacter_goesToOwnerTrash() {
        Card c = makeCharCard(opponent, 3000, 0);
        gs.moveCard(c, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.KO, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertTrue(opponent.getField().getCards().isEmpty());
        assertEquals(1, opponent.getTrash().getCards().size());
    }

    @Test
    void ko_maxCostFilter_excludesExpensiveCard() {
        // makeCharCard creates cards with cost=3; maxCost=2 should exclude them
        Card c = makeCharCard(opponent, 3000, 3); // cost=3
        gs.moveCard(c, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 2, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.KO, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertFalse(opponent.getField().getCards().isEmpty(), "Card should NOT be KO'd (cost too high)");
    }

    /** A K.O. of the opponent's Characters with these filters; returns what's left on their field. */
    private List<Card> koWith(int maxCost, int maxPower, boolean rested, boolean baseCost, boolean basePower) {
        Target t = new Target(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER, 0, maxCost, 0,
                maxPower, 0, null, null, null, null, null, rested, baseCost, basePower, false);
        EffectFactory.build(eff(EffectType.KO, 0, t, null, null, null, null), null).apply(gs, source);
        return opponent.getField().getCards();
    }

    @Test
    void ko_restedFilter_takesOnlyRestedCharacters() {
        Card active = makeCharCard(opponent, 3000, 1);
        Card rested = makeCharCard(opponent, 4000, 1);
        gs.moveCard(active, opponent.getField());
        gs.moveCard(rested, opponent.getField());
        rested.rest();

        assertEquals(List.of(active), koWith(0, 0, true, false, false));
    }

    @Test
    void ko_cost_isTheCostAfterChanges_unlessItSaysBaseCost() {
        Card c = makeCharCard(opponent, 3000, 3);
        gs.moveCard(c, opponent.getField());
        c.addCostModifier(-2); // cost 1 now, printed 3

        assertEquals(List.of(c), koWith(1, 0, false, true, false), "base cost 3 is over 1");
        assertTrue(koWith(1, 0, false, false, false).isEmpty(), "cost 1 after the change");
    }

    @Test
    void ko_power_isThePowerAfterChanges_unlessItSaysBasePower() {
        Card c = makeCharCard(opponent, 3000, 1);
        gs.moveCard(c, opponent.getField());
        c.addPowerBoost(2000); // 5000 now, printed 3000

        assertEquals(List.of(c), koWith(0, 4000, false, false, false), "power 5000 is over 4000");
        assertTrue(koWith(0, 4000, false, false, true).isEmpty(), "base power 3000");
    }

    @Test
    void playCard_characterOrStage_andNoBaseEffect() {
        Card stage = makeStageCard(source, 1);
        CardData withText = new CardData("TEST-E", "TEST-SET", "Effect", "[On Play] Draw 1 card.", "", "TestSet",
                null, CardType.CHARACTER, null, null, 1, 1000, 0, 1000, 0.0, null);
        Card effectCard = new Card("c-effect", withText, source);
        gs.moveCard(stage, source.getHand());
        gs.moveCard(effectCard, source.getHand());

        Target noEffect = new Target(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER_OR_STAGE, 0, 0, 0,
                0, 0, null, null, null, null, null, false, false, false, true);
        EffectFactory.build(eff(EffectType.PLAY_CARD, 0, noEffect, null, null, null, null), null).apply(gs, source);

        assertEquals(List.of(effectCard), source.getHand().getCards(), "the Stage has no effect text; the Character has");
    }

    // ── TRASH ───────────────────────────────────────────────────────────────────

    @Test
    void trash_ownCardFromHand() {
        Card c = TestUtils.makeCard(source, 1000);
        gs.moveCard(c, source.getHand());

        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.TRASH, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertTrue(source.getHand().getCards().isEmpty());
        assertEquals(1, source.getTrash().getCards().size());
    }

    // ── RETURN_TO_HAND ──────────────────────────────────────────────────────────

    @Test
    void returnToHand_opponentCharacter() {
        Card c = makeCharCard(opponent, 3000, 0);
        gs.moveCard(c, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.RETURN_TO_HAND, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertTrue(opponent.getField().getCards().isEmpty());
        assertEquals(1, opponent.getHand().getCards().size());
    }

    // ── POWER_BOOST ─────────────────────────────────────────────────────────────

    @Test
    void powerBoost_thisCard() {
        Card sourceCard = makeCharCard(source, 4000, 0);
        gs.moveCard(sourceCard, source.getField());

        Target t = tgt(Target.TargetPlayer.THIS_CARD, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.POWER_BOOST, 2000, t, null, null, null, null), sourceCard)
                .apply(gs, source);

        assertEquals(6000, sourceCard.getTotalPower());
    }

    @Test
    void powerBoost_clearedByRefreshField() {
        Card c = makeCharCard(source, 4000, 0);
        gs.moveCard(c, source.getField());
        c.addPowerBoost(2000);
        assertEquals(6000, c.getTotalPower());

        gs.refreshField(source);

        assertEquals(4000, c.getTotalPower(), "Bonus power should be cleared on refresh");
    }

    // ── POWER_REDUCE ────────────────────────────────────────────────────────────

    @Test
    void powerReduce_opponentCharacter() {
        Card c = makeCharCard(opponent, 5000, 0);
        gs.moveCard(c, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.POWER_REDUCE, 2000, t, null, null, null, null), null)
                .apply(gs, source);

        assertEquals(3000, c.getTotalPower());
    }

    // ── COST_MODIFY ─────────────────────────────────────────────────────────────

    @Test
    void costModify_reducesEffectiveCost() {
        Card c = makeCharCard(source, 3000, 3); // base cost = 3
        gs.moveCard(c, source.getField());

        Target t = tgt(Target.TargetPlayer.THIS_CARD, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.COST_MODIFY, -2, t, null, null, null, null), c)
                .apply(gs, source);

        assertEquals(1, c.getEffectiveCost(), "Cost should be 3 + (-2) = 1");
    }

    @Test
    void costModify_floorIsZero() {
        Card c = makeCharCard(source, 3000, 3); // base cost = 3
        gs.moveCard(c, source.getField());

        Target t = tgt(Target.TargetPlayer.THIS_CARD, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.COST_MODIFY, -5, t, null, null, null, null), c)
                .apply(gs, source);

        assertEquals(0, c.getEffectiveCost(), "Effective cost should not go below 0");
    }

    @Test
    void costModify_clearedByRefreshField() {
        Card c = makeCharCard(source, 3000, 3); // base cost = 3
        gs.moveCard(c, source.getField());
        c.addCostModifier(-2);
        assertEquals(1, c.getEffectiveCost());

        gs.refreshField(source);

        assertEquals(3, c.getEffectiveCost(), "Cost modifier should be cleared on refresh");
    }

    // ── ADD_DON ─────────────────────────────────────────────────────────────────

    @Test
    void addDon_movesFromDonDeckToCostZone() {
        DonCard don = newDon(source);
        gs.moveCard(don, source.getDonDeck());

        EffectFactory.build(eff(EffectType.ADD_DON, 1, null, null, null, null, null), null)
                .apply(gs, source);

        assertEquals(1, source.getCost().getCards().size());
        assertTrue(source.getDonDeck().getCards().isEmpty());
    }

    // ── SET_DON_ACTIVE ──────────────────────────────────────────────────────────

    @Test
    void setDonActive_activatesRestedDon() {
        DonCard don = newDon(source);
        gs.moveCard(don, source.getCost());
        don.rest();
        assertTrue(don.isRested());

        EffectFactory.build(eff(EffectType.SET_DON_ACTIVE, 1, null, null, null, null, null), null)
                .apply(gs, source);

        assertFalse(don.isRested());
    }

    @Test
    void setDonActive_skipsAttachedDon() {
        DonCard don = newDon(source);
        gs.moveCard(don, source.getCost());
        don.rest();
        don.setAttached(true);

        EffectFactory.build(eff(EffectType.SET_DON_ACTIVE, 1, null, null, null, null, null), null)
                .apply(gs, source);

        assertTrue(don.isRested(), "Attached DON!! should not be activated");
    }

    // ── ATTACH_DON ──────────────────────────────────────────────────────────────

    @Test
    void attachDon_toThisCard() {
        Card character = makeCharCard(source, 3000, 0);
        gs.moveCard(character, source.getField());
        DonCard don = newDon(source);
        gs.moveCard(don, source.getCost());

        Target t = tgt(Target.TargetPlayer.THIS_CARD, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.ATTACH_DON, 1, t, null, null, null, null), character)
                .apply(gs, source);

        assertEquals(1, character.getAttachedDons().size());
        assertTrue(don.isAttached());
    }

    @Test
    void attachDon_restedDon_isAttachedToFirstFieldCard() {
        // Rested DON!! in cost zone + RESTED_DON filter → gets attached to first field
        // card.
        Card character = makeCharCard(source, 3000, 0);
        gs.moveCard(character, source.getField());
        DonCard don = newDon(source);
        gs.moveCard(don, source.getCost());
        don.rest(); // DON is now rested

        Target t = tgt(Target.TargetPlayer.SELF, null, CardType.RESTED_DON, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.ATTACH_DON, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertTrue(don.isAttached(), "Rested DON!! should be attached");
        assertEquals(1, character.getAttachedDons().size());
    }

    @Test
    void attachDon_activeDon_notAttached_whenFilterIsRested() {
        // Active DON!! (not rested) in cost zone + RESTED_DON filter → skipped.
        Card character = makeCharCard(source, 3000, 0);
        gs.moveCard(character, source.getField());
        DonCard don = newDon(source);
        gs.moveCard(don, source.getCost());
        // don is NOT rested (default state)

        Target t = tgt(Target.TargetPlayer.SELF, null, CardType.RESTED_DON, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.ATTACH_DON, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertFalse(don.isAttached(), "Active DON!! should not be attached by a RESTED_DON filter");
        assertTrue(character.getAttachedDons().isEmpty());
    }

    @Test
    void attachDon_activeDon_isAttached_whenFilterIsActive() {
        // Active DON!! in cost zone + ACTIVE_DON filter → gets attached.
        Card character = makeCharCard(source, 3000, 0);
        gs.moveCard(character, source.getField());
        DonCard don = newDon(source);
        gs.moveCard(don, source.getCost());
        // don is NOT rested (active) — matches ACTIVE_DON filter

        Target t = tgt(Target.TargetPlayer.SELF, null, CardType.ACTIVE_DON, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.ATTACH_DON, 0, t, null, null, null, null), null)
                .apply(gs, source);

        assertTrue(don.isAttached(), "Active DON!! should be attached by ACTIVE_DON filter");
        assertEquals(1, character.getAttachedDons().size());
    }

    // ── ADD_LIFE ────────────────────────────────────────────────────────────────

    @Test
    void addLife_topCardMovesToLifeZone() {
        Card c = TestUtils.makeCard(source, 1000);
        gs.moveCard(c, source.getDeck());

        EffectFactory.build(eff(EffectType.ADD_LIFE, 1, null, null, null, null, null), null)
                .apply(gs, source);

        assertEquals(1, source.getLife().getCards().size());
        assertTrue(source.getDeck().getCards().isEmpty());
    }

    // ── Conditions ──────────────────────────────────────────────────────────────

    @Test
    void condition_ifRested_fires_whenSourceCardIsRested() {
        Card sourceCard = makeCharCard(source, 3000, 0);
        gs.moveCard(sourceCard, source.getField());
        sourceCard.rest();
        gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());

        EffectFactory.build(eff(EffectType.DRAW, 1, null, Condition.IF_RESTED, null, null, null), sourceCard)
                .apply(gs, source);

        assertEquals(1, source.getHand().getCards().size());
    }

    @Test
    void condition_ifRested_skipped_whenSourceCardIsActive() {
        Card sourceCard = makeCharCard(source, 3000, 0);
        gs.moveCard(sourceCard, source.getField());
        assertFalse(sourceCard.isRested());
        gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());

        EffectFactory.build(eff(EffectType.DRAW, 1, null, Condition.IF_RESTED, null, null, null), sourceCard)
                .apply(gs, source);

        assertTrue(source.getHand().getCards().isEmpty());
    }

    @Test
    void condition_null_alwaysFires() {
        gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());

        EffectFactory.build(eff(EffectType.DRAW, 1, null, null, null, null, null), null)
                .apply(gs, source);

        assertEquals(1, source.getHand().getCards().size());
    }

    // ── Null / stub guards ───────────────────────────────────────────────────────

    @Test
    void nullEffectType_doesNotThrow() {
        EffectData e = new EffectData(null, 0, null, null, null, null, null, null, 0);
        assertDoesNotThrow(() -> EffectFactory.build(e, null).apply(gs, source));
    }

    @Test
    void stubEffect_costModify_isNoOp() {
        assertDoesNotThrow(
                () -> EffectFactory.build(eff(EffectType.COST_MODIFY, -2, null, null, null, null, null), null)
                        .apply(gs, source));
    }

    @Test
    void stubEffect_grantKeyword_isNoOp() {
        assertDoesNotThrow(
                () -> EffectFactory.build(eff(EffectType.GRANT_KEYWORD, 0, null, null, null, null, null), null)
                        .apply(gs, source));
    }

    // ── TargetSelector ──────────────────────────────────────────────────────────

    /**
     * Proves the TargetSelector callback is invoked when there are more
     * candidates than the effect limit.
     *
     * The custom selector always picks {@code c1} by reference. Without the
     * selector the default auto-pick would choose {@code c2} (it is first in the
     * field list after addFirst insertion). The two choices diverge, so the
     * surviving card tells us which path was taken.
     */
    @Test
    void targetSelector_invokedWhenCandidatesExceedLimit() {
        Card c1 = makeCharCard(opponent, 1000, 0);
        Card c2 = makeCharCard(opponent, 2000, 0);
        gs.moveCard(c1, opponent.getField());
        gs.moveCard(c2, opponent.getField()); // c2 is now at index 0 (addFirst)

        // Selector that always picks c1 (would be c2 without this override)
        gs.setTargetSelector((chooser, candidates, count, prompt) -> List.of(c1));

        // KO up to 1 of opponent's Characters
        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.KO, 0, t, null, null, null, null);
        EffectFactory.build(e, null).apply(gs, source);

        // c1 was chosen by the selector and KO'd; c2 survives
        assertFalse(opponent.getField().getCards().contains(c1), "c1 should be KO'd");
        assertTrue(opponent.getField().getCards().contains(c2), "c2 should survive");
        assertTrue(opponent.getTrash().getCards().contains(c1), "c1 should be in trash");
    }

    /** The compiler leaves the player out when card text doesn't name one: that means your own cards. */
    @Test
    void aTargetWithNoPlayer_meansTheEffectsControllersCards() {
        Card mine = makeCharCard(source, 1000, 0);
        Card theirs = makeCharCard(opponent, 1000, 0);
        gs.moveCard(mine, source.getField());
        gs.moveCard(theirs, opponent.getField());

        Target t = tgt(null, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.REST, 0, t, null, null, null, null), null).apply(gs, source);
        assertTrue(mine.isRested(), "Your Character");
        assertFalse(theirs.isRested());

        source.setLeader(new engine.cards.Leader("L", new CardData("L", "T", "Leader", "", "", "T", null,
                CardType.LEADER, null, null, 0, 5000, 5, null, 0.0, null), source));
        int before = source.getLeader().getPowerWithEffects();
        Target leader = tgt(null, null, CardType.LEADER, 0, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.POWER_BOOST, 1000, leader, null, null, null, null), null).apply(gs, source);
        assertEquals(before + 1000, source.getLeader().getPowerWithEffects(), "Your Leader");
    }
    /** "Play up to 1 Character card from your hand": the compiler leaves the zone out. */
    @Test
    void playCard_withNoZone_playsFromHand_neverACardAlreadyInPlay() {
        Card inHand = makeCharCard(source, 2000, 2);
        Card inPlay = makeCharCard(source, 3000, 3);
        gs.moveCard(inHand, source.getHand());
        gs.moveCard(inPlay, source.getField());

        Target t = tgt(Target.TargetPlayer.SELF, null, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.PLAY_CARD, 0, t, null, null, null, null), inPlay).apply(gs, source);

        assertTrue(source.getField().getCards().contains(inHand), "Played from hand");
        assertEquals(2, source.getField().size());
    }

    @Test
    void playCardFree_ignoresACardAlreadyInPlay() {
        Card inPlay = makeCharCard(source, 3000, 3);
        gs.moveCard(inPlay, source.getField());

        gs.playCardFree(source, inPlay);

        assertEquals(1, source.getField().size());
        assertSame(source.getField(), inPlay.getZone());
    }
    // ── GRANT_KEYWORD ───────────────────────────────────────────────────────────
    // ─────────────────────────────────────────────────────────────

    @Test
    void grantKeyword_thisCard() {
        Card sourceCard = TestUtils.makeCard(source, 3000);
        gs.moveCard(sourceCard, source.getField());
        assertFalse(sourceCard.hasKeyword(Keyword.BLOCKER));
        Target t = tgt(Target.TargetPlayer.THIS_CARD, ZoneType.CHARACTER, CardType.CHARACTER, 0, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.GRANT_KEYWORD, 0, t, null, Duration.THIS_TURN, Keyword.BLOCKER, null);
        EffectFactory.build(e, sourceCard).apply(gs, source);
        assertTrue(sourceCard.hasKeyword(Keyword.BLOCKER));
        sourceCard.clearGrantedKeywords();
        assertFalse(sourceCard.hasKeyword(Keyword.BLOCKER),
                "Granted keyword should be cleared after clearGrantedKeywords()");
    }
    // ── SEARCH_DECK / MOVE_TO_DECK ──────────────────────────────────────────────

    @Test
    void movetoBottomDeck() {
        Card c = TestUtils.makeCard(source, 1000);
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.MOVE_TO_BOTTOM_DECK, 0, t, null, null, null, null);
        EffectFactory.build(e, null).apply(gs, source);
        assertTrue(source.getHand().getCards().isEmpty());
        assertEquals(c, source.getDeck().getCards().getLast(), "Card should be moved to bottom of deck");
    }

    @Test
    void moveToTopDeck() {
        Card c = TestUtils.makeCard(source, 1000);
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.MOVE_TO_TOP_DECK, 0, t, null, null, null, null);
        EffectFactory.build(e, null).apply(gs, source);
        assertTrue(source.getHand().getCards().isEmpty());
        assertEquals(c, source.getDeck().getCards().getFirst(), "Card should be moved to top of deck");
    }

    @Test
    void searchDeck() {
        for (int i = 0; i < 5; i++) {
            Card c = TestUtils.makeCard(source, 1000 + i);
            gs.moveCard(c, source.getDeck());
        }
        Card searchCard = TestUtils.makeCard(source, 2000);
        gs.moveCard(searchCard, source.getDeck());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.DECK, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.SEARCH_DECK, 0, t, null, null, null, null);
        EffectFactory.build(e, null).apply(gs, source);
        assertTrue(source.getHand().getCards().contains(searchCard), "Card should be added to hand");

    }

    @Test
    void searchDeck_noCardsInDeck() {
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.DECK, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.SEARCH_DECK, 0, t, null, null, null, null);
        EffectFactory.build(e, null).apply(gs, source);
        assertTrue(source.getHand().getCards().isEmpty(), "No cards should be added to hand");
    }

    @Test
    void searchDeck_noMatchingCards() {
        Card c = TestUtils.makeCard(source, 1000);
        gs.moveCard(c, source.getDeck());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.DECK, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.SEARCH_DECK, 0, t, null, null, null, null);
        EffectFactory.build(e, null).apply(gs, source);
        assertTrue(source.getHand().getCards().isEmpty(), "No cards should be added to hand");
        assertTrue(source.getDeck().getCards().contains(c), "Card should remain in deck");
    }

    @Test
    void searchDeck_addsSelectedCardToHand() {
        Card c = TestUtils.makeCard(source, 1000);
        gs.moveCard(c, source.getDeck());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.DECK, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.SEARCH_DECK, 0, t, null, null, null, null);
        EffectFactory.build(e, null).apply(gs, source);
        assertTrue(source.getHand().getCards().contains(c), "Card should be added to hand");
    }

    /** Puts {@code cards} in the deck so that the first one is on top. */
    private void stackDeck(List<Card> cards) {
        for (int i = cards.size() - 1; i >= 0; i--) gs.moveCard(cards.get(i), source.getDeck());
    }

    @Test
    void searchDeck_looksOnlyAtTheTopN_andPutsTheRestAtTheBottom() {
        List<Card> deck = new ArrayList<>();
        for (int i = 0; i < 6; i++) deck.add(TestUtils.makeCard(source, 1000 + i));
        stackDeck(deck); // top → bottom: c0 c1 c2 c3 c4 c5

        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.DECK, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.SEARCH_DECK, 3, t, null, null, null, null), null).apply(gs, source);

        Card taken = source.getHand().getCards().get(0);
        assertTrue(deck.subList(0, 3).contains(taken), "only the top 3 can be taken");
        List<Card> rest = new ArrayList<>(deck.subList(0, 3));
        rest.remove(taken);
        assertEquals(List.of(deck.get(3), deck.get(4), deck.get(5), rest.get(0), rest.get(1)),
                source.getDeck().getCards(), "the cards not looked at stay on top; the rest go to the bottom in order");
    }

    @Test
    void searchDeck_excludedName_cantBeTaken() {
        Card nami = TestUtils.makeCard(source, 1000);
        Card other = TestUtils.makeCard(source, 1000);
        nami = withName(nami, "Test Navigator");
        other = withName(other, "Test Cook");
        stackDeck(List.of(nami, other));
        Target t = new Target(Target.TargetPlayer.SELF, ZoneType.DECK, null, 1, 0, 0, 0, 0, null, null, null, null,
                "Test Navigator");

        EffectFactory.build(eff(EffectType.SEARCH_DECK, 2, t, null, null, null, null), null).apply(gs, source);

        assertEquals(List.of(other), source.getHand().getCards());
    }

    @Test
    void containsSubtype_matchesMultiWordTypes_slashes_andEitherOfTwo() {
        assertTrue(EffectFactory.containsSubtype("Straw Hat Crew Supernovas", "Straw Hat Crew"));
        assertTrue(EffectFactory.containsSubtype("Fish-Man/Land of Wano", "land of wano"));
        assertTrue(EffectFactory.containsSubtype("Firetank Pirates Supernovas", "Straw Hat Crew|Firetank Pirates"));
        assertFalse(EffectFactory.containsSubtype("Straw Hat Crew", "Firetank Pirates"));
    }

    /** A copy of {@code card} with another name, put where the original was. */
    private Card withName(Card card, String name) {
        engine.cards.CardData d = card.getData();
        engine.cards.CardData named = new engine.cards.CardData(d.id(), d.setId(), name, d.description(), d.subTypes(),
                d.setName(), d.rarity(), d.cardType(), d.attribute(), d.colors(), d.cost(), d.power(), d.life(),
                d.counter(), d.marketPrice(), d.abilities());
        return new Card(card.getCardId(), named, source);
    }

    // ── PREVENT_ATTACK / PREVENT_KO / PREVENT_BLOCK ─────────────────────────────
    // ────────────────────────────────────────────────────────────────
    @Test
    void preventKo_opponentCharacter() {
        Card c = makeCharCard(source, 3000, 0);
        Target t = tgt(Target.TargetPlayer.THIS_CARD, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.PREVENT_KO, 0, t, null, null, null, null);
        gs.moveCard(c, source.getField());
        EffectFactory.build(e, c).apply(gs, source);
        assertTrue(c.hasKeyword(Keyword.CANNOT_KO), "Character should be marked as prevented from KO");
    }

    @Test
    void preventAttack_opponentCharacter() {
        Card c = makeCharCard(source, 3000, 0);
        Target t = tgt(Target.TargetPlayer.THIS_CARD, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.PREVENT_ATTACK, 0, t, null, null, null, null);
        gs.moveCard(c, source.getField());
        EffectFactory.build(e, c).apply(gs, source);
        assertTrue(c.hasKeyword(Keyword.CANNOT_ATTACK), "Character should be marked as prevented from attacking");
    }

    @Test
    void preventBlock_opponentCharacter() {
        Card c = makeCharCard(source, 3000, 0);
        Target t = tgt(Target.TargetPlayer.THIS_CARD, ZoneType.CHARACTER,
                CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.PREVENT_BLOCK, 0, t, null, null, null, null);
        gs.moveCard(c, source.getField());
        EffectFactory.build(e, c).apply(gs, source);
        assertTrue(c.hasKeyword(Keyword.UNBLOCKABLE), "Character should be marked as prevented from blocking");
    }

    // ── PLAY_CARD ───────────────────────────────────────────────────────────────
    @Test
    void playCard_fromHand_CharactertoField() {
        Card c = makeCharCard(source, 3000, 0);
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertTrue(source.getField().getCards().contains(c), "Character should be moved to field");
        assertTrue(source.getHand().getCards().isEmpty(), "Hand should be empty after playing card");
    }

    @Test
    void playCard_eventCard_goesToTrash() {
        Card c = makeEventCard(source, 3000);
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.EVENT, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertTrue(source.getTrash().getCards().contains(c), "Event card should be moved to trash after playing");
        assertTrue(source.getHand().getCards().isEmpty(), "Hand should be empty after playing card");
    }

    @Test
    void playCard_stageCard_goesToStage() {
        Card c = makeStageCard(source, 0);
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.STAGE, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertTrue(source.getStage().getCards().contains(c), "Stage card should be moved to stage after playing");
        assertTrue(source.getHand().getCards().isEmpty(), "Hand should be empty after playing card");
    }

    @Test
    void playCard_fromHand_NoCost() {
        for (int i = 0; i < 10; i++) {
            DonCard don = newDon(source);
            gs.moveCard(don, source.getCost());
        }
        Card c = makeCharCard(source, 3000, 10); // cost=10
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        int rested = 0;
        for (Card don : source.getCost().getCards()) {
            if (((DonCard) don).isRested()) {
                rested++;
            }
        }
        assertEquals(0, rested, "No DON should be used when playing card with no cost");
    }

    @Test
    void playCard_fromTrash_toField() {
        Card trashCard = makeCharCard(source, 3000, 0);
        gs.moveCard(trashCard, source.getTrash());
        Card otherCard = makeCharCard(source, 4000, 0);
        gs.moveCard(otherCard, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.TRASH, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, otherCard).apply(gs, source);
        assertTrue(source.getField().getCards().contains(trashCard), "Character should be moved to field");
        assertTrue(source.getTrash().getCards().isEmpty(), "Trash should be empty after playing card from trash");
    }

    @Test
    void playCard_respectsMaxCost() {
        Card overCard = makeCharCard(source, 3000, 8); // cost=8
        Card maxCard = makeCharCard(source, 3000, 7); // cost=7
        Card otherCard = makeCharCard(source, 4000, 0);
        gs.moveCard(overCard, source.getHand());
        gs.moveCard(maxCard, source.getHand());
        gs.moveCard(otherCard, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 7, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, otherCard).apply(gs, source);
        assertTrue(source.getField().getCards().contains(maxCard), "Card at max cost should be played");
        assertFalse(source.getField().getCards().contains(overCard), "Card over max cost should NOT be played");
    }

    @Test
    void playCard_respectsMaxPower() {
        Card overCard = makeCharCard(source, 7000, 0); // power=7000
        Card maxCard = makeCharCard(source, 5000, 0); // power=5000
        Card otherCard = makeCharCard(source, 4000, 0);
        gs.moveCard(overCard, source.getHand());
        gs.moveCard(maxCard, source.getHand());
        gs.moveCard(otherCard, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 6000, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, otherCard).apply(gs, source);
        assertTrue(source.getField().getCards().contains(maxCard), "Card at max power should be played");
        assertFalse(source.getField().getCards().contains(overCard), "Card over max power should NOT be played");

    }

    @Test
    void playCard_respectsMinCost() {
        Card underCard = makeCharCard(source, 3000, 2); // cost=2
        Card minCard = makeCharCard(source, 3000, 4); // cost=4
        Card otherCard = makeCharCard(source, 4000, 0);
        gs.moveCard(underCard, source.getHand());
        gs.moveCard(minCard, source.getHand());
        gs.moveCard(otherCard, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 3, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, otherCard).apply(gs, source);
        assertTrue(source.getField().getCards().contains(minCard), "Card at min cost should be played");
        assertFalse(source.getField().getCards().contains(underCard), "Card under min cost should NOT be played");

    }

    @Test
    void playCard_respectsMinPower() {
        Card underCard = makeCharCard(source, 1000, 2); // power=1000
        Card minCard = makeCharCard(source, 3000, 4); // power=3000
        Card otherCard = makeCharCard(source, 4000, 0);
        gs.moveCard(underCard, source.getHand());
        gs.moveCard(minCard, source.getHand());
        gs.moveCard(otherCard, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 3000, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, otherCard).apply(gs, source);
        assertTrue(source.getField().getCards().contains(minCard), "Card at min power should be played");
        assertFalse(source.getField().getCards().contains(underCard), "Card under min power should NOT be played");

    }

    @Test
    void playCard_fieldFull_doesNotPlay() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(source, 3000, 0);
            gs.moveCard(c, source.getField());
        }
        Card handCard = makeCharCard(source, 3000, 0);
        gs.moveCard(handCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, handCard).apply(gs, source);
        assertFalse(source.getField().getCards().contains(handCard), "Card should NOT be played when field is full");
    }

    @Test
    void playCard_stageFull_doesNotPlay() {
        Card stageCard = makeStageCard(source, 0);
        gs.moveCard(stageCard, source.getHand());
        Card otherStage = makeStageCard(source, 0);
        gs.moveCard(otherStage, source.getStage());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.STAGE, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData e = eff(EffectType.PLAY_CARD, 0, t, null, null, null, null);
        EffectFactory.build(e, stageCard).apply(gs, source);
        assertFalse(source.getStage().getCards().contains(stageCard),
                "Stage card should NOT be played when stage is full");
    }

    // ── MODAL ──────────────────────────────────────────────────────────────────
    @Test
    void modal_chooseFirst() {
        // 1st choice: gain 2000 power
        // 2nd choice: draw 2 cards
        Card sourceCard = makeCharCard(source, 3000, 0);
        EffectData firstOption = eff(EffectType.POWER_BOOST, 2000,
                tgt(Target.TargetPlayer.THIS_CARD, null, null, 0, 0, 0, 0, 0, null, null, null, null), null,
                Duration.THIS_TURN, null, null);
        EffectData secondOption = eff(EffectType.DRAW, 2,
                tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null),
                null, null, null, null);
        List<List<EffectData>> options = List.of(
                List.of(firstOption),
                List.of(secondOption));
        EffectData modal = new EffectData(EffectType.MODAL, 0, null, null, null, null, null, options, 0);
        EffectFactory.build(modal, sourceCard).apply(gs, source);
        // Verify first option applied
        assertEquals(5000, sourceCard.getTotalPower(), "Source card should gain 2000 power");
        assertEquals(0, source.getHand().getCards().size(), "No cards should be drawn");
    }

    @Test
    void modal_chooseSecond() {
        // 1st choice: gain 2000 power
        // 2nd choice: draw 2 cards
        EffectData firstOption = eff(EffectType.POWER_BOOST, 2000,
                tgt(Target.TargetPlayer.THIS_CARD, null, null, 0, 0, 0, 0, 0, null, null, null, null), null,
                Duration.THIS_TURN, null, null);
        EffectData secondOption = eff(EffectType.DRAW, 2,
                tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null),
                null, null, null, null);
        List<List<EffectData>> options = List.of(
                List.of(firstOption),
                List.of(secondOption));
        gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        gs.moveCard(TestUtils.makeCard(source, 2000), source.getDeck());
        gs.setModalSelector((chooser, choices, prompt) -> 1); // always pick second option
        EffectData modal = new EffectData(EffectType.MODAL, 0, null, null, null, null, null, options, 0);
        Card sourceCard = makeCharCard(source, 3000, 0);
        EffectFactory.build(modal, sourceCard).apply(gs, source);
        // Verify first option applied
        assertEquals(3000, sourceCard.getTotalPower(), "Source card should gain 2000 power");
        assertEquals(2, source.getHand().getCards().size(), "Two cards should be drawn");
    }

    @Test
    void modal_onlyOneOption() {
        // 1st choice: Rest opponent character
        // 2nd choice: draw 2 cards
        Card opponentChar = makeCharCard(opponent, 3000, 0);
        gs.moveCard(opponentChar, opponent.getField());
        Target opTarget = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null,
                null, null, null);
        Target selfTarget = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData firstOption = eff(EffectType.REST, 0, opTarget, null, null, null, null);
        EffectData secondOption = eff(EffectType.DRAW, 2, selfTarget, null, null, null, null);
        List<List<EffectData>> options = List.of(
                List.of(firstOption),
                List.of(secondOption));
        EffectData modal = new EffectData(EffectType.MODAL, 0, null, null, null, null, null, options, 0);
        EffectFactory.build(modal, null).apply(gs, source);
        // Verify first option applied (second option should be auto-chosen since first
        // is not valid)
        assertTrue(opponentChar.isRested(), "Opponent character should be rested");
        assertEquals(0, source.getHand().getCards().size(), "No cards should be drawn");
    }

    // ── Conditions — threshold ───────────────────────────────────────────────────
    // ────────────────────────────────────────────────────────────────
    @Test
    void condition_ifLifeCost_fires_when_life_low() {
        for (int i = 0; i < 10; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 2; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getLife());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_LIFE_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when life is 2 or less");
    }

    @Test
    void condition_ifLifeCost_skips_when_life_high() {
        for (int i = 0; i < 10; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getLife());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_LIFE_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Should not draw a card when life is 5 or more");
    }

    @Test
    void condition_ifOpponentLifeCost_fires_when_life_low() {
        for (int i = 0; i < 10; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 2; i++) {
            gs.moveCard(TestUtils.makeCard(opponent, 1000), opponent.getLife());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_LIFE_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when life is 2 or less");

    }

    @Test
    void condition_ifOpponentLifeCost_skips_when_life_high() {
        for (int i = 0; i < 10; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(opponent, 1000), opponent.getLife());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_LIFE_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Should not draw a card when life is 4 or more");
    }

    @Test
    void condition_ifActiveDon_fires_when_active_don_low() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 2; i++) {
            opponent.getCost().add(newDon(opponent));
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_DON_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when active Don is 2 or less");
    }

    @Test
    void condition_ifActiveDon_skips_when_active_don_high() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 5; i++) {
            source.getCost().add(newDon(source)); // source has 5 active DON (> threshold of 3)
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_DON_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw a card when active Don is more than 3");
    }

    @Test
    void condition_ifDonCount_countsRestedDon() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 4; i++) {
            DonCard don = newDon(source);
            don.rest(); // "DON!! cards on your field" includes rested ones
            source.getCost().add(don);
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_DON_COUNT, null, null, null, 4);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "4 rested DON!! meet '4 or more DON!! cards on your field'");
    }

    @Test
    void condition_ifCharacterCount_fires_when_character_count_low() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 2; i++) {
            source.getField().add(makeCharCard(source, 3000, 0));
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_CHARACTER_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when character count is 2 or less");

    }

    @Test
    void condition_ifCharacterCount_skips_when_character_count_high() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 5; i++) {
            source.getField().add(makeCharCard(source, 3000, 0));
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_CHARACTER_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw a card when character count is 3 or more");
    }

    @Test
    void condition_ifDeckCount_fires_when_deck_low() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_DECK_COUNT, null, null, null, -7);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when deck count is 7 or less");
    }

    @Test
    void condition_ifDeckCount_skips_when_deck_high() {
        for (int i = 0; i < 10; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_DECK_COUNT, null, null, null, -7);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw a card when deck count is more than 7");
    }

    @Test
    void condition_ifHandCount_fires_when_hand_low() {
        for (int i = 0; i < 2; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        // source hand is empty (0 <= 3 → fires)
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_HAND_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when hand count is 3 or less");

    }

    @Test
    void condition_ifHandCount_skips_when_hand_high() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 5; i++) {
            source.getHand().add(makeCharCard(source, 3000, 0));
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_HAND_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(5, source.getHand().getCards().size(), "Shouldn't draw a card when hand count is more than 3");
    }

    @Test
    void condition_ifOpponentHandCount_fires_when_hand_low() {
        for (int i = 0; i < 2; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        // opponent hand is empty (0 <= 3 → fires)
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_HAND_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when opponent hand count is 3 or less");

    }

    @Test
    void condition_ifOpponentHandCount_skips_when_hand_high() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        for (int i = 0; i < 5; i++) {
            opponent.getHand().add(makeCharCard(opponent, 3000, 0)); // opponent has 5 cards (> 3 → skips)
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_HAND_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(),
                "Shouldn't draw a card when opponent hand count is more than 3");
    }

    @Test
    void condition_ifCost_skips_when_cost_high() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        Card charCard = makeCharCard(source, 0, 5); // cost=5 on source's field (5 > 3 → skips)
        gs.moveCard(charCard, source.getField());
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_FIELD_CHARACTER_COST, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw a card when cost is more than 3");
    }

    @Test
    void condition_ifCost_fires_when_cost_low() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        Card charCard = makeCharCard(source, 0, 2); // cost=2 on source's field (2 <= 2 → fires)
        gs.moveCard(charCard, source.getField());
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_FIELD_CHARACTER_COST, null, null, null, -2);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when cost is 2 or less");
    }

    // ── FLIP_LIFE ───────────────────────────────────────────────────────────────
    @Test
    void flipLife_topCard_becomesFaceUp() {
        // Add 1 face-down card to life, apply FLIP_LIFE card.isFaceUp() == true
        Card faceCard = TestUtils.makeCard(source, 1000);
        gs.moveCard(faceCard, source.getLife());
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.FLIP_LIFE, 1, t, null, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertTrue(faceCard.isFaceUp(), "Top card of life should become face-up");
    }

    @Test
    void flipLife_flipN_flipsOnlyN() {
        // Add 3 life cards (all face-down), FLIP_LIFE value=2 first 2 are face-up, 3rd
        for (int i = 0; i < 3; i++) {
            Card faceCard = TestUtils.makeCard(source, 1000 + i);
            gs.moveCard(faceCard, source.getLife());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.FLIP_LIFE, 2, t, null, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        // still face-down
        assertTrue(source.getLife().getCards().get(0).isFaceUp(), "1st card should be face-up");
        assertTrue(source.getLife().getCards().get(1).isFaceUp(), "2nd card should be face-up");
        assertFalse(source.getLife().getCards().get(2).isFaceUp(), "3rd card should still be face-down");
    }

    @Test
    void flipLife_alreadyFaceUp_togglesFaceDown() {
        // Add 1 face-up card to life, apply FLIP_LIFE card.isFaceUp() == true
        Card faceCard = TestUtils.makeCard(source, 1000);
        faceCard.flip(); // make it face-up
        gs.moveCard(faceCard, source.getLife());
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.FLIP_LIFE, 1, t, null, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertFalse(faceCard.isFaceUp(), "Card should be face-down after flip");
    }

    @Test
    void flipLife_emptyLife_isNoOp() {
        // Empty life zone, apply FLIP_LIFE no throw, life still empty
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.FLIP_LIFE, 1, t, null, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertTrue(source.getLife().getCards().isEmpty(), "Life zone should remain empty");
    }

    @Test
    void flipLife_value0_defaultsToOne() {
        // Add 2 life cards, FLIP_LIFE value=0 only 1st flipped
        for (int i = 0; i < 2; i++) {
            Card faceCard = TestUtils.makeCard(source, 1000 + i);
            gs.moveCard(faceCard, source.getLife());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.FLIP_LIFE, 0, t, null, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertTrue(source.getLife().getCards().get(0).isFaceUp(), "1st card should be face-up");
        assertFalse(source.getLife().getCards().get(1).isFaceUp(), "2nd card should still be face-down");
    }

    @Test
    void flipLife_targetPlayer_self_vs_opponent() {
        // FLIP_LIFE with Target.TargetPlayer.OPPONENT flips opponent's
        // life, not source's
        Card sourceCard = TestUtils.makeCard(source, 1000);
        Card opponentCard = TestUtils.makeCard(opponent, 2000);
        gs.moveCard(sourceCard, source.getLife());
        gs.moveCard(opponentCard, opponent.getLife());
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.OPPONENT, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.FLIP_LIFE, 1, t, null, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertFalse(sourceCard.isFaceUp(), "Source's life card should remain face-down");
        assertTrue(opponentCard.isFaceUp(), "Opponent's life card should be flipped face-up");
    }

    // ── Conditions — field & opponent ────────────────────────────────────────

    @Test
    void condition_ifRestedCharacterCount_skips() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(source, 3000, 0);
            if (i < 3) {
                c.rest(); // rest first 3 cards
            }
            gs.moveCard(c, source.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 2, t, Condition.IF_RESTED_CHARACTER_COUNT, null, null, null, 4);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().size(), "Shouldn't draw a card when rested character count is less than 4");
    }

    @Test
    void condition_ifRestedCharacterCount_fires() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(source, 3000, 0);
            if (i < 3) {
                c.rest(); // rest first 3 cards
            }
            gs.moveCard(c, source.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 2, t, Condition.IF_RESTED_CHARACTER_COUNT, null, null, null, 3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(2, source.getHand().size(), "Should draw a card when rested character count is 3 or more");
    }

    @Test
    void condition_ifOpponentRestedCharacterCount_skips() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(opponent, 3000, 0);
            if (i < 3) {
                c.rest(); // rest first 3 cards
            }
            gs.moveCard(c, opponent.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 2, t, Condition.IF_OPPONENT_RESTED_CHARACTER_COUNT, null, null, null,
                4);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().size(),
                "Shouldn't draw a card when opponent rested character count is less than 4");
    }

    @Test
    void condition_ifOpponentRestedCharacterCount_fires() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(opponent, 3000, 0);
            if (i < 3) {
                c.rest(); // rest first 3 cards
            }
            gs.moveCard(c, opponent.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 2, t, Condition.IF_OPPONENT_RESTED_CHARACTER_COUNT, null, null, null,
                3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(2, source.getHand().size(),
                "Should draw a card when opponent rested character count is 3 or more");
    }

    @Test
    void condition_ifOpponentDonCount_skips() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(opponent, 1000), opponent.getDeck());
        }
        for (int i = 0; i < 5; i++) {
            opponent.getCost().add(newDon(opponent)); // opponent has 5 active DON (> threshold of 3)
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_DON_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(),
                "Shouldn't draw a card when opponent active Don is more than 3");
    }

    @Test
    void condition_ifOpponentDonCount_fires() {
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(opponent, 1000), opponent.getDeck());
        }
        for (int i = 0; i < 2; i++) {
            opponent.getCost().add(newDon(opponent)); // opponent has 2 active DON (<= threshold of 3)
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_DON_COUNT, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when opponent active Don is 3 or less");
    }

    @Test
    void condition_ifOpponentCharacterCount_skips() {
        for (int i = 0; i < 2; i++) {
            Card c = makeCharCard(opponent, 3000, 0);
            gs.moveCard(c, opponent.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 2, t, Condition.IF_OPPONENT_CHARACTER_COUNT, null, null, null, 3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().size(), "Shouldn't draw a card when opponent character count is 2 or less");
    }

    @Test
    void condition_ifOpponentCharacterCount_fires() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(opponent, 3000, 0);
            gs.moveCard(c, opponent.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 2, t, Condition.IF_OPPONENT_CHARACTER_COUNT, null, null, null, 3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(2, source.getHand().size(), "Should draw a card when opponent character count is 3 or more");
    }

    @Test
    void condition_ifFieldCharacterCost_skips() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(source, 3000, 5); // cost=5 on source's field (5 > 3 → skips)
            gs.moveCard(c, source.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_FIELD_CHARACTER_COST, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw a card when cost is more than 3");
    }

    @Test
    void condition_ifFieldCharacterCost_fires() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(source, 3000, 2); // cost=2 on source's field (2 <= 3 → fires)
            gs.moveCard(c, source.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_FIELD_CHARACTER_COST, null, null, null, -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when cost is 3 or less");

    }

    @Test
    void condition_ifOpponentFieldCharacterCost_skips() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(opponent, 3000, 5); // cost=5 on opponent's field (5 > 3 → skips)
            gs.moveCard(c, opponent.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_FIELD_CHARACTER_COST, null, null, null,
                -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw a card when opponent cost is more than 3");
    }

    @Test
    void condition_ifOpponentFieldCharacterCost_fires() {
        for (int i = 0; i < 5; i++) {
            Card c = makeCharCard(opponent, 3000, 2); // cost=2 on opponent's field (2 <= 3 → fires)
            gs.moveCard(c, opponent.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_FIELD_CHARACTER_COST, null, null, null,
                -3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw a card when opponent cost is 3 or less");
    }

    @Test
    void condition_ifFieldCharacterName_skips() {
        // Field has "luffy"; condition subtype checks for "zoro" → no match → skip
        Card c = makeNameCard(source, 3000, 0, "luffy");
        gs.moveCard(c, source.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "zoro", Condition.IF_FIELD_CHARACTER_NAME, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw when no field character named 'zoro'");
    }

    @Test
    void condition_ifFieldCharacterName_fires() {
        // Field has "luffy"; condition subtype checks for "luffy" → match → fires
        Card c = makeNameCard(source, 3000, 0, "luffy");
        gs.moveCard(c, source.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "luffy", Condition.IF_FIELD_CHARACTER_NAME, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw when field has character named 'luffy'");
    }

    @Test
    void condition_ifFieldCharacterNameRested_skips() {
        // Field has rested "luffy"; condition subtype checks for "zoro" → no match → skip
        Card c = makeNameCard(source, 3000, 0, "luffy");
        c.rest();
        gs.moveCard(c, source.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "zoro", Condition.IF_FIELD_CHARACTER_NAME_RESTED, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw when no rested field character named 'zoro'");
    }

    @Test
    void condition_ifFieldCharacterNameRested_fires() {
        // Field has rested "luffy"; condition subtype checks for "luffy" → match → fires
        Card c = makeNameCard(source, 3000, 0, "luffy");
        c.rest();
        gs.moveCard(c, source.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "luffy", Condition.IF_FIELD_CHARACTER_NAME_RESTED, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw when rested field character named 'luffy' exists");
    }

    @Test
    void condition_ifOpponentAttribute_skips() {
        // IF_OPPONENT_ATTRIBUTE checks the opponent's leader attribute
        opponent.setLeader(makeLeader(opponent, "opp-leader", "", Attribute.Slash, List.of(Color.Blue)));
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, "Strike", null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "Strike", Condition.IF_OPPONENT_ATTRIBUTE, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw when opponent leader attribute doesn't match");
    }

    @Test
    void condition_ifOpponentAttribute_fires() {
        // IF_OPPONENT_ATTRIBUTE checks the opponent's leader attribute
        opponent.setLeader(makeLeader(opponent, "opp-leader", "", Attribute.Slash, List.of(Color.Blue)));
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "Slash", Condition.IF_OPPONENT_ATTRIBUTE, null, null, null, 0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw when opponent leader attribute matches");
    }

    // ── THIS_BATTLE power boost ──────────────────────────────────────────────

    @Test
    void powerBoost_thisBattle_usesBoostBucket() {
        Card c = makeCharCard(source, 3000, 0);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.THIS_CARD, ZoneType.CHARACTER, CardType.CHARACTER, 0, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, 2000, t, null, Duration.THIS_BATTLE, null, null);
        EffectFactory.build(e, c).apply(gs, source);

        assertEquals(5000, c.getTotalPower(), "Battle boost should be included in total power");
        assertEquals(3000, c.getBasePower(), "Base power should remain unchanged");
    }

    @Test
    void powerBoost_thisTurn_usesTurnBucket() {
        Card c = makeCharCard(source, 3000, 0);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.THIS_CARD, ZoneType.CHARACTER, CardType.CHARACTER, 0, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, 2000, t, null, Duration.THIS_TURN, null, null);
        EffectFactory.build(e, c).apply(gs, source);

        assertEquals(5000, c.getTotalPower(), "Turn boost should be included in total power");
        c.clearPowerBoosts();
        assertEquals(3000, c.getTotalPower(), "After clearPowerBoosts() turn boost should be gone");
    }

    @Test
    void powerBoost_thisBattle_clearedAfterBattle() {
        engine.core.TurnManager tm = new engine.core.TurnManager(gs);
        engine.battle.BattleSystem battleSys = new engine.battle.BattleSystem(gs, tm);
        gs.setAbilityManager(new engine.core.AbilityManager(gs));

        // Give attacker a THIS_BATTLE boost
        Card attacker = makeCharCard(source, 3000, 0);
        Card target = makeCharCard(opponent, 2000, 0);
        gs.moveCard(attacker, source.getField());
        gs.moveCard(target, opponent.getField());
        target.rest();

        attacker.addBattlePowerBoost(1000); // manual injection
        assertEquals(4000, attacker.getTotalPower());

        // Resolve battle — attacker wins, target KO'd
        battleSys.resolve(attacker, target, 0);

        // Battle boost must be cleared after resolve()
        assertEquals(3000, attacker.getTotalPower(), "Battle boost must be cleared after resolve()");
    }

    @Test
    void powerReduce_thisBattle_usesBattleBucket() {
        Card c = makeCharCard(opponent, 5000, 0);
        gs.moveCard(c, opponent.getField());
        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_REDUCE, 2000, t, null, Duration.THIS_BATTLE, null, null);
        EffectFactory.build(e, null).apply(gs, source);

        assertEquals(3000, c.getTotalPower(), "Battle reduce should lower total power");
        c.clearBattlePowerBoosts();
        assertEquals(5000, c.getTotalPower(), "After clearing battle boosts, power should be restored");
    }
    // ── Target filters — name / subtype / attribute ──────────────────────────────

    @Test
    void matchName_exactMatch() {
        Card c = makeCharCard(source, 3000, 0);
        Card namedCard = makeNameCard(source, 10, 10, "luffy");
        Card wrongNamedCard = makeNameCard(source, 10, 10, "zoro");
        gs.moveCard(namedCard, source.getHand());
        gs.moveCard(wrongNamedCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, "luffy", null,
                null);
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(5, namedCard.getEffectiveCost(), "Card with matching name should have cost modified");
        assertEquals(10, wrongNamedCard.getEffectiveCost(), "Card without matching name should not be modified");
    }

    @Test
    void matchName_partialMatch() {
        Card c = makeCharCard(source, 3000, 0);
        Card multiNamedCard = makeNameCard(source, 10, 10, "Monkey D. Luffy");
        Card wrongMultiNamedCard = makeNameCard(source, 10, 10, "Roronoa Zoro");
        gs.moveCard(multiNamedCard, source.getHand());
        gs.moveCard(wrongMultiNamedCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, "Luffy", null,
                null);
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(5, multiNamedCard.getEffectiveCost(), "Card with matching name should have cost modified");
        assertEquals(10, wrongMultiNamedCard.getEffectiveCost(), "Card without matching name should not be modified");
    }

    @Test
    void matchSubtype_exactMatch() {
        Card c = makeCharCard(source, 3000, 0);
        Card subtypeCard = makeSubtypeCard(source, 10, 10, "pirate");
        Card wrongSubtypeCard = makeSubtypeCard(source, 10, 10, "marine");
        gs.moveCard(subtypeCard, source.getHand());
        gs.moveCard(wrongSubtypeCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, "pirate", null, null,
                null);
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(5, subtypeCard.getEffectiveCost(), "Card with matching subtype should have cost modified");
        assertEquals(10, wrongSubtypeCard.getEffectiveCost(), "Card without matching subtype should not be modified");
    }

    @Test
    void matchSubtype_partialMatch() {
        Card c = makeCharCard(source, 3000, 0);
        Card multiSubtypeCard = makeSubtypeCard(source, 10, 10, "pirate marine");
        Card wrongMultiSubtypeCard = makeSubtypeCard(source, 10, 10, "marine soldier");
        gs.moveCard(multiSubtypeCard, source.getHand());
        gs.moveCard(wrongMultiSubtypeCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, "pirate", null, null,
                null);
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(5, multiSubtypeCard.getEffectiveCost(), "Card with matching subtype should have cost modified");
        assertEquals(10, wrongMultiSubtypeCard.getEffectiveCost(),
                "Card without matching subtype should not be modified");
    }

    @Test
    void matchAttribute_exactMatch() {
        Card c = makeCharCard(source, 3000, 0);
        Card attributeCard = makeAttributeCard(source, 10, 10, Attribute.Slash);
        Card wrongAttributeCard = makeAttributeCard(source, 10, 10, Attribute.Special);
        gs.moveCard(attributeCard, source.getHand());
        gs.moveCard(wrongAttributeCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                Attribute.Slash, null);
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(5, attributeCard.getEffectiveCost(), "Card with matching attribute should have cost modified");
        assertEquals(10, wrongAttributeCard.getEffectiveCost(),
                "Card without matching attribute should not be modified");
    }

    // ── Conditions — leader state ─────────────────────────────────────────────
    @Test
    void conditionalLeader_colorCondition_fires() {
        source.setLeader(makeLeader(source, "test-leader", "", null, List.of(Color.Red, Color.Blue)));
        Card c = makeCharCard(source, 3000, 10);
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.COST_MODIFY, -8, t, Condition.IF_LEADER_MULTICOLORED, null, null, null, 0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(2, c.getEffectiveCost(), "Multicolored leader should apply cost reduction");
    }

    @Test
    void conditionalLeader_colorCondition_skips() {
        source.setLeader(makeLeader(source, "test-leader", "", null, List.of(Color.Red)));
        Card c = makeCharCard(source, 3000, 10);
        gs.moveCard(c, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.COST_MODIFY, -8, t, Condition.IF_LEADER_MULTICOLORED, null, null, null, 0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(10, c.getEffectiveCost(), "Single-color leader should not apply cost reduction");
    }

    @Test
    void conditionalLeader_typeCondition_fires() {
        source.setLeader(makeLeader(source, "test-leader", "pirate", null, List.of(Color.Red)));
        Card c = makeCharCard(source, 8000, 10);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, -4000, t, "pirate", Condition.IF_LEADER_TYPE, null, null, null, 0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(4000, c.getTotalPower(), "Leader with matching type should apply power reduction");
    }

    @Test
    void conditionalLeader_typeCondition_skips() {
        source.setLeader(makeLeader(source, "test-leader", "marine", null, List.of(Color.Blue)));
        Card c = makeCharCard(source, 8000, 10);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, -4000, t, "pirate", Condition.IF_LEADER_TYPE, null, null, null, 0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(8000, c.getTotalPower(), "Leader without matching type should not apply power reduction");
    }

    @Test
    void conditionalLeader_nameCondition_fires() {
        source.setLeader(makeLeader(source, "luffy", "", null, List.of(Color.Red)));
        Card c = makeCharCard(source, 8000, 10);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, 4000, t, "luffy", Condition.IF_LEADER_NAME, null, null, null, 0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(12000, c.getTotalPower(), "Leader with matching name should apply power boost");
    }

    @Test
    void conditionalLeader_nameCondition_skips() {
        source.setLeader(makeLeader(source, "zoro", "", null, List.of(Color.Green)));
        Card c = makeCharCard(source, 8000, 10);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, 4000, t, "luffy", Condition.IF_LEADER_NAME, null, null, null, 0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(8000, c.getTotalPower(), "Leader with non-matching name should not apply power boost");
    }

    @Test
    void conditionalLeader_attributeCondition_fires() {
        source.setLeader(makeLeader(source, "test-leader", "", Attribute.Slash, List.of(Color.Red)));
        Card c = makeCharCard(source, 8000, 10);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, 4000, t, "Slash", Condition.IF_LEADER_ATTRIBUTE, null, null, null,
                0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(12000, c.getTotalPower(), "Leader with matching attribute should apply power boost");
    }

    @Test
    void conditionalLeader_attributeCondition_skips() {
        source.setLeader(makeLeader(source, "test-leader", "", Attribute.Strike, List.of(Color.Blue)));
        Card c = makeCharCard(source, 8000, 10);
        gs.moveCard(c, source.getField());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.CHARACTER, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null,
                null, null);
        EffectData e = eff(EffectType.POWER_BOOST, 4000, t, "Slash", Condition.IF_LEADER_ATTRIBUTE, null, null, null,
                0);
        EffectFactory.build(e, c).apply(gs, source);
        assertEquals(8000, c.getTotalPower(), "Leader with non-matching attribute should not apply power boost");
    }

    @Test
    void condition_ifFieldCharacterPower_skips() {
        // Field has a 3000-power card; threshold is 5000 → no card meets it → skip
        Card c = makeCharCard(source, 3000, 0);
        gs.moveCard(c, source.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_FIELD_CHARACTER_POWER, null, null, null, 5000);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw when no field character has power >= 5000");
    }

    @Test
    void condition_ifFieldCharacterPower_fires() {
        // Field has a 6000-power card; threshold is 5000 → fires
        Card c = makeCharCard(source, 6000, 0);
        gs.moveCard(c, source.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_FIELD_CHARACTER_POWER, null, null, null, 5000);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw when a field character has power >= 5000");
    }

    @Test
    void condition_ifFieldCharacterCostCount_skips() {
        // 2 chars with cost=4; need ≥3 with cost≥3 → only 2 qualify → skip
        for (int i = 0; i < 2; i++) {
            gs.moveCard(makeCharCard(source, 3000, 4), source.getField());
        }
        gs.moveCard(makeCharCard(source, 3000, 1), source.getField()); // cost=1 doesn't qualify
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        // subtype="3" (minCost), conditionValue=3 (minCount)
        EffectData effect = eff(EffectType.DRAW, 1, t, "3", Condition.IF_FIELD_CHARACTER_COST_COUNT, null, null, null, 3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw when fewer than 3 field characters have cost >= 3");
    }

    @Test
    void condition_ifFieldCharacterCostCount_fires() {
        // 3 chars with cost=4; need ≥3 with cost≥3 → all 3 qualify → fires
        for (int i = 0; i < 3; i++) {
            gs.moveCard(makeCharCard(source, 3000, 4), source.getField());
        }
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "3", Condition.IF_FIELD_CHARACTER_COST_COUNT, null, null, null, 3);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw when 3 or more field characters have cost >= 3");
    }

    @Test
    void condition_ifOpponentFieldCharacterPower_skips() {
        // Opponent field has a 3000-power card; threshold is 5000 → skip
        Card c = makeCharCard(opponent, 3000, 0);
        gs.moveCard(c, opponent.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_FIELD_CHARACTER_POWER, null, null, null, 5000);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().getCards().size(), "Shouldn't draw when no opponent character has power >= 5000");
    }

    @Test
    void condition_ifOpponentFieldCharacterPower_fires() {
        // Opponent field has a 6000-power card; threshold is 5000 → fires
        Card c = makeCharCard(opponent, 6000, 0);
        gs.moveCard(c, opponent.getField());
        buildDeck(source, 5);
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, Condition.IF_OPPONENT_FIELD_CHARACTER_POWER, null, null, null, 5000);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(1, source.getHand().getCards().size(), "Should draw when an opponent character has power >= 5000");
    }

    // Field Condition Tests (e.g. IF_FIELD_CHARACTER_COST,
    // IF_FIELD_CHARACTER_POWER, etc.)
    @Test
    void condition_ifFieldCharacterType_fires() {
        Card charCard = makeSubtypeCard(source, 3000, 0, "pirate");
        gs.moveCard(charCard, source.getField());
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 3, t, "pirate", Condition.IF_FIELD_CHARACTER_TYPE, null, null, null,
                0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(3, source.getHand().size(), "Should draw 3 cards when character of type 'pirate' is on field");
    }

    @Test
    void condition_ifFieldCharacterType_skips() {
        Card marineCard = makeSubtypeCard(source, 3000, 0, "marine");
        gs.moveCard(marineCard, source.getField());
        for (int i = 0; i < 5; i++) {
            gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        }
        Card ifCard = makeEventCard(source, 0);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 3, t, "pirate", Condition.IF_FIELD_CHARACTER_TYPE, null, null, null,
                0);
        EffectFactory.build(effect, ifCard).apply(gs, source);
        assertEquals(0, source.getHand().size(), "Should not draw when no character of type 'pirate' is on field");
    }

    // ── Target filters — color ──────────────────────────────────────────────────
    @Test
    void colorFilter_singleColor_match() {
        Card redCard = makeColorCard(source, 10, 10, Color.Red, CardType.CHARACTER);
        Card blueCard = makeColorCard(source, 10, 10, Color.Blue, CardType.CHARACTER);
        gs.moveCard(redCard, source.getHand());
        gs.moveCard(blueCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                List.of(Color.Red));
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(5, redCard.getEffectiveCost(), "Card with matching color should have cost modified");
        assertEquals(10, blueCard.getEffectiveCost(), "Card without matching color should not be modified");
    }

    @Test
    void colorFilter_singleColor_exclude() {
        Card redCard = makeColorCard(source, 10, 10, Color.Red, CardType.CHARACTER);
        Card blueCard = makeColorCard(source, 10, 10, Color.Blue, CardType.CHARACTER);
        gs.moveCard(redCard, source.getHand());
        gs.moveCard(blueCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                List.of(Color.Green));
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(10, redCard.getEffectiveCost(), "Card with non-matching color should not be modified");
        assertEquals(10, blueCard.getEffectiveCost(), "Card with non-matching color should not be modified");
    }

    @Test
    void colorFilter_multiColor_matchesFirstColor() {
        Card multiColorCard = makeColorCard(source, 10, 10, List.of(Color.Red, Color.Blue), CardType.CHARACTER);
        Card wrongMultiColorCard = makeColorCard(source, 10, 10, List.of(Color.Green, Color.Yellow),
                CardType.CHARACTER);
        gs.moveCard(multiColorCard, source.getHand());
        gs.moveCard(wrongMultiColorCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                List.of(Color.Red));
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(5, multiColorCard.getEffectiveCost(), "Card with matching color should have cost modified");
        assertEquals(10, wrongMultiColorCard.getEffectiveCost(), "Card without matching color should not be modified");
    }

    @Test
    void colorFilter_multiColor_matchesSecondColor() {
        Card multiColorCard = makeColorCard(source, 10, 10, List.of(Color.Red, Color.Blue), CardType.CHARACTER);
        Card wrongMultiColorCard = makeColorCard(source, 10, 10, List.of(Color.Green, Color.Yellow),
                CardType.CHARACTER);
        gs.moveCard(multiColorCard, source.getHand());
        gs.moveCard(wrongMultiColorCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                List.of(Color.Blue));
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(5, multiColorCard.getEffectiveCost(), "Card with matching color should have cost modified");
        assertEquals(10, wrongMultiColorCard.getEffectiveCost(), "Card without matching color should not be modified");
    }

    @Test
    void colorFilter_multiColor_matchesBothColors() {
        Card multiColorCard = makeColorCard(source, 10, 10, List.of(Color.Red, Color.Blue), CardType.CHARACTER);
        Card wrongMultiColorCard = makeColorCard(source, 10, 10, List.of(Color.Green, Color.Yellow),
                CardType.CHARACTER);
        gs.moveCard(multiColorCard, source.getHand());
        gs.moveCard(wrongMultiColorCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                List.of(Color.Red, Color.Blue));
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(5, multiColorCard.getEffectiveCost(), "Card with matching colors should have cost modified");
        assertEquals(10, wrongMultiColorCard.getEffectiveCost(), "Card without matching colors should not be modified");
    }

    @Test
    void colorFilter_multiColor_excludedWhenNoColorMatches() {
        Card multiColorCard = makeColorCard(source, 10, 10, List.of(Color.Red, Color.Yellow), CardType.CHARACTER);
        gs.moveCard(multiColorCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                List.of(Color.Green));
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(10, multiColorCard.getEffectiveCost(), "Card with no matching colors should not be modified");
    }

    @Test
    void colorFilter_nullFilter_passesAll() {
        Card redCard = makeColorCard(source, 10, 10, Color.Red, CardType.CHARACTER);
        Card blueCard = makeColorCard(source, 10, 10, Color.Blue, CardType.CHARACTER);
        gs.moveCard(redCard, source.getHand());
        gs.moveCard(blueCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 2, 0, 0, 0, 0, null, null, null,
                null);
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(5, redCard.getEffectiveCost(), "Without color filter, all cards should be modified");
        assertEquals(5, blueCard.getEffectiveCost(), "Without color filter, all cards should be modified");
    }

    // ── IF_NOT_FIELD_CHARACTER_NAME ──────────────────────────────────────────────

    @Test
    void condition_ifNotFieldCharacterName_skips_ownField() {
        // Named card exists on SOURCE's own field → condition false → no draw
        Card luffy = makeNameCard(source, 5000, 3, "Monkey.D.Luffy");
        gs.moveCard(luffy, source.getField());
        buildDeck(source, 5);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "Monkey.D.Luffy",
                Condition.IF_NOT_FIELD_CHARACTER_NAME, null, null, null, 0);
        EffectFactory.build(effect, null).apply(gs, source);
        assertEquals(0, source.getHand().size(),
                "Should not draw when named card is on own field");
    }

    @Test
    void condition_ifNotFieldCharacterName_skips_opponentField() {
        // Named card exists on OPPONENT's field → condition false → no draw
        Card luffy = makeNameCard(opponent, 5000, 3, "Monkey.D.Luffy");
        gs.moveCard(luffy, opponent.getField());
        buildDeck(source, 5);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "Monkey.D.Luffy",
                Condition.IF_NOT_FIELD_CHARACTER_NAME, null, null, null, 0);
        EffectFactory.build(effect, null).apply(gs, source);
        assertEquals(0, source.getHand().size(),
                "Should not draw when named card is on opponent's field");
    }

    @Test
    void condition_ifNotFieldCharacterName_fires() {
        // Named card absent from both fields → condition true → draw fires
        buildDeck(source, 5);
        Target t = tgt(Target.TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.DRAW, 1, t, "Monkey.D.Luffy",
                Condition.IF_NOT_FIELD_CHARACTER_NAME, null, null, null, 0);
        EffectFactory.build(effect, null).apply(gs, source);
        assertEquals(1, source.getHand().size(),
                "Should draw when named card is absent from both fields");
    }

    // ── NEGATE (Group 1 — targeted THIS_TURN) ───────────────────────────────────

    /** Helper: build a minimal Ability with the given trigger and attach it to card. */
    private Ability attachAbility(Card card, Trigger trigger) {
        AbilityData data = new AbilityData(trigger, 0, null, false, null, null, List.of());
        Ability ability = new Ability(data);
        card.addAbility(ability);
        return ability;
    }

    @Test
    void negate_setsAbilitiesNegatedOnTargetCard() {
        // NEGATE targeting an opponent's Character sets isNegated() on every ability
        Card oppChar = makeCharCard(opponent, 4000, 2);
        Ability a1 = attachAbility(oppChar, Trigger.ON_PLAY);
        Ability a2 = attachAbility(oppChar, Trigger.WHEN_ATTACKING);
        gs.moveCard(oppChar, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                1, 0, 0, 0, 0, null, null, null, null);
        EffectData effect = eff(EffectType.NEGATE, 0, t, null, null, null, null, 0);
        EffectFactory.build(effect, null).apply(gs, source);

        assertTrue(a1.isNegated(), "ON_PLAY ability should be negated");
        assertTrue(a2.isNegated(), "WHEN_ATTACKING ability should be negated");
    }

    @Test
    void negate_doesNotAffectUntargetedCards() {
        // Only the targeted card's abilities are negated; other field cards are unaffected
        Card oppChar1 = makeCharCard(opponent, 4000, 2);
        Card oppChar2 = makeCharCard(opponent, 5000, 3);
        Ability a1 = attachAbility(oppChar1, Trigger.ON_PLAY);
        Ability a2 = attachAbility(oppChar2, Trigger.ON_PLAY);
        gs.moveCard(oppChar1, opponent.getField());
        gs.moveCard(oppChar2, opponent.getField());

        // max=1 so only one card is targeted (whichever resolveTargets picks first)
        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                1, 0, 0, 4000, 0, null, null, null, null);
        EffectData effect = eff(EffectType.NEGATE, 0, t, null, null, null, null, 0);
        EffectFactory.build(effect, null).apply(gs, source);

        // oppChar1 has maxPower=4000 filter so it matches; oppChar2 (5000) does not
        assertTrue(a1.isNegated(), "Targeted card's ability should be negated");
        assertFalse(a2.isNegated(), "Untargeted card's ability should not be negated");
    }

    @Test
    void negate_resetsTurn() {
        // isNegated is cleared by Ability.resetTurn() (called during REFRESH phase)
        Card oppChar = makeCharCard(opponent, 4000, 2);
        Ability a = attachAbility(oppChar, Trigger.ON_PLAY);
        gs.moveCard(oppChar, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.NEGATE, 0, t, null, null, null, null, 0), null)
                .apply(gs, source);
        assertTrue(a.isNegated(), "Ability should be negated after NEGATE fires");

        a.resetTurn();
        assertFalse(a.isNegated(), "resetTurn() should clear isNegated");
    }

    @Test
    void colorFilter_combinedWithCardType() {
        Card redCharCard = makeColorCard(source, 10, 10, Color.Red, CardType.CHARACTER);
        Card blueEventCard = makeColorCard(source, 10, 10, Color.Blue, CardType.EVENT);
        gs.moveCard(redCharCard, source.getHand());
        gs.moveCard(blueEventCard, source.getHand());
        Target t = tgt(Target.TargetPlayer.SELF, ZoneType.HAND, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null,
                List.of(Color.Red));
        EffectData e = eff(EffectType.COST_MODIFY, -5, t, null, null, null, null, 0);
        EffectFactory.build(e, null).apply(gs, source);
        assertEquals(5, redCharCard.getEffectiveCost(), "Red character card should be modified");
        assertEquals(10, blueEventCard.getEffectiveCost(),
                "Blue event card should not be modified due to card type filter");
    }

    @Test
    void negate_negatedCard_abilitySkippedByDispatch() {
        // After NEGATE fires, dispatching the card's trigger should be a no-op
        gs.moveCard(TestUtils.makeCard(source, 1000), source.getDeck());
        Card oppChar = makeCharCard(opponent, 4000, 2);
        EffectData draw = new EffectData(EffectType.DRAW, 1, null, null, null, null, null, null, 0);
        AbilityData abilityData = new AbilityData(Trigger.ON_PLAY, 0, null, false, null, null, List.of(draw));
        oppChar.addAbility(new Ability(abilityData));
        gs.moveCard(oppChar, opponent.getField());

        // Negate the card
        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                1, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.NEGATE, 0, t, null, null, null, null, 0), null)
                .apply(gs, source);

        // Dispatch should skip the negated ability
        AbilityManager am = new AbilityManager(gs);
        gs.setAbilityManager(am);
        am.dispatch(Trigger.ON_PLAY, oppChar, opponent);

        assertTrue(opponent.getHand().getCards().isEmpty(), "Negated ability should not fire");
    }

    @Test
    void negate_allCardsOnField_abilitiesNegated() {
        // When max covers all field cards, every matching card's abilities are negated
        Card oppChar1 = makeCharCard(opponent, 3000, 1);
        Card oppChar2 = makeCharCard(opponent, 4000, 2);
        Ability a1 = attachAbility(oppChar1, Trigger.ON_PLAY);
        Ability a2 = attachAbility(oppChar2, Trigger.ON_PLAY);
        gs.moveCard(oppChar1, opponent.getField());
        gs.moveCard(oppChar2, opponent.getField());

        Target t = tgt(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                2, 0, 0, 0, 0, null, null, null, null);
        EffectFactory.build(eff(EffectType.NEGATE, 0, t, null, null, null, null, 0), null)
                .apply(gs, source);

        assertTrue(a1.isNegated(), "First card's ability should be negated");
        assertTrue(a2.isNegated(), "Second card's ability should be negated");
    }

    // ── Alternative filters: "a (Slash) attribute card or a green Event" ──

    private static Target filter(CardType type, Attribute attribute, List<Color> colors) {
        return new Target(null, null, type, 0, 0, 0, 0, 0, null, null, attribute, colors);
    }

    private static Target anyOf(int maxCost, Target... alternatives) {
        return new Target(Target.TargetPlayer.SELF, ZoneType.DECK, null, 1, maxCost, 0, 0, 0, null, null, null, null,
                null, false, false, false, false, null, List.of(alternatives));
    }

    @Test
    void anyOf_aCardMatchesIfItPassesOneAlternative_andTheTargetsOwnFilters() {
        Target slashOrGreenEvent = anyOf(0, filter(null, Attribute.Slash, null),
                filter(CardType.EVENT, null, List.of(Color.Green)));
        Card slash = makeAttributeCard(source, 5000, 5, Attribute.Slash);
        Card greenEvent = makeColorCard(source, 0, 2, Color.Green, CardType.EVENT);
        Card redEvent = makeColorCard(source, 0, 2, Color.Red, CardType.EVENT);
        Card strike = makeAttributeCard(source, 5000, 5, Attribute.Strike);

        assertTrue(EffectFactory.matches(slash, slashOrGreenEvent));
        assertTrue(EffectFactory.matches(greenEvent, slashOrGreenEvent));
        assertFalse(EffectFactory.matches(redEvent, slashOrGreenEvent));
        assertFalse(EffectFactory.matches(strike, slashOrGreenEvent));

        Target cheap = anyOf(3, filter(null, Attribute.Slash, null), filter(CardType.EVENT, null, List.of(Color.Green)));
        assertFalse(EffectFactory.matches(slash, cheap), "the target's own cost bound still applies");
        assertTrue(EffectFactory.matches(greenEvent, cheap));
    }

    @Test
    void anyOf_isReadFromJson_andAPlayFromTheHandKeepsIt() throws Exception {
        Target t = new com.fasterxml.jackson.databind.ObjectMapper().readValue(
                "{\"player\": \"SELF\", \"max\": 1, \"anyOf\": [{\"attribute\": \"Slash\"}, "
                        + "{\"cardType\": \"EVENT\", \"colors\": [\"Green\"]}]}", Target.class);
        assertEquals(2, t.anyOf().size());
        assertEquals(Attribute.Slash, t.anyOf().get(0).attribute());

        Card strike = makeAttributeCard(source, 3000, 2, Attribute.Strike);
        Card slash = makeAttributeCard(source, 4000, 2, Attribute.Slash);
        gs.moveCard(strike, source.getHand());
        gs.moveCard(slash, source.getHand());
        EffectData play = new EffectData(EffectType.PLAY_CARD, 0, t, null, null, null, null, null, 0);
        EffectFactory.build(play, null).apply(gs, source);
        assertTrue(source.getField().getCards().contains(slash));
        assertTrue(source.getHand().getCards().contains(strike), "the zone added for a play keeps the alternatives");
    }
}
