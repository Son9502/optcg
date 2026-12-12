package engine.core;

import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.types.CardType;
import engine.control.Decider;
import engine.control.Move;
import engine.control.Option;
import engine.control.PlayerController;
import engine.player.Player;
import engine.setup.GameFactory;
import engine.setup.GameSetup;
import engine.ui.cli.CliController;
import engine.ui.cli.InputHandler;
import engine.zones.Zone;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** A real game set up to player 1's first main phase, for main-phase tests. */
final class MainPhaseBoard {

    final GameState gs;
    final TurnManager tm;
    final Player p1;
    final Player p2;
    final LegalMoves legal;

    MainPhaseBoard(long seed) {
        gs = GameFactory.createGame(0, 1, seed);
        p1 = gs.getPlayer1();
        p2 = gs.getPlayer2();
        GameSetup setup = new GameSetup(gs);
        setup.initializeGame();
        setup.setUpLife(p1);
        setup.setUpLife(p2);
        gs.setAbilityManager(new AbilityManager(gs));
        tm = new TurnManager(gs);
        tm.advancePhase(); // DON → MAIN: player 1 gets their first DON!!
        legal = new LegalMoves(gs, tm, new engine.battle.BattleSystem(gs, tm));
    }

    /** Advances (without playing anything) to player 1's main phase on turn 3, the first turn with attacks. */
    void toTurn3Main() {
        while (!(tm.getTurnCount() == 3 && tm.getCurrentPhase() == Phase.MAIN)) tm.advancePhase();
    }

    /** A new card with the given stats, put into {@code zone}. */
    Card add(Player owner, Zone zone, CardType type, int cost, int power, String id) {
        CardData data = new CardData(id, "TEST", "Test " + id, "", "", "TEST", null, type, null, null,
                cost, power, 0, 0, 0.0, List.of());
        Card card = new Card(id, data, owner);
        gs.moveCard(card, zone);
        return card;
    }

    List<Move> moves(Player active) {
        return legal.mainPhase(active).stream().map(Option::move).toList();
    }

    MainPhase mainPhase(PlayerController c1, PlayerController c2, String input) {
        InputHandler in = new InputHandler(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream()));
        CliController cli = new CliController(gs, tm, in, 0);
        return new MainPhase(gs, tm, new Decider(gs, c1, c2), legal, cli);
    }
}
