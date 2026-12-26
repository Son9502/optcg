package tools;

import engine.cards.CardData;
import engine.data.CardDatabase;
import engine.data.ProjectPaths;
import engine.setup.DeckList;
import engine.setup.DeckListReader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The MVP's guard on the starter decks: every card in them, Leaders included, passes every
 * {@link CardReadinessReport} check. The card data isn't in the repo, so this runs only where
 * the scraper and compiler have been run, and is skipped in CI. Overrides are applied when
 * the data is compiled: after changing one, run {@code CardCompiler} before this test.
 */
class StarterDeckReadinessTest {

    private static CardDatabase cards;
    private static List<DeckList> presets;

    @BeforeAll
    static void load() {
        cards = new CardDatabase();
        presets = DeckListReader.readAll(ProjectPaths.presetDecks());
    }

    /** Every card ID in the preset decks, Leaders included. */
    static Set<String> starterIds(List<DeckList> decks) {
        Set<String> ids = new TreeSet<>();
        for (DeckList d : decks) {
            ids.add(d.leaderId());
            ids.addAll(d.cards().keySet());
        }
        return ids;
    }

    @Test
    void everyStarterDeckCard_passesEveryReadinessCheck() throws Exception {
        assumeTrue(!cards.getAllCards().isEmpty(), "No compiled card data: run the card scraper and compiler");
        assertFalse(presets.isEmpty(), "no preset decks found");

        Set<String> names = new HashSet<>();
        cards.getAllCards().forEach(c -> names.add(c.name().toLowerCase(Locale.ROOT).trim()));
        Set<String> overridden = CardOverrides.ids(ProjectPaths.overrides());
        Map<String, String> loadFailures = CardReadinessReport.loadFailures(ProjectPaths.compiledData());

        List<String> problems = new ArrayList<>();
        for (String id : starterIds(presets)) {
            CardData card = cards.getCardData(id);
            if (card == null) {
                problems.add(id + ": not in the compiled data");
                continue;
            }
            if (loadFailures.containsKey(id)) problems.add(id + ": LOAD_FAILED " + loadFailures.get(id));
            for (CardReadinessReport.Finding f : CardReadinessReport.check(card, names, overridden.contains(id))) {
                problems.add(id + ": " + f.check() + (f.detail() == null || f.detail().isBlank() ? "" : " " + f.detail()));
            }
        }
        assertTrue(problems.isEmpty(), problems.size() + " finding(s) in the starter decks:\n  "
                + String.join("\n  ", problems)
                + "\nFix the compiler or write an override (src/main/resources/overrides/), then run CardCompiler.");
    }

    @Test
    void starterIds_includeEachDecksLeaderAndCards() {
        DeckList a = new DeckList("A", "L-1", Map.of("C-1", 4, "C-2", 4));
        DeckList b = new DeckList("B", "L-2", Map.of("C-2", 4, "C-3", 4));
        assertEquals(new TreeSet<>(List.of("C-1", "C-2", "C-3", "L-1", "L-2")), starterIds(List.of(a, b)));
    }
}
