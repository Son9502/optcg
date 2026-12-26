package tools;

import engine.cards.CardData;
import engine.cards.effects.CardText;
import engine.data.CardDatabase;
import engine.data.ProjectPaths;
import engine.setup.DeckList;
import engine.setup.DeckListReader;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders each card's compiled data as card text ({@link CardText}) and compares it with the
 * card's printed text: the numbers, names, types and attributes each one mentions, when its
 * effects happen, its own keywords, and what it does ({@link CardCategories}, run on both).
 * A difference is a lead, not a verdict: the rendering never matches the printed wording, so
 * the comparison is of facts, and some differences are only wording.
 *
 * <pre>
 *   CardRoundTrip                      every card
 *   CardRoundTrip --card OP01-016      one card (repeatable)
 *   CardRoundTrip --deck decks/preset/red_Ace.json
 *   CardRoundTrip --starters           every card in the preset decks
 *   CardRoundTrip --sample 25 --seed 7 25 cards picked at random, the same 25 for the same seed
 * </pre>
 *
 * Writes {@code csv/card_round_trip.csv} (local, like the other reports: it holds card text)
 * and prints a summary; with 20 cards or fewer, each card's two texts and differences too.
 */
public final class CardRoundTrip {

    private CardRoundTrip() {}

    /** What one card's comparison found. Each set is a fact the printed text has and the data doesn't, or the reverse. */
    public record Result(String cardId, String name, String printed, String rendered,
                         Map<String, Set<String>> missing, Map<String, Set<String>> extra,
                         Set<String> categoriesText, Set<String> categoriesData, double similarity) {

        /** True if every fact matches. */
        public boolean matches() {
            return missing.values().stream().allMatch(Set::isEmpty) && extra.values().stream().allMatch(Set::isEmpty);
        }

        /** "numbers missing: 5000; categories extra: Draw", or empty. */
        public String differences() {
            List<String> parts = new ArrayList<>();
            for (String kind : missing.keySet()) {
                if (!missing.get(kind).isEmpty()) parts.add(kind + " missing: " + String.join(" ", missing.get(kind)));
                if (!extra.get(kind).isEmpty()) parts.add(kind + " extra: " + String.join(" ", extra.get(kind)));
            }
            return String.join("; ", parts);
        }
    }

    // ── Facts ───────────────────────────────────────────────────────────────

    /** The kinds of fact compared, in the order they're reported. */
    static final List<String> KINDS = List.of("numbers", "names", "types", "attributes", "timing", "keywords", "categories");

    private static final int I = Pattern.CASE_INSENSITIVE;
    /** Keyword reminders in parentheses, as {@link CardCategories} drops them. */
    private static final Pattern REMINDER = Pattern.compile("\\([^)]{12,}\\)");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\w])\\d+(?![\\w])");
    private static final Pattern BRACKET = Pattern.compile("\\[([^\\]]+)\\]");
    private static final Pattern BRACE = Pattern.compile("\\{([^}]+)\\}");
    /** A type written another way: "Straw Hat Crew" (quoted), or [Supernovas] type (bracketed, then "type"). */
    private static final Pattern QUOTED = Pattern.compile("(?<!includes )\"([^\"]+)\"");
    private static final Pattern BRACKETED_TYPE = Pattern.compile("\\[([^\\]]+)\\](?= type)", I);
    private static final Pattern ATTRIBUTE = Pattern.compile("\\((Strike|Slash|Special|Wisdom|Ranged)\\)", I);
    /** Bracketed words that are tags, not card names. */
    private static final Pattern TAG = Pattern.compile("on play|when attacking|on block|on k\\.o\\.|activate: ?main|main|counter"
            + "|trigger|on your opponent's attack|end of your turn|end of your opponent's turn|your turn|opponent's turn"
            + "|once per turn|don!! ?x\\d+|blocker|rush|rush: character|rush character|double attack|banish|unblockable"
            + "|cannot attack|when a life card is removed|when k\\.o\\.'d by an effect", I);

    /** Printed text as both texts are compared: quotes and dashes made plain, circled numbers as digits, reminders dropped. */
    static String normalize(String text) {
        if (text == null || text.equalsIgnoreCase("null")) return "";
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch >= '①' && ch <= '⑳') sb.append(ch - '①' + 1); // ① … ⑳
            else if (ch == '’' || ch == '‘') sb.append('\'');
            else if (ch == '−' || ch == '–' || ch == '—') sb.append('-');
            else sb.append(ch);
        }
        return REMINDER.matcher(sb.toString()).replaceAll("");
    }

    /** Every fact of each kind in {@code text}. */
    static Map<String, Set<String>> facts(String text) {
        String t = normalize(text);
        Map<String, Set<String>> facts = new LinkedHashMap<>();
        Set<String> numbers = new TreeSet<>(Comparator.comparingInt(Integer::parseInt));
        Matcher n = NUMBER.matcher(t);
        while (n.find()) numbers.add(String.valueOf(Integer.parseInt(n.group())));
        facts.put("numbers", numbers);
        Set<String> names = new TreeSet<>();
        Matcher b = BRACKET.matcher(t);
        while (b.find()) {
            String name = b.group(1).trim();
            boolean type = t.startsWith(" type", b.end());
            if (!TAG.matcher(name).matches() && !type) names.add(squash(name));
        }
        facts.put("names", names);
        Set<String> types = new TreeSet<>();
        Matcher br = BRACE.matcher(t);
        while (br.find()) types.add(squash(br.group(1)));
        Matcher q = QUOTED.matcher(t);
        while (q.find()) types.add(squash(q.group(1)));
        Matcher bt = BRACKETED_TYPE.matcher(t);
        while (bt.find()) types.add(squash(bt.group(1)));
        facts.put("types", types);
        Set<String> attributes = new TreeSet<>();
        Matcher a = ATTRIBUTE.matcher(t);
        while (a.find()) attributes.add(a.group(1).toLowerCase(Locale.ROOT));
        facts.put("attributes", attributes);
        facts.put("timing", new TreeSet<>(CardCategories.timing(t)));
        facts.put("keywords", new TreeSet<>(CardCategories.keywords(t).stream().map(k -> k.toLowerCase(Locale.ROOT)).toList()));
        facts.put("categories", new TreeSet<>(CardCategories.categories(t).stream().map(c -> c.label).toList()));
        return facts;
    }

    /** Lower case, one space, no space after a full stop before a digit ("Mr. 1" and "Mr.1" are one name). */
    private static String squash(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceAll("\\.\\s+(?=\\d)", ".").trim();
    }

    /** Words in both texts over words in either: 1 for the same words, 0 for none shared. */
    static double similarity(String a, String b) {
        Set<String> x = words(a), y = words(b);
        if (x.isEmpty() && y.isEmpty()) return 1.0;
        Set<String> both = new TreeSet<>(x);
        both.retainAll(y);
        Set<String> either = new TreeSet<>(x);
        either.addAll(y);
        return (double) both.size() / either.size();
    }

    private static Set<String> words(String text) {
        Set<String> out = new TreeSet<>();
        for (String w : normalize(text).toLowerCase(Locale.ROOT).split("[^a-z0-9!]+")) if (!w.isBlank()) out.add(w);
        return out;
    }

    // ── One card ────────────────────────────────────────────────────────────

    /** Renders the card's data and compares it with its printed text. */
    public static Result compare(CardData card) {
        String printed = normalize(card.description()).trim();
        String rendered = String.join("\n", CardText.abilities(card));
        Map<String, Set<String>> want = facts(printed);
        Map<String, Set<String>> got = facts(rendered);
        Map<String, Set<String>> missing = new LinkedHashMap<>();
        Map<String, Set<String>> extra = new LinkedHashMap<>();
        for (String kind : KINDS) {
            Set<String> m = new LinkedHashSet<>(want.get(kind));
            m.removeAll(got.get(kind));
            Set<String> e = new LinkedHashSet<>(got.get(kind));
            e.removeAll(want.get(kind));
            missing.put(kind, m);
            extra.put(kind, e);
        }
        return new Result(card.getId(), card.name(), printed, rendered, missing, extra,
                want.get("categories"), got.get("categories"), similarity(printed, rendered));
    }

    // ── Choosing cards ──────────────────────────────────────────────────────

    /** {@code n} cards picked at random with {@code seed}: the same cards for the same seed and data. */
    static List<CardData> sample(List<CardData> cards, int n, long seed) {
        List<CardData> sorted = new ArrayList<>(cards);
        sorted.sort(Comparator.comparing(CardData::getId));
        Collections.shuffle(sorted, new Random(seed));
        List<CardData> picked = new ArrayList<>(sorted.subList(0, Math.min(n, sorted.size())));
        picked.sort(Comparator.comparing(CardData::getId));
        return picked;
    }

    public static void main(String[] args) throws IOException {
        Set<String> only = new LinkedHashSet<>();
        int sample = 0;
        long seed = 1;
        for (int i = 0; i < args.length; i++) {
            String next = i + 1 < args.length ? args[i + 1] : null;
            switch (args[i]) {
                case "--card" -> { if (next != null) only.add(next); }
                case "--deck" -> { if (next != null) only.addAll(CardReadinessReport.deckIds(Path.of(next))); }
                case "--starters" -> {
                    for (DeckList d : DeckListReader.readAll(ProjectPaths.presetDecks())) {
                        only.add(d.leaderId());
                        only.addAll(d.cards().keySet());
                    }
                }
                case "--sample" -> { if (next != null) sample = Integer.parseInt(next); }
                case "--seed" -> { if (next != null) seed = Long.parseLong(next); }
                default -> { }
            }
        }

        PrintStream realOut = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        CardDatabase db;
        try {
            db = new CardDatabase();
        } finally {
            System.setOut(realOut);
        }
        Map<String, CardData> byId = new TreeMap<>();
        for (CardData c : db.getAllCards()) if (only.isEmpty() || only.contains(c.getId())) byId.putIfAbsent(c.getId(), c);
        List<CardData> cards = new ArrayList<>(byId.values());
        if (sample > 0) cards = sample(cards, sample, seed);
        if (cards.isEmpty()) {
            System.out.println("No cards to compare. Is the card data compiled? See README, \"Card data\".");
            return;
        }

        Set<String> overridden = CardOverrides.ids(ProjectPaths.overrides());
        List<Result> results = cards.stream().map(CardRoundTrip::compare).toList();
        File out = ProjectPaths.csv().resolve("card_round_trip.csv").toFile();
        writeCsv(results, byId, overridden, out);
        if (results.size() <= 20) for (Result r : results) print(r);
        printSummary(results);
        System.out.println("Wrote " + out);
    }

    private static void print(Result r) {
        System.out.println("== " + r.cardId() + " " + r.name() + "  (similarity " + String.format(Locale.ROOT, "%.2f", r.similarity()) + ")");
        System.out.println("  printed:  " + r.printed().replace("\n", "\n            "));
        System.out.println("  data:     " + r.rendered().replace("\n", "\n            "));
        System.out.println("  " + (r.matches() ? "MATCH" : r.differences()));
    }

    private static void printSummary(List<Result> results) {
        long match = results.stream().filter(Result::matches).count();
        System.out.println();
        System.out.println("Round trip: " + results.size() + " cards, " + match + " match, " + (results.size() - match) + " differ");
        Map<String, Integer> byKind = new LinkedHashMap<>();
        for (String kind : KINDS) {
            for (String side : List.of("missing", "extra")) {
                int n = 0;
                for (Result r : results) if (!(side.equals("missing") ? r.missing() : r.extra()).get(kind).isEmpty()) n++;
                if (n > 0) byKind.put(kind + " " + side, n);
            }
        }
        byKind.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(e -> System.out.printf("  %-22s %d cards%n", e.getKey(), e.getValue()));
    }

    private static void writeCsv(List<Result> results, Map<String, CardData> byId, Set<String> overridden, File out)
            throws IOException {
        out.getParentFile().mkdirs();
        try (PrintWriter w = new PrintWriter(out, java.nio.charset.StandardCharsets.UTF_8)) {
            w.println("card_id,name,card_type,overridden,verdict,similarity,differences,categories_text,categories_data,"
                    + "printed_text,data_text");
            for (Result r : results) {
                CardData c = byId.get(r.cardId());
                w.println(String.join(",", csv(r.cardId()), csv(r.name()),
                        csv(c == null || c.cardType() == null ? "" : c.cardType().name()),
                        overridden.contains(r.cardId()) ? "yes" : "no",
                        r.matches() ? "MATCH" : "DIFFERS",
                        String.format(Locale.ROOT, "%.2f", r.similarity()),
                        csv(r.differences()),
                        csv(String.join("|", r.categoriesText())), csv(String.join("|", r.categoriesData())),
                        csv(r.printed()), csv(r.rendered())));
            }
        }
    }

    private static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
