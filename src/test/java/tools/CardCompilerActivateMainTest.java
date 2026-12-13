package tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** "[Trigger] Activate this card's [Main] effect" compiles to ACTIVATE_MAIN. */
class CardCompilerActivateMainTest {

    @Test
    void theSentence_isRecognised_withOrWithoutAPrintingNoteAfterIt() {
        assertTrue(CardCompiler.activatesMain("Activate this card's [Main] effect."));
        assertTrue(CardCompiler.activatesMain(" activate this card's [Main] effect.  This card has been reprinted."));
    }

    @Test
    void otherEffects_arentRecognised() {
        assertFalse(CardCompiler.activatesMain("Draw 1 card."));
        assertFalse(CardCompiler.activatesMain("Draw 1 card. Then, activate this card's [Main] effect."));
        assertFalse(CardCompiler.activatesMain(null));
    }
}
