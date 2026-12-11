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
}
