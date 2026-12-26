package engine.cards.effects;

import com.fasterxml.jackson.databind.ObjectMapper;
import engine.cards.CardData;
import engine.cards.abilities.AbilityData;
import engine.cards.types.CardType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link CardText} writes what the data does. Abilities are given as JSON, the shape of the
 * compiled data and of override files; the cards are made up.
 */
class CardTextTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static String render(String abilityJson) throws Exception {
        return CardText.ability(JSON.readValue(abilityJson.replace('\'', '"'), AbilityData.class));
    }

    @Test
    void aTriggeredRemoval_withARequirementAndFilters() throws Exception {
        assertEquals("[On Play] If you have 2 or less Life cards, K.O. up to 1 of your opponent's Characters"
                        + " with a cost of 3 or less.",
                render("{'triggerType':'ON_PLAY','effects':[{'type':'KO','target':{'player':'OPPONENT',"
                        + "'cardType':'CHARACTER','max':1,'maxCost':3},"
                        + "'requirements':[{'kind':'LIFE','compare':'AT_MOST','value':2}]}]}"));
    }

    @Test
    void anActivatedAbility_listsItsBracketsAndCosts() throws Exception {
        assertEquals("[Activate: Main] [DON!! x1] [Once Per Turn] Rest 1 of your active DON!! and rest this card:"
                        + " Draw 1 card. Then, trash up to 1 card from your hand.",
                render("{'triggerType':'ACTIVATED_MAIN','donRequired':1,'isOncePerTurn':true,"
                        + "'costs':[{'type':'DON_REST','amount':1},{'type':'REST_SELF'}],"
                        + "'effects':[{'type':'DRAW','value':1},"
                        + "{'type':'TRASH','target':{'player':'SELF','zone':'HAND','max':1}}]}"));
    }

    @Test
    void aCostOnATriggeredAbility_isOffered() throws Exception {
        assertEquals("[When Attacking] You may trash 1 card from your hand: Your Leader gets +2000 power during this battle.",
                render("{'triggerType':'WHEN_ATTACKING','costs':[{'type':'TRASH','amount':1}],"
                        + "'effects':[{'type':'POWER_BOOST','value':2000,'duration':'THIS_BATTLE',"
                        + "'target':{'player':'SELF','cardType':'LEADER'}}]}"));
    }

    @Test
    void aTargetWithNoCount_actsOnEveryMatch() throws Exception {
        assertEquals("[Main] All of your opponent's Characters get −2000 power during this turn.",
                render("{'triggerType':'MAIN','effects':[{'type':'POWER_BOOST','value':-2000,"
                        + "'target':{'player':'OPPONENT','cardType':'CHARACTER'}}]}"));
    }

    @Test
    void aTargetWithNoPlayerOrType_isYourLeaderOrCharacters() throws Exception {
        assertEquals("[Counter] Up to 1 of your Leader or Characters gets +4000 power during this battle.",
                render("{'triggerType':'COUNTER','effects':[{'type':'POWER_BOOST','value':4000,"
                        + "'duration':'THIS_BATTLE','target':{'max':1}}]}"));
    }

    @Test
    void aPassiveInTheHand_withATypeAndPowerCount() throws Exception {
        assertEquals("If you have a Character with the {Crew} type and with 7000 power or more,"
                        + " this card in your hand gets −3 cost.",
                render("{'triggerType':'PASSIVE','effects':[{'type':'COST_MODIFY','value':-3,"
                        + "'target':{'player':'THIS_CARD','zone':'HAND'},"
                        + "'requirements':[{'kind':'CARDS','filter':{'subtype':'Crew','minPower':7000}}]}]}"));
    }

    @Test
    void passiveEffects_applyTogether_notInTurn() throws Exception {
        assertEquals("[Your Turn] Your Leader gains [Double attack]. Your Leader gets +1000 power.",
                render("{'triggerType':'PASSIVE','condition':'YOUR_TURN','effects':["
                        + "{'type':'GRANT_KEYWORD','keyword':'DOUBLE_ATTACK','target':{'player':'SELF','cardType':'LEADER'}},"
                        + "{'type':'POWER_BOOST','value':1000,'target':{'player':'SELF','cardType':'LEADER'}}]}"));
    }

    @Test
    void aSearch_withAlternativeFilters_andALeaderName() throws Exception {
        assertEquals("[On Play] If your Leader is [Test Captain] or [Other Captain], look at the top 5 cards of your deck;"
                        + " reveal up to 1 card that is one with the (Slash) attribute or a green Event and add it to your hand."
                        + " Then, place the rest at the bottom of the deck in any order.",
                render("{'triggerType':'ON_PLAY','effects':[{'type':'SEARCH_DECK','value':5,"
                        + "'target':{'player':'SELF','zone':'DECK','max':1,"
                        + "'anyOf':[{'attribute':'Slash'},{'cardType':'EVENT','colors':['Green']}]},"
                        + "'requirements':[{'kind':'LEADER','filter':{'nameFilter':'Test Captain|Other Captain'}}]}]}"));
    }

    @Test
    void aReplacement_namesWhatItProtectsAndItsCost() throws Exception {
        assertEquals("If your Character with the {Crew} type and with a cost of 5 or less other than this card"
                        + " would be K.O.'d by your opponent's effect, you may rest this card instead.",
                render("{'triggerType':'WOULD_BE_KO_BY_OPPONENT_EFFECT','costs':[{'type':'REST_SELF'}],"
                        + "'effects':[{'type':'REPLACE','value':1,"
                        + "'target':{'player':'SELF','cardType':'CHARACTER','subtype':'Crew','maxCost':5}}]}"));
    }

    @Test
    void exactBounds_readAsOneNumber() throws Exception {
        assertEquals("[On Play] You may reveal 1 Character card with exactly 8000 power from your hand: Draw 1 card.",
                render("{'triggerType':'ON_PLAY','costs':[{'type':'REVEAL','amount':1,"
                        + "'filter':{'cardType':'CHARACTER','zone':'HAND','minPower':8000,'maxPower':8000}}],"
                        + "'effects':[{'type':'DRAW','value':1}]}"));
    }

    @Test
    void cardWordings_forMulticoloredAndBlockersAndCannotAttack() throws Exception {
        assertEquals("[On Play] If your Leader is multicolored, up to 1 of your Characters cannot attack during this turn."
                        + " Then, your opponent cannot activate [Blocker] when your Leader attacks during this turn.",
                render("{'triggerType':'ON_PLAY','effects':["
                        + "{'type':'GRANT_KEYWORD','keyword':'CANNOT_ATTACK','target':{'player':'SELF','cardType':'CHARACTER','max':1},"
                        + "'requirements':[{'kind':'LEADER_COLORS','value':2}]},"
                        + "{'type':'PREVENT_BLOCK','target':{'player':'SELF','cardType':'LEADER'}}]}"));
    }

    @Test
    void aChooseOne_listsItsBranches() throws Exception {
        assertEquals("[On Play] Choose one: draw 2 cards; or rest up to 1 of your opponent's Characters.",
                render("{'triggerType':'ON_PLAY','effects':[{'type':'MODAL','choices':["
                        + "[{'type':'DRAW','value':2}],"
                        + "[{'type':'REST','target':{'player':'OPPONENT','cardType':'CHARACTER','max':1}}]]}]}"));
    }

    @Test
    void aRequirementNotMet_andAnUnreadOne_areSaid() throws Exception {
        assertEquals("[On Play] If your Leader doesn't match: has the {Crew} type, draw 1 card."
                        + " Then, if (a condition the data can't check, so never), draw 1 card.",
                render("{'triggerType':'ON_PLAY','effects':["
                        + "{'type':'DRAW','value':1,'requirements':[{'kind':'LEADER','compare':'EXACTLY','value':0,"
                        + "'filter':{'subtype':'Crew'}}]},"
                        + "{'type':'DRAW','value':1,'requirements':[{'kind':'UNMET'}]}]}"));
    }

    @Test
    void aCard_isOneLinePerAbility_keywordsIncluded() throws Exception {
        AbilityData blocker = JSON.readValue("{\"triggerType\":\"KEYWORD\",\"keyword\":\"BLOCKER\"}", AbilityData.class);
        AbilityData draw = JSON.readValue("{\"triggerType\":\"ON_PLAY\",\"effects\":[{\"type\":\"DRAW\",\"value\":1}]}",
                AbilityData.class);
        CardData card = new CardData("TEST-1", "TEST", "Test", "", "", "TEST", null, CardType.CHARACTER, null, null,
                2, 3000, 0, 1000, 0.0, List.of(blocker, draw));

        assertEquals(List.of("[Blocker]", "[On Play] Draw 1 card."), CardText.abilities(card));
        assertEquals(List.of(), CardText.abilities(new CardData("TEST-2", "TEST", "Vanilla", "", "", "TEST", null,
                CardType.CHARACTER, null, null, 2, 3000, 0, 1000, 0.0, null)));
    }
}
