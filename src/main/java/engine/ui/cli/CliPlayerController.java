package engine.ui.cli;

import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.effects.CardText;
import engine.control.Decision;
import engine.control.Move;
import engine.control.Option;
import engine.control.PlayerController;
import engine.control.PlayerView;
import engine.player.Player;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * A person at the terminal. Prints the decision's options as a numbered list and
 * reads the choice from the shared {@link InputHandler}. Two people playing at one
 * terminal each get a {@code CliPlayerController}, both on the same reader.
 *
 * <p><b>Menus.</b> Options whose {@link Option#path()} has more than one step are
 * grouped: the main phase shows "Play a card (4)", "Attack (3)" and so on, and
 * choosing a group opens its list, with {@code 0} to go back. An attack takes two
 * steps, attacker then target. Going back never reaches the engine, which still gets
 * one complete move. Options with a one-step path (mulligan, block, counter,
 * trigger, End phase) are listed as they are.
 *
 * <p><b>Commands.</b> With a {@link Viewer}, these show the game without making a
 * move, then print the menu again. They are never options, so they don't appear in
 * the decision or its log:
 * <ul>
 *   <li>{@code h}, {@code f}, {@code o}: your hand, your field, the opponent's field</li>
 *   <li>{@code l}: both Leaders, with their text, power, life and attached DON!!</li>
 *   <li>{@code t}: both trashes</li>
 *   <li>{@code i N}: details of the card that entry N names</li>
 *   <li>{@code ?}: the list of commands</li>
 * </ul>
 * {@code l}, {@code t} and {@code i} read only the {@link PlayerView}, so they can't show
 * hidden cards. {@code i N} also works on a card the decision offers that no zone shows, such
 * as one a search revealed, and prints what the card plays as ({@link CardText}) under its text.
 */
public class CliPlayerController implements PlayerController {

    /** Shows parts of the game on request. {@link CliController} implements it. */
    public interface Viewer {
        void showHand(Player chooser);
        void showField(Player chooser);
        void showOpponentField(Player chooser);
    }

    static final String HINT = "  (h hand, f field, o opponent, l leaders, t trash, i N details, ? help)";

    /** {@link #readEntry} results that aren't an entry. */
    private static final int BACK = -1;
    private static final int COMMAND_RAN = -2;

    private final InputHandler input;
    private final PrintStream out;
    private final Viewer viewer;

    /** Prints where the reader prints its prompts; no local commands. */
    public CliPlayerController(InputHandler input) {
        this(input, input.out(), null);
    }

    /** Prints where the reader prints its prompts, with the local commands. */
    public CliPlayerController(InputHandler input, Viewer viewer) {
        this(input, input.out(), viewer);
    }

    public CliPlayerController(InputHandler input, PrintStream out) {
        this(input, out, null);
    }

    public CliPlayerController(InputHandler input, PrintStream out, Viewer viewer) {
        this.input = input;
        this.out = out;
        this.viewer = viewer;
    }

    /**
     * One numbered line of a menu: an option to choose ({@code option} is its index),
     * or a group to open ({@code step} is the path step it adds).
     *
     * @param card the instance id of the card this line names, for {@code i N}; null if none
     */
    private record Entry(String text, int option, String step, Integer card) {
        boolean isGroup() {
            return step != null;
        }
    }

    /**
     * Shows the decision as menus, reads choices and commands, and returns once a
     * complete option is chosen.
     *
     * @return the chosen option's index (0-based)
     * @throws InputHandler.InputEndedException if the input runs out first
     */
    @Override
    public int choose(Decision decision, PlayerView view) {
        List<String> trail = new ArrayList<>(); // the groups opened so far
        while (true) {
            List<Entry> entries = entriesAt(decision, trail);
            printMenu(decision, trail, entries);
            int picked = readEntry(decision.chooser(), view, trail, entries);
            if (picked == COMMAND_RAN) {
                out.println(); // the menu scrolled away: print it again
            } else if (picked == BACK) {
                trail.remove(trail.size() - 1);
            } else if (entries.get(picked).isGroup()) {
                trail.add(entries.get(picked).step());
            } else {
                return entries.get(picked).option();
            }
        }
    }

    /**
     * The entries one level below {@code trail}. An option whose path ends at this
     * level is its own entry; options that go deeper are grouped by their next step.
     * Entries keep the order of their first option.
     */
    private static List<Entry> entriesAt(Decision decision, List<String> trail) {
        int depth = trail.size();
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        Map<String, Integer> leaves = new LinkedHashMap<>();
        List<String> order = new ArrayList<>(); // keys of both maps, in option order
        for (int i = 0; i < decision.options().size(); i++) {
            List<String> path = decision.options().get(i).path();
            if (path.size() <= depth || !path.subList(0, depth).equals(trail)) continue;
            if (path.size() == depth + 1) {
                String key = "option " + i;
                leaves.put(key, i);
                order.add(key);
            } else {
                String key = "group " + path.get(depth);
                if (!groups.containsKey(key)) order.add(key);
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
            }
        }
        List<Entry> entries = new ArrayList<>();
        for (String key : order) {
            if (leaves.containsKey(key)) {
                int i = leaves.get(key);
                Option o = decision.options().get(i);
                entries.add(new Entry(o.path().get(depth), i, null, cardAt(o, depth)));
            } else {
                List<Integer> members = groups.get(key);
                Option first = decision.options().get(members.get(0));
                String step = first.path().get(depth);
                String text = depth == 0 ? step + " (" + members.size() + ")" : step;
                entries.add(new Entry(text, -1, step, cardAt(first, depth)));
            }
        }
        return entries;
    }

    /**
     * The card that step {@code depth} of an option's path names, if any. A one-step
     * option names its move's first card. In a longer path, step 0 is the group and
     * step k names the move's k-th card: an attack's attacker, then its target.
     */
    private static Integer cardAt(Option option, int depth) {
        List<Integer> cards = switch (option.move()) {
            case Move.PlayCard m -> List.of(m.card());
            case Move.AttachDon m -> List.of(m.target());
            case Move.Attack m -> List.of(m.attacker(), m.target());
            case Move.ActivateAbility m -> List.of(m.card());
            case Move.PickCard m -> List.of(m.card());
            default -> List.of();
        };
        int index = option.path().size() == 1 ? 0 : depth - 1;
        return index >= 0 && index < cards.size() ? cards.get(index) : null;
    }

    private void printMenu(Decision decision, List<String> trail, List<Entry> entries) {
        // Inside a group, the trail says where you are: "Attack › Zoro [Leader] (6000 power)"
        out.println(decision.chooser().getName() + ": "
                + (trail.isEmpty() ? decision.prompt() : String.join(" › ", trail)));
        for (int i = 0; i < entries.size(); i++) {
            out.println("  " + (i + 1) + ". " + entries.get(i).text());
        }
        if (!trail.isEmpty()) out.println("  0. Back");
        if (viewer != null) out.println(HINT);
    }

    /**
     * Reads until the player picks an entry, goes back, or runs a command.
     *
     * @return the entry's index, {@link #BACK} or {@link #COMMAND_RAN}
     */
    private int readEntry(Player chooser, PlayerView view, List<String> trail, List<Entry> entries) {
        int n = entries.size();
        int lowest = trail.isEmpty() ? 1 : 0;
        while (true) {
            String answer = input.readString("Choose (" + lowest + "-" + n + "): ").trim().toLowerCase();
            if (viewer != null && runCommand(answer, chooser, view, entries)) return COMMAND_RAN;
            try {
                int choice = Integer.parseInt(answer);
                if (choice >= lowest && choice <= n) return choice == 0 ? BACK : choice - 1;
                out.println("Input must be between " + lowest + " and " + n + ".");
            } catch (NumberFormatException e) {
                out.println(viewer != null
                        ? "Enter a number from " + lowest + " to " + n + ", or ? for commands."
                        : "Invalid input. Please enter a valid integer.");
            }
        }
    }

    /** Runs a local command, if {@code answer} is one. */
    private boolean runCommand(String answer, Player chooser, PlayerView view, List<Entry> entries) {
        switch (answer) {
            case "h" -> viewer.showHand(chooser);
            case "f" -> viewer.showField(chooser);
            case "o" -> viewer.showOpponentField(chooser);
            case "l" -> showLeaders(view);
            case "t" -> showTrash(view);
            case "?" -> showHelp();
            default -> {
                if (!answer.startsWith("i")) return false;
                String number = answer.substring(1).trim();
                if (number.isEmpty() || number.length() > 3 || !number.chars().allMatch(Character::isDigit)) return false;
                showDetails(Integer.parseInt(number), view, entries);
            }
        }
        return true;
    }

    private void showHelp() {
        out.println("Commands (none of them is a move):");
        out.println("  h     your hand");
        out.println("  f     your field: Leader, Characters, Stage, DON!!, life and deck counts");
        out.println("  o     your opponent's field (face-down life shows as [???])");
        out.println("  l     both Leaders: text, power, life and attached DON!!");
        out.println("  t     both trashes");
        out.println("  i N   details of the card that entry N names");
        out.println("  0     back, inside a group");
    }

    private void showTrash(PlayerView view) {
        if (view == null) {
            out.println("Nothing to show.");
            return;
        }
        out.println(trashLine("Your trash", view.self().trash()));
        out.println(trashLine(view.opponent().name() + "'s trash", view.opponent().trash()));
    }

    private void showLeaders(PlayerView view) {
        if (view == null) {
            out.println("Nothing to show.");
            return;
        }
        showLeader("Your Leader", view.self());
        showLeader(view.opponent().name() + "'s Leader", view.opponent());
    }

    private void showLeader(String title, PlayerView.Side side) {
        if (side.leader() == null || side.leader().getData() == null) {
            out.println(title + ": none");
            return;
        }
        out.print(title + ": ");
        printCard(side.leader(), side.lifeCount() + " life");
    }

    private static String trashLine(String title, List<Card> trash) {
        if (trash.isEmpty()) return title + ": empty";
        List<String> names = trash.stream().map(c -> c.getData() != null ? c.getData().name() : "card").toList();
        return title + " (" + trash.size() + "): " + String.join(", ", names);
    }

    private void showDetails(int number, PlayerView view, List<Entry> entries) {
        if (number < 1 || number > entries.size()) {
            out.println("There's no entry " + number + ".");
            return;
        }
        Integer id = entries.get(number - 1).card();
        Card card = id == null || view == null ? null : find(view, id);
        if (card == null || card.getData() == null) {
            out.println("Entry " + number + " doesn't name a card.");
            return;
        }
        printCard(card, null);
    }

    /** A card's name, type, numbers, state and text; {@code extra} joins its state line. */
    private void printCard(Card card, String extra) {
        CardData d = card.getData();
        StringBuilder line = new StringBuilder(d.name());
        if (d.cardType() != null) line.append(" [").append(d.cardType()).append("]");
        if (d.cost() != null && d.cardType() != engine.cards.types.CardType.LEADER) line.append("  cost ").append(d.cost());
        if (d.power() != null && d.power() > 0) line.append(", power ").append(card.getPowerWithEffects());
        if (d.counter() != null && d.counter() > 0) line.append(", counter +").append(d.counter());
        out.println(line);
        List<String> state = new ArrayList<>();
        if (extra != null) state.add(extra);
        if (card.isRested()) state.add("rested");
        int don = card.getAttachedDons().size();
        if (don > 0) state.add(don + " DON!! attached");
        if (!state.isEmpty()) out.println("  " + String.join(", ", state));
        if (!d.description().isBlank()) out.println("  " + d.description());
        // What the engine will do with it, from its data: where this differs from the text, the data wins
        List<String> plays = CardText.abilities(d);
        if (!plays.isEmpty()) {
            out.println("  Plays as:");
            for (String ability : plays) out.println("    " + ability);
        }
    }

    /** The card with this instance id, if the view shows it. */
    private static Card find(PlayerView view, int id) {
        return Stream.of(view.hand(), sideCards(view.self()), sideCards(view.opponent()), view.offered())
                .flatMap(List::stream)
                .filter(c -> c.getInstanceId() == id)
                .findFirst().orElse(null);
    }

    private static List<Card> sideCards(PlayerView.Side side) {
        List<Card> cards = new ArrayList<>();
        if (side.leader() != null) cards.add(side.leader());
        cards.addAll(side.field());
        side.stage().ifPresent(cards::add);
        cards.addAll(side.trash());
        cards.addAll(side.faceUpLife());
        return cards;
    }
}
