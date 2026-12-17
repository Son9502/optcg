package engine.core;

import engine.TestUtils;
import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Cost;
import engine.cards.effects.Duration;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.types.CardType;
import engine.player.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Audit E9–E12: turn-long restrictions, a cost bound counted from the game, "base power
 * becomes N", and turning a Life card face-up as a cost.
 */
class TurnRulesTest {

    private Player p1;
    private Player p2;
    private GameState gs;
    private BattleSystem battle;

    @BeforeEach
    void setUp() {
        p1 = new Player("p1");
        p2 = new Player("p2");
        p1.setLeader(new Leader("l1", data(CardType.LEADER, 0, 5000), p1));
        p2.setLeader(new Leader("l2", data(CardType.LEADER, 0, 5000), p2));
        gs = new GameState(p1, p2);
        gs.setAbilityManager(new AbilityManager(gs));
        battle = new BattleSystem(gs, new TurnManager(gs)); // p1's turn: p2 defends
    }

    private static CardData data(CardType type, int cost, int power) {
        return new CardData("TEST-TR", "TEST-SET", "TestCard", "", "", "TestSet",
                null, type, null, null, cost, power, 0, 1000, 0.0, null);
    }

    private Card character(Player owner, int cost, int power) {
        Card c = new Card("c-tr-" + cost + "-" + power, data(CardType.CHARACTER, cost, power), owner);
        gs.moveCard(c, owner.getField());
        return c;
    }

    private static Target target(TargetPlayer who, CardType type, int max) {
        return new Target(who, null, type, max, 0, 0, 0, 0, null, null, null, null);
    }

    private static EffectData effect(EffectType type, int value, Target t, String subtype, Condition c, Duration d) {
        return new EffectData(type, value, t, subtype, c, d, null, null, 0);
    }

    private static Cost cost(Cost.CostType type, int amount) {
        Cost c = new Cost();
        c.type = type;
        c.amount = amount;
        return c;
    }

    // ── E12: turn a Life card face-up ────────────────────────────────────────

    @Test
    void lifeFaceUpCost_turnsTheTopCardFaceUp_andCantBePaidTwiceOnTheSameCard() {
        Card top = TestUtils.makeCard(p1, 1000);
        Card under = TestUtils.makeCard(p1, 2000);
        p1.getLife().add(under);
        p1.getLife().add(top); // add puts a card on top
        List<Cost> faceUp = List.of(cost(Cost.CostType.LIFE_FACE_UP, 1));

        assertTrue(gs.payActivationCost(p1, faceUp, null));
        assertTrue(top.isFaceUp(), "index 0 is the top of the Life area");
        assertFalse(under.isFaceUp());
        assertEquals(2, p1.getLife().size(), "the card stays in Life");
        assertFalse(gs.canAffordActivation(p1, faceUp, null), "the top card is already face-up");
    }

    // ── E11: base power becomes N ────────────────────────────────────────────

    @Test
    void basePowerBecomesN_replacesThePrintedPower_andKeepsBoostsOnTop() {
        Card c = character(p1, 3, 4000);
        c.addPowerBoost(1000);
        EffectFactory.build(effect(EffectType.SET_BASE_POWER, 7000, target(TargetPlayer.THIS_CARD, null, 1),
                null, null, Duration.THIS_TURN), c).apply(gs, p1);

        assertEquals(7000, c.getBasePower());
        assertEquals(8000, c.getPowerWithEffects(), "+1000 still applies on the new base");
        c.clearPowerBoosts();
        assertEquals(4000, c.getBasePower(), "a turn-long base power ends with the turn's boosts");
    }

    @Test
    void basePowerUntilTheOpponentsNextTurn_outlastsThisTurn() {
        Leader leader = p1.getLeader();
        EffectFactory.build(effect(EffectType.SET_BASE_POWER, 7000, target(TargetPlayer.SELF, CardType.LEADER, 1),
                null, null, Duration.OPPONENTS_NEXT_TURN), null).apply(gs, p1);

        leader.clearPowerBoosts();
        assertEquals(7000, leader.getBasePower());
        leader.clearBonusPowerOpponentTurn();
        assertEquals(5000, leader.getBasePower());
    }

    // ── E10: a cost bound counted from the game ──────────────────────────────

    @Test
    void costUpToTheOpponentsLifeCount_isCountedWhenTheEffectResolves() {
        Card cheap = character(p2, 2, 3000);
        Card dear = character(p2, 4, 5000);
        for (int i = 0; i < 3; i++) p2.getLife().add(TestUtils.makeCard(p2, 1000));
        Target bound = new Target(TargetPlayer.OPPONENT, null, CardType.CHARACTER, 0, 0, 0, 0, 0, null, null, null,
                null, null, false, false, false, false, Target.CostBound.OPPONENT_LIFE);

        EffectFactory.build(effect(EffectType.KO, 0, bound, null, null, null), null).apply(gs, p1);
        assertTrue(p2.getTrash().getCards().contains(cheap), "cost 2 is within 3 Life");
        assertTrue(p2.getField().getCards().contains(dear), "cost 4 isn't");

        p2.getLife().remove();
        p2.getLife().remove();
        Card two = character(p2, 2, 3000);
        EffectFactory.build(effect(EffectType.KO, 0, bound, null, null, null), null).apply(gs, p1);
        assertTrue(p2.getField().getCards().contains(two), "with 1 Life left, cost 2 is out of reach");
    }

    // ── E9: turn-long restrictions ───────────────────────────────────────────

    @Test
    void noDonActiveByCharacters_stopsCharacterEffects_butNotTheLeaders() {
        DonCard don = new DonCard(p1);
        p1.getCost().add(don);
        don.rest();
        Card ch = character(p1, 3, 4000);
        EffectData setActive = effect(EffectType.SET_DON_ACTIVE, 1, null, null, null, null);

        EffectFactory.build(effect(EffectType.RESTRICT, 0, null, "NO_DON_ACTIVE_BY_CHARACTERS", null, Duration.THIS_TURN), ch)
                .apply(gs, p1);
        EffectFactory.build(setActive, ch).apply(gs, p1);
        assertTrue(don.isRested(), "a Character's effect can't set it active");

        EffectFactory.build(setActive, p1.getLeader()).apply(gs, p1);
        assertFalse(don.isRested(), "the Leader's effect still can");
    }

    @Test
    void cannotAttackCharactersUpToABaseCost_removesThemAsTargets() {
        Card low = character(p2, 7, 3000);
        Card high = character(p2, 8, 3000);
        low.rest();
        high.rest();
        Leader leader = p1.getLeader();
        EffectFactory.build(effect(EffectType.RESTRICT, 7, target(TargetPlayer.THIS_CARD, null, 1),
                "NO_ATTACK_ON_CHARACTERS", null, Duration.THIS_TURN), leader).apply(gs, p1);

        List<Card> targets = battle.getValidTargets(p2, leader);
        assertFalse(targets.contains(low));
        assertTrue(targets.contains(high));
        assertTrue(targets.contains(p2.getLeader()));

        leader.clearTurnRestrictions();
        assertTrue(battle.getValidTargets(p2, leader).contains(low));
    }

    @Test
    void battlingAnOpponentsCharacter_isRememberedForTheTurn() {
        Leader leader = p1.getLeader();
        Card defender = character(p2, 3, 1000);
        EffectData unrest = effect(EffectType.UNREST, 0, target(TargetPlayer.THIS_CARD, null, 1),
                null, Condition.IF_BATTLED_CHARACTER, null);

        leader.rest();
        EffectFactory.build(unrest, leader).apply(gs, p1);
        assertTrue(leader.isRested(), "no battle yet");

        battle.resolve(leader, defender, 0);
        assertTrue(leader.battledCharacterThisTurn());
        assertFalse(defender.battledCharacterThisTurn(), "the defender battled a Leader, not a Character");
        EffectFactory.build(unrest, leader).apply(gs, p1);
        assertFalse(leader.isRested(), "after battling a Character it sets itself active");
    }

    @Test
    void turnRestrictions_endWithTheTurn_onBothSides() {
        TurnManager tm = new TurnManager(gs);
        for (int i = 0; i < 3; i++) p1.getDeck().add(TestUtils.makeCard(p1, 1000));
        Leader leader = p1.getLeader();
        Card theirs = character(p2, 3, 1000);
        leader.markBattledCharacter();
        theirs.markBattledCharacter();
        p1.setNoDonActiveByCharacters(true);

        Player first = tm.getActivePlayer();
        while (tm.getActivePlayer() == first) tm.advancePhase();

        assertFalse(leader.battledCharacterThisTurn());
        assertFalse(theirs.battledCharacterThisTurn());
        assertFalse(p1.noDonActiveByCharacters());
    }
}
