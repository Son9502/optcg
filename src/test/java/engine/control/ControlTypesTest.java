package engine.control;

import engine.control.Move.*;
import engine.player.Player;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ControlTypesTest {

    private static final Player P = new Player("p1");

    private static Decision decision(List<Option> options) {
        return new Decision(DecisionType.BLOCK, P, "Block?", options);
    }

    @Test
    void decision_needsAtLeastOneOption() {
        assertThrows(IllegalArgumentException.class, () -> decision(List.of()));
    }

    @Test
    void decision_rejectsMissingParts() {
        List<Option> one = List.of(new Option(new Pass(), "No block"));
        assertThrows(NullPointerException.class, () -> new Decision(null, P, "q", one));
        assertThrows(NullPointerException.class, () -> new Decision(DecisionType.BLOCK, null, "q", one));
        assertThrows(NullPointerException.class, () -> new Option(null, "label"));
        List<Option> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> decision(withNull));
    }

    @Test
    void decision_copiesItsOptions() {
        List<Option> options = new ArrayList<>(List.of(new Option(new Pass(), "No block")));
        Decision d = decision(options);
        options.add(new Option(new PickCard(7), "Block with 7"));
        assertEquals(1, d.options().size(), "Changing the caller's list must not change the decision");
        assertThrows(UnsupportedOperationException.class, () -> d.options().add(new Option(new Pass(), "x")));
    }

    @Test
    void decision_validatesChoices() {
        Decision d = decision(List.of(new Option(new PickCard(7), "Block with 7"), new Option(new Pass(), "No block")));
        assertTrue(d.isValidChoice(0));
        assertTrue(d.isValidChoice(1));
        assertFalse(d.isValidChoice(-1));
        assertFalse(d.isValidChoice(2));
        assertEquals(new PickCard(7), d.moveAt(0));
        assertThrows(IndexOutOfBoundsException.class, () -> d.moveAt(2));
    }

    @Test
    void moves_areValues() {
        assertEquals(new Attack(3, 9), new Attack(3, 9));
        assertNotEquals(new Attack(3, 9), new Attack(9, 3));
        assertEquals(new Pass(), new Pass());
        assertEquals(new Attack(3, 9).hashCode(), new Attack(3, 9).hashCode());
    }

    @Test
    void controller_returnsAnIndex() {
        PlayerController alwaysLast = (d, view) -> d.options().size() - 1;
        Decision d = decision(List.of(new Option(new PickCard(7), "Block with 7"), new Option(new Pass(), "No block")));
        assertEquals(new Pass(), d.moveAt(alwaysLast.choose(d, null)));
    }

    /** Exhaustive over the sealed type: adding a Move without handling it here fails to compile. */
    private static String describe(Move m) {
        return switch (m) {
            case PlayCard p -> "play " + p.card();
            case AttachDon a -> "attach to " + a.target();
            case Attack a -> a.attacker() + " attacks " + a.target();
            case ActivateAbility a -> "activate " + a.card() + "#" + a.abilityIndex();
            case EndPhase e -> "end";
            case PickCard p -> "pick " + p.card();
            case PickBranch b -> "branch " + b.index();
            case Confirm c -> c.yes() ? "yes" : "no";
            case Pass p -> "pass";
        };
    }

    @Test
    void everyMoveKind_canBeHandled() {
        assertEquals("3 attacks 9", describe(new Attack(3, 9)));
        assertEquals("activate 4#1", describe(new ActivateAbility(4, 1)));
        assertEquals("no", describe(new Confirm(false)));
    }
}
