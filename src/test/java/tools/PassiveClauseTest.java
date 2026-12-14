package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Made-up always-on wordings, as {@link Parser} hands an ability's text over; no real card text. */
class PassiveClauseTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Patches a stray parser effect and describes the result: "TYPE value keyword player/zone/cardType condition value subtype". */
    private static List<String> patch(String text) {
        ArrayNode effects = MAPPER.createArrayNode();
        effects.addObject().put("type", "PLAY_CARD").put("value", 0);
        PassiveClause.patch(text, effects, MAPPER);
        List<String> out = new ArrayList<>();
        for (JsonNode e : effects) {
            JsonNode t = e.path("target");
            out.add(String.join(" ", e.path("type").asText(), e.path("value").asText(), e.path("keyword").asText("-"),
                    t.path("player").asText("-") + "/" + t.path("zone").asText("-") + "/" + t.path("cardType").asText("-"),
                    e.path("condition").asText("-"), e.path("conditionValue").asText("0"), e.path("subtype").asText("-")));
        }
        return out;
    }

    @Test
    void cannotAttack_withACountIf_isAConditionalKeyword() {
        assertEquals(List.of("GRANT_KEYWORD 0 CANNOT_ATTACK THIS_CARD/-/- IF_HAND_COUNT 6 -"),
                patch("If you have 6 or more cards in your hand, this Character cannot attack."));
    }

    @Test
    void attackingCharactersTheTurnItIsPlayed_isRushCharacter() {
        assertEquals(List.of("GRANT_KEYWORD 0 RUSH_CHARACTER THIS_CARD/-/- IF_OPPONENT_CHARACTER_COUNT 3 -"),
                patch("If your opponent has 3 or more Characters, this Character can attack Characters on the turn in which it is played."));
    }

    @Test
    void aKeywordAndPower_areBothGiven_toYourLeader() {
        assertEquals(List.of("GRANT_KEYWORD 0 DOUBLE_ATTACK SELF/-/LEADER - 0 -", "POWER_BOOST 3000 - SELF/-/LEADER - 0 -"),
                patch("Your Leader gains [Double Attack] and +3000 power."));
    }

    @Test
    void aKeywordAndCost_withALeaderTypeIf() {
        assertEquals(List.of("GRANT_KEYWORD 0 BLOCKER THIS_CARD/-/- IF_LEADER_TYPE 0 Test Crew",
                        "COST_MODIFY 2 - THIS_CARD/-/- IF_LEADER_TYPE 0 Test Crew"),
                patch("If your Leader has the {Test Crew} type, this Character gains [Blocker] and +2 cost."));
    }

    @Test
    void lessPower_andReminderText() {
        assertEquals(List.of("POWER_REDUCE 2000 - THIS_CARD/-/- IF_LIFE_COUNT 5 -"),
                patch("If you have 5 or more Life cards, give this Leader -2000 power."));
        assertEquals(List.of("GRANT_KEYWORD 0 RUSH THIS_CARD/-/- - 0 -"),
                patch("This Character gains [Rush]. (This card can attack on the turn in which it is played.)"));
    }

    @Test
    void thisCardInYourHand_costsLess_andANameIf() {
        assertEquals(List.of("COST_MODIFY -4 - THIS_CARD/HAND/- IF_LEADER_NAME 0 Test Captain"),
                patch("If your Leader is [Test Captain], give this card in your hand -4 cost."));
    }

    @Test
    void anUnreadIf_orAnotherWording_isLeftAlone() {
        String unreadIf = "If your Leader is tired, this Character gains +1000 power.";
        assertEquals(List.of("PLAY_CARD 0 - -/-/- - 0 -"), patch(unreadIf));
        assertEquals("your Leader is tired", PassiveClause.unreadIf(unreadIf));
        assertFalse(PassiveClause.reads(unreadIf));

        String perCount = "This Character gains +1000 power for every 3 cards in your trash.";
        assertEquals(List.of("PLAY_CARD 0 - -/-/- - 0 -"), patch(perCount));
        assertNull(PassiveClause.unreadIf(perCount));
        assertFalse(PassiveClause.reads(perCount));
    }
}
