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
}
