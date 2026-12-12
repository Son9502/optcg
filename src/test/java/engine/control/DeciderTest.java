package engine.control;

import engine.core.GameState;
import engine.player.Player;
import engine.setup.GameFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DeciderTest {

    private GameState gs;
    private Player p1;
    private Player p2;

    @BeforeEach
    void setUp() {
        gs = GameFactory.createGame(0, 1, 7L);
        p1 = gs.getPlayer1();
        p2 = gs.getPlayer2();
    }

    private static Decision yesNo(Player chooser) {
        return new Decision(DecisionType.TRIGGER, chooser, "Activate?", List.of(
                new Option(new Move.Confirm(true), "Yes"), new Option(new Move.Confirm(false), "No")));
    }

    /** Answers with a fixed index and remembers what it was asked. */
    private static final class Recording implements PlayerController {
        final int answer;
        final List<Decision> asked = new ArrayList<>();
        final List<PlayerView> views = new ArrayList<>();

        Recording(int answer) {
            this.answer = answer;
        }

        @Override
        public int choose(Decision decision, PlayerView view) {
            asked.add(decision);
            views.add(view);
            return answer;
        }
    }

    @Test
    void ask_goesToTheChoosersController_andReturnsTheChosenMove() {
        Recording first = new Recording(0);
        Recording second = new Recording(1);
        Decider decider = new Decider(gs, first, second);

        assertEquals(new Move.Confirm(false), decider.ask(yesNo(p2)));
        assertEquals(1, second.asked.size());
        assertTrue(first.asked.isEmpty(), "Player 1's controller isn't asked player 2's question");

        assertEquals(new Move.Confirm(true), decider.ask(yesNo(p1)));
        assertEquals(1, first.asked.size());
    }

    @Test
    void ask_passesTheChoosersOwnView() {
        Recording first = new Recording(0);
        Recording second = new Recording(0);
        new Decider(gs, first, second).ask(yesNo(p2));

        PlayerView view = second.views.get(0);
        assertEquals(p2.getHand().getCards(), view.hand());
        assertEquals(p2.getName(), view.self().name());
        assertEquals(p1.getName(), view.opponent().name());
    }

    @Test
    void ask_rejectsAnIndexThatIsntAnOption() {
        Decider tooHigh = new Decider(gs, new Recording(2), new Recording(0));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> tooHigh.ask(yesNo(p1)));
        assertTrue(e.getMessage().contains("chose 2"), e.getMessage());

        Decider negative = new Decider(gs, new Recording(-1), new Recording(0));
        assertThrows(IllegalStateException.class, () -> negative.ask(yesNo(p1)));
    }

    @Test
    void ask_rejectsAChooserFromAnotherGame() {
        Decider decider = new Decider(gs, new Recording(0), new Recording(0));
        Player stranger = new Player("stranger");
        assertThrows(IllegalArgumentException.class, () -> decider.ask(yesNo(stranger)));
    }

    @Test
    void everyAnswer_isLogged_withTurnPhaseChooserAndOptions() {
        engine.core.TurnManager turns = new engine.core.TurnManager(gs);
        Decider decider = new Decider(gs, new Recording(0), new Recording(1), turns);

        decider.ask(yesNo(p1));
        decider.ask(yesNo(p2));

        List<DecisionRecord> log = decider.log();
        assertEquals(2, log.size());
        DecisionRecord second = log.get(1);
        assertEquals(1, second.index());
        assertEquals(turns.getTurnCount(), second.turn());
        assertEquals(turns.getCurrentPhase(), second.phase());
        assertEquals(DecisionType.TRIGGER, second.type());
        assertEquals(2, second.chooser());
        assertEquals(List.of(new Move.Confirm(true), new Move.Confirm(false)), second.options());
        assertEquals(1, second.chosen());
        assertEquals(new Move.Confirm(false), second.move());
        assertThrows(UnsupportedOperationException.class, () -> log.clear(), "The log is read-only");
    }

    @Test
    void aRejectedAnswer_isntLogged() {
        Decider decider = new Decider(gs, new Recording(5), new Recording(0));
        assertThrows(IllegalStateException.class, () -> decider.ask(yesNo(p1)));
        assertTrue(decider.log().isEmpty());
    }

    @Test
    void randomController_picksAnOffered_index_andRepeatsWithTheSameSeed() {
        Decision three = new Decision(DecisionType.MODAL, p1, "Choose one", List.of(
                new Option(new Move.PickBranch(0), "a"), new Option(new Move.PickBranch(1), "b"),
                new Option(new Move.PickBranch(2), "c")));
        RandomController first = new RandomController(9L);
        RandomController second = new RandomController(9L);
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 60; i++) {
            int pick = first.choose(three, null);
            assertTrue(pick >= 0 && pick < 3);
            assertEquals(pick, second.choose(three, null));
            seen.add(pick);
        }
        assertEquals(3, seen.size(), "Uniform: every option comes up");
    }
}
