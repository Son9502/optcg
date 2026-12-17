package engine.core;

import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Ability;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.types.CardType;
import engine.player.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The engine side of audit C9–C12: a search that plays, DON!! to a chosen card, "0 power or less", "play this card". */
class EffectFixesTest {

    private Player p1;
    private Player p2;
    private GameState gs;

    @BeforeEach
    void setUp() {
        p1 = new Player("p1");
        p2 = new Player("p2");
        p1.setLeader(new Leader("l1", data(CardType.LEADER, 0, 5000, "Crew"), p1));
        p2.setLeader(new Leader("l2", data(CardType.LEADER, 0, 5000, "Crew"), p2));
        gs = new GameState(p1, p2);
        gs.setAbilityManager(new AbilityManager(gs));
    }

    private static CardData data(CardType type, int cost, int power, String types, AbilityData... abilities) {
        return new CardData("TEST-FX", "TEST-SET", "TestCard", "", types, "TestSet",
                null, type, null, null, cost, power, 0, 1000, 0.0, List.of(abilities));
    }

    private Card character(Player owner, int cost, int power) {
        Card c = new Card("c-fx-" + cost + "-" + power, data(CardType.CHARACTER, cost, power, "Crew"), owner);
        gs.moveCard(c, owner.getField());
        return c;
    }

    private static Target target(TargetPlayer who, engine.zones.ZoneType zone, CardType type, int max) {
        return new Target(who, zone, type, max, 0, 0, 0, 0, null, null, null, null);
    }

    private static EffectData effect(EffectType type, int value, Target t) {
        return new EffectData(type, value, t, null, null, null, null, null, 0);
    }

    @Test
    void searchPlay_playsTheChosenCard_andPutsTheRestAtTheBottom() {
        Card keep = new Card("c-deck-1", data(CardType.CHARACTER, 2, 3000, "Crew"), p1);
        Card other = new Card("c-deck-2", data(CardType.EVENT, 1, 0, ""), p1);
        Card under = new Card("c-deck-3", data(CardType.CHARACTER, 2, 3000, "Crew"), p1);
        p1.getDeck().add(under);
        p1.getDeck().add(other);
        p1.getDeck().add(keep); // top
        EffectFactory.build(effect(EffectType.SEARCH_PLAY, 2,
                target(TargetPlayer.SELF, engine.zones.ZoneType.DECK, CardType.CHARACTER, 1)), null).apply(gs, p1);

        assertTrue(p1.getField().getCards().contains(keep), "played, not added to the hand");
        assertTrue(p1.getHand().getCards().isEmpty());
        assertEquals(other, p1.getDeck().getCards().get(p1.getDeck().size() - 1), "the rest goes to the bottom");
        assertEquals(under, p1.getDeck().getCards().get(0));
    }

    @Test
    void attachDon_toAChosenCharacter_givesItTheCount() {
        Card first = character(p1, 2, 3000);
        Card chosen = character(p1, 3, 4000);
        for (int i = 0; i < 3; i++) {
            DonCard don = new DonCard(p1);
            p1.getCost().add(don);
            don.rest();
        }
        gs.setTargetSelector((chooser, candidates, count, prompt) -> List.of(chosen));
        EffectFactory.build(effect(EffectType.ATTACH_DON, 2, target(TargetPlayer.SELF, null, CardType.CHARACTER, 1)), null)
                .apply(gs, p1);

        assertEquals(2, chosen.getAttachedDons().size());
        assertEquals(0, first.getAttachedDons().size());
        assertEquals(0, p1.getLeader().getAttachedDons().size(), "not the Leader");
    }

    @Test
    void zeroPowerOrLess_takesOnlyCharactersWithNoPowerLeft() {
        Card weak = character(p2, 2, 2000);
        Card strong = character(p2, 2, 5000);
        weak.addPowerBoost(-2000);
        Target zero = new Target(TargetPlayer.OPPONENT, null, CardType.CHARACTER, 0, 0, 0,
                Target.ZERO_OR_LESS, 0, null, null, null, null);
        EffectFactory.build(effect(EffectType.KO, 0, zero), null).apply(gs, p1);

        assertTrue(p2.getTrash().getCards().contains(weak));
        assertTrue(p2.getField().getCards().contains(strong), "0 isn't \"no limit\" here");
    }

    @Test
    void aTriggerThatPlaysItsOwnCard_leavesItInPlay() {
        AbilityData playThis = new AbilityData(Trigger.TRIGGER, 0, List.of(), false, null, null,
                List.of(effect(EffectType.PLAY_CARD, 0, target(TargetPlayer.THIS_CARD, null, null, 1))));
        Card card = new Card("c-trig", data(CardType.CHARACTER, 3, 4000, "Crew", playThis), p1);
        card.addAbility(new Ability(playThis));
        gs.moveCard(card, p1.getHand());

        new BattleSystem(gs, new TurnManager(gs)).resolveTrigger(p1, card);
        assertTrue(p1.getField().getCards().contains(card));
        assertFalse(p1.getTrash().getCards().contains(card));
    }
}
