package engine.core;

import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Ability;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.keywords.Keyword;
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
}
