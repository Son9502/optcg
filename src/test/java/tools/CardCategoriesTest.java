package tools;

import engine.cards.CardData;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tools.CardCategories.Category;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tools.CardCategories.Category.*;

/** Made-up card wordings; no real card text. */
class CardCategoriesTest {

    private static Set<Category> of(String text) {
        return CardCategories.categories(text);
    }

    @Test
    void noTextOrKeywordsOnly_isVanilla() {
        assertEquals(EnumSet.of(VANILLA), of(null));
        assertEquals(EnumSet.of(VANILLA), of("NULL"));
        assertEquals(EnumSet.of(VANILLA), of("[Blocker] (A reminder of what this keyword does, in brackets.)"));
    }

    @Test
    void removalAndDisruption_areTold_apart() {
        assertEquals(EnumSet.of(REMOVAL), of("[On Play] K.O. up to 1 of your opponent's Characters with a cost of 3 or less."));
        assertEquals(EnumSet.of(REMOVAL), of("[On Play] Return up to 1 Character with a cost of 4 or less to the owner's hand."));
        assertEquals(EnumSet.of(DISRUPTION), of("[Main] Rest up to 1 of your opponent's Characters."));
        assertEquals(EnumSet.of(DISRUPTION), of("[When Attacking] Give up to 1 of your opponent's Characters -2000 power during this turn."));
    }

    @Test
    void aBattleKo_andARestriction_areNotTheEffectsTheyName() {
        assertEquals(EnumSet.of(DRAW), of("[Your Turn] When this Character battles and K.O.'s your opponent's Character, draw 1 card."));
        assertEquals(EnumSet.of(UNIQUE), of("[On Play] You cannot add Life cards to your hand using your own effects during this turn."));
        assertEquals(EnumSet.of(UNIQUE), of("[On Play] You cannot set DON!! cards as active using Character effects during this turn."));
    }

    @Test
    void aCardCanBeInSeveralCategories() {
        assertEquals(EnumSet.of(BOOST, DRAW), of("[Counter] Up to 1 of your Characters gains +2000 power during this battle. Then, draw 1 card."));
    }

    @Test
    void donCategories() {
        assertEquals(EnumSet.of(RAMP), of("[On Play] Add up to 1 DON!! card from your DON!! deck and rest it."));
        assertEquals(EnumSet.of(GIVE_DON), of("[On Play] Give up to 2 rested DON!! cards to your Leader."));
        // setting DON!! active is Ramp, setting a Character active is Reactivate
        assertEquals(EnumSet.of(RAMP), of("[Main] Set up to 2 of your DON!! cards as active."));
        assertEquals(EnumSet.of(REACTIVATE), of("[End of Your Turn] Set up to 1 of your Characters as active."));
    }

    @Test
    void searchRecursionAndDeploy() {
        assertEquals(EnumSet.of(SEARCH), of("[On Play] Look at 5 cards from the top of your deck; reveal up to 1 card and add it to your hand. Then, place the rest at the bottom of your deck in any order."));
        assertEquals(EnumSet.of(DEPLOY, RECURSION), of("[On Play] Play up to 1 Character card with a cost of 2 or less from your trash."));
    }

    @Test
    void protectionGrantAndUnique() {
        assertEquals(EnumSet.of(PROTECTION), of("If this Character would be K.O.'d, you may trash 1 card from your hand instead."));
        assertEquals(EnumSet.of(GRANT), of("[Main] Up to 1 of your Characters gains [Rush] during this turn."));
        assertEquals(EnumSet.of(UNIQUE), of("[On Play] Swap the places of two things in a way no pattern knows."));
    }

    @Test
    void keywords_areOnlyTheCardsOwn() {
        assertEquals(Set.of("Blocker"), CardCategories.keywords("[Blocker] [On Play] Up to 1 of your Characters gains [Rush] during this turn."));
        assertEquals(Set.of("Rush"), CardCategories.keywords("[DON!! x1] This Character gains [Rush]."));
    }

    @Test
    void timing_listsEachTag_andAlwaysForAnEffectBeforeThem() {
        assertEquals(Set.of("On Play", "Trigger"), CardCategories.timing("[On Play] Draw 1 card. [Trigger] Draw 1 card."));
        assertEquals(Set.of("Activate: Main"), CardCategories.timing("[Activate:Main] Draw 1 card."));
        assertEquals(Set.of("Always", "On Play"),
                CardCategories.timing("Give this card in your hand -1 cost. [On Play] Draw 1 card."));
        assertEquals(Set.of(), CardCategories.timing("[Blocker]"));
    }

    @Test
    void set_isTheIdPrefix() {
        assertEquals("OP11", CardCategories.set("OP11-041"));
        assertEquals("P", CardCategories.set("P-053"));
    }

    @Test
    void categoryReadiness_countsEachCategory_overallAndPerSet() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        CardData drawA = mapper.readValue("""
                {"card_set_id":"AA01-001","card_name":"A","card_type":"Character","card_text":"[On Play] Draw 1 card.","abilities":[]}
                """, CardData.class);
        CardData drawB = mapper.readValue("""
                {"card_set_id":"BB02-001","card_name":"B","card_type":"Character","card_text":"[On Play] Draw 2 cards.","abilities":[]}
                """, CardData.class);

        Map<String, Map<Category, CardReadinessReport.Tally>> bySet =
                CardReadinessReport.categoryReadiness(List.of(drawA, drawB), Set.of("BB02-001"));

        assertEquals(new CardReadinessReport.Tally(2, 1), bySet.get("").get(DRAW));
        assertEquals(new CardReadinessReport.Tally(1, 1), bySet.get("AA01").get(DRAW));
        assertEquals(new CardReadinessReport.Tally(1, 0), bySet.get("BB02").get(DRAW));
    }
}
