package tools;

import engine.data.ProjectPaths;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.File;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles raw scraped JSON into clean, engine-ready compiled JSON.
 *
 * For each card it:
 * - Keeps: card_set_id, set_id, card_name, card_text, set_name, rarity,
 * card_type, attribute, card_color, card_cost, card_power,
 * life, counter_amount, market_price
 * - Removes: date_scraped, card_image, card_image_id, inventory_price,
 * sub_types
 * - Adds: abilities[] — structured ability list from Parser
 * - Deduplicates by card_set_id, keeping the entry with the lowest market_price
 * (base version, not the SP/Parallel)
 *
 * Usage: run main() once after CardScraper to populate compiled/data/.
 */
public class CardCompiler {

    private static final String RAW_DIR = ProjectPaths.rawData() + "/";
    private static final String COMPILED_DIR = ProjectPaths.compiledData() + "/";
    private static final String[] CATEGORIES = { "sets", "decks", "promos" };

    private static final Set<String> KEEP_FIELDS = Set.of(
            "card_set_id", // kept as database primary key (not displayed in-game)
            "card_name", "card_text", "card_color", "card_type",
            "life", "card_cost", "card_power",
            "sub_types", "counter_amount", "attribute",
            "card_image_id", "card_image");

    public static void main(String[] args) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        int totalCards = 0;
        int totalFiles = 0;

        // Accumulated across all categories for the checklist; first-seen card_set_id
        // wins.
        Map<String, ObjectNode> allCards = new LinkedHashMap<>();

        // Hand-written abilities for cards the compiler gets wrong; they replace the parsed ones
        Map<String, CardOverrides.Override> overrides = CardOverrides.load(ProjectPaths.overrides());
        Set<String> overridden = new TreeSet<>();

        // First pass: each card's numeric stats, to repair entries whose fields shifted
        for (String category : CATEGORIES) {
            File[] files = Path.of(RAW_DIR, category).toFile().listFiles((d, n) -> n.endsWith(".json"));
            if (files == null) continue;
            for (File file : files) {
                JsonNode root = mapper.readTree(file);
                if (root.isArray()) root.forEach(CardCompiler::learnStats);
            }
        }

        for (String category : CATEGORIES) {
            File rawDir = Path.of(RAW_DIR, category).toFile();
            File compiledDir = Path.of(COMPILED_DIR, category).toFile();
            compiledDir.mkdirs();

            File[] files = rawDir.listFiles((d, n) -> n.endsWith(".json"));
            if (files == null || files.length == 0) {
                System.out.println("[" + category + "] No files found, skipping.");
                continue;
            }

            for (File file : files) {
                JsonNode root = mapper.readTree(file);
                if (!root.isArray()) {
                    System.out.println("Skipping non-array file: " + file.getName());
                    continue;
                }

                // Deduplicate by card_set_id (keep lowest market_price = base version)
                Map<String, ObjectNode> deduped = new LinkedHashMap<>();
                for (JsonNode node : root) {
                    String id = node.path("card_set_id").textValue();
                    if (id == null || id.isBlank())
                        continue;

                    ObjectNode compiled = buildCompiledCard(mapper, node);
                    if (CardOverrides.apply(compiled, overrides)) overridden.add(id);
                    if (!deduped.containsKey(id)) {
                        deduped.put(id, compiled);
                    } else {
                        // Keep base version (lower market_price)
                        double existing = deduped.get(id).path("market_price").asDouble(Double.MAX_VALUE);
                        double incoming = compiled.path("market_price").asDouble(Double.MAX_VALUE);
                        if (incoming < existing) {
                            deduped.put(id, compiled);
                        }
                    }
                }

                // Accumulate into cross-category map (first-seen card_set_id wins).
                deduped.forEach(allCards::putIfAbsent);

                // Sort by card_set_id
                List<ObjectNode> sorted = new ArrayList<>(deduped.values());
                sorted.sort(Comparator.comparing(n -> n.path("card_set_id").asText()));

                ArrayNode output = mapper.createArrayNode();
                sorted.forEach(output::add);

                File outFile = new File(compiledDir, file.getName());
                mapper.writerWithDefaultPrettyPrinter().writeValue(outFile, output);
                System.out.printf("[%s] %s -> %d cards%n", category, file.getName(), sorted.size());
                totalCards += sorted.size();
                totalFiles++;
            }
        }

        System.out.printf("%nDone. %d files, %d total cards written to %s%n",
                totalFiles, totalCards, COMPILED_DIR);
        System.out.printf("Overrides: %d cards use hand-written abilities%n", overridden.size());
        for (String id : overrides.keySet())
            if (!overridden.contains(id))
                System.out.println("WARNING: override " + id + ".json names no card in the data");

        CardChecklistCsvGenerator.generate(allCards.values());
    }

    /**
     * Builds a compiled card ObjectNode from a raw API node.
     * Keeps only engine-relevant fields and appends a parsed abilities array
     * in AbilityData-format JSON (typed enum names, not raw strings).
     */
    static ObjectNode buildCompiledCard(ObjectMapper mapper, JsonNode raw) {
        ObjectNode out = mapper.createObjectNode();

        for (String field : KEEP_FIELDS) {
            JsonNode value = raw.get(field);
            if (value != null && !value.isNull()) {
                out.set(field, value);
            } else {
                out.putNull(field);
            }
        }

        fixStats(out);

        String cardText = raw.path("card_text").textValue();
        List<ParsedAbility> parsed = Parser.parse(cardText);
        ArrayNode abilitiesNode = mapper.createArrayNode();
        for (ParsedAbility pa : parsed) {
            ObjectNode node = toAbilityJson(mapper, pa);
            if (node != null)
                abilitiesNode.add(node);
        }
        out.set("abilities", abilitiesNode);

        return out;
    }

    /** {@code text} as an {@code Attribute} name ("slash" → "Slash"), or null if it isn't one. */
    static String attribute(String text) {
        if (text == null) return null;
        for (engine.cards.types.Attribute a : engine.cards.types.Attribute.values())
            if (a.name().equalsIgnoreCase(text.trim())) return a.name();
        return null;
    }

    // ── Card stats ───────────────────────────────────────────────────────────

    private static final Pattern NUMBER = Pattern.compile("-?\\d+");
    private static final List<String> STATS = List.of("card_cost", "card_power", "life", "counter_amount");

    /** Each card ID's stats from an entry where they're numbers, for entries where they aren't. */
    private static final Map<String, Map<String, String>> KNOWN_STATS = new java.util.HashMap<>();

    private static boolean isNumber(JsonNode v) {
        return v != null && (v.isNumber() || (v.isTextual() && NUMBER.matcher(v.asText().trim()).matches()));
    }

    /** Reads every raw entry's numeric stats, so {@link #fixStats} can fill a shifted entry from another. */
    static void learnStats(JsonNode raw) {
        String id = raw.path("card_set_id").textValue();
        if (id == null) return;
        for (String f : STATS)
            if (isNumber(raw.get(f)))
                KNOWN_STATS.computeIfAbsent(id, k -> new java.util.HashMap<>()).putIfAbsent(f, raw.get(f).asText().trim());
    }

    /**
     * Repairs the scraped stats and attribute (audit C13) so the entry loads. "NULL" means none. In some
     * entries the fields shifted: the power or cost holds the card's types and the types hold
     * the counter. The types and counter go back to their fields, and the power or cost comes
     * from another entry with the same ID, or is left empty.
     */
    static void fixStats(ObjectNode out) {
        String id = out.path("card_set_id").asText();
        JsonNode name = out.get("card_name");
        if (name != null && name.isTextual()) out.put("card_name", baseName(name.asText()));
        // One attribute: "NULL" or "?" is none, and of two ("Slash Special") the first is kept,
        // since a card holds one. A value that isn't an Attribute stops the card loading.
        JsonNode attr = out.get("attribute");
        if (attr != null && !attr.isNull()) {
            String kept = null;
            for (String part : attr.asText().split("[\\s/]+"))
                if (kept == null) kept = attribute(part);
            if (kept != null) out.put("attribute", kept);
            else out.putNull("attribute");
        }
        for (String f : STATS) {
            JsonNode v = out.get(f);
            if (v == null || v.isNull() || isNumber(v)) continue;
            String text = v.asText().trim();
            if (!text.isEmpty() && !text.equalsIgnoreCase("null")) {
                JsonNode types = out.get("sub_types");
                if (types == null || types.isNull() || isNumber(types)) {
                    if (isNumber(types)) out.put("counter_amount", Integer.parseInt(types.asText().trim()));
                    out.put("sub_types", text);
                }
            }
            String known = KNOWN_STATS.getOrDefault(id, Map.of()).get(f);
            if (known != null) out.put(f, known);
            else out.putNull(f);
        }
    }

    /** Words that mark a bracket as a printing's label (a promo, a foil, an event), not part of the name. */
    private static final java.util.regex.Pattern PRINTING_LABEL = java.util.regex.Pattern.compile(
            "\\b(?:Reprint|SPR?|Foil|Art|Parallel|Pack|Collection|Set|Judge|Version|Anniversary|Tournament"
            + "|Championship|Cup|Deck|Event|Promo|Manga|Film|Leader|Topper|TR|Edition|Binder|Campaign|Season"
            + "|Regionals?|Magazine|Playmat|Sealed|Battle|Gift|Release|Fest|Treasure|Box|Prize|Celebration"
            + "|Bundle|Kit|Store|Standard|Exclusive|Serial|Premium|Super|Special|Illustration|Alt|Golden|Gold"
            + "|Signature|Winner|Participation|Finalist|Top|Stamp|Stamped|Pre-Release|Prerelease|Launch|Demo"
            + "|Starter|Booster|Ultra|Double|Heroine|Wanted|Limited|Official|Textured|Full|Jolly|Red|Blue"
            + "|Green|Yellow|Purple|Black|Vol\\.?|PSA|CS|Arc|ONE PIECE|ST\\d+|OP\\d+|EB\\d+|PRB\\d+)\\b"
            + "|^[A-Z]+\\d*-\\d+$|^\\d{3,4}$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern ID_TAIL =
            java.util.regex.Pattern.compile("\\s+-\\s+(?:[A-Z]+\\d*-\\d+\\b.*|\\(.*)$");
    private static final java.util.regex.Pattern LAST_BRACKET =
            java.util.regex.Pattern.compile("\\s*(\\[[^\\]]*\\]|\\((?:[^()]|\\([^()]*\\))*\\))$");

    /**
     * A card's name without its printing's label: "Nami (001)", "Nami (Alternate Art)",
     * "Nami - OP01-016 (Reprint)" and "Nami [Serial Number]" are all "Nami". A bracket that is part
     * of the name ("Mr.3 (Galdino)") stays, with a space before it. Every printing of a card then
     * has the same name, so a name in an effect or condition matches all of them.
     */
    static String baseName(String name) {
        String n = ID_TAIL.matcher(name.trim()).replaceFirst("");
        while (true) {
            java.util.regex.Matcher m = LAST_BRACKET.matcher(n);
            if (!m.find()) break;
            String bracket = m.group(1);
            String inner = bracket.substring(1, bracket.length() - 1).trim();
            if (!bracket.startsWith("[") && !PRINTING_LABEL.matcher(inner).find()) break;
            n = n.substring(0, m.start()).stripTrailing();
        }
        return n.replaceAll("(?<=\\S)\\(", " (");
    }

    // ── ParsedAbility → AbilityData-format JSON ───────────────────────────────

    /**
     * Converts a ParsedAbility to an ObjectNode whose field names match the
     * 
     * @JsonProperty annotations on AbilityData. Returns null for unknown triggers
     *               so the caller can skip them.
     */
    private static ObjectNode toAbilityJson(ObjectMapper mapper, ParsedAbility pa) {
        String triggerName = mapTrigger(pa.trigger());
        if (triggerName == null)
            return null;
        String effectText = pa.effect();
        ReplacementClause.Replacement replacement = null;
        if ("PASSIVE".equals(triggerName)) {
            // "When this Character is K.O.'d by your opponent's effect, …": an event, not always-on
            EventClause.Event event = EventClause.read(effectText);
            // "If … would be K.O.'d, you may … instead": a replacement, offered before the removal
            replacement = event == null ? ReplacementClause.read(effectText) : null;
            if (event != null) {
                triggerName = event.trigger();
                effectText = event.rest();
            } else if (replacement != null) {
                triggerName = replacement.trigger();
            }
        }

        ObjectNode node = mapper.createObjectNode();
        node.put("triggerType", triggerName);
        node.put("donRequired", parseDonRequired(pa.condition()));
        node.put("isOncePerTurn", isOncePerTurn(pa.condition()));

        ArrayNode costArray = replacement != null ? replacement.costs() : CostClause.parse(mapper, pa.cost());
        node.set("costs", costArray);

        String conditionName = mapCondition(pa.condition());
        // A replacement's "If …" is its event, not a condition; only a turn condition stays
        if (replacement != null && !"YOUR_TURN".equals(conditionName) && !"OPPONENTS_TURN".equals(conditionName))
            conditionName = null;
        if (conditionName != null)
            node.put("condition", conditionName);
        else
            node.putNull("condition");

        if ("KEYWORD".equals(triggerName)) {
            String kwName = mapKeyword(pa.effect());
            if (kwName != null)
                node.put("keyword", kwName);
            else
                node.putNull("keyword");
        } else {
            node.putNull("keyword");
        }

        ArrayNode effectsNode = mapper.createArrayNode();
        if (replacement != null) {
            effectsNode.add(replacement.effect());
        } else if (!"KEYWORD".equals(triggerName)) {
            if (effectText != null && !effectText.isBlank()) {
                for (ParsedEffect pe : EffectParser.parse(effectText)) {
                    ObjectNode effectNode = toEffectJson(mapper, pe);
                    if (effectNode != null)
                        effectsNode.add(effectNode);
                }
                SearchClause.patch(effectText, effectsNode, mapper);
                ConditionClause.patch(effectText, effectsNode);
                KeywordClause.patch(effectText, effectsNode);
                PowerClause.patch(effectText, effectsNode);
                TargetClause.patch(effectText, effectsNode);
                CountBoundClause.patch(effectText, effectsNode);
                OtherThanClause.patch(effectText, effectsNode);
                PowerSignClause.patch(effectText, effectsNode);
                PlayThisClause.patch(effectText, effectsNode, mapper);
                GiveDonClause.patch(effectText, effectsNode, mapper);
                if ("PASSIVE".equals(triggerName))
                    PassiveClause.patch(effectText, effectsNode, mapper);
                BasePowerClause.patch(effectText, effectsNode, mapper);
                RestrictionClause.patch(effectText, effectsNode, mapper);
                // "Select … If the selected Character attacks …": the parser read "if" as a count condition
                if (RestrictionClause.selectsUnblockable(effectText))
                    node.putNull("condition");
            }
        }
        node.set("effects", effectsNode);
        if (activatesMain(pa.effect())) {
            // "[Trigger] Activate this card's [Main] effect": the parser read "activate" as setting DON!! active
            ArrayNode only = mapper.createArrayNode();
            ObjectNode e = mapper.createObjectNode();
            e.put("type", "ACTIVATE_MAIN");
            e.put("value", 0);
            e.putNull("target");
            only.add(e);
            node.set("effects", only);
        }
        return node;
    }

    private static final Pattern ACTIVATE_MAIN = Pattern.compile(
            "^\\s*activate this card's \\[Main\\] effect\\.?", Pattern.CASE_INSENSITIVE);

    /** Whether an ability's whole effect is "Activate this card's [Main] effect" (printing notes after it are ignored). */
    static boolean activatesMain(String effectText) {
        return effectText != null && ACTIVATE_MAIN.matcher(effectText).find();
    }

    /**
     * Converts a ParsedEffect to an ObjectNode whose field names match the
     * {@code @JsonProperty} annotations on {@link engine.cards.effects.EffectData}.
     * Returns null if the effect type is null (unrecognised verb) so the caller
     * can skip it without adding a broken entry to the JSON.
     *
     * <p>
     * Output shape:
     * 
     * <pre>
     * {
     *   "type"      : "DRAW",
     *   "value"     : 2,
     *   "target"    : { "player":"SELF", "zone":null, "cardType":null,
     *                   "max":0, "maxCost":0, "minCost":0, "maxPower":0, "minPower":0 },
     *   "condition" : null,
     *   "duration"  : null
     * }
     * </pre>
     * 
     * {@code target} is null when no targeting information is present.
     *
     * @param mapper Jackson mapper used to create ObjectNode instances
     * @param pe     the intermediate ParsedEffect produced by {@link EffectParser}
     * @return compiled ObjectNode matching EffectData, or null if effectType is
     *         null
     */
    private static ObjectNode toEffectJson(ObjectMapper mapper, ParsedEffect pe) {
        if (pe.effectType() == null)
            return null;

        ObjectNode node = mapper.createObjectNode();
        node.put("type", pe.effectType());
        node.put("value", pe.value());

        ObjectNode targetNode = buildTargetNode(mapper, pe);
        if (targetNode != null)
            node.set("target", targetNode);
        else
            node.putNull("target");

        if (pe.condition() != null)
            node.put("condition", pe.condition());
        else
            node.putNull("condition");

        if (pe.conditionSubtype() != null)
            node.put("subtype", pe.conditionSubtype());
        else
            node.putNull("subtype");

        if (pe.duration() != null)
            node.put("duration", pe.duration());
        else
            node.putNull("duration");

        return node;
    }

    /**
     * Builds the nested {@code "target"} ObjectNode from the flat targeting fields
     * of a {@link ParsedEffect}. Field names match the record components of
     * {@link engine.cards.effects.Target} so Jackson can deserialise them directly.
     *
     * <p>
     * Returns null when all targeting fields are absent (null / zero), which
     * signals to the caller that {@code "target": null} should be written instead
     * of an empty object.
     *
     * @param mapper Jackson mapper used to create the ObjectNode
     * @param pe     source ParsedEffect whose target fields are extracted
     * @return populated target ObjectNode, or null if no targeting data is present
     */
    private static ObjectNode buildTargetNode(ObjectMapper mapper, ParsedEffect pe) {
        String player = pe.targetPlayer();
        String zone = mapZone(pe.targetZone());
        String cardType = mapParsedCardType(pe.targetCardType());
        int max = pe.max();
        int maxCost = pe.maxCost();
        int minCost = pe.minCost();
        int maxPower = pe.maxPower();
        int minPower = pe.minPower();
        String subtype = pe.targetSubtype();
        String nameFilter = pe.nameFilter();
        String attribute = pe.targetAttribute();

        boolean hasData = player != null || zone != null || cardType != null
                || max != 0 || maxCost != 0 || minCost != 0 || maxPower != 0 || minPower != 0
                || subtype != null || nameFilter != null || attribute != null;
        if (!hasData)
            return null;

        ObjectNode n = mapper.createObjectNode();
        if (player != null)
            n.put("player", player);
        else
            n.putNull("player");
        if (zone != null)
            n.put("zone", zone);
        else
            n.putNull("zone");
        if (cardType != null)
            n.put("cardType", cardType);
        else
            n.putNull("cardType");
        if (subtype != null)
            n.put("subtype", subtype);
        else
            n.putNull("subtype");
        if (nameFilter != null)
            n.put("nameFilter", nameFilter);
        else
            n.putNull("nameFilter");
        // Only a real attribute: the parser also picks up other parentheses ("(Note: …)"), and
        // a value that isn't an Attribute stops the whole card from loading
        String knownAttribute = attribute(attribute);
        if (knownAttribute != null)
            n.put("attribute", knownAttribute);
        else
            n.putNull("attribute");
        n.put("max", max);
        n.put("maxCost", maxCost);
        n.put("minCost", minCost);
        n.put("maxPower", maxPower);
        n.put("minPower", minPower);
        return n;
    }

    /**
     * Maps a raw lexer zone string (as stored in {@link ParsedEffect#targetZone()})
     * to the corresponding {@link engine.zones.ZoneType} enum name used in JSON.
     *
     * @param raw lexer zone token value (e.g. {@code "hand"}, {@code "don!! deck"})
     * @return ZoneType enum name (e.g. {@code "HAND"}), or null if unrecognised
     */
    private static String mapZone(String raw) {
        if (raw == null)
            return null;
        return switch (raw.toLowerCase()) {
            case "hand" -> "HAND";
            case "deck" -> "DECK";
            case "don!! deck", "don!!" -> "DON_DECK";
            case "life", "life area", "life cards" -> "LIFE";
            case "field" -> "CHARACTER";
            case "trash" -> "TRASH";
            default -> null;
        };
    }

    /**
     * Maps a {@link ParsedEffect#targetCardType()} string to the corresponding
     * {@link engine.cards.types.CardType} enum name used in JSON.
     * Returns null for compound or generic types that have no single CardType
     * equivalent (e.g. {@code "LEADER_OR_CHARACTER"}, {@code "CARD"}).
     *
     * @param raw ParsedEffect card-type string (e.g. {@code "CHARACTER"},
     *            {@code "DON_CARD"})
     * @return CardType enum name, or null if no direct mapping exists
     */
    private static String mapParsedCardType(String raw) {
        if (raw == null)
            return null;
        return switch (raw) {
            case "CHARACTER" -> "CHARACTER";
            case "LEADER" -> "LEADER";
            case "EVENT" -> "EVENT";
            case "DON_CARD" -> "DON";
            case "LEADER_OR_CHARACTER" -> "LEADER_OR_CHARACTER";
            case "RESTED_DON" -> "RESTED_DON";
            case "ACTIVE_DON" -> "ACTIVE_DON";
            case "CARD" -> null; // generic — no single CardType
            default -> null;
        };
    }

    private static String mapTrigger(String trigger) {
        if (trigger == null)
            return null;
        return switch (trigger.trim()) {
            case "On Play" -> "ON_PLAY";
            case "When Attacking" -> "WHEN_ATTACKING";
            case "Activate:Main", "Activate: Main" -> "ACTIVATED_MAIN";
            case "Main" -> "MAIN";
            case "Counter" -> "COUNTER";
            case "Trigger" -> "TRIGGER";
            case "Keyword" -> "KEYWORD";
            case "End of Turn", "End of Your Turn" -> "END_OF_YOUR_TURN";
            case "End of Opponent's Turn",
                    "End of Your Opponent's Turn" ->
                "END_OF_OPPONENTS_TURN";
            case "On Your Opponent's Attack" -> "OPPONENTS_ATTACK";
            case "Passive" -> "PASSIVE";
            case "On K.O." -> "ON_KO";
            case "On Block" -> "ON_BLOCK";
            default -> null;
        };
    }

    private static String mapKeyword(String effect) {
        if (effect == null)
            return null;
        return switch (effect.trim()) {
            case "Rush" -> "RUSH";
            case "Blocker" -> "BLOCKER";
            case "Double Attack" -> "DOUBLE_ATTACK";
            case "Banish" -> "BANISH";
            case "Trigger" -> "TRIGGER";
            case "Unblockable" -> "UNBLOCKABLE";
            case "Rush: Character", "Rush:Character" -> "RUSH_CHARACTER";
            default -> null;
        };
    }

    private static String mapCondition(String condition) {
        if (condition == null || condition.isBlank())
            return null;
        String c = condition.trim();
        if (c.contains("Your Turn") && !c.contains("Opponent"))
            return "YOUR_TURN";
        if (c.contains("Opponent's Turn"))
            return "OPPONENTS_TURN";
        if (c.contains("Life"))
            return "IF_LIFE_COUNT";
        if (c.contains("hand") || c.contains("Hand"))
            return "IF_HAND_COUNT";
        if (c.contains("Character") && !c.contains("Leader"))
            return "IF_CHARACTER_COUNT";
        if (c.contains("rested") || c.contains("Rested"))
            return "IF_RESTED";
        if (c.contains("Leader") && c.contains("type"))
            return "IF_LEADER_TYPE";
        return null;
    }

    private static boolean isOncePerTurn(String condition) {
        return condition != null && condition.contains("Once Per Turn");
    }

    private static final Pattern DON_REQUIRED_PATTERN = Pattern.compile("DON!!\\s*x\\s*(\\d+)",
            Pattern.CASE_INSENSITIVE);

    private static int parseDonRequired(String condition) {
        if (condition == null)
            return 0;
        Matcher m = DON_REQUIRED_PATTERN.matcher(condition);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

}
