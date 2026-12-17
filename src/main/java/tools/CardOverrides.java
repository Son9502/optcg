package tools;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import engine.cards.abilities.AbilityData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Hand-written ability data for cards the compiler gets wrong (the audit's per-card fixes).
 *
 * <p>One file per card, named by its ID ({@code ST21-017.json}), in
 * {@link engine.data.ProjectPaths#overrides()}:
 *
 * <pre>
 * {
 *   "card_set_id": "ST21-017",
 *   "reason": "why the compiled abilities are wrong, in our own words",
 *   "abilities": [ ... ]
 * }
 * </pre>
 *
 * {@code abilities} has the shape of a compiled card's {@code abilities} (copy them from
 * the compiled entry and edit). It replaces all of the card's compiled abilities, in every
 * entry with that ID. The file holds no card text. {@link #load} checks each file: the ID
 * matches the file name, there's a reason, and the abilities load as {@link AbilityData}.
 */
public final class CardOverrides {

    private CardOverrides() {}

    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** The fields an override may have. Anything else (such as card text) is refused. */
    private static final Set<String> FIELDS = Set.of("card_set_id", "reason", "abilities");

    /** One card's override. */
    public record Override(String cardId, String reason, ArrayNode abilities) {}

    /**
     * Every override in {@code dir}, by card ID; none if the folder doesn't exist.
     *
     * @throws IllegalArgumentException naming the file, if one isn't a valid override
     */
    public static Map<String, Override> load(Path dir) throws IOException {
        Map<String, Override> out = new TreeMap<>();
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                Override o = read(file);
                out.put(o.cardId(), o);
            }
        }
        return out;
    }

    /** The IDs of the cards with an override in {@code dir}. */
    public static Set<String> ids(Path dir) throws IOException {
        return load(dir).keySet();
    }

    static Override read(Path file) throws IOException {
        String name = file.getFileName().toString();
        JsonNode root = MAPPER.readTree(file.toFile());
        if (!root.isObject()) throw invalid(name, "not a JSON object");
        root.fieldNames().forEachRemaining(f -> {
            if (!FIELDS.contains(f)) throw invalid(name, "unexpected field \"" + f + "\" (no card text here)");
        });
        String id = root.path("card_set_id").asText("");
        if (!name.equals(id + ".json")) throw invalid(name, "card_set_id \"" + id + "\" doesn't match the file name");
        if (root.path("reason").asText("").isBlank()) throw invalid(name, "no reason");
        if (!root.path("abilities").isArray()) throw invalid(name, "abilities must be an array");
        try {
            MAPPER.convertValue(root.get("abilities"), new TypeReference<List<AbilityData>>() {});
        } catch (IllegalArgumentException e) {
            throw invalid(name, "abilities don't load: " + e.getMessage().split("\n")[0]);
        }
        return new Override(id, root.get("reason").asText(), (ArrayNode) root.get("abilities"));
    }

    private static IllegalArgumentException invalid(String file, String why) {
        return new IllegalArgumentException("Override " + file + ": " + why);
    }

    /**
     * Starts an override: writes {@code <ID>.json} with the card's compiled abilities and an
     * empty reason, to edit. It doesn't load until the reason is filled in, so it can't be
     * committed half-done (the test checking every override fails).
     *
     * <pre>mvn exec:java -Dexec.mainClass="tools.CardOverrides" -Dexec.args="ST21-017"</pre>
     */
    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.out.println("Usage: CardOverrides <card ID>, e.g. ST21-017");
            return;
        }
        String id = args[0];
        Path file = engine.data.ProjectPaths.overrides().resolve(id + ".json");
        if (Files.exists(file)) {
            System.out.println(file + " already exists; edit it there.");
            return;
        }
        JsonNode abilities = compiledAbilities(engine.data.ProjectPaths.compiledData(), id);
        if (abilities == null) {
            System.out.println("No compiled card " + id + ". Is the card data compiled? See README, \"Card data\".");
            return;
        }
        ObjectNode out = MAPPER.createObjectNode();
        out.put("card_set_id", id);
        out.put("reason", "");
        out.set("abilities", abilities);
        Files.createDirectories(file.getParent());
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), out);
        System.out.println("Wrote " + file + ". Fill in \"reason\", edit \"abilities\", then run CardCompiler.");
    }

    /** The abilities of the first compiled entry with this ID, or null. */
    static JsonNode compiledAbilities(Path compiledDir, String id) throws IOException {
        if (!Files.isDirectory(compiledDir)) return null;
        try (Stream<Path> files = Files.walk(compiledDir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonNode root = MAPPER.readTree(f.toFile());
                if (!root.isArray()) continue;
                for (JsonNode card : root)
                    if (id.equals(card.path("card_set_id").asText())) return card.path("abilities");
            }
        }
        return null;
    }

    /** Puts the override's abilities on a compiled card, if it has one. @return whether it did */
    public static boolean apply(ObjectNode card, Map<String, Override> overrides) {
        Override o = overrides.get(card.path("card_set_id").asText());
        if (o == null) return false;
        card.set("abilities", o.abilities().deepCopy());
        return true;
    }
}
