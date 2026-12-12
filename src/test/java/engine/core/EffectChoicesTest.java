package engine.core;

import engine.cards.Card;
import engine.cards.abilities.Cost;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectText;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.types.CardType;
import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.Option;
import engine.control.PlayerController;
import engine.control.ScriptedController;
import engine.zones.ZoneType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Effect targets, "choose one" branches and cost payments, asked through Decider. */
class EffectChoicesTest {

    /** Fails the test if it is asked anything. */
    private static final ScriptedController NOBODY = new ScriptedController();

    private MainPhaseBoard b;
    private Card source;

    @BeforeEach
    void setUp() {
        b = new MainPhaseBoard(21L);
        source = b.add(b.p1, b.p1.getField(), CardType.CHARACTER, 3, 3000, "SRC");
    }

    /** "K.O. up to {@code max} of your opponent's Characters." */
    private static EffectData koOpponentCharacters(int max) {
        Target t = new Target(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                max, 0, 0, 0, 0, null, null, null, null);
        return new EffectData(EffectType.KO, 0, t, null, null, null, null, null, 0);
    }

    private static EffectData draw(int n) {
        return new EffectData(EffectType.DRAW, n, null, null, null, null, null, null, 0);
    }

    /** Answers with {@code answer} and keeps every decision it was asked. */
    private static final class Recorder implements PlayerController {
        final List<Decision> asked = new ArrayList<>();
        final java.util.function.ToIntFunction<Decision> answer;
        Recorder(java.util.function.ToIntFunction<Decision> answer) { this.answer = answer; }
        public int choose(Decision decision, engine.control.PlayerView view) {
            asked.add(decision);
            return answer.applyAsInt(decision);
        }
    }

    @Test
    void anEffectTarget_isChosenByTheEffectsController() {
        Card a = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "A");
        Card c = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "C");
        b.decider(new ScriptedController(new Move.PickCard(a.getInstanceId())), NOBODY);

        EffectFactory.build(koOpponentCharacters(1), source).apply(b.gs, b.p1);

        assertTrue(b.p2.getTrash().contains(a));
        assertTrue(b.p2.getField().getCards().contains(c));
    }

    @Test
    void theChooserIsTheEffectsController_evenOnTheOtherPlayersTurn() {
        // Player 2's effect (a [Trigger], say) resolving during player 1's turn: player 2 chooses
        Card theirs = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 3, 3000, "THEIRS");
        Card x = b.add(b.p1, b.p1.getField(), CardType.CHARACTER, 2, 2000, "X");
        b.decider(NOBODY, new ScriptedController(new Move.PickCard(x.getInstanceId())));

        EffectFactory.build(koOpponentCharacters(1), theirs).apply(b.gs, b.p2);

        assertTrue(b.p1.getTrash().contains(x));
    }

    @Test
    void targetsCanBeDeclined_andTheOptionsNameEachCandidate() {
        Card a = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "A");
        b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "C");
        Recorder p1 = new Recorder(d -> d.options().size() - 1); // the last option: Choose none
        b.decider(p1, NOBODY);

        EffectFactory.build(koOpponentCharacters(1), source).apply(b.gs, b.p1);

        assertEquals(2, b.p2.getField().size(), "Nothing K.O.'d");
        Decision asked = p1.asked.get(0);
        assertEquals(DecisionType.EFFECT_TARGET, asked.type());
        assertTrue(asked.prompt().startsWith("Test SRC's effect: choose a card (K.O. 1 character)"), asked.prompt());
        List<String> labels = asked.options().stream().map(Option::label).toList();
        assertTrue(labels.contains(b.p2.getName() + "'s " + b.legal.describe(a) + " (2000 power)"), labels.toString());
        assertEquals("Choose none", labels.get(labels.size() - 1));
    }

    @Test
    void upToTwo_asksOnePickAtATime_andCanStopAfterOne() {
        b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "A");
        b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "C");
        b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "D");
        Recorder p1 = new Recorder(d -> d.options().get(0).move() instanceof Move.PickCard && d.prompt().contains("(1 of") ? 0
                : d.options().size() - 1);
        b.decider(p1, NOBODY);

        EffectFactory.build(koOpponentCharacters(2), source).apply(b.gs, b.p1);

        assertEquals(2, p1.asked.size());
        assertTrue(p1.asked.get(0).prompt().endsWith("(1 of up to 2)"));
        assertEquals(3, p1.asked.get(1).options().size(), "Two left, then Stop here");
        assertEquals("Stop here", p1.asked.get(1).options().get(2).label());
        assertEquals(2, b.p2.getField().size(), "One K.O.'d");
    }

    @Test
    void chooseOne_offersEachBranch_andResolvesThePickedOne() {
        int deck = b.p1.getDeck().size();
        List<List<EffectData>> branches = List.of(List.of(draw(1)), List.of(draw(2)));
        EffectData modal = new EffectData(EffectType.MODAL, 0, null, null, null, null, null, branches, 0);
        Recorder p1 = new Recorder(d -> 1);
        b.decider(p1, NOBODY);

        EffectFactory.build(modal, source).apply(b.gs, b.p1);

        assertEquals(deck - 2, b.p1.getDeck().size());
        Decision asked = p1.asked.get(0);
        assertEquals(DecisionType.MODAL, asked.type());
        assertEquals(List.of(EffectText.branch(branches.get(0)), EffectText.branch(branches.get(1))),
                asked.options().stream().map(Option::label).toList());
    }

    @Test
    void faceDownLifeCards_andTheOpponentsHand_areNotNamed() {
        EffectChoices choices = new EffectChoices(b.gs, null, b.legal);
        Card life = b.p1.getLife().getCards().get(1);
        Card theirHand = b.p2.getHand().getCards().get(0);

        assertEquals("Life card 2 (face down)", choices.label(life, b.p1));
        assertEquals(b.p1.getName() + "'s life card 2 (face down)", choices.label(life, b.p2));
        assertEquals("Card 1 in " + b.p2.getName() + "'s hand", choices.label(theirHand, b.p1));
        assertEquals(theirHand.getData().name() + " (in your hand)", choices.label(theirHand, b.p2));
    }

    @Test
    void aTrashCost_asksWhichHandCard_withNoWayToDecline() {
        Card keep = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 1, 1000, "KEEP");
        Card pay = b.add(b.p1, b.p1.getHand(), CardType.CHARACTER, 1, 1000, "PAY");
        Recorder p1 = new Recorder(d -> d.options().stream().map(Option::move).toList()
                .indexOf(new Move.PickCard(pay.getInstanceId())));
        b.decider(p1, NOBODY);
        Cost cost = new Cost();
        cost.type = Cost.CostType.TRASH;
        cost.amount = 1;

        assertTrue(b.gs.payActivationCost(b.p1, List.of(cost), source));

        assertTrue(b.p1.getTrash().contains(pay));
        assertTrue(b.p1.getHand().getCards().contains(keep));
        Decision asked = p1.asked.get(0);
        assertEquals(DecisionType.COST_TRASH, asked.type());
        assertTrue(asked.options().stream().allMatch(o -> o.move() instanceof Move.PickCard), "No pass: costs are paid in full");
    }

    @Test
    void aRestCost_asksWhichCharacter() {
        Card other = b.add(b.p1, b.p1.getField(), CardType.CHARACTER, 1, 1000, "OTHER");
        Card rest = b.add(b.p1, b.p1.getField(), CardType.CHARACTER, 1, 1000, "REST");
        b.decider(new ScriptedController(new Move.PickCard(rest.getInstanceId())), NOBODY);
        Cost cost = new Cost();
        cost.type = Cost.CostType.REST_CHARACTER;
        cost.amount = 1;

        assertTrue(b.gs.payActivationCost(b.p1, List.of(cost), source));

        assertTrue(rest.isRested());
        assertFalse(other.isRested());
    }

    @Test
    void withNoChoiceToMake_nothingIsAsked() {
        Card only = b.add(b.p2, b.p2.getField(), CardType.CHARACTER, 2, 2000, "ONLY");
        b.decider(NOBODY, NOBODY);

        EffectFactory.build(koOpponentCharacters(1), source).apply(b.gs, b.p1);

        assertTrue(b.p2.getTrash().contains(only), "One candidate for up to 1: taken without asking, as before");
    }
}
