package engine.cards.abilities;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.DonCard;
import engine.cards.Leader;
import engine.cards.abilities.Requirement.Compare;
import engine.cards.abilities.Requirement.Kind;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.effects.Target.TargetPlayer;
import engine.cards.types.Attribute;
import engine.cards.types.CardType;
import engine.cards.types.Color;
import engine.core.AbilityManager;
import engine.core.GameState;
import engine.player.Player;
import engine.zones.ZoneType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Requirements: what they count, how the old condition fields become them, and their JSON. */
class RequirementTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Player p1;
    private Player p2;
    private GameState gs;

    @BeforeEach
    void setUp() {
        p1 = new Player("p1");
        p2 = new Player("p2");
        p1.setLeader(new Leader("l1", data("Test Captain & Cook", CardType.LEADER, 0, 5000, "Test Crew",
                Attribute.Slash, List.of(Color.Red, Color.Green)), p1));
        p2.setLeader(new Leader("l2", data("Test Rival", CardType.LEADER, 0, 5000, "Rival Crew",
                Attribute.Strike, List.of(Color.Blue)), p2));
        gs = new GameState(p1, p2);
        gs.setAbilityManager(new AbilityManager(gs));
    }

    private static CardData data(String name, CardType type, int cost, int power, String types,
                                 Attribute attribute, List<Color> colors) {
        return new CardData("TEST-RQ", "TEST-SET", name, "", types, "TestSet",
                null, type, attribute, colors, cost, power, 0, 1000, 0.0, List.of());
    }

    private Card character(Player owner, String name, int cost, int power) {
        Card c = new Card("c-" + name, data(name, CardType.CHARACTER, cost, power, "Test Crew", null, null), owner);
        gs.moveCard(c, owner.getField());
        return c;
    }

    private void fill(Player p, int life, int hand, int don) {
        for (int i = 0; i < life; i++) p.getLife().add(new Card("life" + i, data("x", CardType.CHARACTER, 1, 1000, "", null, null), p));
        for (int i = 0; i < hand; i++) p.getHand().add(new Card("hand" + i, data("x", CardType.CHARACTER, 1, 1000, "", null, null), p));
        for (int i = 0; i < don; i++) p.getCost().add(new DonCard(p));
    }

    private boolean holds(Condition c, int value, String subtype, Card source) {
        return Requirement.allHold(Requirement.fromCondition(c, value, subtype), gs, p1, source);
    }

    @Test
    void counts_areComparedAtLeastAtMostOrExactly_forEitherPlayerOrBoth() {
        fill(p1, 2, 5, 3);
        fill(p2, 4, 1, 6);
        assertTrue(Requirement.of(Kind.LIFE, TargetPlayer.SELF, Compare.AT_MOST, 2).holds(gs, p1, null));
        assertFalse(Requirement.of(Kind.LIFE, TargetPlayer.OPPONENT, Compare.AT_MOST, 2).holds(gs, p1, null));
        assertTrue(Requirement.of(Kind.LIFE, TargetPlayer.ALL, Compare.EXACTLY, 6).holds(gs, p1, null), "both players' added");
        assertTrue(Requirement.of(Kind.DON, TargetPlayer.OPPONENT, Compare.AT_LEAST, 6).holds(gs, p1, null));
        assertTrue(Requirement.of(Kind.HAND, TargetPlayer.SELF, Compare.AT_LEAST, 5).holds(gs, p1, null));
        assertFalse(Requirement.of(Kind.HAND, TargetPlayer.SELF, Compare.AT_LEAST, 6).holds(gs, p1, null));
    }

    @Test
    void theOldThresholds_becomeAtMostForMinus_andAtLeastOtherwise() {
        assertEquals(List.of(Requirement.of(Kind.LIFE, TargetPlayer.SELF, Compare.AT_MOST, 2)),
                Requirement.fromCondition(Condition.IF_LIFE_COUNT, -2, null));
        assertEquals(List.of(Requirement.of(Kind.HAND, TargetPlayer.OPPONENT, Compare.AT_LEAST, 7)),
                Requirement.fromCondition(Condition.IF_OPPONENT_HAND_COUNT, 7, null));
        assertEquals(List.of(Requirement.of(Kind.DON, TargetPlayer.SELF, Compare.AT_LEAST, 0)),
                Requirement.fromCondition(Condition.IF_DON_COUNT, 0, null), "no number: always true, as before");
        assertEquals(List.of(), Requirement.fromCondition(null, 0, null));
        assertEquals(List.of(), Requirement.fromCondition(Condition.ONCE_PER_TURN, 0, null));
    }

    @Test
    void everyCondition_becomesRequirements() {
        for (Condition c : Condition.values()) {
            for (String subtype : new String[]{null, "Test Crew", "slash", "3"}) {
                List<Requirement> rs = Requirement.fromCondition(c, -3, subtype);
                assertNotNull(rs, c.name());
                Requirement.allHold(rs, gs, p1, null);
            }
        }
    }

    @Test
    void aLeaderName_isTheWholeName_notPartOfIt() {
        assertTrue(holds(Condition.IF_LEADER_NAME, 0, "test captain & cook", null));
        assertFalse(holds(Condition.IF_LEADER_NAME, 0, "Test Cook", null), "\"Cook\" is only part of the name");
        assertFalse(holds(Condition.IF_LEADER_NAME, 0, null, null), "no name: never, as before");
    }

    @Test
    void aLeaderType_attribute_andColors() {
        assertTrue(holds(Condition.IF_LEADER_TYPE, 0, "Test Crew", null));
        assertFalse(holds(Condition.IF_LEADER_TYPE, 0, "Rival Crew", null));
        assertTrue(holds(Condition.IF_LEADER_TYPE, 0, null, null), "a type left blank holds, as before");
        assertTrue(holds(Condition.IF_LEADER_ATTRIBUTE, 0, "slash", null));
        assertTrue(holds(Condition.IF_OPPONENT_ATTRIBUTE, 0, "Strike", null));
        assertFalse(holds(Condition.IF_OPPONENT_ATTRIBUTE, 0, "unknown", null));
        assertTrue(holds(Condition.IF_LEADER_MULTICOLORED, 0, null, null));
    }

    @Test
    void charactersOnTheField_withAPowerCostOrName() {
        Card big = character(p1, "Test Brute", 6, 7000);
        character(p1, "Test Scout", 2, 2000);
        character(p2, "Test Rival Scout", 3, 3000);
        assertTrue(holds(Condition.IF_CHARACTER_COUNT, 2, null, null));
        assertFalse(holds(Condition.IF_CHARACTER_COUNT, -1, null, null));
        assertTrue(holds(Condition.IF_FIELD_CHARACTER_POWER, 7000, null, null));
        assertFalse(holds(Condition.IF_OPPONENT_FIELD_CHARACTER_POWER, 7000, null, null));
        assertTrue(holds(Condition.IF_FIELD_CHARACTER_COST_COUNT, 1, "6", null));
        assertFalse(holds(Condition.IF_FIELD_CHARACTER_COST_COUNT, 2, "6", null));
        assertTrue(holds(Condition.IF_FIELD_CHARACTER_NAME, 0, "Nobody|Test Scout", null));
        assertFalse(holds(Condition.IF_NOT_FIELD_CHARACTER_NAME, 0, "Test Rival Scout", null), "either field counts");
        assertFalse(holds(Condition.IF_FIELD_CHARACTER_NAME_RESTED, 0, "Test Brute", null));
        big.rest();
        assertTrue(holds(Condition.IF_FIELD_CHARACTER_NAME_RESTED, 0, "Test Brute", null));
        assertTrue(holds(Condition.IF_RESTED, 0, null, big));
        assertTrue(holds(Condition.IF_RESTED_CHARACTER_COUNT, 1, null, null));
    }

    @Test
    void cards_canBeCountedInAnotherZone() {
        for (int i = 0; i < 4; i++) p1.getTrash().add(new Card("ev" + i, data("Test Plan", CardType.EVENT, 1, 0, "", null, null), p1));
        p1.getTrash().add(new Card("ch", data("Test Scout", CardType.CHARACTER, 1, 1000, "", null, null), p1));
        Target events = new Target(null, ZoneType.TRASH, CardType.EVENT, 0, 0, 0, 0, 0, null, null, null, null);
        assertTrue(new Requirement(Kind.CARDS, TargetPlayer.SELF, Compare.AT_LEAST, 4, events).holds(gs, p1, null));
        assertFalse(new Requirement(Kind.CARDS, TargetPlayer.SELF, Compare.AT_LEAST, 5, events).holds(gs, p1, null));
    }

    @Test
    void anEffectWithATurnRequirement_happensOnlyOnThatTurn() {
        gs.setActivePlayer(p2);
        p1.getDeck().add(new Card("d1", data("x", CardType.CHARACTER, 1, 1000, "", null, null), p1));
        EffectData draw = new EffectData(EffectType.DRAW, 1, null, null, Condition.YOUR_TURN, null, null, null, 0);
        EffectFactory.build(draw, null).apply(gs, p1);
        assertEquals(0, p1.getHand().size(), "not p1's turn");
        gs.setActivePlayer(p1);
        EffectFactory.build(draw, null).apply(gs, p1);
        assertEquals(1, p1.getHand().size());
    }

    @Test
    void anEffectsRequirements_mustAllHold() {
        fill(p1, 2, 0, 5);
        for (int i = 0; i < 3; i++) p1.getDeck().add(new Card("d" + i, data("x", CardType.CHARACTER, 1, 1000, "", null, null), p1));
        EffectData both = new EffectData(EffectType.DRAW, 1, null, null, null, null, null, null, 0, List.of(
                Requirement.of(Kind.LIFE, TargetPlayer.SELF, Compare.AT_MOST, 2),
                Requirement.of(Kind.DON, TargetPlayer.SELF, Compare.AT_LEAST, 6)));
        EffectFactory.build(both, null).apply(gs, p1);
        assertEquals(0, p1.getHand().size(), "5 DON!!, not 6");
        p1.getCost().add(new DonCard(p1));
        EffectFactory.build(both, null).apply(gs, p1);
        assertEquals(1, p1.getHand().size());
    }

    @Test
    void inJson_requirementsWinOverTheCondition_andABareOneMeansAtLeastOne() throws Exception {
        String json = """
                [{"triggerType":"ON_PLAY","donRequired":0,"costs":[],"isOncePerTurn":false,"condition":null,"keyword":null,
                  "effects":[{"type":"DRAW","value":1,"target":null,"condition":"IF_LIFE_COUNT","conditionValue":-1,
                    "requirements":[{"kind":"LIFE","compare":"AT_MOST","value":2},
                                    {"kind":"LEADER","filter":{"subtype":"Test Crew"}},
                                    {"kind":"CARDS","whose":"OPPONENT","compare":"EXACTLY","value":0}]}]}]
                """;
        List<AbilityData> abilities = MAPPER.readValue(json, new TypeReference<>() {});
        List<Requirement> rs = abilities.get(0).effects().get(0).requirements();
        assertEquals(3, rs.size(), "the written requirements, not IF_LIFE_COUNT's");
        assertEquals(new Requirement(Kind.LEADER, TargetPlayer.SELF, Compare.AT_LEAST, 1, rs.get(1).filter()), rs.get(1));
        fill(p1, 2, 0, 0);
        assertTrue(Requirement.allHold(rs, gs, p1, null));

        EffectData legacy = MAPPER.readValue("{\"type\":\"DRAW\",\"value\":1,\"condition\":\"IF_LIFE_COUNT\",\"conditionValue\":-1}",
                EffectData.class);
        assertEquals(List.of(Requirement.of(Kind.LIFE, TargetPlayer.SELF, Compare.AT_MOST, 1)), legacy.requirements());
    }

    @Test
    void aRequirementNeedsAKind_andAPlayerNotACard() {
        assertThrows(IllegalArgumentException.class, () -> Requirement.of(null, TargetPlayer.SELF, Compare.AT_LEAST, 1));
        assertThrows(IllegalArgumentException.class, () -> Requirement.of(Kind.LIFE, TargetPlayer.THIS_CARD, Compare.AT_LEAST, 1));
        assertFalse(Requirement.of(Kind.UNMET, TargetPlayer.SELF, Compare.AT_MOST, 5).holds(gs, p1, null));
    }
}
