package engine.setup;

import engine.data.ProjectPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Reading deck lists. Needs no card data, so it runs in CI. */
class DeckListReaderTest {

    @Test
    void theStarterDecks_areFiveListsOf50CardsAndALeader() {
        List<DeckList> presets = DeckListReader.readAll(ProjectPaths.presetDecks());

        assertEquals(List.of("Blue Yellow Nami", "Green Zoro", "Red Ace", "Red Luffy", "Yellow Luffy"), presets.stream().map(DeckList::name).toList());
        for (DeckList deck : presets) {
            assertEquals(50, deck.size(), deck.name());
            assertFalse(deck.leaderId().isBlank(), deck.name());
            assertTrue(deck.cards().values().stream().allMatch(n -> n >= 1 && n <= 4), deck.name() + ": 1 to 4 copies");
        }
    }

    @Test
    void aListKeepsItsOrderAndCounts(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("mine.json");
        Files.writeString(file, "{\"name\": \"Mine\", \"leaderId\": \"L-1\", \"cards\": {\"B-2\": 4, \"A-1\": 2}}");

        DeckList deck = DeckListReader.read(file);

        assertEquals("Mine", deck.name());
        assertEquals("L-1", deck.leaderId());
        assertEquals(List.of("B-2", "A-1"), List.copyOf(deck.cards().keySet()));
        assertEquals(6, deck.size());
    }

    @Test
    void aBadList_namesTheFileAndTheProblem(@TempDir Path dir) throws IOException {
        Path noLeader = dir.resolve("noleader.json");
        Files.writeString(noLeader, "{\"name\": \"X\", \"cards\": {}}");
        Path zeroCopies = dir.resolve("zero.json");
        Files.writeString(zeroCopies, "{\"name\": \"X\", \"leaderId\": \"L\", \"cards\": {\"A\": 0}}");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> DeckListReader.read(noLeader));
        assertTrue(e.getMessage().contains("noleader.json") && e.getMessage().contains("leaderId"), e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> DeckListReader.read(zeroCopies));
        assertTrue(e.getMessage().contains("zero.json") && e.getMessage().contains("A"), e.getMessage());
    }

    @Test
    void aMissingFolder_hasNoDecks(@TempDir Path dir) {
        assertTrue(DeckListReader.readAll(dir.resolve("nothing-here")).isEmpty());
    }
}
