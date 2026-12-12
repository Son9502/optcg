package engine.core;

import engine.battle.BattleSystem;
import engine.control.Decider;
import engine.control.DecisionRecord;
import engine.control.PlayerController;
import engine.history.GameHistoryManager;
import engine.player.Player;
import engine.setup.GameSetup;
import engine.ui.cli.CliController;
import engine.ui.cli.CliPlayerController;
import engine.ui.cli.InputHandler;

import java.util.List;
import java.util.function.Function;

public class GameEngine {
    private final GameState gameState;
    private final TurnManager turnManager;
    private final GameSetup gameSetup;
    private final CliController cliController;
    private final GameHistoryManager historyManager;
    private final Decider decider;
    private final MainPhase mainPhase;

    /**
     * Two people at one terminal: both players are {@link CliPlayerController}s on
     * {@code input}, with the usual pause after each automatic phase.
     *
     * @param input the game's shared reader; every prompt in the game reads from it
     */
    public GameEngine(GameState gameState, InputHandler input) {
        this(gameState, input, CliController.DEFAULT_AUTO_PHASE_DELAY_MS);
    }

    /**
     * Two people at one terminal.
     *
     * @param pauseMillis pause after each automatic phase (Refresh, Draw, DON!!, End), for
     *                    reading; 0 for none ({@code --fast})
     */
    public GameEngine(GameState gameState, InputHandler input, long pauseMillis) {
        this(gameState, cli -> new CliPlayerController(input, cli), cli -> new CliPlayerController(input, cli),
                pauseMillis);
    }

    /**
     * A game played by the given controllers, with no pause after automatic phases.
     * Nothing in it reads input: every choice goes to the controllers.
     */
    public GameEngine(GameState gameState, PlayerController player1, PlayerController player2) {
        this(gameState, cli -> player1, cli -> player2, 0);
    }

    /** The controllers are made from the CLI, so terminal players can use it to show the game. */
    private GameEngine(GameState gameState, Function<CliController, PlayerController> player1,
                       Function<CliController, PlayerController> player2, long pauseMillis) {
        this.gameState = gameState;
        this.gameSetup = new GameSetup(gameState);
        this.turnManager = new TurnManager(gameState);
        this.cliController = new CliController(gameState, turnManager, pauseMillis);
        this.historyManager = new GameHistoryManager();
        gameState.setAbilityManager(new AbilityManager(gameState));
        this.decider = new Decider(gameState, player1.apply(cliController), player2.apply(cliController), turnManager);
        BattleSystem battleSystem = new BattleSystem(gameState, turnManager);
        LegalMoves legalMoves = new LegalMoves(gameState, turnManager, battleSystem);
        Battle battle = new Battle(gameState, battleSystem, decider, legalMoves, cliController);
        new EffectChoices(gameState, decider, legalMoves).install(); // effect and cost choices go through Decider too
        this.mainPhase = new MainPhase(gameState, turnManager, decider, legalMoves, battle, cliController);
    }

    /**
     * Every decision asked so far, in order. With the seed and the decks, the chosen
     * indices replay the game (controller-layer.md §2.5).
     */
    public List<DecisionRecord> getDecisionLog() {
        return decider.log();
    }

    /**
     * Returns the history manager, allowing external callers (e.g. a debug menu)
     * to traverse or print recorded game states.
     */
    public GameHistoryManager getHistoryManager() {
        return historyManager;
    }

    /**
     * Prints a short feedback line after a non-interactive phase auto-resolves.
     * Only DRAW and DON phases produce visible card movements worth announcing;
     * REFRESH and END are silent here (END-of-turn abilities fire their own
     * messages via AbilityManager when that layer gains a logger).
     *
     * @param phase       the phase that just resolved
     * @param turnNumber  turn number at the time of resolution (used for DON count)
     */
    private void announcePhaseResult(Phase phase, int turnNumber) {
        switch (phase) {
            case DRAW -> cliController.announceDrawPhaseResult(turnManager.getActivePlayer());
            case DON  -> {
                // TurnManager gives 1 DON on the very first turn (turnNumber == 1),
                // and 2 DON on every subsequent turn — mirror that logic here.
                int donCount = (turnNumber == 1) ? 1 : 2;
                cliController.announceDonPhaseResult(turnManager.getActivePlayer(), donCount);
            }
            default   -> {} // REFRESH, END — no card-draw announcement needed
        }
    }

    /**
     * Records the current game state into history.
     */
    private void recordState() {
        historyManager.record(
                gameState.getPlayer1(),
                gameState.getPlayer2(),
                turnManager.getActivePlayer(),
                turnManager.getCurrentPhase(),
                turnManager.getTurnCount()
        );
    }

    /**
     * Initializes the game by setting up the game state, shuffling decks, drawing
     * starting hands, and allowing players to take mulligans if they choose.
     */
    public void start() {
        gameSetup.initializeGame();

        // Same order as before: player 1, then player 2
        offerMulligan(gameState.getPlayer1());
        offerMulligan(gameState.getPlayer2());

        gameSetup.setUpLife(gameState.getPlayer1());
        gameSetup.setUpLife(gameState.getPlayer2());

        // Record the initial state after setup is complete
        recordState();
    }

    private void offerMulligan(Player player) {
        cliController.showStartingHand(player);
        if (gameSetup.offerMulligan(player, decider)) {
            cliController.showHandAfterMulligan(player);
        }
    }

    /**
     * Runs the main game loop, advancing through turns and phases until a win
     * condition is met.
     */
    public void run() {
        this.start();

        while (!gameState.isGameOver()) {
            Phase currentPhase = turnManager.getCurrentPhase();
            int currentTurn   = turnManager.getTurnCount();
            String playerName = turnManager.getActivePlayer().getName();

            cliController.announcePhase(currentTurn, playerName, currentPhase.getName());

            if (currentPhase.isInteractive()) {
                mainPhase.run(turnManager.getActivePlayer());
            } else {
                turnManager.advancePhase();
                announcePhaseResult(currentPhase, currentTurn);
                // The pause is for a human reading the terminal, so the CLI owns it
                cliController.pauseAfterAutomaticPhase();
            }

            // Record state after every phase advance
            recordState();
        }

        cliController.announceGameOver(gameState.getWinner().getName());
    }
}
