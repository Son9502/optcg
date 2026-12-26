package tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import engine.battle.BattleSystem;
import engine.cards.Card;
import engine.cards.CardData;
import engine.cards.CardFactory;
import engine.cards.abilities.AbilityData;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Cost;
import engine.cards.abilities.Trigger;
import engine.cards.effects.EffectData;
import engine.cards.effects.EffectFactory;
import engine.cards.effects.EffectType;
import engine.cards.effects.Target;
import engine.cards.keywords.Keyword;
import engine.cards.types.CardType;
import engine.control.Decider;
import engine.control.Decision;
import engine.control.PlayerController;
import engine.control.PlayerView;
import engine.control.RandomController;
import engine.core.AbilityManager;
import engine.core.ContinuousEffects;
import engine.core.EffectChoices;
import engine.core.GameState;
import engine.core.LegalMoves;
import engine.core.TurnManager;
import engine.data.CardDatabase;
import engine.data.ProjectPaths;
import engine.player.Player;
import engine.setup.GameFactory;
import engine.setup.GameSetup;
import engine.zones.ZoneType;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import tools.CardCategories.Category;

/**
 * Reports whether each card is ready to play: whether its compiled abilities say what
 * its text says, whether the engine runs every part of them, and whether they resolve
 * in a real game without breaking it.
 *
 * <p>{@link CardCompatibilityReport} asks a narrower question: does the data use only
 * building blocks the engine knows? A card can pass that and still be wrong, for
 * example a "look at 4 cards" search stored with no 4, so the engine looks at the
 * whole deck. This report reads the card text a second, independent way, with a few
 * narrow patterns, and lists where the data disagrees.
 *
 * <p>Each finding has a {@link Kind}, which says who fixes it:
 * <ul>
 *   <li>{@link Kind#DATA}: the compiled data is wrong. Fix the compiler, or write a per-card fix.</li>
 *   <li>{@link Kind#ENGINE}: the data may be right, but the engine never runs that part.</li>
 *   <li>{@link Kind#PLAY}: resolving the card in a test game crashed or lost cards.</li>
 * </ul>
 * A card with no findings is READY. READY means none of these checks failed, not
 * that the card is proven right: the text patterns cover common wording only.
 * 
 * <p>Usage (needs local card data):
 * <pre>
 *   mvn -q exec:java -Dexec.mainClass=tools.CardReadinessReport                       # every card
 *   mvn -q exec:java -Dexec.mainClass=tools.CardReadinessReport -Dexec.args="--deck decks/preset/red_Luffy.json"
 *   mvn -q exec:java -Dexec.mainClass=tools.CardReadinessReport -Dexec.args="--card OP11-048"
 * </pre>
 * It writes {@code csv/card_readiness_report.csv} (card IDs and names, never card
 * text) and prints a summary. With {@code --deck} or {@code --card} it also prints
 * each card's findings.
 */
public final class CardReadinessReport {

    /** Who fixes a finding. */
    public enum Kind { DATA, ENGINE, PLAY }

    /** One thing that can be wrong with a card. */
    public enum Check {
        LOAD_FAILED(Kind.DATA, "the compiled entry can't be read, so the game skips it"),
        TRIGGER_MISSING(Kind.DATA, "the text has a trigger the data has no ability for"),
        EMPTY_ABILITY(Kind.DATA, "an ability with no effects, so it does nothing"),
        SEARCH_COUNT(Kind.DATA, "a \"look at N cards\" search without the right N"),
        SEARCH_FILTER(Kind.DATA, "a search lost its type or cost filter"),
        OTHER_THAN_INVERTED(Kind.DATA, "\"other than [Name]\" stored as a filter for that name"),
        UNKNOWN_NAME_FILTER(Kind.DATA, "a name filter that matches no card's name"),
        KEYWORD_AS_NAME(Kind.DATA, "a keyword stored as a name filter, so it looks for a card's name"),
        KEYWORD_MISSING(Kind.DATA, "a keyword grant with no keyword, so it grants nothing"),
        FILTER_LOST(Kind.DATA, "a target filter in the text (rested, base cost or power, color, no base effect, Character or Stage) missing from the data"),
        TARGET_ZONE(Kind.DATA, "a return or place whose zone is where the card goes, so it takes cards from there"),
        TARGET_COUNT(Kind.DATA, "a target count no field can hold: a power or cost stored as the count"),
        CONDITION_NUMBER(Kind.DATA, "a count condition with no number, so it's always true"),
        POWER_SIGN(Kind.DATA, "a power reduction stored as a boost"),
        COST_MISSING(Kind.DATA, "a cost in the text is missing from the data"),
        COST_UNREAD(Kind.DATA, "a cost wording the compiler can't read, so the ability skips that part"),
        CONDITION_UNREAD(Kind.DATA, "an always-on ability's \"If\" the compiler can't read, so its condition may be wrong"),
        ALWAYS_ON_UNREAD(Kind.DATA, "an always-on power, keyword or cost wording the compiler doesn't read, so its effect may be wrong"),
        BASE_POWER_UNREAD(Kind.DATA, "a \"base power becomes N\" the data has no effect for"),
        COUNT_BOUND_UNREAD(Kind.DATA, "a \"cost equal to or less than the number of …\" bound missing from the data"),
        RESTRICTION_UNREAD(Kind.DATA, "a turn-long restriction or \"battles … during this turn\" missing from the data"),
        CATEGORY_UNREAD(Kind.DATA, "the text does something (a category) that no compiled effect does"),
        STRAY_ADD_DON(Kind.DATA, "an ADD_DON effect the text doesn't ask for"),
        NOT_DISPATCHED(Kind.ENGINE, "the engine never fires this trigger"),
        CRASHES(Kind.PLAY, "resolving the card threw an error"),
        CARDS_LOST(Kind.PLAY, "resolving the card changed the number of cards in the game");

        public final Kind kind;
        public final String meaning;

        Check(Kind kind, String meaning) {
            this.kind = kind;
            this.meaning = meaning;
        }
    }

    public record Finding(String cardId, String cardName, Check check, String detail) {}

    /** Triggers the engine fires; abilities with any other trigger are {@link Check#NOT_DISPATCHED}. */
    static final Set<Trigger> DISPATCHED = EnumSet.of(
            Trigger.ON_PLAY, Trigger.WHEN_ATTACKING, Trigger.ON_KO, Trigger.ACTIVATED_MAIN,
            Trigger.COUNTER, Trigger.TRIGGER, Trigger.END_OF_YOUR_TURN, Trigger.END_OF_OPPONENTS_TURN,
            Trigger.OPPONENTS_TURN, Trigger.KEYWORD, Trigger.MAIN, Trigger.OPPONENTS_ATTACK,
            Trigger.LIFE_REMOVED, Trigger.OPPONENT_LIFE_REMOVED, Trigger.KO_BY_EFFECT, Trigger.KO_BY_OPPONENT_EFFECT,
            // Replacement effects: not dispatched, but asked for before every removal
            Trigger.WOULD_BE_KO, Trigger.WOULD_BE_KO_BY_EFFECT, Trigger.WOULD_BE_KO_BY_OPPONENT_EFFECT,
            Trigger.WOULD_BE_KO_IN_BATTLE, Trigger.WOULD_BE_REMOVED, Trigger.WOULD_BE_REMOVED_BY_OPPONENT,
            Trigger.WOULD_BE_REMOVED_BY_OPPONENT_EFFECT);

    /** Conditions that compare a count with {@code conditionValue}. */
    static final Set<Condition> COUNT_CONDITIONS = EnumSet.of(
            Condition.IF_LIFE_COUNT, Condition.IF_HAND_COUNT, Condition.IF_DON_COUNT,
            Condition.IF_CHARACTER_COUNT, Condition.IF_RESTED_CHARACTER_COUNT, Condition.IF_DECK_COUNT,
            Condition.IF_TRASH_COUNT, Condition.IF_OPPONENT_LIFE_COUNT, Condition.IF_OPPONENT_HAND_COUNT);

    /** Trigger brackets as card text writes them. */
    static final Map<Pattern, Trigger> TRIGGER_BRACKETS = new LinkedHashMap<>();
    static {
        TRIGGER_BRACKETS.put(Pattern.compile("\\[On Play\\]"), Trigger.ON_PLAY);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[When Attacking\\]"), Trigger.WHEN_ATTACKING);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[On K\\.O\\.\\]"), Trigger.ON_KO);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[On Block\\]"), Trigger.ON_BLOCK);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[Activate: ?Main\\]"), Trigger.ACTIVATED_MAIN);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[Main\\]"), Trigger.MAIN);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[Counter\\]"), Trigger.COUNTER);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[Trigger\\]"), Trigger.TRIGGER);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[End of Your Turn\\]"), Trigger.END_OF_YOUR_TURN);
        TRIGGER_BRACKETS.put(Pattern.compile("\\[On Your Opponent's Attack\\]"), Trigger.OPPONENTS_ATTACK);
    }

    private static final Pattern REMINDER = Pattern.compile("\\([^)]*\\)");
    private static final Pattern LOOK_AT = Pattern.compile(
            "look at (?:(?:up to )?(\\d+) cards? from the top of (?:your|your opponent's) deck"
                    + "|the top (\\d+) cards? of (?:your|your opponent's) deck)", Pattern.CASE_INSENSITIVE);
    private static final Pattern REVEAL = Pattern.compile("reveal up to \\d+ (.*?) and add", Pattern.CASE_INSENSITIVE);
    private static final Pattern MIN_COST = Pattern.compile("cost of (\\d+) or more", Pattern.CASE_INSENSITIVE);
    private static final Pattern MAX_COST = Pattern.compile("cost of (\\d+) or less", Pattern.CASE_INSENSITIVE);
    private static final Pattern OTHER_THAN = Pattern.compile("other than \\[([^\\]]+)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern MINUS_POWER = Pattern.compile("[−-]\\s?(\\d{3,5}) power", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRASH_FROM_HAND_COST = Pattern.compile(
            "you may trash (\\d+) cards? from your hand:", Pattern.CASE_INSENSITIVE);
    private static final Pattern REST_DON_COST = Pattern.compile(
            "you may rest (\\d+) of your DON!! cards?", Pattern.CASE_INSENSITIVE);
    private static final Pattern DON_MINUS_COST = Pattern.compile(
            "DON!!\\s*[-\u2212]\\s*\\d+|You may return the specified number of DON!!", Pattern.CASE_INSENSITIVE);
    /** Target filters in the text, each of which some target in the data should carry. */
    private static final Map<String, Pattern> FILTERS = new LinkedHashMap<>();
    static {
        FILTERS.put("rested", Pattern.compile("up to \\d+ of (?:your opponent's|your) rested (?:Characters|cards)"));
        FILTERS.put("base cost", Pattern.compile("with a base cost of \\d", Pattern.CASE_INSENSITIVE));
        FILTERS.put("base power", Pattern.compile("with (?:a base power of )?\\d+ base power|with a base power of \\d",
                Pattern.CASE_INSENSITIVE));
        FILTERS.put("no base effect", Pattern.compile("with no base effect|and no base effect", Pattern.CASE_INSENSITIVE));
        FILTERS.put("Character or Stage", Pattern.compile("Character or Stage card"));
        FILTERS.put("color", Pattern.compile("up to \\d+ (?:of your )?(?:red|green|blue|purple|black|yellow) (?:Character|Event|Stage|card)"));
    }

    /** A place that really takes from the deck: "place N cards from the top of your deck at the bottom". */
    private static final Pattern FROM_DECK = Pattern.compile("from the top of (?:your|their) deck", Pattern.CASE_INSENSITIVE);
    private static final Pattern DON_DECK = Pattern.compile("DON!! deck", Pattern.CASE_INSENSITIVE);
    private static final Pattern BASE_POWER_BECOMES = Pattern.compile("base power becomes (\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNTED_BOUND = Pattern.compile(
            "cost equal to or less than the number of", Pattern.CASE_INSENSITIVE);
    /** Wordings audit E9 reads, each with the effect subtype or condition that stores it. */
    private static final List<Map.Entry<Pattern, String>> RESTRICTIONS = List.of(
            Map.entry(Pattern.compile("battles your opponent's Character during this turn", Pattern.CASE_INSENSITIVE),
                    "IF_BATTLED_CHARACTER"),
            Map.entry(Pattern.compile("cannot attack your opponent's Characters with a base cost", Pattern.CASE_INSENSITIVE),
                    "NO_ATTACK_ON_CHARACTERS"),
            Map.entry(Pattern.compile("cannot set DON!! cards as active using Character effects", Pattern.CASE_INSENSITIVE),
                    "NO_DON_ACTIVE_BY_CHARACTERS"),
            Map.entry(Pattern.compile("If the selected Character attacks during this turn", Pattern.CASE_INSENSITIVE),
                    "PREVENT_BLOCK"));

    /** Stops a resolution whose effects ask without end. */
    static final int DECISION_CAP = 500;

    private CardReadinessReport() {}

    // ── Data checks ─────────────────────────────────────────────────────────

    /**
     * What the card's text says that its compiled abilities don't, and which of its
     * abilities the engine never fires.
     *
     * @param cardNames every card name in the database, lower case, for name filters
     */
    public static List<Finding> checkData(CardData card, Set<String> cardNames) {
        List<Finding> found = new ArrayList<>();
        String text = card.description() == null ? "" : card.description();
        String plain = REMINDER.matcher(text).replaceAll("");
        List<AbilityData> abilities = card.abilities() == null ? List.of() : card.abilities();
        List<EffectData> effects = abilities.stream()
                .flatMap(a -> a.effects() == null ? Stream.empty() : a.effects().stream())
                .toList();
        Set<Trigger> triggers = EnumSet.noneOf(Trigger.class);
        abilities.forEach(a -> { if (a.triggerType() != null) triggers.add(a.triggerType()); });

        for (Map.Entry<Pattern, Trigger> e : TRIGGER_BRACKETS.entrySet()) {
            if (e.getKey().matcher(plain).find() && !triggers.contains(e.getValue())) {
                add(found, card, Check.TRIGGER_MISSING, e.getValue().name());
            }
        }

        for (AbilityData a : abilities) {
            boolean noEffects = a.effects() == null || a.effects().isEmpty();
            if (a.triggerType() != Trigger.KEYWORD && noEffects) {
                add(found, card, Check.EMPTY_ABILITY, String.valueOf(a.triggerType()));
            }
            if (a.triggerType() == Trigger.PASSIVE && !noEffects) {
                // Always-on power, keyword and cost effects, battle K.O. protection and "cannot be played
                // by effects" are acted on; the rest of a passive ability isn't
                String others = a.effects().stream().filter(e -> !ContinuousEffects.handled(e))
                        .map(e -> String.valueOf(e.type())).distinct().collect(Collectors.joining(" "));
                if (!others.isEmpty()) add(found, card, Check.NOT_DISPATCHED, "PASSIVE " + others);
            } else if (a.triggerType() != null && !DISPATCHED.contains(a.triggerType()) && !noEffects) {
                add(found, card, Check.NOT_DISPATCHED, a.triggerType().name());
            }
        }

        checkSearch(card, plain, effects, found);

        Set<String> excluded = new LinkedHashSet<>();
        Matcher other = OTHER_THAN.matcher(plain);
        while (other.find()) excluded.add(other.group(1).toLowerCase(Locale.ROOT).trim());
        for (EffectData e : effects) {
            String filter = e.target() == null ? null : e.target().nameFilter();
            if (filter == null || filter.isBlank()) continue;
            String f = filter.toLowerCase(Locale.ROOT).trim();
            if (excluded.contains(f)) {
                add(found, card, Check.OTHER_THAN_INVERTED, e.type() + " keeps only [" + filter + "]");
            } else if (KeywordClause.keywordOf(f) != null) {
                add(found, card, Check.KEYWORD_AS_NAME, e.type() + " name filter \"" + filter + "\"");
            } else if (cardNames.stream().noneMatch(name -> name.contains(f))) {
                add(found, card, Check.UNKNOWN_NAME_FILTER, e.type() + " name filter \"" + filter + "\"");
            }
        }

        for (EffectData e : effects) {
            if (e.target() != null && e.target().max() >= PowerClause.IMPOSSIBLE_COUNT) {
                add(found, card, Check.TARGET_COUNT, e.type() + " up to " + e.target().max());
            }
        }

        List<Target> targets = effects.stream().map(EffectData::target).filter(t -> t != null).toList();
        for (Map.Entry<String, Pattern> f : FILTERS.entrySet()) {
            if (!f.getValue().matcher(plain).find()) continue;
            boolean kept = switch (f.getKey()) {
                case "rested" -> targets.stream().anyMatch(Target::rested);
                // "cannot attack … Characters with a base cost of N or less" compares the printed cost itself
                case "base cost" -> targets.stream().anyMatch(Target::baseCost)
                        || effects.stream().anyMatch(e -> "NO_ATTACK_ON_CHARACTERS".equals(e.subtype()));
                case "base power" -> targets.stream().anyMatch(Target::basePower);
                case "no base effect" -> targets.stream().anyMatch(Target::noEffect);
                case "Character or Stage" -> targets.stream().anyMatch(t -> t.cardType() == CardType.CHARACTER_OR_STAGE);
                default -> targets.stream().anyMatch(t -> t.colors() != null && !t.colors().isEmpty());
            };
            if (!kept) add(found, card, Check.FILTER_LOST, f.getKey());
        }

        for (EffectData e : effects) {
            if (e.target() == null || e.target().zone() == null) continue;
            boolean toHand = e.type() == EffectType.RETURN_TO_HAND && e.target().zone() == ZoneType.HAND;
            boolean toDeck = (e.type() == EffectType.MOVE_TO_BOTTOM_DECK || e.type() == EffectType.MOVE_TO_TOP_DECK)
                    && e.target().zone() == ZoneType.DECK && !FROM_DECK.matcher(plain).find();
            if (toHand || toDeck) add(found, card, Check.TARGET_ZONE, e.type() + " from " + e.target().zone());
        }

        for (EffectData e : effects) {
            if (e.type() == EffectType.GRANT_KEYWORD && e.keyword() == null) {
                add(found, card, Check.KEYWORD_MISSING, "GRANT_KEYWORD");
            }
        }

        for (EffectData e : effects) {
            if (e.condition() != null && COUNT_CONDITIONS.contains(e.condition()) && e.conditionValue() == 0) {
                add(found, card, Check.CONDITION_NUMBER, e.type() + " if " + e.condition());
            }
        }

        Matcher minus = MINUS_POWER.matcher(text);
        while (minus.find()) {
            int n = Integer.parseInt(minus.group(1));
            boolean reduced = effects.stream().anyMatch(e -> e.type() == EffectType.POWER_REDUCE
                    || (e.type() == EffectType.POWER_BOOST && e.value() == -n));
            boolean boosted = effects.stream().anyMatch(e -> e.type() == EffectType.POWER_BOOST && e.value() == n);
            if (!reduced && boosted) add(found, card, Check.POWER_SIGN, "-" + n + " stored as +" + n);
        }

        Matcher becomes = BASE_POWER_BECOMES.matcher(text);
        while (becomes.find()) {
            int n = Integer.parseInt(becomes.group(1));
            if (effects.stream().noneMatch(e -> e.type() == EffectType.SET_BASE_POWER && e.value() == n))
                add(found, card, Check.BASE_POWER_UNREAD, "base power becomes " + n);
        }
        if (COUNTED_BOUND.matcher(text).find()
                && effects.stream().noneMatch(e -> e.target() != null && e.target().maxCostOf() != null))
            add(found, card, Check.COUNT_BOUND_UNREAD, "the bound is read as a fixed cost or a zone");
        for (Map.Entry<Pattern, String> r : RESTRICTIONS) {
            if (!r.getKey().matcher(text).find()) continue;
            String want = r.getValue();
            boolean stored = effects.stream().anyMatch(e -> want.equals(e.subtype())
                    || (e.condition() != null && want.equals(e.condition().name()))
                    || want.equals(e.type().name()));
            if (!stored) add(found, card, Check.RESTRICTION_UNREAD, r.getKey().pattern());
        }

        Set<Cost.CostType> costs = EnumSet.noneOf(Cost.CostType.class);
        for (AbilityData a : abilities) {
            if (a.costs() != null) a.costs().forEach(c -> { if (c.type != null) costs.add(c.type); });
        }
        if (TRASH_FROM_HAND_COST.matcher(plain).find() && !costs.contains(Cost.CostType.TRASH)) {
            add(found, card, Check.COST_MISSING, "trash from hand");
        }
        if (REST_DON_COST.matcher(plain).find()
                && !costs.contains(Cost.CostType.DON_REST) && !costs.contains(Cost.CostType.DON)) {
            add(found, card, Check.COST_MISSING, "rest DON!!");
        }
        if (DON_MINUS_COST.matcher(text).find() && !costs.contains(Cost.CostType.DON_MINUS)) {
            add(found, card, Check.COST_MISSING, "DON!! -N");
        }
        // The compiler writes one PASSIVE ability per parsed "Passive", in order
        List<AbilityData> passives = abilities.stream().filter(a -> a.triggerType() == Trigger.PASSIVE).toList();
        int passive = 0;
        for (ParsedAbility pa : Parser.parse(text)) {
            for (String part : CostClause.unread(pa.cost())) add(found, card, Check.COST_UNREAD, part);
            // An event ("When this Character is K.O.'d by …") compiles to its own trigger, not PASSIVE
            if ("Passive".equals(pa.trigger()) && EventClause.read(pa.effect()) == null
                    && ReplacementClause.read(pa.effect()) == null) {
                AbilityData compiled = passive < passives.size() ? passives.get(passive) : null;
                passive++;
                String unread = PassiveClause.unreadIf(pa.effect());
                boolean alwaysOn = compiled != null && compiled.effects() != null
                        && compiled.effects().stream().anyMatch(ContinuousEffects::appliesAlways);
                if (unread != null) add(found, card, Check.CONDITION_UNREAD, unread);
                else if (alwaysOn && !PassiveClause.reads(pa.effect()) && !BasePowerClause.readsWhole(pa.effect()))
                    add(found, card, Check.ALWAYS_ON_UNREAD, PassiveClause.plain(pa.effect()));
            }
        }

        if (effects.stream().anyMatch(e -> e.type() == EffectType.ADD_DON) && !DON_DECK.matcher(text).find()) {
            add(found, card, Check.STRAY_ADD_DON, "the text never mentions the DON!! deck");
        }
        checkCategories(card, text, abilities, found);
        return found;
    }

    // ── Categories against the compiled effects ─────────────────────────────

    /**
     * {@link Check#CATEGORY_UNREAD}: each category the text puts the card in ({@link CardCategories},
     * read from the text) needs at least one compiled effect that does that. A Removal card with
     * no effect that takes an opponent's card, or a Vanilla card with effects, compiled wrong.
     * Unique has no check.
     */
    static void checkCategories(CardData card, String text, List<AbilityData> abilities, List<Finding> found) {
        List<EffectData> effects = new ArrayList<>();
        List<Cost> costs = new ArrayList<>();
        for (AbilityData a : abilities) {
            if (a.effects() != null) a.effects().forEach(e -> flatten(e, effects));
            if (a.costs() != null) costs.addAll(a.costs());
        }
        for (CardCategories.Category c : CardCategories.categories(text)) {
            String missing = categoryMissing(c, effects, costs);
            if (missing != null) add(found, card, Check.CATEGORY_UNREAD, c.label + ": " + missing);
        }
    }

    /** An effect and, for "Choose one", the effects of every choice. */
    private static void flatten(EffectData e, List<EffectData> out) {
        out.add(e);
        if (e.choices() != null) e.choices().forEach(list -> list.forEach(sub -> flatten(sub, out)));
    }

    private static boolean opponents(EffectData e) {
        return e.target() != null && (e.target().player() == Target.TargetPlayer.OPPONENT
                || e.target().player() == Target.TargetPlayer.ALL);
    }

    private static boolean zone(EffectData e, ZoneType z) {
        return e.target() != null && e.target().zone() == z;
    }

    private static boolean any(List<EffectData> effects, java.util.function.Predicate<EffectData> p) {
        return effects.stream().anyMatch(p);
    }

    private static boolean type(EffectData e, EffectType... types) {
        for (EffectType t : types) if (e.type() == t) return true;
        return false;
    }

    /** What's missing for category {@code c}, or null if a compiled effect (or cost) does it. */
    static String categoryMissing(CardCategories.Category c, List<EffectData> effects, List<Cost> costs) {
        boolean ok = switch (c) {
            case VANILLA -> effects.isEmpty();
            case REMOVAL -> any(effects, e -> opponents(e) && type(e, EffectType.KO, EffectType.TRASH,
                    EffectType.RETURN_TO_HAND, EffectType.MOVE_TO_BOTTOM_DECK, EffectType.MOVE_TO_TOP_DECK));
            case DISRUPTION -> any(effects, e -> type(e, EffectType.NEGATE, EffectType.PREVENT_BLOCK, EffectType.RESTRICT)
                    // a reduction is also stored as a POWER_BOOST below 0
                    || (opponents(e) && type(e, EffectType.POWER_BOOST) && e.value() < 0)
                    || (opponents(e) && type(e, EffectType.REST, EffectType.POWER_REDUCE, EffectType.COST_MODIFY,
                            EffectType.PREVENT_ATTACK, EffectType.SET_BASE_POWER, EffectType.KO, EffectType.TRASH,
                            EffectType.RETURN_TO_HAND, EffectType.MOVE_TO_BOTTOM_DECK)));
            case BOOST -> any(effects, e -> (type(e, EffectType.POWER_BOOST) && e.value() > 0)
                    || type(e, EffectType.SET_BASE_POWER));
            case DRAW -> any(effects, e -> type(e, EffectType.DRAW));
            case SEARCH -> any(effects, e -> type(e, EffectType.SEARCH_DECK, EffectType.SEARCH_PLAY));
            case DEPLOY -> any(effects, e -> type(e, EffectType.PLAY_CARD, EffectType.SEARCH_PLAY));
            case RAMP -> any(effects, e -> type(e, EffectType.ADD_DON, EffectType.SET_DON_ACTIVE));
            case GIVE_DON -> any(effects, e -> type(e, EffectType.ATTACH_DON));
            case REACTIVATE -> any(effects, e -> type(e, EffectType.UNREST));
            case LIFE -> any(effects, e -> type(e, EffectType.ADD_LIFE, EffectType.FLIP_LIFE) || zone(e, ZoneType.LIFE))
                    || costs.stream().anyMatch(k -> k.type == Cost.CostType.LIFE_TO_HAND
                            || k.type == Cost.CostType.LIFE_TO_TRASH || k.type == Cost.CostType.LIFE_FACE_UP);
            case PROTECTION -> any(effects, e -> type(e, EffectType.PREVENT_KO, EffectType.REPLACE)
                    || (type(e, EffectType.GRANT_KEYWORD) && e.keyword() == Keyword.CANNOT_KO));
            case GRANT -> any(effects, e -> type(e, EffectType.GRANT_KEYWORD, EffectType.PREVENT_BLOCK, EffectType.PREVENT_KO));
            case RECURSION -> any(effects, e -> zone(e, ZoneType.TRASH) && type(e, EffectType.PLAY_CARD,
                    EffectType.RETURN_TO_HAND, EffectType.MOVE_TO_TOP_DECK, EffectType.MOVE_TO_BOTTOM_DECK, EffectType.ADD_LIFE)
                    || (type(e, EffectType.RETURN_TO_HAND) && e.target() != null
                            && e.target().player() == Target.TargetPlayer.THIS_CARD));
            case COST_CUT -> any(effects, e -> type(e, EffectType.COST_MODIFY) && (e.value() < 0 || !opponents(e)));
            case HAND_ATTACK -> any(effects, e -> opponents(e) && zone(e, ZoneType.HAND)
                    && type(e, EffectType.TRASH, EffectType.MOVE_TO_BOTTOM_DECK, EffectType.MOVE_TO_TOP_DECK));
            case DECK_SETUP -> any(effects, e -> type(e, EffectType.MOVE_TO_TOP_DECK, EffectType.MOVE_TO_BOTTOM_DECK,
                    EffectType.SHUFFLE_DECK) || (type(e, EffectType.TRASH) && zone(e, ZoneType.DECK)));
            case UNIQUE -> true;
        };
        if (ok) return null;
        return c == CardCategories.Category.VANILLA ? "has effects but the text has none" : "no compiled effect does it";
    }

    /** "Look at N cards from the top": a SEARCH_DECK effect with value N and the reveal's filters. */
    private static void checkSearch(CardData card, String plain, List<EffectData> effects, List<Finding> found) {
        Matcher look = LOOK_AT.matcher(plain);
        if (!look.find()) return;
        int n = Integer.parseInt(look.group(1) != null ? look.group(1) : look.group(2));
        List<EffectData> searches = effects.stream()
                .filter(e -> e.type() == EffectType.SEARCH_DECK || e.type() == EffectType.SEARCH_PLAY).toList();
        if (searches.isEmpty()) {
            add(found, card, Check.SEARCH_COUNT, "no SEARCH_DECK effect for \"look at " + n + "\"");
            return;
        }
        if (searches.stream().noneMatch(s -> s.value() == n)) {
            add(found, card, Check.SEARCH_COUNT, "text looks at " + n + ", data at "
                    + searches.stream().map(s -> s.value() == 0 ? "the whole deck" : String.valueOf(s.value())).toList());
        }
        Matcher reveal = REVEAL.matcher(plain);
        if (!reveal.find(look.end())) return;
        String what = reveal.group(1);
        EffectData s = searches.get(0);
        List<String> lost = new ArrayList<>();
        if (what.toLowerCase(Locale.ROOT).contains(" type") && (s.target() == null || s.target().subtype() == null)) {
            lost.add("type");
        }
        Matcher min = MIN_COST.matcher(what);
        if (min.find() && (s.target() == null || s.target().minCost() != Integer.parseInt(min.group(1)))) {
            lost.add("cost " + min.group(1) + " or more");
        }
        Matcher max = MAX_COST.matcher(what);
        if (max.find() && (s.target() == null || s.target().maxCost() != Integer.parseInt(max.group(1)))) {
            lost.add("cost " + max.group(1) + " or less");
        }
        if (!lost.isEmpty()) add(found, card, Check.SEARCH_FILTER, String.join(", ", lost));
    }

    private static void add(List<Finding> found, CardData card, Check check, String detail) {
        found.add(new Finding(card.getId(), card.name(), check, detail));
    }

    // ── Play check ──────────────────────────────────────────────────────────

    /**
     * Resolves every ability the engine fires on a copy of the card, in a real game
     * between two built-in decks, with random choices from {@code seed}. Costs are not
     * paid: this checks what the effects do, not whether they can be afforded.
     *
     * @return {@link Check#CRASHES} if resolving threw, {@link Check#CARDS_LOST} if
     *         the number of cards in the game changed, otherwise nothing
     */
    public static List<Finding> checkPlay(CardData data, long seed) {
        List<AbilityData> firing = data.abilities() == null ? List.of() : data.abilities().stream()
                .filter(a -> a.triggerType() != Trigger.KEYWORD && DISPATCHED.contains(a.triggerType()))
                .filter(a -> a.effects() != null && !a.effects().isEmpty())
                .toList();
        if (firing.isEmpty()) return List.of();

        PrintStream realOut = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        try {
            GameState gs = GameFactory.createGame(0, 1, seed);
            GameSetup setup = new GameSetup(gs);
            setup.initializeGame();
            setup.setUpLife(gs.getPlayer1());
            setup.setUpLife(gs.getPlayer2());
            gs.setAbilityManager(new AbilityManager(gs));
            TurnManager tm = new TurnManager(gs);
            LegalMoves legal = new LegalMoves(gs, tm, new BattleSystem(gs, tm));
            Decider decider = new Decider(gs, capped(seed), capped(seed + 1));
            new EffectChoices(gs, decider, legal).install();

            Player me = gs.getPlayer1();
            for (Player p : List.of(me, gs.getPlayer2())) {
                gs.drawDon(p, 10);
                for (Card c : List.copyOf(p.getHand().getCards())) {
                    if (c.getData() != null && c.getData().cardType() == CardType.CHARACTER
                            && p.getField().size() < 3) gs.moveCard(c, p.getField());
                }
            }
            Card card = CardFactory.createCard(data, me);
            gs.moveCard(card, switch (data.cardType()) {
                case EVENT -> me.getTrash();
                case STAGE -> me.getStage();
                default -> me.getField();
            });

            int before = cardsInGame(gs);
            for (AbilityData a : firing) {
                for (EffectData e : a.effects()) {
                    EffectFactory.build(e, card).apply(gs, me);
                }
            }
            int after = cardsInGame(gs);
            if (after != before) {
                return List.of(new Finding(data.getId(), data.name(), Check.CARDS_LOST,
                        before + " cards before, " + after + " after"));
            }
            return List.of();
        } catch (Throwable t) {
            String what = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
            return List.of(new Finding(data.getId(), data.name(), Check.CRASHES, what));
        } finally {
            System.setOut(realOut);
        }
    }

    /** Every card in both players' zones, Leaders included, DON!! not. */
    static int cardsInGame(GameState gs) {
        int n = 0;
        for (Player p : List.of(gs.getPlayer1(), gs.getPlayer2())) {
            n += p.getHand().size() + p.getDeck().size() + p.getField().size() + p.getStage().size()
                    + p.getLife().size() + p.getTrash().size() + (p.getLeader() != null ? 1 : 0);
        }
        return n;
    }

    private static PlayerController capped(long seed) {
        RandomController random = new RandomController(seed);
        int[] asked = {0};
        return (Decision decision, PlayerView view) -> {
            if (++asked[0] > DECISION_CAP) throw new IllegalStateException("more than " + DECISION_CAP + " decisions");
            return random.choose(decision, view);
        };
    }

    // ── Whole database ──────────────────────────────────────────────────────

    /** Every check on one card: the data checks, then play with up to three seeds. */
    public static List<Finding> check(CardData card, Set<String> cardNames) {
        return check(card, cardNames, false);
    }

    /**
     * Every check on one card. A card with a hand-written override ({@link CardOverrides})
     * skips the data checks, which compare the text's patterns with what the compiler wrote;
     * the engine and play checks still run.
     */
    public static List<Finding> check(CardData card, Set<String> cardNames, boolean overridden) {
        List<Finding> found = new ArrayList<>(checkData(card, cardNames));
        if (overridden) found.removeIf(f -> f.check().kind == Kind.DATA);
        for (long seed = 1; seed <= 3; seed++) {
            List<Finding> play = checkPlay(card, seed);
            if (!play.isEmpty()) {
                found.addAll(play);
                break;
            }
        }
        return found;
    }

    /** Card IDs whose compiled entries fail to load, with the error's class. */
    static Map<String, String> loadFailures(Path compiledDir) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        Map<String, String> failed = new TreeMap<>();
        if (!Files.isDirectory(compiledDir)) return failed;
        try (Stream<Path> files = Files.walk(compiledDir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                JsonNode root = mapper.readTree(file.toFile());
                if (!root.isArray()) continue;
                for (JsonNode node : root) {
                    try {
                        mapper.treeToValue(node, CardData.class);
                    } catch (Exception e) {
                        failed.putIfAbsent(node.path("card_set_id").asText("?"), e.getClass().getSimpleName());
                    }
                }
            }
        }
        return failed;
    }

    public static void main(String[] args) throws IOException {
        Set<String> only = new LinkedHashSet<>();
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals("--card")) only.add(args[i + 1]);
            if (args[i].equals("--deck")) only.addAll(deckIds(Path.of(args[i + 1])));
        }

        PrintStream realOut = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        CardDatabase db;
        try {
            db = new CardDatabase();
        } finally {
            System.setOut(realOut);
        }
        Set<String> names = new HashSet<>();
        db.getAllCards().forEach(c -> names.add(c.name().toLowerCase(Locale.ROOT).trim()));

        List<CardData> cards = db.getAllCards().stream()
                .filter(c -> only.isEmpty() || only.contains(c.getId()))
                .sorted(Comparator.comparing(CardData::getId))
                .toList();
        if (cards.isEmpty()) {
            System.out.println("No cards to check. Is the card data compiled? See README, \"Card data\".");
            return;
        }

        List<Finding> findings = new ArrayList<>();
        for (Map.Entry<String, String> f : loadFailures(ProjectPaths.compiledData()).entrySet()) {
            if (only.isEmpty() || only.contains(f.getKey())) {
                CardData loaded = db.getCardData(f.getKey());
                findings.add(new Finding(f.getKey(), loaded != null ? loaded.name() : "", Check.LOAD_FAILED,
                        f.getValue() + (loaded != null ? "; another entry with this ID loaded, so the game has the card" : "")));
            }
        }
        Set<String> overridden = CardOverrides.ids(ProjectPaths.overrides());
        for (CardData card : cards) findings.addAll(check(card, names, overridden.contains(card.getId())));
        long shown = cards.stream().filter(c -> overridden.contains(c.getId())).count();
        if (shown > 0) System.out.println("Overridden: " + shown + " cards use hand-written abilities (data checks skipped)");

        writeCsv(findings, cards, ProjectPaths.csv().resolve("card_readiness_report.csv").toFile());
        printSummary(findings, cards, !only.isEmpty());
        Set<String> withFindings = new HashSet<>();
        findings.forEach(f -> withFindings.add(f.cardId()));
        Map<String, Map<Category, Tally>> bySet = categoryReadiness(cards, withFindings);
        writeCategoryCsv(bySet, ProjectPaths.csv().resolve("card_categories_by_set.csv").toFile());
        printCategories(bySet.getOrDefault("", Map.of()));
    }

    /** The card IDs in a deck list file: its {@code leaderId} and the keys of {@code cards}. */
    static List<String> deckIds(Path deck) throws IOException {
        JsonNode root = new ObjectMapper().readTree(deck.toFile());
        List<String> ids = new ArrayList<>();
        if (root.hasNonNull("leaderId")) ids.add(root.get("leaderId").asText());
        root.path("cards").fieldNames().forEachRemaining(ids::add);
        return ids;
    }

    private static void writeCsv(List<Finding> findings, List<CardData> cards, File out) throws IOException {
        out.getParentFile().mkdirs();
        Map<String, List<Finding>> byCard = byCard(findings);
        try (PrintWriter w = new PrintWriter(out)) {
            w.println("card_id,card_name,set,categories,keywords,timing,status,check,kind,detail");
            for (CardData c : cards) {
                List<Finding> fs = byCard.getOrDefault(c.getId(), List.of());
                String card = csv(c.getId()) + "," + csv(c.name()) + "," + describe(c);
                if (fs.isEmpty()) w.println(card + ",READY,,,");
                for (Finding f : fs) {
                    w.println(card + "," + status(fs) + "," + f.check() + "," + f.check().kind + "," + csv(f.detail()));
                }
            }
            Set<String> listed = new HashSet<>();
            cards.forEach(c -> listed.add(c.getId()));
            for (Finding f : findings) {
                if (listed.contains(f.cardId())) continue; // a card that failed to load and has no other entry
                w.println(csv(f.cardId()) + "," + csv(f.cardName()) + "," + CardCategories.set(f.cardId()) + ",,,,"
                        + f.check().kind + "," + f.check()
                        + "," + f.check().kind + "," + csv(f.detail()));
            }
        }
    }

    /** The set, categories, keywords and timing columns for one card. */
    private static String describe(CardData c) {
        String text = c.description();
        return CardCategories.set(c.getId()) + "," + csv(CardCategories.joined(CardCategories.categories(text)))
                + "," + csv(String.join("|", CardCategories.keywords(text)))
                + "," + csv(String.join("|", CardCategories.timing(text)));
    }

    /** Cards and READY cards in one category. */
    record Tally(int cards, int ready) {
        Tally add(boolean isReady) {
            return new Tally(cards + 1, ready + (isReady ? 1 : 0));
        }
    }

    /** How many cards in each category are READY, per set ({@code ""} for all sets together). */
    static Map<String, Map<Category, Tally>> categoryReadiness(List<CardData> cards, Set<String> withFindings) {
        Map<String, Map<Category, Tally>> bySet = new TreeMap<>();
        for (CardData c : cards) {
            boolean ready = !withFindings.contains(c.getId());
            for (Category cat : CardCategories.categories(c.description())) {
                for (String set : List.of("", CardCategories.set(c.getId()))) {
                    bySet.computeIfAbsent(set, k -> new EnumMap<>(Category.class))
                            .merge(cat, new Tally(1, ready ? 1 : 0), (a, b) -> a.add(ready));
                }
            }
        }
        return bySet;
    }

    private static void writeCategoryCsv(Map<String, Map<Category, Tally>> bySet, File out) throws IOException {
        try (PrintWriter w = new PrintWriter(out)) {
            w.println("set,category,cards,ready,ready_percent");
            for (Map.Entry<String, Map<Category, Tally>> set : bySet.entrySet()) {
                for (Map.Entry<Category, Tally> e : set.getValue().entrySet()) {
                    Tally t = e.getValue();
                    w.printf(Locale.ROOT, "%s,%s,%d,%d,%.1f%n", set.getKey().isEmpty() ? "ALL" : set.getKey(),
                            csv(e.getKey().label), t.cards(), t.ready(), 100.0 * t.ready() / t.cards());
                }
            }
        }
    }

    private static void printCategories(Map<Category, Tally> all) {
        System.out.println();
        System.out.println("By category (a card can be in several):");
        for (Map.Entry<Category, Tally> e : all.entrySet()) {
            Tally t = e.getValue();
            System.out.printf(Locale.ROOT, "  %-12s %5d cards  %5d READY  %5.1f%%%n",
                    e.getKey().label, t.cards(), t.ready(), 100.0 * t.ready() / t.cards());
        }
        System.out.println("Written: csv/card_categories_by_set.csv");
    }

    private static void printSummary(List<Finding> findings, List<CardData> cards, boolean perCard) {
        Map<String, List<Finding>> byCard = byCard(findings);
        if (perCard) {
            for (CardData c : cards) {
                List<Finding> fs = byCard.getOrDefault(c.getId(), List.of());
                System.out.println(c.getId() + "  " + c.name() + "  " + status(fs)
                        + "  [" + CardCategories.joined(CardCategories.categories(c.description())) + "]");
                for (Finding f : fs) System.out.println("    " + f.check() + ": " + f.detail());
            }
            System.out.println();
        }
        long ready = cards.stream().filter(c -> !byCard.containsKey(c.getId())).count();
        System.out.printf("%d cards checked: %d READY, %d with findings%n", cards.size(), ready, cards.size() - ready);
        Map<Check, Set<String>> perCheck = new EnumMap<>(Check.class);
        for (Finding f : findings) perCheck.computeIfAbsent(f.check(), k -> new HashSet<>()).add(f.cardId());
        for (Map.Entry<Check, Set<String>> e : perCheck.entrySet()) {
            System.out.printf("  %-20s %-6s %5d cards  %s%n",
                    e.getKey(), e.getKey().kind, e.getValue().size(), e.getKey().meaning);
        }
        System.out.println("Written: csv/card_readiness_report.csv");
    }

    private static Map<String, List<Finding>> byCard(List<Finding> findings) {
        Map<String, List<Finding>> byCard = new LinkedHashMap<>();
        for (Finding f : findings) byCard.computeIfAbsent(f.cardId(), k -> new ArrayList<>()).add(f);
        return byCard;
    }

    /** A card's status: READY, or the first kind among its findings (DATA, then ENGINE, then PLAY). */
    static String status(List<Finding> fs) {
        return fs.stream().map(f -> f.check().kind).min(Comparator.naturalOrder()).map(Kind::name).orElse("READY");
    }

    private static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
