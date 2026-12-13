package engine;

import org.junit.jupiter.api.Test;

import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.*;

class MainTest {

    @Test
    void seedFromArgs_noSeed_isEmpty() {
        assertEquals(OptionalLong.empty(), Main.seedFromArgs(new String[0]));
        assertEquals(OptionalLong.empty(), Main.seedFromArgs(new String[] {"--other"}));
    }

    @Test
    void seedFromArgs_readsBothForms() {
        assertEquals(OptionalLong.of(42L), Main.seedFromArgs(new String[] {"--seed", "42"}));
        assertEquals(OptionalLong.of(-7L), Main.seedFromArgs(new String[] {"--seed=-7"}));
    }

    @Test
    void seedFromArgs_rejectsMissingOrNonNumericValue() {
        assertThrows(IllegalArgumentException.class, () -> Main.seedFromArgs(new String[] {"--seed"}));
        assertThrows(IllegalArgumentException.class, () -> Main.seedFromArgs(new String[] {"--seed", "abc"}));
        assertThrows(IllegalArgumentException.class, () -> Main.seedFromArgs(new String[] {"--seed="}));
    }

    @Test
    void testDecksFromArgs_isOnlyTrueWhenGiven() {
        assertFalse(Main.testDecksFromArgs(new String[0]));
        assertFalse(Main.testDecksFromArgs(new String[] {"--fast"}));
        assertTrue(Main.testDecksFromArgs(new String[] {"--seed", "4", "--test-decks"}));
    }

    @Test
        void fastFromArgs_isOnlyTrueWhenGiven() {
        assertFalse(Main.fastFromArgs(new String[0]));
        assertTrue(Main.fastFromArgs(new String[] {"--fast"}));
        assertTrue(Main.fastFromArgs(new String[] {"--seed", "4", "--fast"}));
        assertEquals(OptionalLong.of(4L), Main.seedFromArgs(new String[] {"--fast", "--seed", "4"}));
    }
}
