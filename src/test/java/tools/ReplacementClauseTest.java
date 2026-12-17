package tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Made-up replacement wordings; no real card text. */
class ReplacementClauseTest {

    @Test
    void thisCharacter_koByTheOpponentsEffect_insteadTrashingAHandCard() {
        ReplacementClause.Replacement r = ReplacementClause.read(
                "If this Character would be K.O.'d by your opponent's effect, you may trash 2 cards from your hand instead.");
        assertEquals("WOULD_BE_KO_BY_OPPONENT_EFFECT", r.trigger());
        assertEquals("TRASH", r.costs().get(0).get("type").asText());
        assertEquals(2, r.costs().get(0).get("amount").asInt());
        assertEquals("REPLACE", r.effect().get("type").asText());
        assertEquals("THIS_CARD", r.effect().at("/target/player").asText());
    }

    @Test
    void yourTypedCharacters_withABasePowerLimit_removedByYourOpponent() {
        ReplacementClause.Replacement r = ReplacementClause.read("If your {Test Crew} type Character with 5000 base power "
                + "or more would be removed from the field by your opponent, you may add 1 card from the top of your Life cards "
                + "to your hand instead.");
        assertEquals("WOULD_BE_REMOVED_BY_OPPONENT", r.trigger());
        assertEquals("LIFE_TO_HAND", r.costs().get(0).get("type").asText());
        assertEquals("SELF", r.effect().at("/target/player").asText());
        assertEquals("CHARACTER", r.effect().at("/target/cardType").asText());
        assertEquals("Test Crew", r.effect().at("/target/subtype").asText());
        assertEquals(5000, r.effect().at("/target/minPower").asInt());
        assertTrue(r.effect().at("/target/basePower").asBoolean());
    }

    @Test
    void otherThanThisCharacter_andKoThisCharacterInstead() {
        ReplacementClause.Replacement r = ReplacementClause.read("If one of your Characters other than this Character would "
                + "be removed from the field by your opponent's effect, you may K.O. this Character instead.");
        assertEquals("WOULD_BE_REMOVED_BY_OPPONENT_EFFECT", r.trigger());
        assertEquals("KO_SELF", r.costs().get(0).get("type").asText());
        assertEquals(1, r.effect().get("value").asInt());
        assertEquals("WOULD_BE_KO_IN_BATTLE", ReplacementClause.read(
                "If this Character would be K.O.'d in battle, you may rest 1 of your cards instead.").trigger());
    }

    @Test
    void anInsteadThatIsntACost_orAFilterThatDoesntFit_isLeftAlone() {
        assertNull(ReplacementClause.read("If this Character would be K.O.'d, you may give this Character -1000 power instead."));
        assertNull(ReplacementClause.read("If your rested Character would be K.O.'d, you may trash 1 card from your hand instead."));
        assertNull(ReplacementClause.read("If your Leader would be K.O.'d, you may trash 1 card from your hand instead."));
        assertNull(ReplacementClause.read("This Character gains +1000 power."));
    }
}
