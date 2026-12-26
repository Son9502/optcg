package engine.ui.cli;

import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.Option;
import engine.player.Player;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CliPlayerControllerTest {

    private static final Decision BLOCK = new Decision(DecisionType.BLOCK, new Player("p2", "Zoro", null),
            "Block the attack?", List.of(new Option(new Move.PickCard(12), "Block with Pirate Captain"),
                    new Option(new Move.Pass(), "Don't block")));

    @Test
    void choose_printsNumberedOptions_andReturnsAZeroBasedIndex() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream print = new PrintStream(out);
        InputHandler in = new InputHandler(new ByteArrayInputStream("2\n".getBytes()), print);

        int index = new CliPlayerController(in, print).choose(BLOCK, null);

        assertEquals(1, index);
        assertEquals(new Move.Pass(), BLOCK.moveAt(index));
        String printed = out.toString();
        assertTrue(printed.contains("Zoro: Block the attack?"));
        assertTrue(printed.contains("1. Block with Pirate Captain"));
        assertTrue(printed.contains("2. Don't block"));
    }

    @Test
    void choose_asksAgainForANumberOutsideTheList() {
        InputHandler in = InputHandlerTest.reader("0\n3\n1\n");
        assertEquals(0, new CliPlayerController(in, new PrintStream(new ByteArrayOutputStream())).choose(BLOCK, null));
    }

    @Test
    void twoPlayersAtOneTerminal_shareTheReader() {
        InputHandler in = InputHandlerTest.reader("1\n2\n");
        PrintStream quiet = new PrintStream(new ByteArrayOutputStream());
        CliPlayerController first = new CliPlayerController(in, quiet);
        CliPlayerController second = new CliPlayerController(in, quiet);
        assertEquals(0, first.choose(BLOCK, null));
        assertEquals(1, second.choose(BLOCK, null));
    }

    /** Records which views were asked for. */
    private static final class RecordingViewer implements CliPlayerController.Viewer {
        final java.util.List<String> shown = new java.util.ArrayList<>();
        public void showHand(Player chooser) { shown.add("hand:" + chooser.getName()); }
        public void showField(Player chooser) { shown.add("field:" + chooser.getName()); }
        public void showOpponentField(Player chooser) { shown.add("opponent:" + chooser.getName()); }
    }

    @Test
    void localCommands_showTheGame_thenAskAgain() {
        RecordingViewer viewer = new RecordingViewer();
        InputHandler in = InputHandlerTest.reader("h\nF\no\n2\n");

        int index = new CliPlayerController(in, new PrintStream(new ByteArrayOutputStream()), viewer).choose(BLOCK, null);

        assertEquals(1, index, "The commands made no move; the number did");
        assertEquals(java.util.List.of("hand:Zoro", "field:Zoro", "opponent:Zoro"), viewer.shown);
    }

    @Test
    void withoutAViewer_lettersAreJustInvalid() {
        InputHandler in = InputHandlerTest.reader("h\n1\n");
        assertEquals(0, new CliPlayerController(in, new PrintStream(new ByteArrayOutputStream())).choose(BLOCK, null));
    }

    // Grouped menus

    private static final Player ZORO = new Player("p1", "Zoro", null);

    /** Two plays, two attacks by one attacker, End phase: the shape of a main-phase list. */
    private static final Decision MAIN = new Decision(DecisionType.MAIN_ACTION, ZORO, "Your main phase: choose a move", List.of(
            new Option(new Move.PlayCard(1), "Play Nami", List.of("Play a card", "Nami")),
            new Option(new Move.PlayCard(2), "Play Usopp", List.of("Play a card", "Usopp")),
            new Option(new Move.Attack(3, 4), "Attack: Zoro → Kaido", List.of("Attack", "Zoro (5000 power)", "Kaido (5000 power, 4 life)")),
            new Option(new Move.Attack(3, 5), "Attack: Zoro → Jack", List.of("Attack", "Zoro (5000 power)", "Jack (3000 power)")),
            new Option(new Move.EndPhase(), "End phase")));

    private static String run(Decision decision, String input, int[] chosen) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream print = new PrintStream(out);
        InputHandler in = new InputHandler(new ByteArrayInputStream(input.getBytes()), print);
        chosen[0] = new CliPlayerController(in, print, new RecordingViewer()).choose(decision, null);
        return out.toString();
    }

    @Test
    void theMainPhaseShowsGroupsWithCounts_andEndPhaseOnItsOwn() {
        int[] chosen = new int[1];
        String printed = run(MAIN, "3\n", chosen);

        assertEquals(4, chosen[0], "End phase is chosen straight from the top menu");
        assertTrue(printed.contains("1. Play a card (2)"));
        assertTrue(printed.contains("2. Attack (2)"));
        assertTrue(printed.contains("3. End phase"));
        assertFalse(printed.contains("Nami"), "The plays stay inside their group");
    }

    @Test
    void anAttackIsChosenInTwoSteps_attackerThenTarget() {
        int[] chosen = new int[1];
        String printed = run(MAIN, "2\n1\n2\n", chosen);

        assertEquals(new Move.Attack(3, 5), MAIN.moveAt(chosen[0]));
        assertTrue(printed.contains("Zoro: Attack\n  1. Zoro (5000 power)\n  0. Back"));
        assertTrue(printed.contains("Zoro: Attack › Zoro (5000 power)\n  1. Kaido (5000 power, 4 life)\n  2. Jack (3000 power)"));
    }

    @Test
    void zeroGoesBack_withoutTheEngineHearingOfIt() {
        int[] chosen = new int[1];
        run(MAIN, "1\n0\n2\n1\n0\n0\n3\n", chosen);
        assertEquals(new Move.EndPhase(), MAIN.moveAt(chosen[0]));
    }

    @Test
    void zeroIsntBack_atTheTopMenu() {
        int[] chosen = new int[1];
        String printed = run(MAIN, "0\n3\n", chosen);
        assertTrue(printed.contains("Input must be between 1 and 3."));
        assertEquals(4, chosen[0]);
    }

    @Test
    void flatOptionsWithTheSameText_stayApart() {
        Decision twins = new Decision(DecisionType.COUNTER, ZORO, "Counter?", List.of(
                new Option(new Move.PickCard(1), "Same"), new Option(new Move.PickCard(2), "Same"), new Option(new Move.Pass(), "Pass")));
        int[] chosen = new int[1];
        run(twins, "2\n", chosen);
        assertEquals(1, chosen[0]);
    }

    @Test
    void afterACommand_theMenuIsPrintedAgain() {
        int[] chosen = new int[1];
        String printed = run(BLOCK, "h\n2\n", chosen);
        assertEquals(2, printed.split("1\\. Block with Pirate Captain", -1).length - 1);
    }

    @Test
    void trashAndDetails_readThePlayerView() {
        engine.core.GameState game = engine.setup.GameFactory.createGame(0, 1, 3L);
        new engine.setup.GameSetup(game).initializeGame();
        Player me = game.getPlayer1();
        engine.cards.Card card = me.getHand().getCards().get(0);
        Decision play = new Decision(DecisionType.MAIN_ACTION, me, "Your main phase: choose a move", List.of(
                new Option(new Move.PlayCard(card.getInstanceId()), "Play it", List.of("Play a card", "it")),
                new Option(new Move.EndPhase(), "End phase")));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream print = new PrintStream(out);
        InputHandler in = new InputHandler(new ByteArrayInputStream("1\ni 1\nt\ni 9\n1\n".getBytes()), print);

        int chosen = new CliPlayerController(in, print, new RecordingViewer()).choose(play, engine.control.PlayerView.of(game, me));

        assertEquals(0, chosen);
        String printed = out.toString();
        assertTrue(printed.contains(card.getData().name() + " [" + card.getData().cardType() + "]"), printed);
        assertTrue(printed.contains("Your trash: empty"));
        assertTrue(printed.contains("There's no entry 9."));
    }

    @Test
    void details_workOnACardADecisionOffers_andSayWhatItPlaysAs_butNotOnAHiddenOne() {
        engine.core.GameState game = engine.setup.GameFactory.createGame(0, 1, 3L);
        engine.setup.GameSetup setup = new engine.setup.GameSetup(game);
        setup.initializeGame();
        Player me = game.getPlayer1();
        setup.setUpLife(me);
        // A card a search revealed from the deck, one with an ability
        engine.cards.Card revealed = me.getDeck().getCards().stream()
                .filter(c -> !engine.cards.effects.CardText.abilities(c.getData()).isEmpty()).findFirst().orElseThrow();
        engine.cards.Card faceDown = me.getLife().getCards().get(0);
        Decision pick = new Decision(DecisionType.EFFECT_TARGET, me, "Choose a card to add to your hand", List.of(
                new Option(new Move.PickCard(revealed.getInstanceId()), revealed.getData().name()),
                new Option(new Move.PickCard(faceDown.getInstanceId()), "Life card 1 (face down)"),
                new Option(new Move.Pass(), "Choose none")));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream print = new PrintStream(out);
        InputHandler in = new InputHandler(new ByteArrayInputStream("i 1\ni 2\n3\n".getBytes()), print);

        int chosen = new CliPlayerController(in, print, new RecordingViewer())
                .choose(pick, engine.control.PlayerView.of(game, pick));

        assertEquals(2, chosen);
        String printed = out.toString();
        assertTrue(printed.contains(revealed.getData().name() + " [" + revealed.getData().cardType() + "]"), printed);
        assertTrue(printed.contains("Plays as:\n    " + engine.cards.effects.CardText.abilities(revealed.getData()).get(0)),
                printed);
        assertTrue(printed.contains("Entry 2 doesn't name a card."), printed);
    }

    @Test
    void leaders_showBothLeadersWithLife_withoutOpeningTheField() {
        engine.core.GameState game = engine.setup.GameFactory.createGame(0, 1, 3L);
        new engine.setup.GameSetup(game).initializeGame();
        Player me = game.getPlayer1();
        Player them = game.getPlayer2();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream print = new PrintStream(out);
        InputHandler in = new InputHandler(new ByteArrayInputStream("l\n1\n".getBytes()), print);
        RecordingViewer viewer = new RecordingViewer();

        new CliPlayerController(in, print, viewer).choose(BLOCK, engine.control.PlayerView.of(game, me));

        String printed = out.toString();
        assertTrue(printed.contains("Your Leader: " + me.getLeader().getData().name() + " [LEADER]"), printed);
        assertTrue(printed.contains(them.getName() + "'s Leader: " + them.getLeader().getData().name()), printed);
        assertTrue(printed.contains(me.getLife().size() + " life"), printed);
        assertTrue(viewer.shown.isEmpty(), "l doesn't open the field");
    }
}
