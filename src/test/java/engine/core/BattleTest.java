package engine.core;

import engine.cards.Card;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectType;
import engine.cards.keywords.Keyword;
import engine.cards.types.CardType;
import engine.control.Move;
import engine.control.Option;
import engine.control.ScriptedController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The defender's block, counter and trigger windows, answered by ScriptedControllers
 * through Decider. Player 1's Leader (5000 power, no DON!! attached) attacks player 2's
 * Leader. Player 2 starts with an empty hand and field and one life card, so each test
 * sets up exactly the choices it is about.
 */
class BattleTest {

    /** Fails the test if it is asked anything. */
    private static final ScriptedController NOBODY = new ScriptedController();

    private static final AbilityData BLOCKER = new AbilityData(Trigger.KEYWORD, 0, null, false, null, Keyword.BLOCKER, List.of());
    private static final AbilityData UNBLOCKABLE = new AbilityData(Trigger.KEYWORD, 0, null, false, null, Keyword.UNBLOCKABLE, List.of());
    private static final AbilityData TRIGGER_DRAW_1 = new AbilityData(Trigger.TRIGGER, 0, null, false, null, null,
            List.of(new EffectData(EffectType.DRAW, 1, null, null, null, null, null, null, 0)));

    private MainPhaseBoard b;
    private Card attacker;
    private Card defenderLeader;

    @BeforeEach
    void setUp() {
        b = new MainPhaseBoard(21L);
        b.toTurn3Main();
        b.empty(b.p2.getHand(), b.p2);
        b.empty(b.p2.getField(), b.p2);
        b.empty(b.p2.getLife(), b.p2);
        b.add(b.p2, b.p2.getLife(), CardType.CHARACTER, 1, 1000, "LIFE");
        attacker = b.p1.getLeader();
        defenderLeader = b.p2.getLeader();
    }

    private int id(Card card) {
        return card.getInstanceId();
    }

    @Test
    void withNothingToAsk_theAttackJustResolves() {
        b.battle(NOBODY, NOBODY).run(attacker, defenderLeader);

        assertEquals(0, b.p2.getLife().size(), "5000 attacks 5000: the attacker wins ties");
        assertEquals(1, b.p2.getHand().size(), "The life card goes to hand, no [Trigger] question");
        assertTrue(attacker.isRested());
    }

    @Test
    void aBlockerTakesTheAttack_andIsRested() {
        Card blocker = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 3, 6000, 0, "BLK", BLOCKER);
        ScriptedController p2 = new ScriptedController(new Move.PickCard(id(blocker)));

        b.battle(NOBODY, p2).run(attacker, defenderLeader);

        assertTrue(p2.isFinished());
        assertTrue(blocker.isRested());
        assertTrue(b.p2.getField().getCards().contains(blocker), "6000 blocks 5000 and survives");
        assertEquals(1, b.p2.getLife().size(), "The Leader wasn't hit");
    }

    @Test
    void passingTheBlock_letsTheAttackThrough() {
        Card blocker = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 3, 6000, 0, "BLK", BLOCKER);
        ScriptedController p2 = new ScriptedController(new Move.Pass());

        b.battle(NOBODY, p2).run(attacker, defenderLeader);

        assertFalse(blocker.isRested());
        assertEquals(0, b.p2.getLife().size());
    }

    @Test
    void theBlockOptions_nameEachBlockerWithItsPower_thenPass() {
        Card blocker = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 3, 6000, 0, "BLK", BLOCKER);
        b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 3, 7000, 0, "PLAIN");

        List<Option> options = b.legal.block(b.p2, attacker);

        assertEquals(List.of(new Move.PickCard(id(blocker)), new Move.Pass()), options.stream().map(Option::move).toList());
        assertEquals("Block with " + b.legal.describe(blocker) + " (6000 power)", options.get(0).label());
    }

    @Test
    void anUnblockableAttacker_skipsTheBlockWindow() {
        b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 3, 6000, 0, "BLK", BLOCKER);
        Card sneaky = b.add(b.p1, b.p1.getField(), CardType.CHARACTER, 3, 5000, 0, "SNEAK", UNBLOCKABLE);

        assertTrue(b.legal.block(b.p2, sneaky).isEmpty());
    }

    @Test
    void aCounterSavesTheLeader_andIsTrashed() {
        Card counter = b.add(b.p2, b.p2.getHand(), CardType.CHARACTER, 2, 3000, 2000, "CTR");
        ScriptedController p2 = new ScriptedController(new Move.PickCard(id(counter)));

        b.battle(NOBODY, p2).run(attacker, defenderLeader);

        assertTrue(p2.isFinished(), "Not asked again: no counters left");
        assertTrue(b.p2.getTrash().contains(counter));
        assertEquals(1, b.p2.getLife().size(), "5000 attacks 5000 + 2000");
    }

    @Test
    void theCounterWindowRepeats_untilTheDefenderPasses() {
        Card first = b.add(b.p2, b.p2.getHand(), CardType.CHARACTER, 2, 3000, 1000, "CTR-A");
        Card second = b.add(b.p2, b.p2.getHand(), CardType.CHARACTER, 2, 3000, 1000, "CTR-B");
        ScriptedController p2 = new ScriptedController(new Move.PickCard(id(first)), new Move.Pass());

        b.battle(NOBODY, p2).run(attacker, defenderLeader);

        assertTrue(p2.isFinished());
        assertTrue(b.p2.getHand().getCards().contains(second), "Passed instead of playing the second counter");
        assertEquals(1, b.p2.getLife().size(), "5000 attacks 5000 + 1000");
    }

    @Test
    void copiesOfACounter_areOfferedOnce() {
        b.add(b.p2, b.p2.getHand(), CardType.CHARACTER, 2, 3000, 1000, "CTR");
        b.add(b.p2, b.p2.getHand(), CardType.CHARACTER, 2, 3000, 1000, "CTR");

        List<Option> options = b.legal.counter(b.p2, false);

        assertEquals(2, options.size(), "One entry for the two copies, then Pass");
        assertEquals("Counter with Test CTR (+1000 power)", options.get(0).label());
        assertEquals("Don't counter", options.get(1).label());
    }

    @Test
    void activatingATrigger_resolvesIt_andTrashesTheCard() {
        b.empty(b.p2.getLife(), b.p2);
        Card life = b.add(b.p2, b.p2.getLife(), CardType.CHARACTER, 1, 1000, 0, "TRG", TRIGGER_DRAW_1);
        int deck = b.p2.getDeck().size();
        ScriptedController p2 = new ScriptedController(new Move.Confirm(true));

        b.battle(NOBODY, p2).run(attacker, defenderLeader);

        assertTrue(p2.isFinished());
        assertTrue(b.p2.getTrash().contains(life));
        assertEquals(deck - 1, b.p2.getDeck().size(), "The [Trigger] drew a card");
    }

    @Test
    void decliningATrigger_keepsTheCardInHand() {
        b.empty(b.p2.getLife(), b.p2);
        Card life = b.add(b.p2, b.p2.getLife(), CardType.CHARACTER, 1, 1000, 0, "TRG", TRIGGER_DRAW_1);
        int deck = b.p2.getDeck().size();
        ScriptedController p2 = new ScriptedController(new Move.Confirm(false));

        b.battle(NOBODY, p2).run(attacker, defenderLeader);

        assertTrue(b.p2.getHand().getCards().contains(life));
        assertEquals(deck, b.p2.getDeck().size());
    }

    @Test
    void aCharacterThatLosesIsKod_withoutAskingAboutTriggers() {
        Card target = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 3000, "TGT");
        target.rest();

        b.battle(NOBODY, NOBODY).run(attacker, target);

        assertTrue(b.p2.getTrash().contains(target));
        assertEquals(1, b.p2.getLife().size());
    }
}
