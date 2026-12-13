package engine.core;

import engine.cards.Card;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectType;
import engine.cards.types.CardType;
import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.PlayerController;
import engine.control.ScriptedController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** An Event's [Main], costs on abilities that fire on their own, and "activate this card's [Main]". */
class MainEventTest {

    /** Fails the test if it is asked anything. */
    private static final ScriptedController NOBODY = new ScriptedController();

    private MainPhaseBoard b;

    @BeforeEach
    void setUp() {
        b = new MainPhaseBoard(21L);
        b.gs.drawDon(b.p1, 3); // 4 active DON!! in all
    }

    private static EffectData draw(int n) {
        return new EffectData(EffectType.DRAW, n, null, null, null, null, null, null, 0);
    }

    private static Cost restDon(int n) {
        Cost c = new Cost();
        c.type = Cost.CostType.DON_REST;
        c.amount = n;
        return c;
    }

    private static AbilityData ability(Trigger trigger, List<Cost> costs, EffectData... effects) {
        return new AbilityData(trigger, 0, costs, false, null, null, List.of(effects));
    }

    /** A cost-0 Event in player 1's hand with these abilities. */
    private Card event(AbilityData... abilities) {
        return b.add(b.p1, b.p1.getHand(), CardType.EVENT, 0, 0, 0, "EV", abilities);
    }

    private int activeDon() {
        return b.p1.getCost().getActive();
    }

    @Test
    void playingAnEvent_resolvesItsMain_andTrashesIt() {
        Card ev = event(ability(Trigger.MAIN, List.of(), draw(2)));
        b.decider(NOBODY, NOBODY);
        int hand = b.p1.getHand().size();

        b.gs.playCard(b.p1, ev);

        assertEquals(hand - 1 + 2, b.p1.getHand().size(), "the Event left the hand and drew 2");
        assertTrue(b.p1.getTrash().contains(ev));
    }

    @Test
    void aMainWithACost_asksWhetherToPay_andPaysWhenTheAnswerIsYes() {
        Card ev = event(ability(Trigger.MAIN, List.of(restDon(2)), draw(1)));
        b.decider(new ScriptedController(new Move.Confirm(true)), NOBODY);
        int hand = b.p1.getHand().size();
        int don = activeDon();

        b.gs.playCard(b.p1, ev);

        assertEquals(don - 2, activeDon(), "2 DON!! rested to pay");
        assertEquals(hand - 1 + 1, b.p1.getHand().size(), "drew 1");
    }

    @Test
    void declining_skipsTheEffect_andPaysNothing() {
        Card ev = event(ability(Trigger.MAIN, List.of(restDon(2)), draw(1)));
        b.decider(new ScriptedController(new Move.Confirm(false)), NOBODY);
        int hand = b.p1.getHand().size();
        int don = activeDon();

        b.gs.playCard(b.p1, ev);

        assertEquals(don, activeDon());
        assertEquals(hand - 1, b.p1.getHand().size(), "no draw");
        assertTrue(b.p1.getTrash().contains(ev), "the Event is still played and trashed");
    }

    @Test
    void aCostThatCantBePaid_skipsTheEffect_withoutAsking() {
        Card ev = event(ability(Trigger.MAIN, List.of(restDon(9)), draw(1)));
        b.decider(NOBODY, NOBODY);
        int hand = b.p1.getHand().size();

        b.gs.playCard(b.p1, ev);

        assertEquals(hand - 1, b.p1.getHand().size());
    }

    @Test
    void anOnPlayWithACost_isAskedTheSameWay() {
        Card c = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 0, 3000, 0, "CH",
                ability(Trigger.ON_PLAY, List.of(restDon(1)), draw(1)));
        List<Decision> asked = new ArrayList<>();
        PlayerController yes = (decision, view) -> {
            asked.add(decision);
            return 0; // "Pay"
        };
        b.decider(yes, NOBODY);
        int don = activeDon();

        b.gs.playCard(b.p1, c);

        assertEquals(1, asked.size());
        assertEquals(DecisionType.PAY_COST, asked.get(0).type());
        assertTrue(asked.get(0).prompt().contains("[On Play]"), asked.get(0).prompt());
        assertEquals(don - 1, activeDon());
    }

    @Test
    void anActivatedAbility_isntAskedAgain() {
        // Choosing to activate is choosing to pay: MainPhase pays, AbilityManager.activate doesn't ask
        Card c = b.add(b.p1, b.p1.getField(), CardType.CHARACTER, 1, 3000, 0, "ACT",
                ability(Trigger.ACTIVATED_MAIN, List.of(restDon(1)), draw(1)));
        b.decider(NOBODY, NOBODY);
        int hand = b.p1.getHand().size();

        b.gs.getAbilityManager().activate(c.getAbilities().get(0), c, b.p1);

        assertEquals(hand + 1, b.p1.getHand().size());
    }

    @Test
    void anEffectWithNoZoneOrCardType_neverTakesTheLeader() {
        // Compiled data often writes "trash" or "K.O." with no zone and no card type, which also means the Leader
        b.empty(b.p1.getField(), b.p1);
        engine.cards.effects.Target any = new engine.cards.effects.Target(engine.cards.effects.Target.TargetPlayer.SELF,
                null, null, 1, 0, 0, 0, 0, null, null, null, null);
        b.decider(NOBODY, NOBODY);

        for (EffectType type : List.of(EffectType.TRASH, EffectType.KO, EffectType.RETURN_TO_HAND)) {
            engine.cards.effects.EffectFactory.build(new EffectData(type, 0, any, null, null, null, null, null, 0), null)
                    .apply(b.gs, b.p1);
        }

        assertNotNull(b.p1.getLeader());
        assertFalse(b.p1.getTrash().contains(b.p1.getLeader()));
        assertFalse(b.p1.getHand().contains(b.p1.getLeader()));
    }

    @Test
    void activateThisCardsMain_runsTheCardsOwnMain() {
        EffectData activateMain = new EffectData(EffectType.ACTIVATE_MAIN, 0, null, null, null, null, null, null, 0);
        Card ev = event(ability(Trigger.MAIN, List.of(), draw(2)), ability(Trigger.TRIGGER, List.of(), activateMain));
        b.decider(NOBODY, NOBODY);
        int hand = b.p1.getHand().size();

        b.gs.getAbilityManager().dispatch(Trigger.TRIGGER, ev, b.p1);

        assertEquals(hand + 2, b.p1.getHand().size(), "the [Trigger] ran the [Main]: drew 2");
    }
}
