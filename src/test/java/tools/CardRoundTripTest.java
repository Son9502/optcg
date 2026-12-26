package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import engine.cards.CardData;
import engine.cards.abilities.AbilityData;
import engine.cards.types.CardType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** {@link CardRoundTrip} on made-up cards: printed text and abilities written for the test. */
class CardRoundTripTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static CardData card(String id, String text, String... abilities) throws Exception {
        List<AbilityData> list = new ArrayList<>();
        for (String a : abilities) list.add(JSON.readValue(a.replace('\'', '"'), AbilityData.class));
        return new CardData(id, "TEST", "Test " + id, text, "Crew", "TEST", null, CardType.CHARACTER, null, null,
                3, 4000, 0, 1000, 0.0, list);
    }

    private static final String KO = "{'triggerType':'ON_PLAY','effects':[{'type':'KO','target':{'player':'OPPONENT',"
            + "'cardType':'CHARACTER','max':1,'maxCost':3},"
            + "'requirements':[{'kind':'LIFE','compare':'AT_MOST','value':2}]}]}";

    @Test
    void dataThatSaysWhatTheTextSays_matches_inOtherWords() throws Exception {
        CardRoundTrip.Result r = CardRoundTrip.compare(card("T-1",
                "[On Play] If you have 2 or less Life cards, K.O. up to 1 of your opponent's Characters with a cost of 3 or less.",
                KO));

        assertTrue(r.matches(), r.differences());
        assertEquals(Set.of("Removal"), r.categoriesText());
        assertEquals(r.categoriesText(), r.categoriesData());
    }

    @Test
    void aLostCondition_showsAsAMissingNumber() throws Exception {
        // The text's condition has a number the data's effect doesn't
        CardRoundTrip.Result r = CardRoundTrip.compare(card("T-2",
                "[On Play] If your opponent has a Character with 7000 power or more, draw 1 card.",
                "{'triggerType':'ON_PLAY','effects':[{'type':'DRAW','value':1}]}"));

        assertFalse(r.matches());
        assertEquals(Set.of("7000"), r.missing().get("numbers"));
        assertTrue(r.differences().contains("numbers missing: 7000"), r.differences());
    }

    @Test
    void anEffectOfTheWrongKind_showsInTheCategories() throws Exception {
        CardRoundTrip.Result r = CardRoundTrip.compare(card("T-3",
                "[On Play] Draw 2 cards.",
                "{'triggerType':'ON_PLAY','effects':[{'type':'REST','value':2,"
                        + "'target':{'player':'OPPONENT','cardType':'CHARACTER','max':2}}]}"));

        assertEquals(Set.of("Draw"), r.missing().get("categories"));
        assertEquals(Set.of("Disruption"), r.extra().get("categories"));
    }

    @Test
    void aTypeInQuotesOrBrackets_isATypeNotAName() throws Exception {
        CardRoundTrip.Result quoted = CardRoundTrip.compare(card("T-4",
                "[On Play] Look at the top 5 cards of your deck; reveal up to 1 \"Crew\" type card and add it to your hand."
                        + " Then, place the rest at the bottom of your deck in any order.",
                "{'triggerType':'ON_PLAY','effects':[{'type':'SEARCH_DECK','value':5,"
                        + "'target':{'player':'SELF','zone':'DECK','max':1,'subtype':'Crew'}}]}"));
        assertTrue(quoted.matches(), quoted.differences());

        // The data read the bracketed type as a name: the round trip says so
        CardRoundTrip.Result asName = CardRoundTrip.compare(card("T-5",
                "[On Play] Up to 1 of your [Crew] type Characters gains +1000 power during this turn.",
                "{'triggerType':'ON_PLAY','effects':[{'type':'POWER_BOOST','value':1000,"
                        + "'target':{'player':'SELF','cardType':'CHARACTER','max':1,'nameFilter':'Crew'}}]}"));
        assertEquals(Set.of("crew"), asName.missing().get("types"));
        assertEquals(Set.of("crew"), asName.extra().get("names"));
    }

    @Test
    void reminderText_circledNumbers_andTagsWithoutASpace_areNotFacts() throws Exception {
        assertEquals(Set.of("2"), CardRoundTrip.facts("[DON!!x2] ① [Rush] (This card can attack on the turn in which it is played.) draw 2")
                .get("numbers").stream().filter(n -> !n.equals("1")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(), CardRoundTrip.facts("[DON!!x2] [Rush] [Once Per Turn]").get("names"));
        assertTrue(CardRoundTrip.facts("rest ①").get("numbers").contains("1"), "a circled number is a number");
    }

    @Test
    void aVanillaCard_matchesNoAbilities() throws Exception {
        CardRoundTrip.Result r = CardRoundTrip.compare(card("T-6", ""));
        assertTrue(r.matches(), r.differences());
        assertEquals(Set.of("Vanilla"), r.categoriesData());
        assertEquals(1.0, r.similarity());
    }

    @Test
    void aSample_isTheSameForTheSameSeed() throws Exception {
        List<CardData> cards = new ArrayList<>();
        for (int i = 0; i < 30; i++) cards.add(card(String.format("T-%02d", i), ""));

        List<CardData> a = CardRoundTrip.sample(cards, 5, 7);
        assertEquals(5, a.size());
        assertEquals(a, CardRoundTrip.sample(new ArrayList<>(cards.reversed()), 5, 7), "same seed, same cards, any order in");
        assertNotEquals(a, CardRoundTrip.sample(cards, 5, 8));
        assertEquals(30, CardRoundTrip.sample(cards, 99, 7).size());
    }
}
