package engine.core;

import engine.TestUtils;
import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Ability;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
import engine.cards.effects.Duration;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.types.CardType;
import engine.player.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The attack step's [On Your Opponent's Attack], event triggers, and reveal / filtered trash costs. */
class EventTriggersTest {

    private Player p1;
    private Player p2;
    private GameState gs;
    private BattleSystem battle;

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
        TurnManager turns = new TurnManager(gs); // p1's turn
        battle = new BattleSystem(gs, turns);
        for (int i = 0; i < 5; i++) {
            p1.getDeck().add(TestUtils.makeCard(p1, 1000));
            p2.getDeck().add(TestUtils.makeCard(p2, 1000));
        }
    }

    private static final Target SELF = new Target(TargetPlayer.THIS_CARD, null, null, 1, 0, 0, 0, 0, null, null, null, null);

    private static EffectData draw() {
        return new EffectData(EffectType.DRAW, 1, new Target(TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0, null, null, null, null),
                null, null, null, null, null, 0);
    }

    private static EffectData boostSelf(int n) {
        return new EffectData(EffectType.POWER_BOOST, n, SELF, null, null, Duration.THIS_TURN, null, null, 0);
    }

    private static AbilityData ability(Trigger t, int don, List<Cost> costs, Condition cond, EffectData... effects) {
        return new AbilityData(t, don, costs, false, cond, null, List.of(effects));
    }

    private static Cost cost(Cost.CostType type, int amount, Target filter) {
        Cost c = new Cost();
        c.type = type;
        c.amount = amount;
        c.filter = filter;
        return c;
    }

    private void give(Card card, AbilityData a) {
        card.addAbility(new Ability(a));
    }

    private Card onField(Player owner, int power, AbilityData a) {
        Card c = TestUtils.makeCardWithAbility(owner, power, a);
        gs.moveCard(c, owner.getField());
        return c;
    }

    private void lifeCards(Player p, int n) {
        for (int i = 0; i < n; i++) gs.moveCard(TestUtils.makeCard(p, 1000), p.getLife());
    }

    // ── [On Your Opponent's Attack] ─────────────────────────────────────────

    @Test
    void opponentsAttack_firesBeforeTheBattle_soItsPowerCounts() {
        give(p2.getLeader(), ability(Trigger.OPPONENTS_ATTACK, 0, null, null, boostSelf(2000)));
        lifeCards(p2, 2);
        Card attacker = onField(p1, 6000, null);

        battle.resolve(attacker, p2.getLeader(), 0);
        assertEquals(2, p2.getLife().size(), "7000 defends against 6000");
    }

    @Test
    void opponentsAttack_needsItsDon_andPaysItsCost() {
        Cost trash = cost(Cost.CostType.TRASH, 1, null);
        give(p2.getLeader(), ability(Trigger.OPPONENTS_ATTACK, 1, List.of(trash), null, boostSelf(2000)));
        lifeCards(p2, 2);
        p2.getHand().add(TestUtils.makeCard(p2, 1000));
        Card attacker = onField(p1, 6000, null);

        battle.resolve(attacker, p2.getLeader(), 0);
        assertEquals(1, p2.getLife().size(), "no DON!! given: it doesn't fire");
        assertEquals(1 + 1, p2.getHand().size(), "the hand kept its card, plus the life card");

        gs.attachDon(p2.getLeader(), new DonCard(p2));
        attacker.activate();
        battle.resolve(attacker, p2.getLeader(), 0);
        assertEquals(1, p2.getLife().size(), "fired: 7000 defends");
        assertEquals(1, p2.getHand().size(), "one card trashed to pay");
    }

    @Test
    void theAttackersOwnCards_dontRespondToItsAttack() {
        Card watcher = onField(p1, 2000, ability(Trigger.OPPONENTS_ATTACK, 0, null, null, draw()));
        lifeCards(p2, 1);
        battle.resolve(onField(p1, 6000, null), p2.getLeader(), 0);
        assertEquals(0, p1.getHand().size());
        assertNotNull(watcher);
    }

    // ── A Life card removed ─────────────────────────────────────────────────

    @Test
    void lifeRemoved_firesForEitherPlayersLife_onlyOnYourTurn() {
        onField(p1, 2000, ability(Trigger.LIFE_REMOVED, 0, null, Condition.YOUR_TURN, draw()));
        lifeCards(p1, 2);
        lifeCards(p2, 2);

        gs.removeLife(p2);
        assertEquals(1, p1.getHand().size(), "the opponent's Life, on your turn");
        gs.removeLife(p1);
        assertEquals(2 + 1, p1.getHand().size(), "your own Life: the life card and a draw");

        gs.setActivePlayer(p2);
        gs.removeLife(p2);
        assertEquals(3, p1.getHand().size(), "not on the opponent's turn");
    }

    @Test
    void opponentLifeRemoved_firesOnlyForTheOpponentsLife_andTrashedLifeCounts() {
        onField(p1, 2000, ability(Trigger.OPPONENT_LIFE_REMOVED, 0, null, null, draw()));
        lifeCards(p1, 1);
        lifeCards(p2, 1);

        gs.removeLife(p1);
        assertEquals(1, p1.getHand().size(), "only the life card");
        gs.banishLife(p2);
        assertEquals(2, p1.getHand().size(), "trashed from the opponent's Life: a draw");
    }

    // ── K.O.'d by an effect ─────────────────────────────────────────────────

    @Test
    void koByOpponentsEffect_firesForAnEffectKo_notABattleKo_orYourOwnEffect() {
        AbilityData onKo = ability(Trigger.KO_BY_OPPONENT_EFFECT, 0, null, null, draw());
        Card byEffect = onField(p2, 2000, onKo);
        gs.koByEffect(byEffect, p1);
        assertEquals(1, p2.getHand().size());

        Card byOwnEffect = onField(p2, 2000, onKo);
        gs.koByEffect(byOwnEffect, p2);
        assertEquals(1, p2.getHand().size(), "its own player's effect");

        Card inBattle = onField(p2, 2000, onKo);
        battle.resolve(onField(p1, 6000, null), inBattle, 0);
        assertTrue(p2.getTrash().getCards().contains(inBattle));
        assertEquals(1, p2.getHand().size(), "a battle K.O.");
    }

    @Test
    void koByAnEffect_onTheOpponentsTurn_firesForAnyEffect() {
        AbilityData onKo = ability(Trigger.KO_BY_EFFECT, 0, null, Condition.OPPONENTS_TURN, draw());
        Card mine = onField(p2, 2000, onKo);
        gs.koByEffect(mine, p2);
        assertEquals(1, p2.getHand().size(), "p1's turn is p2's opponent's turn");

        gs.setActivePlayer(p2);
        gs.koByEffect(onField(p2, 2000, onKo), p1);
        assertEquals(1, p2.getHand().size(), "not on its own turn");
    }

    // ── Reveal and filtered trash costs ─────────────────────────────────────

    private static final Target BIG_CHARACTER =
            new Target(null, null, CardType.CHARACTER, 0, 0, 0, 0, 8000, null, null, null, null);

    private Card character(Player owner, int power) {
        return TestUtils.makeCardWithAbility(owner, power, null);
    }

    @Test
    void revealCost_needsAMatchingCard_andLeavesTheHandAsItWas() {
        Cost reveal = cost(Cost.CostType.REVEAL, 1, BIG_CHARACTER);
        Card source = onField(p1, 3000, null);
        p1.getHand().add(character(p1, 5000));
        assertFalse(gs.canAffordActivation(p1, List.of(reveal), source));

        Card big = character(p1, 8000);
        p1.getHand().add(big);
        assertTrue(gs.canAffordActivation(p1, List.of(reveal), source));
        assertTrue(gs.payActivationCost(p1, List.of(reveal), source));
        assertEquals(2, p1.getHand().size());
        assertTrue(p1.getHand().getCards().contains(big));
    }

    @Test
    void filteredTrashCost_trashesOnlyAMatchingCard() {
        Cost trash = cost(Cost.CostType.TRASH, 1, BIG_CHARACTER);
        Card source = onField(p1, 3000, null);
        Card small = character(p1, 5000);
        Card big = character(p1, 9000);
        gs.moveCard(small, p1.getHand());
        gs.moveCard(big, p1.getHand());

        assertTrue(gs.payActivationCost(p1, List.of(trash), source));
        assertEquals(List.of(small), p1.getHand().getCards());
        assertTrue(p1.getTrash().getCards().contains(big));
    }
}
