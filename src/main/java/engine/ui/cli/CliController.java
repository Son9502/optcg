package engine.ui.cli;

import engine.core.GameState;
import engine.core.TurnManager;
import engine.player.Player;
import engine.zones.Deck;
import engine.zones.Zone;

import java.util.List;

import engine.cards.Card;
import engine.cards.Leader;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectText;
import engine.cards.types.Color;

import java.util.stream.Collectors;

public class CliController implements CliPlayerController.Viewer {
    private final GameState gameState;
    private final TurnManager turnManager;

    // ANSI escape codes for colored text output
    // Will be used to show cost and color of cards in the CLI for better
    // readability
    public static final String RESET = "\u001B[0m";
    public static final String BLACK = "\u001B[30m";
    public static final String RED = "\u001B[31m";
    public static final String GREEN = "\u001B[32m";
    public static final String YELLOW = "\u001B[33m";
    public static final String BLUE = "\u001B[34m";
    public static final String PURPLE = "\u001B[35m";
    public static final String WHITE = "\u001B[37m";
    public static final String BOLD = "\u001B[1m";

    /** How long the terminal pauses after an automatic phase, so a reader can follow it. */
    public static final long DEFAULT_AUTO_PHASE_DELAY_MS = 1000;

    private final long autoPhaseDelayMillis;

    /** Display only: every choice is asked through {@code Decider}, so this class reads no input. */
    public CliController(GameState gameState, TurnManager turnManager) {
        this(gameState, turnManager, DEFAULT_AUTO_PHASE_DELAY_MS);
    }

    /**
     * @param autoPhaseDelayMillis pause after each automatic phase (Refresh, Draw,
     *                             DON!!, End); 0 for none
     */
    public CliController(GameState gameState, TurnManager turnManager, long autoPhaseDelayMillis) {
        if (autoPhaseDelayMillis < 0)
            throw new IllegalArgumentException("autoPhaseDelayMillis must be >= 0, was " + autoPhaseDelayMillis);
        this.autoPhaseDelayMillis = autoPhaseDelayMillis;
        this.gameState = gameState;
        this.turnManager = turnManager;
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private Player getOpponent(Player player) {
        return (player == gameState.getPlayer1()) ? gameState.getPlayer2() : gameState.getPlayer1();
    }

    /**
     * Wraps text in the ANSI color matching the given card color.
     * Returns plain text if color is null.
     *
     * NOTE: dual-color cards (e.g. Red/Yellow leaders) require CardData to expose
     * a second Color field. When that is added, this method should accept a
     * List<Color>
     * and alternate the ANSI codes character-by-character across the name string.
     */
    private String colorize(String text, Color color) {
        if (color == null)
            return text;
        switch (color) {
            case Red:
                return RED + text + RESET;
            case Green:
                return GREEN + text + RESET;
            case Blue:
                return BLUE + text + RESET;
            case Yellow:
                return YELLOW + text + RESET;
            case Purple:
                return PURPLE + text + RESET;
            case Black:
                return BLACK + text + RESET;
            default:
                return text;
        }
    }

    /**
     * Wraps text in bold + the ANSI color matching the given card color.
     * Always appends RESET so surrounding text is unaffected.
     * Safe when color is null — produces bold plain text.
     */
    private String boldColorize(String text, Color color) {
        String code = BOLD;
        if (color != null) {
            switch (color) {
                case Red:
                    code += RED;
                    break;
                case Green:
                    code += GREEN;
                    break;
                case Blue:
                    code += BLUE;
                    break;
                case Yellow:
                    code += YELLOW;
                    break;
                case Purple:
                    code += PURPLE;
                    break;
                case Black:
                    code += BLACK;
                    break;
            }
        }
        return code + text + RESET;
    }

    /**
     * Returns the raw ANSI escape code string for the given color, or an empty
     * string if color is null.
     */
    private String ansiCode(Color color) {
        if (color == null)
            return "";
        return switch (color) {
            case Red -> RED;
            case Green -> GREEN;
            case Blue -> BLUE;
            case Yellow -> YELLOW;
            case Purple -> PURPLE;
            case Black -> BLACK;
        };
    }

    /**
     * Multi-color variant of {@link #colorize(String, Color)}.
     * Single-color lists delegate to the standard method.
     * Multi-color lists alternate ANSI color codes per character so that both
     * colors are visible in the name (e.g. "Yamato" in Green/Yellow alternates
     * each letter between the two codes).
     */
    private String colorize(String text, List<Color> colors) {
        if (colors.isEmpty())
            return text;
        if (colors.size() == 1)
            return colorize(text, colors.get(0));
        String[] codes = colors.stream().map(this::ansiCode).toArray(String[]::new);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            sb.append(codes[i % codes.length]).append(text.charAt(i));
        }
        return sb.append(RESET).toString();
    }

    /**
     * Multi-color variant of {@link #boldColorize(String, Color)}.
     * Same alternating-character logic as {@link #colorize(String, List)} but
     * each character is also rendered in bold.
     */
    private String boldColorize(String text, List<Color> colors) {
        if (colors.isEmpty())
            return boldColorize(text, (Color) null);
        if (colors.size() == 1)
            return boldColorize(text, colors.get(0));
        String[] codes = colors.stream().map(c -> BOLD + ansiCode(c)).toArray(String[]::new);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            sb.append(codes[i % codes.length]).append(text.charAt(i));
        }
        return sb.append(RESET).toString();
    }

    /**
     * Returns a single-line ability/effect description for {@code card}.
     *
     * <p>
     * Priority order:
     * <ol>
     * <li>The card's {@code description} field (set from JSON or the GameFactory
     * ability text) — used for all real cards and named test cards.</li>
     * <li>A bracketed list of keyword abilities derived from the runtime ability
     * list — used for generic test cards whose description is empty.</li>
     * <li>Empty string — no abilities, nothing printed.</li>
     * </ol>
     */
    private String cardAbilityLine(Card card) {
        if (card.getData() == null)
            return "";
        String desc = card.getData().description();
        if (desc != null && !desc.isBlank())
            return desc;
        // Fall back: format keyword abilities (e.g. "[Rush]", "[Blocker]")
        return card.getAbilities().stream()
                .filter(a -> a.getTriggerType() == Trigger.KEYWORD && a.getKeyword() != null)
                .map(a -> EffectText.keyword(a.getKeyword()))
                .collect(Collectors.joining(" "));
    }

    /**
     * Returns a single-line trigger description for {@code card}, showing all
     * TRIGGER abilities.
     * 
     * @param card The card whose trigger abilities to format. If the card has no
     *             TRIGGER abilities, returns an empty string.
     * @return A string describing the card's TRIGGER abilities, concatenated with "
     *         | " if there are multiple. Returns an empty string if the card has no
     *         TRIGGER abilities or if card data is null.
     */
    private String cardTriggerLine(Card card) {
        if (card.getData() == null) return "";
        boolean hasTrigger = card.getAbilities().stream()
                .anyMatch(a -> a.getTriggerType() == Trigger.TRIGGER);
        return hasTrigger ? card.getData().description() : "";
    }



    // -------------------------------------------------------------------------
    // Display methods
    // -------------------------------------------------------------------------

    /**
     * Prints a compact status header for both players showing life and Don counts.
     *
     * @param active   The active player.
     * @param opponent The opponent player.
     */
    public void printStatus(Player active, Player opponent) {
        List<Color> activeColor = (active.getLeader() != null) ? active.getLeader().getData().colors() : null;
        List<Color> opponentColor = (opponent.getLeader() != null) ? opponent.getLeader().getData().colors() : null;
        System.out.println("=== " + boldColorize(active.getName(), activeColor)
                + " vs " + boldColorize(opponent.getName(), opponentColor) + " ===");

        int yourActiveDon   = active.getCost().getActive();
        int yourAttachedDon = active.getCost().getAttached();
        int yourRestedDon   = active.getCost().getRested();
        int oppActiveDon    = opponent.getCost().getActive();
        int oppAttachedDon  = opponent.getCost().getAttached();
        int oppRestedDon    = opponent.getCost().getRested();

        // Stage cards
        String yourStage = active.getStage().isEmpty() ? "None"
                : active.getStage().getCards().get(0).getData().name();
        String oppStage = opponent.getStage().isEmpty() ? "None"
                : opponent.getStage().getCards().get(0).getData().name();

        // Top of trash (most recently added card — index 0 due to addFirst)
        String yourTrashTop = active.getTrash().isEmpty() ? "Empty"
                : active.getTrash().getCards().get(0).getData().name();
        String oppTrashTop = opponent.getTrash().isEmpty() ? "Empty"
                : opponent.getTrash().getCards().get(0).getData().name();

        System.out.printf("Your  | Life: %d | Don: %d active, %d attached, %d rested | Stage: %s | Trash top: %s%n",
                active.getLife().size(), yourActiveDon, yourAttachedDon, yourRestedDon, yourStage, yourTrashTop);
        System.out.printf("Opp   | Life: %d | Don: %d active, %d attached, %d rested | Stage: %s | Trash top: %s%n",
                opponent.getLife().size(), oppActiveDon, oppAttachedDon, oppRestedDon, oppStage, oppTrashTop);
    }

    /**
     * Prints the hand of the specified player.
     *
     * @param owner The player whose hand is being printed.
     */
    public void printHand(Player owner) {
        List<Card> cards = owner.getHand().getCards();
        System.out.println("--- " + owner.getName() + "'s Hand (" + cards.size() + " cards) ---");
        if (cards.isEmpty()) {
            System.out.println("  (empty)");
            return;
        }
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            if (card.getData() == null) {
                System.out.printf("%d. Unknown Card%n", i + 1);
                continue;
            }
            String name = boldColorize(card.getData().name(), card.getData().colors());
            String type = (card.getData().cardType() != null) ? " [" + card.getData().cardType() + "]" : "";
            System.out.printf("%d. %s%s  |  Cost: %d, Power: %d%n",
                    i + 1, name, type, card.getData().cost(), card.getData().power());
            String abilityLine = cardAbilityLine(card);
            if (!abilityLine.isEmpty()) {
                System.out.println("   " + WHITE + abilityLine + RESET);
            }
        }
    }

    /**
     * Prints the specified zone for the given player, showing all cards currently
     * in that zone.
     *
     * @param owner The player whose zone is being printed.
     * @param zone  The zone to be printed (e.g., hand, field, life, etc.).
     */
    public void printZone(Player owner, Zone zone) {
        List<Card> cards = zone.getCards();
        System.out.println(owner.getName() + "'s Zone: " + zone.getType());
        for (int i = 0; i < cards.size(); i++) {
            System.out.printf("- %s%n", cards.get(i));
        }
    }

    /**
     * Prints the deck size. Contents are not shown to preserve game integrity.
     *
     * @param title The title to display before the deck info.
     * @param deck  The deck to describe.
     */
    public void printDeck(String title, Deck deck) {
        System.out.println(title + ": " + deck.size() + " cards remaining");
    }

    /**
     * Prints the current state of the field for the specified player, showing all
     * characters and their statuses.
     *
     * @param player The player whose field is being printed.
     */
    public void printField(Player player) {
        System.out.println("--- " + player.getName() + "'s Field ---");

        // Leader
        Leader leader = player.getLeader();
        if (leader != null && leader.getData() != null) {
            String name = boldColorize(leader.getData().name(), leader.getData().colors());
            String rested = leader.isRested() ? "Rested" : "Active";
            String dons = leader.countDon() > 0 ? " | Dons: " + leader.countDon() : "";
            int power = (turnManager.getActivePlayer() == player) ? leader.getTotalPower() : leader.getBasePower();
            System.out.printf("  %s [Leader]  |  Power: %d | Life: %d | %s%s%n",
                    name, power, leader.getLifePoints(), rested, dons);
            String leaderAbility = cardAbilityLine(leader);
            if (!leaderAbility.isEmpty()) {
                System.out.println("     " + WHITE + leaderAbility + RESET);
            }
        }

        // Characters
        List<Card> fieldCards = player.getField().getCards();
        System.out.println("  Characters (" + fieldCards.size() + "/5):");
        if (fieldCards.isEmpty()) {
            System.out.println("    (none)");
        } else {
            for (Card card : fieldCards) {
                if (card.getData() == null) {
                    System.out.println("    - Unknown Card");
                    continue;
                }
                String name = boldColorize(card.getData().name(), card.getData().colors());
                String type = (card.getData().cardType() != null) ? " [" + card.getData().cardType() + "]" : "";
                int power = (turnManager.getActivePlayer() == player) ? card.getTotalPower() : card.getBasePower();
                String rested = card.isRested() ? "Rested" : "Active";
                String dons = card.countDon() > 0 ? " | Dons: " + card.countDon() : "";
                System.out.printf("    - %s%s  |  Power: %d | %s%s%n",
                        name, type, power, rested, dons);
                String charAbility = cardAbilityLine(card);
                if (!charAbility.isEmpty()) {
                    System.out.println("       " + WHITE + charAbility + RESET);
                }
            }
        }
        // Stage
        List<Card> stageCards = player.getStage().getCards();
        System.out.println("  Stage (" + stageCards.size() + "/1):");
        if (stageCards.isEmpty()) {
            System.out.println("    (none)");
        } else {
            for (Card card : stageCards) {
                if (card.getData() == null) {
                    System.out.println("    - Unknown Card");
                    continue;
                }
                String name = boldColorize(card.getData().name(), card.getData().colors());
                String type = (card.getData().cardType() != null) ? " [" + card.getData().cardType() + "]" : "";
                int power = (turnManager.getActivePlayer() == player) ? card.getTotalPower() : card.getBasePower();
                String rested = card.isRested() ? "Rested" : "Active";
                String dons = card.countDon() > 0 ? " | Dons: " + card.countDon() : "";
                System.out.printf("    - %s%s  |  Power: %d | %s%s%n",
                        name, type, power, rested, dons);
                String stageAbility = cardAbilityLine(card);
                if (!stageAbility.isEmpty()) {
                    System.out.println("       " + WHITE + stageAbility + RESET);
                }
            }
        }
        // Trash (top card only)
        List<Card> trashCards = player.getTrash().getCards();
        System.out.println("  Trash (" + trashCards.size() + " cards, top):");
        if (trashCards.isEmpty()) {
            System.out.println("    (none)");
        } else {
            Card topCard = trashCards.get(0); // Zone.add() uses addFirst → index 0 is top
            if (topCard.getData() == null) {
                System.out.println("    - Unknown Card");
            } else {
                String name = boldColorize(topCard.getData().name(), topCard.getData().colors());
                String type = (topCard.getData().cardType() != null) ? " [" + topCard.getData().cardType() + "]" : "";
                int power = (turnManager.getActivePlayer() == player) ? topCard.getTotalPower()
                        : topCard.getBasePower();
                String rested = topCard.isRested() ? "Rested" : "Active";
                String dons = topCard.countDon() > 0 ? " | Dons: " + topCard.countDon() : "";
                System.out.printf("    - %s%s  |  Power: %d | %s%s%n",
                        name, type, power, rested, dons);
            }
        }
        // Life
        List<Card> lifeCards = player.getLife().getCards();
        System.out.println("  Life (" + lifeCards.size() + " cards):");
        if (lifeCards.isEmpty()) {
            System.out.println("    (none)");
        } else {
            for (Card card : lifeCards) {
                if (card.isFaceUp() && card.getData() != null) {
                    String name = boldColorize(card.getData().name(), card.getData().colors());
                    String type = (card.getData().cardType() != null) ? " [" + card.getData().cardType() + "]" : "";
                    int power = card.getBasePower();
                    System.out.printf("    - %s%s  |  Power: %d%n", name, type, power);
                } else {
                    System.out.println("    - [???]");
                }
            }
        }
        // Deck (size only)
        System.out.println("  Deck: " + player.getDeck().size() + " cards remaining");
    }

    // -------------------------------------------------------------------------
    // Phase logic
    // -------------------------------------------------------------------------

    /** Shows a player their starting hand, before they're asked whether to mulligan. */
    public void showStartingHand(Player player) {
        System.out.println("Here is your starting hand, " + player.getName() + ":");
        printHand(player);
    }

    /** Shows a player the hand they drew after a mulligan. */
    public void showHandAfterMulligan(Player player) {
        System.out.println("Here is your new hand after mulligan, " + player.getName() + ":");
        printHand(player);
    }

    /**
     * Shows the active player's status before each main-phase decision. The hand
     * and both fields are local commands in {@link CliPlayerController} (h, f, o).
     */
    public void showMainPhaseStatus(Player active) {
        printStatus(active, getOpponent(active));
        System.out.println("\nCurrent Phase: " + turnManager.getCurrentPhase().getName());
    }

    @Override
    public void showHand(Player chooser) {
        printHand(chooser);
    }

    @Override
    public void showField(Player chooser) {
        printField(chooser);
    }

    @Override
    public void showOpponentField(Player chooser) {
        printField(getOpponent(chooser));
    }

    /** Prints a life card's text, which includes its [Trigger], before its owner decides whether to activate it. */
    public void showTriggerText(Card lifeCard) {
        String desc = cardTriggerLine(lifeCard);
        if (!desc.isEmpty()) {
            System.out.println("  " + WHITE + desc + RESET);
        }
    }

    /**
     * Printed when a player chooses to activate a [Trigger] ability revealed
     * from their life area.
     *
     * @param player      the player activating the trigger
     * @param triggerCard the life card whose [Trigger] ability is firing
     */
    public void announceTrigger(Player player, Card triggerCard) {
        String name = boldColorize(triggerCard.getData().name(), triggerCard.getData().colors());
        String desc = cardTriggerLine(triggerCard);
        System.out.println("  → " + player.getName() + " activates " + name
                + "'s [Trigger]" + (desc.isEmpty() ? "!" : ": " + WHITE + desc + RESET));
    }

    /** Printed when a player activates an [Activate:Main] ability. */
    public void announceActivation(Player player, Card card,
                                   engine.cards.abilities.Ability ability) {
        String name = boldColorize(card.getData().name(), card.getData().colors());
        String desc = cardAbilityLine(card);
        System.out.println("  → " + player.getName() + " activates " + name + RESET
                + "'s [Activate: Main]" + (desc.isEmpty() ? "!" : ": " + WHITE + desc + RESET));
    }

    /** Printed when a DON!! is given to a card. */
    public void announceDonAttached(Card target) {
        System.out.println("  → DON!! given to " + target.getData().name()
                + " (power now " + target.getTotalPower() + ")");
    }

    /** Printed when a Character or Stage is trashed to make room for a new one. */
    public void announceTrashedToMakeRoom(Card card) {
        System.out.println("  → " + colorize(card.getData().name(), card.getData().colors()) + " sent to trash to make room.");
    }

    // -------------------------------------------------------------------------
    // Game-event announcements (called by GameEngine — keeps System.out out of
    // the engine layer)
    // -------------------------------------------------------------------------

    /**
     * Prints the turn/phase header shown at the start of every phase.
     *
     * @param turn       current turn number
     * @param playerName name of the active player
     * @param phaseName  display name of the phase (e.g. "Draw")
     */
    /**
     * Pauses after an automatic phase so a human can read what happened. This is
     * display timing only: rules code never sleeps.
     */
    public void pauseAfterAutomaticPhase() {
        if (autoPhaseDelayMillis == 0)
            return;
        try {
            Thread.sleep(autoPhaseDelayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public long getAutoPhaseDelayMillis() {
        return autoPhaseDelayMillis;
    }

    public void announcePhase(int turn, String playerName, String phaseName) {
        System.out.println("\nTurn " + turn + " — " + boldColorize(playerName, (Color) null)
                + "'s " + phaseName + " Phase");
    }

    /**
     * Printed after the automatic Draw phase resolves.
     *
     * @param active the player who drew
     */
    public void announceDrawPhaseResult(Player active) {
        System.out.println("  → " + active.getName() + " drew 1 card.");
    }

    /**
     * Printed after the automatic DON!! phase resolves.
     *
     * @param active   the player who received DON!! cards
     * @param donCount 1 on the very first turn, 2 thereafter
     */
    public void announceDonPhaseResult(Player active, int donCount) {
        System.out.println("  → " + active.getName() + " received "
                + donCount + " DON!! card" + (donCount == 1 ? "" : "s") + ".");
    }

    /**
     * Printed when a card declares an attack.
     *
     * @param attacker the attacking card
     * @param target   the card being attacked
     */
    public void announceAttack(Card attacker, Card target) {
        String atkName = boldColorize(attacker.getData().name(), attacker.getData().colors());
        String tgtName = colorize(target.getData().name(), target.getData().colors());
        System.out.println("  \n" + atkName + " attacks " + tgtName + "!");
    }

    /**
     * Printed when a defending player activates a blocker, redirecting the attack.
     *
     * @param blocker  the card stepping in to block
     * @param attacker the attacking card (shown for context)
     */
    public void announceBlocker(Card blocker, Card attacker) {
        String blkName = boldColorize(blocker.getData().name(), blocker.getData().colors());
        String atkName = colorize(attacker.getData().name(), attacker.getData().colors());
        System.out.println("  " + blkName + " blocks " + atkName + "! (attack redirected)");
    }

    /**
     * Printed each time a counter card is played during the defend window.
     *
     * @param counterCard the card played as a counter (already sent to trash)
     * @param boost       the power boost it granted to the defender
     */
    public void announceCounter(Card counterCard, int boost) {
        String name = colorize(counterCard.getData().name(), counterCard.getData().colors());
        System.out.println("  Counter: " + name + " (+" + boost + " power to defender)");
    }

    /**
     * Printed after {@code BattleSystem.resolve()} finishes, summarising the
     * outcome.
     *
     * <p>
     * State is observed by the caller ({@code engine.core.Battle}) before and after resolve
     * so that the method needs no access to BattleSystem internals.
     *
     * @param attacker          the attacking card
     * @param target            the card that was ultimately attacked (may be a
     *                          blocker)
     * @param attackerWon       true if the attacker's power met or exceeded the
     *                          defender's
     * @param defenderLifeAfter life count of the target's owner after resolve (0
     *                          for Characters)
     * @param lifesTaken        how many life cards were taken this attack (0, 1, or
     *                          2 for DOUBLE_ATTACK)
     */
    public void announceBattleResult(Card attacker, Card target,
            boolean attackerWon, int defenderLifeAfter, int lifesTaken) {
        String tgtName = colorize(target.getData().name(), target.getData().colors());
        String atkName = boldColorize(attacker.getData().name(), attacker.getData().colors());
        if (!attackerWon) {
            System.out.println("  → " + tgtName + " withstands the attack!");
        } else if (target instanceof Leader) {
            String plural = lifesTaken == 1 ? "card" : "cards";
            System.out.println("  → " + atkName + "'s attack hits! "
                    + lifesTaken + " life " + plural + " taken. "
                    + "(Life remaining: " + defenderLifeAfter + ")");
        } else {
            System.out.println("  → " + tgtName + " is K.O.'d!");
        }
    }

    /**
     * Printed when a player successfully plays a card from their hand.
     *
     * @param player the player who played the card
     * @param card   the card that was played
     */
    public void announceCardPlayed(Player player, Card card) {
        String name = boldColorize(card.getData().name(), card.getData().colors());
        String type = card.getData().cardType() != null ? " [" + card.getData().cardType() + "]" : "";
        System.out.println("  " + player.getName() + " played " + name + type + ".");
        String abilityLine = cardAbilityLine(card);
        if (!abilityLine.isEmpty()) {
            System.out.println("  " + WHITE + abilityLine + RESET);
        }
    }

    /**
     * Printed when the game ends.
     *
     * @param winnerName name of the winning player
     */
    public void announceGameOver(String winnerName) {
        System.out.println("\n" + BOLD + "═══ Game Over! Winner: " + winnerName + " ═══" + RESET);
    }
}
