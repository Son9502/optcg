package engine.core;

import engine.cards.Card;
import engine.data.CardDatabase;
import engine.data.ProjectPaths;
import engine.player.Player;
import engine.setup.DeckChoice;
import engine.setup.DeckList;
import engine.setup.DeckListReader;
import engine.setup.GameFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Games with the preset decks of real cards. The card data isn't in the repo, so
 * these run only where the card scraper and compiler have been run, and are skipped
 * in CI.
 */
class PresetDeckGameTest {

    private static CardDatabase cards;
    private static List<DeckList> presets;

    @BeforeAll
    static void loadCardData() {
        cards = new CardDatabase();
        presets = DeckListReader.readAll(ProjectPaths.presetDecks());
    }

    private static void needCardData() {
        assumeTrue(!cards.getAllCards().isEmpty(), "No compiled card data: run the card scraper and compiler to play the preset decks");
    }

    private static GameState game(DeckList first, DeckList second, long seed) {
        return GameFactory.createGame(new DeckChoice.Listed(first, cards), new DeckChoice.Listed(second, cards), seed);
    }

    @Test
    void eachPreset_buildsItsLeaderAnd50Cards() {
        needCardData();
        for (DeckList deck : presets) {
            Player p = game(deck, deck, 1L).getPlayer1();
            assertEquals(deck.leaderId(), p.getLeader().getCardId(), deck.name());
            assertEquals(cards.getCardData(deck.leaderId()).life(), p.getLeader().getLifePoints(), deck.name());
            assertEquals(50, p.getDeck().size(), deck.name());
            assertEquals(10, p.getDonDeck().size(), deck.name());
            for (Card c : p.getDeck().getCards()) assertTrue(deck.cards().containsKey(c.getCardId()), c.getCardId());
        }
    }

    @Test
    void everyPairOfPresets_playsRandomGamesToAWinner() {
        needCardData();
        for (DeckList first : presets) {
            for (DeckList second : presets) {
                for (long seed = 1; seed <= 3; seed++) {
                    String which = first.name() + " vs " + second.name() + ", seed " + seed;
                    long s = seed;
                    RandomGameTest.Played played = assertDoesNotThrow(
                            () -> RandomGameTest.random(game(first, second, s), s), which);
                    assertTrue(played.state().isGameOver(), which);
                }
            }
        }
    }
}
