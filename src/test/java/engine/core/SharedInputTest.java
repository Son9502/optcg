package engine.core;

import engine.setup.GameFactory;
import engine.ui.cli.InputHandler;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class SharedInputTest {

    /**
     * Both mulligan answers (option 1, keep) come from one reader. With two readers on one stream,
     * the first buffered every line and the second hit end of input.
     */
    @Test
    void gameStart_readsBothMulligansFromTheSharedReader() {
        GameState gs = GameFactory.createGame(0, 1, 1L);
        InputHandler input = new InputHandler(new ByteArrayInputStream("1\n1\n".getBytes()),
                new PrintStream(new ByteArrayOutputStream()));

        new GameEngine(gs, input).start();

        assertEquals(5, gs.getPlayer1().getHand().size());
        assertEquals(5, gs.getPlayer2().getHand().size());
        assertTrue(gs.getPlayer1().getLife().size() > 0, "Life is set up after both answers");
        assertThrows(InputHandler.InputEndedException.class, () -> input.confirm("?"),
                "Both lines were used, none left over");
    }

    /** controller-layer.md §5: exactly one place in the game reads System.in. */
    @Test
    void onlyMainReadsSystemIn() throws IOException {
        List<Path> readers;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            readers = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> {
                        try {
                            return Files.readString(f).contains("System.in");
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .toList();
        }
        assertEquals(List.of(Path.of("src/main/java/engine/Main.java")), readers);
    }
}
