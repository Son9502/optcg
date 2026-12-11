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
}
