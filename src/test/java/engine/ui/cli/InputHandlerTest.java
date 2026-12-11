package engine.ui.cli;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class InputHandlerTest {

    /** A reader over {@code lines}, printing to nowhere. */
    static InputHandler reader(String lines) {
        return new InputHandler(new ByteArrayInputStream(lines.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream()));
    }

    @Test
    void readInt_asksAgainUntilInRange() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputHandler in = new InputHandler(new ByteArrayInputStream("abc\n9\n 2 \n".getBytes()), new PrintStream(out));
        assertEquals(2, in.readInt("> ", 1, 3));
        String printed = out.toString();
        assertTrue(printed.contains("Invalid input"));
        assertTrue(printed.contains("between 1 and 3"));
    }

    @Test
    void confirm_acceptsYesAndNoForms() {
        InputHandler in = reader("Y\nno\nmaybe\nyes\n");
        assertTrue(in.confirm("?"));
        assertFalse(in.confirm("?"));
        assertTrue(in.confirm("?"), "An unclear answer is asked again");
    }

    @Test
    void readString_returnsTheLine() {
        assertEquals("hello world", reader("hello world\n").readString("> "));
    }

    @Test
    void consecutiveReads_shareOneStream() {
        InputHandler in = reader("3\ny\n7\n");
        assertEquals(3, in.readInt("> ", 1, 12));
        assertTrue(in.confirm("?"));
        assertEquals(7, in.readInt("> ", 1, 12));
    }

    @Test
    void endOfInput_throwsInputEnded() {
        InputHandler in = reader("1\n");
        assertEquals(1, in.readInt("> ", 1, 3));
        assertThrows(InputHandler.InputEndedException.class, () -> in.readInt("> ", 1, 3));
        assertThrows(InputHandler.InputEndedException.class, () -> reader("").confirm("?"));
        assertThrows(InputHandler.InputEndedException.class, () -> reader("").readString("> "));
    }
}
