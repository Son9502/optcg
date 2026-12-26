package engine.core;

import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Ability;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Requirement;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.keywords.Keyword;
import engine.cards.types.Attribute;
import engine.cards.types.CardType;
import engine.player.Player;
import engine.zones.ZoneType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Always-on effects: applied while their condition holds, gone as soon as it doesn't. */
class ContinuousEffectsTest {

    private Player p1;
    private Player p2;
    private GameState gs;

    @BeforeEach
    void setUp() {
        p1 = new Player("p1");
        p2 = new Player("p2");
        CardData leaderData = new CardData("L-001", "SET", "Leader", "", "", "Set",
                null, CardType.LEADER, null, null, 0, 5000, 4, null, 0.0, null);
        p1.setLeader(new Leader("l1", leaderData, p1));
        p2.setLeader(new Leader("l2", leaderData, p2));
        gs = new GameState(p1, p2);
        gs.setAbilityManager(new AbilityManager(gs));
        gs.setActivePlayer(p1);
    }

    private static EffectData effect(EffectType type, int value, Target target, Condition cond, int condValue,
                                     Keyword keyword) {
        return new EffectData(type, value, target, null, cond, null, keyword, null, condValue);
    }

    private static Card card(Player owner, int cost, int power, int don, Condition abilityCond, EffectData... effects) {
        AbilityData ad = new AbilityData(Trigger.PASSIVE, don, null, false, abilityCond, null, List.of(effects));
        CardData data = new CardData("TEST-CE", "TEST-SET", "TestCard", "", "", "TestSet",
                null, CardType.CHARACTER, null, null, cost, power, 0, null, 0.0, List.of(ad));
        Card c = new Card("c-ce-" + power, data, owner);
        c.addAbility(new Ability(ad));
        return c;
    }

    private static Target thisCard() {
        return new Target(TargetPlayer.THIS_CARD, null, null, 1, 0, 0, 0, 0, null, null, null, null);
    }

    @Test
    void opponentsTurnBoost_appliesOnlyOnTheOpponentsTurn() {
        Card c = card(p1, 2, 4000, 0, Condition.OPPONENTS_TURN,
                effect(EffectType.POWER_BOOST, 2000, null, null, 0, null));
        p1.getField().add(c);

        gs.refreshContinuous();
        assertEquals(4000, c.getTotalPower());

        gs.setActivePlayer(p2);
        assertEquals(6000, c.getTotalPower());

        gs.setActivePlayer(p1);
        assertEquals(4000, c.getTotalPower(), "the boost ends with the condition");
    }

    @Test
    void donRequirement_grantsTheKeywordOnlyWithEnoughDonGiven() {
        Card c = card(p1, 2, 4000, 2, null,
                effect(EffectType.GRANT_KEYWORD, 0, thisCard(), null, 0, Keyword.RUSH));
        gs.moveCard(c, p1.getHand());
        gs.playCardFree(p1, c);
        BattleSystem battle = new BattleSystem(gs, new TurnManager(gs));
        assertFalse(battle.canAttack(c));

        gs.attachDon(c, new DonCard(p1));
        assertFalse(c.hasKeyword(Keyword.RUSH));
        gs.attachDon(c, new DonCard(p1));
        assertTrue(c.hasKeyword(Keyword.RUSH));
        assertTrue(battle.canAttack(c), "Rush gained mid-turn lets it attack the turn it was played");
    }

    @Test
    void handCountCondition_cannotAttackWhileTheHandIsLarge() {
        Card c = card(p1, 2, 4000, 0, null,
                effect(EffectType.GRANT_KEYWORD, 0, thisCard(), Condition.IF_HAND_COUNT, 5, Keyword.CANNOT_ATTACK));
        p1.getField().add(c);
        for (int i = 0; i < 4; i++) p1.getHand().add(engine.TestUtils.makeCard(p1, 1000));
        gs.refreshContinuous();
        assertFalse(c.hasKeyword(Keyword.CANNOT_ATTACK));

        p1.getHand().add(engine.TestUtils.makeCard(p1, 1000));
        gs.refreshContinuous();
        assertTrue(c.hasKeyword(Keyword.CANNOT_ATTACK));
    }

    @Test
    void costInHand_lowersThePlayCostAndStopsOnceItLeavesTheHand() {
        Target inHand = new Target(TargetPlayer.THIS_CARD, ZoneType.HAND, null, 1, 0, 0, 0, 0, null, null, null, null);
        Card c = card(p1, 5, 6000, 0, null, effect(EffectType.COST_MODIFY, -3, inHand, null, 0, null));
        gs.moveCard(c, p1.getHand());
        gs.refreshContinuous();
        assertEquals(2, c.getEffectiveCost());

        gs.moveCard(c, p1.getField());
        assertEquals(5, c.getEffectiveCost());
    }

    @Test
    void leaderBoost_reachesTheLeaderButNotWhenTheSourceLeaves() {
        Target yourLeader = new Target(TargetPlayer.SELF, null, CardType.LEADER, 1, 0, 0, 0, 0, null, null, null, null);
        Card c = card(p1, 2, 3000, 0, Condition.YOUR_TURN,
                effect(EffectType.POWER_BOOST, 1000, yourLeader, null, 0, null));
        p1.getField().add(c);
        gs.refreshContinuous();
        assertEquals(6000, p1.getLeader().getTotalPower());
        assertEquals(5000, p2.getLeader().getTotalPower());
        assertEquals(3000, c.getTotalPower());

        gs.moveCard(c, p1.getTrash());
        assertEquals(5000, p1.getLeader().getTotalPower());
    }

    @Test
    void opponentsCharacters_eachLosePower() {
        Target theirs = new Target(TargetPlayer.OPPONENT, null, CardType.CHARACTER, 1, 0, 0, 0, 0, null, null, null, null);
        Card c = card(p1, 2, 3000, 0, null, effect(EffectType.POWER_REDUCE, 1000, theirs, null, 0, null));
        Card a = card(p2, 2, 4000, 0, null);
        Card b = card(p2, 2, 2000, 0, null);
        p1.getField().add(c);
        p2.getField().add(a);
        p2.getField().add(b);
        gs.refreshContinuous();
        assertEquals(3000, a.getTotalPower());
        assertEquals(1000, b.getTotalPower());
        assertEquals(5000, p2.getLeader().getTotalPower(), "Characters only");
    }

    @Test
    void negatedAbility_appliesNothing() {
        Card c = card(p1, 2, 4000, 0, null, effect(EffectType.POWER_BOOST, 2000, null, null, 0, null));
        p1.getField().add(c);
        gs.refreshContinuous();
        assertEquals(6000, c.getTotalPower());

        c.getAbilities().forEach(a -> a.setNegated(true));
        gs.refreshContinuous();
        assertEquals(4000, c.getTotalPower());
    }

    // ── Passive restrictions: battle K.O. protection and "cannot be played by effects" ──

    private Card fighter(Player owner, Attribute attribute) {
        CardData data = new CardData("TEST-AT", "TEST-SET", "Fighter", "", "", "TestSet",
                null, CardType.CHARACTER, attribute, null, 3, 5000, 0, null, 0.0, List.of());
        Card c = new Card("c-at-" + attribute, data, owner);
        owner.getField().add(c);
        return c;
    }

    private static Requirement attackerIs(Requirement.Compare compare, int value, Attribute attribute) {
        return new Requirement(Requirement.Kind.ATTACKER, null, compare, value,
                new Target(TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, attribute, null));
    }

    private static EffectData protection(Requirement... requirements) {
        return new EffectData(EffectType.PREVENT_KO, 0, thisCard(), ContinuousEffects.IN_BATTLE, null, null, null,
                null, 0, List.of(requirements));
    }

    @Test
    void battleProtection_byAnAttribute_holdsOnlyAgainstAttackersWithIt() {
        Card guard = card(p1, 3, 3000, 0, null, protection(attackerIs(null, 0, Attribute.Slash)));
        p1.getField().add(guard);
        guard.rest();
        Card slash = fighter(p2, Attribute.Slash);
        Card strike = fighter(p2, Attribute.Strike);
        gs.setActivePlayer(p2);
        BattleSystem battle = new BattleSystem(gs, new TurnManager(gs));

        battle.resolve(slash, guard, 0);
        assertTrue(p1.getField().getCards().contains(guard), "a (Slash) attacker can't K.O. it in battle");
        battle.resolve(strike, guard, 0);
        assertFalse(p1.getField().getCards().contains(guard), "any other attacker can");
    }

    @Test
    void battleProtection_withoutAnAttribute_andItsOtherRequirements() {
        // "cannot be K.O.'d in battle by Characters without the (Special) attribute", while you have 2+ Life
        Requirement lifeTwo = new Requirement(Requirement.Kind.LIFE, null, Requirement.Compare.AT_LEAST, 2, null);
        Card guard = card(p1, 3, 3000, 0, null,
                protection(attackerIs(Requirement.Compare.EXACTLY, 0, Attribute.Special), lifeTwo));
        p1.getField().add(guard);
        Card special = fighter(p2, Attribute.Special);
        Card strike = fighter(p2, Attribute.Strike);

        assertFalse(ContinuousEffects.protectedInBattle(gs, guard, strike), "no Life: its requirement fails");
        p1.getLife().add(engine.TestUtils.makeCard(p1, 1000));
        p1.getLife().add(engine.TestUtils.makeCard(p1, 1000));
        assertTrue(ContinuousEffects.protectedInBattle(gs, guard, strike));
        assertFalse(ContinuousEffects.protectedInBattle(gs, guard, special));
        assertTrue(ContinuousEffects.handled(protection()), "the readiness report counts it as acted on");
    }

    @Test
    void preventKo_withoutInBattle_isNotABattleProtection() {
        // The compiler writes this for "cannot be K.O.'d by effects" too: battles must not read it
        EffectData unmarked = new EffectData(EffectType.PREVENT_KO, 0, thisCard(), null, null, null, null, null, 0);
        Card guard = card(p1, 3, 3000, 0, null, unmarked);
        p1.getField().add(guard);
        assertFalse(ContinuousEffects.protectedInBattle(gs, guard, fighter(p2, Attribute.Strike)));
        assertFalse(ContinuousEffects.handled(unmarked));
    }

    @Test
    void notPlayedByEffects_keepsTheCardOutOfAPlayFromTheHand_butNotFromTheTrash() {
        Target inHand = new Target(TargetPlayer.THIS_CARD, ZoneType.HAND, null, 1, 0, 0, 0, 0, null, null, null, null);
        EffectData restriction = new EffectData(EffectType.RESTRICT, 0, inHand,
                ContinuousEffects.NOT_PLAYED_BY_EFFECTS, null, null, null, null, 0);
        Card stubborn = card(p1, 3, 4000, 0, null, restriction);
        Card other = card(p1, 2, 3000, 0, null);
        gs.moveCard(stubborn, p1.getHand());
        gs.moveCard(other, p1.getHand());

        EffectFactory.build(play(ZoneType.HAND, 0), null).apply(gs, p1);
        assertTrue(p1.getHand().getCards().contains(stubborn));
        assertTrue(p1.getField().getCards().contains(other), "the other card is played");

        gs.moveCard(stubborn, p1.getTrash());
        EffectFactory.build(play(ZoneType.TRASH, 1), null).apply(gs, p1);
        assertTrue(p1.getField().getCards().contains(stubborn), "the restriction holds only in the hand");
        assertTrue(ContinuousEffects.handled(restriction));
    }

    private static EffectData play(ZoneType from, int max) {
        return new EffectData(EffectType.PLAY_CARD, 0,
                new Target(TargetPlayer.SELF, from, CardType.CHARACTER, max, 0, 0, 0, 0, null, null, null, null),
                null, null, null, null, null, 0);
    }
}
