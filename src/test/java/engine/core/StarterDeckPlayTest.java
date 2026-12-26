package engine.core;

import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.CardFactory;
import engine.cards.DonCard;
import engine.cards.abilities.Ability;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.types.CardType;
import engine.control.Decider;
import engine.control.Decision;
import engine.control.DecisionType;
import engine.control.Move;
import engine.control.Option;
import engine.control.PlayerController;
import engine.control.PlayerView;
import engine.data.CardDatabase;
import engine.data.ProjectPaths;
import engine.player.Player;
import engine.setup.DeckChoice;
import engine.setup.DeckList;
import engine.setup.DeckListReader;
import engine.setup.GameFactory;
import engine.setup.GameSetup;
import engine.ui.cli.CliController;
import engine.zones.ZoneType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The second MVP guard on the starter decks: every card in them is played through real turns,
 * and each of its abilities that the turns set up for has to fire. Unlike the readiness
 * report's play check, which resolves effects directly, these go through the main phase:
 * the card is played from the hand and its DON!! cost paid, its [Activate: Main] costs paid,
 * it attacks, it is attacked and K.O.'d, it is revealed from Life, and it is K.O.'d by an
 * opponent's effect.
 *
 * <p>Choices are scripted by {@link Driver}, which plays the card under test and otherwise
 * takes the first real option. A test fails if a game throws, loses a card, or leaves one
 * of the card's abilities with a {@link #COVERED} trigger unfired, unless {@link #UNREACHED}
 * lists it with the reason.
 *
 * <p>The card data isn't in the repo, so this runs only where the scraper and compiler have
 * been run, and is skipped in CI.
 */
class StarterDeckPlayTest {

    /** The triggers the three scenarios set up; other abilities (passives, keywords) aren't checked here. */
    static final Set<Trigger> COVERED = EnumSet.of(
            // my turn
            Trigger.ON_PLAY, Trigger.MAIN, Trigger.ACTIVATED_MAIN, Trigger.WHEN_ATTACKING,
            // the opponent attacks
            Trigger.COUNTER, Trigger.TRIGGER, Trigger.OPPONENTS_ATTACK, Trigger.ON_KO, Trigger.LIFE_REMOVED,
            Trigger.WOULD_BE_KO, Trigger.WOULD_BE_KO_IN_BATTLE, Trigger.WOULD_BE_REMOVED,
            Trigger.WOULD_BE_REMOVED_BY_OPPONENT,
            // the opponent's effect K.O.s it
            Trigger.KO_BY_EFFECT, Trigger.KO_BY_OPPONENT_EFFECT, Trigger.WOULD_BE_KO_BY_EFFECT,
            Trigger.WOULD_BE_KO_BY_OPPONENT_EFFECT, Trigger.WOULD_BE_REMOVED_BY_OPPONENT_EFFECT);

    /**
     * Abilities the scenarios can't set up, as {@code "CARD-ID TRIGGER"}, with why. Each one
     * is a gap in this test, not in the card: keep the list short and the reasons specific.
     */
    static final Map<String, String> UNREACHED = Map.of();

    /** More decisions than any of these scenarios needs: past it, a scenario is stuck. */
    static final int DECISION_CAP = 2_000;

    private static CardDatabase cards;
    private static List<DeckList> presets;

    @BeforeAll
    static void load() {
        cards = new CardDatabase();
        presets = DeckListReader.readAll(ProjectPaths.presetDecks());
    }

    @Test
    void everyStarterDeckCard_firesItsAbilitiesInRealTurns() {
        assumeTrue(!cards.getAllCards().isEmpty(), "No compiled card data: run the card scraper and compiler");
        assertFalse(presets.isEmpty(), "no preset decks found");

        List<String> problems = new ArrayList<>();
        Set<String> tested = new HashSet<>();
        for (int d = 0; d < presets.size(); d++) {
            DeckList deck = presets.get(d);
            DeckList opponent = presets.get((d + 1) % presets.size());
            Set<String> ids = new TreeSet<>(deck.cards().keySet());
            ids.add(deck.leaderId());
            for (String id : ids) {
                if (!tested.add(id)) continue; // a card in two decks is played once
                problems.addAll(play(deck, opponent, id));
            }
        }
        assertTrue(problems.isEmpty(), problems.size() + " problem(s) playing the starter decks:\n  "
                + String.join("\n  ", problems));
    }

    /** Plays card {@code id} from {@code deck} through every scenario; returns what went wrong. */
    static List<String> play(DeckList deck, DeckList opponent, String id) {
        CardData data = cards.getCardData(id);
        if (data == null) return List.of(id + ": not in the compiled data");

        Set<String> fired = new HashSet<>();
        List<String> problems = new ArrayList<>();
        for (Scenario s : Scenario.values()) {
            String failure = run(s, deck, opponent, data, fired);
            if (failure != null) problems.add(id + " (" + s.label + "): " + failure);
        }

        Map<String, Trigger> expected = expected(data);
        for (var e : expected.entrySet()) {
            String key = id + " " + e.getValue();
            if (fired.contains(e.getKey()) || UNREACHED.containsKey(key)) continue;
            problems.add(id + ": ability " + e.getKey() + " (" + e.getValue() + ") never fired");
        }
        return problems;
    }

    /** The card's abilities with a covered trigger, keyed by their index on the card. */
    static Map<String, Trigger> expected(CardData data) {
        Map<String, Trigger> out = new LinkedHashMap<>();
        Card probe = CardFactory.createCard(data, null);
        List<Ability> abilities = probe.getAbilities();
        for (int i = 0; i < abilities.size(); i++) {
            Ability a = abilities.get(i);
            if (!COVERED.contains(a.getTriggerType())) continue;
            if (a.getEffects() == null || a.getEffects().isEmpty()) continue;
            out.put(String.valueOf(i), a.getTriggerType());
        }
        return out;
    }

    // ── Scenarios ───────────────────────────────────────────────────────────

    enum Scenario {
        /** Turn 3, mine: play a copy from the hand, activate every [Activate: Main], attack with another copy. */
        MY_TURN("my turn"),
        /** Turn 4, the opponent's: they attack a rested copy, then my Leader with a copy on top of my Life. */
        ATTACKED("attacked"),
        /** Turn 4, the opponent's: an effect of theirs K.O.s a copy on my field. */
        KO_BY_EFFECT("K.O.'d by an effect");

        final String label;

        Scenario(String label) {
            this.label = label;
        }
    }

    /** Runs one scenario for card {@code data}, adding the ability indexes that fired; returns a failure or null. */
    static String run(Scenario scenario, DeckList deck, DeckList opponent, CardData data, Set<String> fired) {
        PrintStream realOut = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        try {
            Table t = new Table(deck, opponent, data, fired);
            switch (scenario) {
                case MY_TURN -> t.myTurn();
                case ATTACKED -> t.attacked();
                case KO_BY_EFFECT -> t.koByEffect();
            }
            if (t.before < 0) return null; // nothing to play in this scenario
            int after = t.cardsInGame();
            if (after != t.before) return "cards lost: " + t.before + " in the game once set up, " + after + " after";
            return null;
        } catch (Throwable e) {
            return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        } finally {
            System.setOut(realOut);
        }
    }

    /** A real game between two preset decks, with player 1 holding the card under test. */
    static final class Table {
        final GameState gs;
        final TurnManager tm;
        final Player me;
        final Player them;
        final LegalMoves legal;
        final BattleSystem battleSystem;
        final CardData data;
        final Driver mine;
        final Driver theirs;
        /** Cards in the game once the scenario is set up, or -1 before. */
        int before = -1;

        Table(DeckList deck, DeckList opponent, CardData data, Set<String> fired) {
            this.data = data;
            gs = GameFactory.createGame(new DeckChoice.Listed(deck, cards), new DeckChoice.Listed(opponent, cards), 1L);
            me = gs.getPlayer1();
            them = gs.getPlayer2();
            GameSetup setup = new GameSetup(gs);
            setup.initializeGame();
            setup.setUpLife(me);
            setup.setUpLife(them);
            AbilityManager am = new AbilityManager(gs);
            am.setFireListener((ability, card) -> {
                if (card.getOwner() == me && data.getId().equals(card.getCardId())) {
                    fired.add(String.valueOf(card.getAbilities().indexOf(ability)));
                }
            });
            gs.setAbilityManager(am);
            tm = new TurnManager(gs);
            battleSystem = new BattleSystem(gs, tm);
            legal = new LegalMoves(gs, tm, battleSystem);
            mine = new Driver(me);
            theirs = new Driver(them);
        }

        MainPhase mainPhase() {
            CliController cli = new CliController(gs, tm, 0);
            Decider decider = new Decider(gs, mine, theirs, tm);
            new EffectChoices(gs, decider, legal).install();
            return new MainPhase(gs, tm, decider, legal, new Battle(gs, battleSystem, decider, legal, cli), cli);
        }

        void advanceTo(int turn) {
            while (!(tm.getTurnCount() == turn && tm.getCurrentPhase() == Phase.MAIN)) tm.advancePhase();
        }

        Card copy(Player owner) {
            return CardFactory.createCard(data, owner);
        }

        boolean isCharacter() {
            return data.cardType() == CardType.CHARACTER;
        }

        /** Every DON!! card active in the cost area, and up to {@code n} Characters from the deck on the field. */
        void setUp(Player p, int characters) {
            gs.drawDon(p, 10);
            gs.refreshDon(p);
            for (Card c : List.copyOf(p.getDeck().getCards())) {
                if (p.getField().size() >= characters) break;
                if (c.getData() != null && c.getData().cardType() == CardType.CHARACTER
                        && !data.getId().equals(c.getCardId())) gs.moveCard(c, p.getField());
            }
        }

        void myTurn() {
            advanceTo(3);
            setUp(me, 2);
            setUp(them, 2);
            if (data.cardType() != CardType.LEADER) {
                Card inHand = copy(me);
                gs.moveCard(inHand, me.getHand());
                mine.toPlay = inHand;
            }
            Card attacker = me.getLeader();
            if (isCharacter()) {
                attacker = copy(me);
                gs.moveCard(attacker, me.getField()); // on the field since last turn: it can attack
            }
            mine.attacker = data.cardType() == CardType.LEADER || isCharacter() ? attacker : null;
            mine.attackTarget = them.getLeader();
            mine.donFor = mine.attacker;
            mine.donWanted = donWanted();
            mine.activateId = data.getId();
            MainPhase main = mainPhase();
            before = cardsInGame();
            main.run(me);
        }

        void attacked() {
            advanceTo(4);
            setUp(me, 1);
            setUp(them, 1);
            Card target = null;
            if (isCharacter()) {
                target = copy(me);
                gs.moveCard(target, me.getField());
                target.rest(); // attacked last turn's attacker: rested, so it can be attacked
                giveDon(target, donWanted());
            } else if (data.cardType() == CardType.LEADER) {
                giveDon(me.getLeader(), donWanted()); // given last turn, for a [DON!! xX] on the defence
            }
            if (data.cardType() != CardType.LEADER) {
                gs.moveCard(copy(me), me.getHand()); // a [Counter] or "when attacked" copy in the hand
                gs.moveCard(copy(me), me.getLife()); // on top: the attack on the Leader reveals it
            }
            mine.counterId = data.getId();
            Card attacker = them.getField().isEmpty() ? null : them.getField().getCards().get(0);
            theirs.attacks = new ArrayList<>();
            if (target != null && attacker != null) theirs.attacks.add(new Card[] {attacker, target});
            theirs.attacks.add(new Card[] {them.getLeader(), me.getLeader()});
            theirs.donFor = them.getLeader();
            theirs.donFor2 = attacker;
            theirs.donWanted = 5;
            MainPhase main = mainPhase();
            before = cardsInGame();
            main.run(them);
        }

        /**
         * The opponent's effect K.O.s a copy on my field, and, if the card protects other
         * Characters ("if your … Character would be K.O.'d, … instead"), first one it protects.
         */
        void koByEffect() {
            Target guarded = guardedByReplacement();
            if (!isCharacter() && guarded == null) return;
            advanceTo(4);
            setUp(me, 1);
            setUp(them, 1);
            List<Card> victims = new ArrayList<>();
            Card self = null;
            if (isCharacter()) {
                self = copy(me);
                gs.moveCard(self, me.getField());
            }
            if (guarded != null) victims.add(guardedCharacter(guarded));
            if (self != null) victims.add(self);
            mainPhase(); // installs the effect and cost choices
            // "K.O. up to 1 of your opponent's Characters", from the opponent's Leader; they pick the victim
            Target one = new Target(Target.TargetPlayer.OPPONENT, ZoneType.CHARACTER, CardType.CHARACTER,
                    1, 0, 0, 0, 0, null, null, null, null);
            EffectData ko = new EffectData(EffectType.KO, 0, one, null, null, null, null, null, 0);
            before = cardsInGame();
            for (Card victim : victims) {
                if (victim.getZone() != me.getField()) continue; // already gone
                theirs.pick = victim;
                EffectFactory.build(ko, them.getLeader()).apply(gs, them);
            }
        }

        /** The target of a REPLACE effect on the card that protects cards other than itself, or null. */
        Target guardedByReplacement() {
            for (Ability a : copy(me).getAbilities()) {
                for (EffectData e : a.getEffects()) {
                    if (e.type() == EffectType.REPLACE && e.target() != null
                            && e.target().player() != Target.TargetPlayer.THIS_CARD) return e.target();
                }
            }
            return null;
        }

        /** A Character from my deck that {@code guarded} matches, put on my field; else another copy. */
        Card guardedCharacter(Target guarded) {
            for (Card c : List.copyOf(me.getDeck().getCards())) {
                if (c.getData() != null && c.getData().cardType() == CardType.CHARACTER
                        && !data.getId().equals(c.getCardId()) && EffectFactory.matches(c, guarded)) {
                    gs.moveCard(c, me.getField());
                    return c;
                }
            }
            Card other = copy(me);
            gs.moveCard(other, me.getField());
            return other;
        }

        /** Attaches up to {@code n} of my active DON!! to {@code card}. */
        void giveDon(Card card, int n) {
            for (Card c : List.copyOf(me.getCost().getCards())) {
                if (n <= 0) return;
                if (c instanceof DonCard don && !don.isRested() && !don.isAttached()) {
                    gs.attachDon(card, don);
                    n--;
                }
            }
        }

        int donWanted() {
            int most = 0;
            for (Ability a : copy(me).getAbilities()) most = Math.max(most, a.getDonRequired());
            return most;
        }

        int cardsInGame() {
            int n = 0;
            for (Player p : List.of(me, them)) {
                n += p.getHand().size() + p.getDeck().size() + p.getField().size() + p.getStage().size()
                        + p.getLife().size() + p.getTrash().size() + (p.getLeader() != null ? 1 : 0);
            }
            return n;
        }
    }

    // ── The script ──────────────────────────────────────────────────────────

    /**
     * One player's choices: the moves the scenario set up, in order, then the end of the
     * phase. Any other question takes a card or "yes" over passing, so effects and costs
     * resolve, except in the opponent's defence, which always passes.
     */
    static final class Driver implements PlayerController {
        final Player player;
        Card toPlay;
        Card attacker;
        Card attackTarget;
        List<Card[]> attacks = List.of();
        Card donFor;
        Card donFor2;
        int donWanted;
        String activateId;
        String counterId;
        Card pick;
        private final Set<Move> done = new HashSet<>();
        private int asked;
        private int donGiven;
        private int donGiven2;

        Driver(Player player) {
            this.player = player;
        }

        @Override
        public int choose(Decision decision, PlayerView view) {
            if (++asked > DECISION_CAP) {
                throw new IllegalStateException("over " + DECISION_CAP + " decisions (last: " + decision.type() + ")");
            }
            List<Option> options = decision.options();
            return switch (decision.type()) {
                case MAIN_ACTION -> mainAction(options);
                case BLOCK -> indexOf(options, m -> m instanceof Move.Pass, 0);
                case COUNTER -> counterId == null ? indexOf(options, m -> m instanceof Move.Pass, 0)
                        : indexOf(options, m -> m instanceof Move.PickCard p && isCard(p.card(), counterId),
                                indexOf(options, m -> m instanceof Move.Pass, 0));
                case EFFECT_TARGET -> pick != null
                        ? indexOf(options, m -> m instanceof Move.PickCard p && p.card() == pick.getInstanceId(), firstReal(options))
                        : firstReal(options);
                default -> firstReal(options);
            };
        }

        private int mainAction(List<Option> options) {
            if (toPlay != null) {
                int i = indexOf(options, m -> m.equals(new Move.PlayCard(toPlay.getInstanceId())), -1);
                toPlay = null;
                if (i >= 0) return i;
            }
            if (donFor != null && donGiven < donWanted) {
                int i = indexOf(options, m -> m.equals(new Move.AttachDon(donFor.getInstanceId())), -1);
                if (i >= 0) {
                    donGiven++;
                    return i;
                }
            }
            if (donFor2 != null && donGiven2 < donWanted) {
                int i = indexOf(options, m -> m.equals(new Move.AttachDon(donFor2.getInstanceId())), -1);
                if (i >= 0) {
                    donGiven2++;
                    return i;
                }
            }
            if (activateId != null) {
                int i = indexOf(options, m -> m instanceof Move.ActivateAbility a && !done.contains(a)
                        && isCard(a.card(), activateId), -1);
                if (i >= 0) {
                    done.add(options.get(i).move());
                    return i;
                }
            }
            if (attacker != null) {
                Move attack = new Move.Attack(attacker.getInstanceId(), attackTarget.getInstanceId());
                attacker = null;
                int i = indexOf(options, m -> m.equals(attack), -1);
                if (i >= 0) return i;
            }
            while (!attacks.isEmpty()) {
                Card[] next = attacks.remove(0);
                Move attack = new Move.Attack(next[0].getInstanceId(), next[1].getInstanceId());
                int i = indexOf(options, m -> m.equals(attack), -1);
                if (i >= 0) return i;
            }
            return indexOf(options, m -> m instanceof Move.EndPhase, 0);
        }

        private boolean isCard(int instanceId, String cardId) {
            for (Card c : List.of(player.getLeader())) if (c.getInstanceId() == instanceId) return cardId.equals(c.getCardId());
            for (var zone : List.of(player.getHand(), player.getField(), player.getStage())) {
                for (Card c : zone.getCards()) if (c.getInstanceId() == instanceId) return cardId.equals(c.getCardId());
            }
            return false;
        }

        /** "Yes", else the first card or branch, else the first option. */
        private static int firstReal(List<Option> options) {
            int yes = indexOf(options, m -> m instanceof Move.Confirm c && c.yes(), -1);
            if (yes >= 0) return yes;
            return indexOf(options, m -> !(m instanceof Move.Pass) && !(m instanceof Move.Confirm), 0);
        }

        private static int indexOf(List<Option> options, Predicate<Move> p, int otherwise) {
            for (int i = 0; i < options.size(); i++) if (p.test(options.get(i).move())) return i;
            return otherwise;
        }
    }
}
