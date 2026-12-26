package engine.core;

import engine.TestUtils;
import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.Leader;
import engine.cards.abilities.Ability;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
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

/** "If … would be K.O.'d / removed, you may … instead": offered before the removal, which then doesn't happen. */
class ReplacementEffectsTest {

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
        battle = new BattleSystem(gs, new TurnManager(gs)); // p1's turn: p2 defends
        for (int i = 0; i < 3; i++) p2.getDeck().add(TestUtils.makeCard(p2, 1000));
    }

    private static final Target THIS = new Target(TargetPlayer.THIS_CARD, null, null, 0, 0, 0, 0, 0, null, null, null, null);

    private static Cost cost(Cost.CostType type, int amount) {
        Cost c = new Cost();
        c.type = type;
        c.amount = amount;
        return c;
    }

    private static AbilityData replacement(Trigger t, Target protectedCards, int otherThanSource, boolean oncePerTurn, Cost... costs) {
        EffectData replace = new EffectData(EffectType.REPLACE, otherThanSource, protectedCards, null, null, null, null, null, 0);
        return new AbilityData(t, 0, List.of(costs), oncePerTurn, null, null, List.of(replace));
    }

    private Card character(Player owner, int power, String type, AbilityData... abilities) {
        List<AbilityData> list = List.of(abilities);
        CardData data = new CardData("TEST-RP", "TEST-SET", "TestCard", "", type, "TestSet",
                null, CardType.CHARACTER, null, null, 3, power, 0, null, 0.0, list);
        Card c = new Card("c-rp-" + power, data, owner);
        list.forEach(a -> c.addAbility(new Ability(a)));
        gs.moveCard(c, owner.getField());
        return c;
    }

    private Card inHand(Player p) {
        Card c = TestUtils.makeCard(p, 1000);
        gs.moveCard(c, p.getHand());
        return c;
    }

    @Test
    void koByTheOpponentsEffect_isReplacedByTrashingAHandCard_butNotYourOwnEffect() {
        Card guard = character(p2, 4000, "Crew",
                replacement(Trigger.WOULD_BE_KO_BY_OPPONENT_EFFECT, THIS, 0, false, cost(Cost.CostType.TRASH, 1)));
        inHand(p2);
        inHand(p2);

        gs.koByEffect(guard, p1);
        assertTrue(p2.getField().getCards().contains(guard), "it stays");
        assertEquals(1, p2.getHand().size(), "a hand card paid instead");

        gs.koByEffect(guard, p2);
        assertTrue(p2.getTrash().getCards().contains(guard), "its own player's effect isn't covered");
    }

    @Test
    void aPaidReplacement_isHeardByTheFireListener() {
        Card guard = character(p2, 4000, "Crew",
                replacement(Trigger.WOULD_BE_KO_BY_OPPONENT_EFFECT, THIS, 0, false, cost(Cost.CostType.TRASH, 1)));
        inHand(p2);
        List<Card> heard = new java.util.ArrayList<>();
        gs.getAbilityManager().setFireListener((ability, source) -> heard.add(source));

        gs.koByEffect(guard, p2); // its own player's effect: not covered, nothing paid
        assertEquals(List.of(), heard);
        gs.moveCard(guard, p2.getField());
        gs.koByEffect(guard, p1);
        assertEquals(List.of(guard), heard);
    }

    @Test
    void koInBattle_isReplacedByALifeCard_butAKoByAnEffectIsnt() {
        Card guard = character(p2, 2000, "Crew",
                replacement(Trigger.WOULD_BE_KO_IN_BATTLE, THIS, 0, false, cost(Cost.CostType.LIFE_TO_HAND, 1)));
        gs.moveCard(TestUtils.makeCard(p2, 1000), p2.getLife());
        gs.moveCard(TestUtils.makeCard(p2, 1000), p2.getLife());

        Card attacker = character(p1, 6000, "");
        battle.resolve(attacker, guard, 0);
        assertTrue(p2.getField().getCards().contains(guard));
        assertEquals(1, p2.getLife().size());

        gs.koByEffect(guard, p1);
        assertTrue(p2.getTrash().getCards().contains(guard));
    }

    @Test
    void aReplacementProtectsYourMatchingCharacters_fromAReturnToHand() {
        Target crew = new Target(TargetPlayer.SELF, null, CardType.CHARACTER, 0, 0, 0, 0, 0, "Crew", null, null, null);
        p2.getLeader().addAbility(new Ability(
                replacement(Trigger.WOULD_BE_REMOVED_BY_OPPONENT_EFFECT, crew, 0, false, cost(Cost.CostType.TRASH, 1))));
        Card member = character(p2, 3000, "Crew");
        Card outsider = character(p2, 3000, "Other");
        inHand(p2);
        inHand(p2);

        gs.removeByEffect(member, p1, () -> gs.moveCard(member, p2.getHand()));
        assertTrue(p2.getField().getCards().contains(member));
        gs.removeByEffect(outsider, p1, () -> gs.moveCard(outsider, p2.getHand()));
        assertTrue(p2.getHand().getCards().contains(outsider), "not the type it protects");
    }

    @Test
    void koThisCharacterInstead_firesItsOnKo_andOtherThanThisCardLeavesItUnprotected() {
        Target yours = new Target(TargetPlayer.SELF, null, CardType.CHARACTER, 0, 0, 0, 0, 0, null, null, null, null);
        EffectData draw = new EffectData(EffectType.DRAW, 1, new Target(TargetPlayer.SELF, null, null, 0, 0, 0, 0, 0,
                null, null, null, null), null, null, null, null, null, 0);
        Card shield = character(p2, 2000, "Crew",
                replacement(Trigger.WOULD_BE_REMOVED_BY_OPPONENT_EFFECT, yours, 1, false, cost(Cost.CostType.KO_SELF, 1)),
                new AbilityData(Trigger.ON_KO, 0, null, false, null, null, List.of(draw)));
        Card friend = character(p2, 5000, "Crew");

        gs.removeByEffect(shield, p1, () -> gs.moveCard(shield, p2.getHand()));
        assertTrue(p2.getHand().getCards().contains(shield), "other than this Character: it can't save itself");

        gs.moveCard(shield, p2.getField());
        gs.koByEffect(friend, p1);
        assertTrue(p2.getField().getCards().contains(friend));
        assertTrue(p2.getTrash().getCards().contains(shield), "K.O.'d instead");
        assertEquals(1, p2.getHand().size(), "its [On K.O.] drew a card");
    }

    @Test
    void aCostThatCantBePaid_aDeclinedOne_andOncePerTurn_letTheRemovalHappen() {
        Card guard = character(p2, 4000, "Crew",
                replacement(Trigger.WOULD_BE_KO, THIS, 0, true, cost(Cost.CostType.TRASH, 1)));
        gs.koByEffect(guard, p1);
        assertTrue(p2.getTrash().getCards().contains(guard), "no hand card to trash");

        gs.moveCard(guard, p2.getField());
        inHand(p2);
        gs.setCostConfirmer((chooser, source, ability) -> false);
        gs.koByEffect(guard, p1);
        assertTrue(p2.getTrash().getCards().contains(guard), "declined");

        gs.setCostConfirmer((chooser, source, ability) -> true);
        gs.moveCard(guard, p2.getField());
        inHand(p2);
        gs.koByEffect(guard, p1);
        assertTrue(p2.getField().getCards().contains(guard));
        gs.koByEffect(guard, p1);
        assertTrue(p2.getTrash().getCards().contains(guard), "once per turn: used");
    }
}
