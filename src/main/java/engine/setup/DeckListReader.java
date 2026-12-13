package engine.setup;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Reads {@link DeckList}s from JSON files. It checks the file's shape only (a name,
 * a Leader ID, positive copy counts); whether the deck is legal to play is a
 * separate check (DeckValidator, #55).
 */
public final class DeckListReader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private DeckListReader() {}

    /**
     * @throws IllegalArgumentException if the file isn't a deck list, naming the file and the problem
     * @throws UncheckedIOException     if the file can't be read
     */
    public static DeckList read(Path file) {
        JsonNode root;
        try {
            root = MAPPER.readTree(file.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read deck list " + file, e);
        }
        String where = file.getFileName().toString();
        String name = text(root, "name", where);
        String leader = text(root, "leaderId", where);
        JsonNode cards = root.get("cards");
        if (cards == null || !cards.isObject())
            throw new IllegalArgumentException(where + ": \"cards\" must be an object of card ID → copies");
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = cards.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            if (!e.getValue().canConvertToInt() || e.getValue().asInt() < 1)
                throw new IllegalArgumentException(where + ": " + e.getKey() + " needs a whole number of copies, 1 or more");
            counts.put(e.getKey().trim(), e.getValue().asInt());
        }
        return new DeckList(name, leader, counts);
    }

    /** Every {@code .json} deck list in {@code folder}, by file name; empty if the folder doesn't exist. */
    public static List<DeckList> readAll(Path folder) {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            List<DeckList> decks = new ArrayList<>();
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) decks.add(read(f));
            return decks;
        } catch (IOException e) {
            throw new UncheckedIOException("Can't list deck lists in " + folder, e);
        }
    }

    private static String text(JsonNode root, String field, String where) {
        JsonNode node = root.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank())
            throw new IllegalArgumentException(where + ": \"" + field + "\" is missing");
        return node.asText().trim();
    }
}
