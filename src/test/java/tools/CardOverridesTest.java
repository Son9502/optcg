package tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import engine.data.ProjectPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Hand-written ability overrides: the format, its checks, and every override in the repo. */
class CardOverridesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String ABILITIES = """
            [{"triggerType":"MAIN","donRequired":0,"isOncePerTurn":false,"costs":[],"condition":null,
              "keyword":null,"effects":[{"type":"DRAW","value":2,"target":{"player":"SELF"}}]}]""";

    private static Path write(Path dir, String file, String json) throws Exception {
        Path p = dir.resolve(file);
        Files.writeString(p, json);
        return p;
    }

    @Test
    void everyOverrideInTheRepo_isValid() throws Exception {
        // Throws, naming the file, if any override is malformed or its abilities don't load
        Map<String, CardOverrides.Override> all = CardOverrides.load(ProjectPaths.overrides());
        all.values().forEach(o -> assertFalse(o.reason().isBlank(), o.cardId()));
    }

    @Test
    void anOverride_replacesTheCompiledAbilities() throws Exception {
        write(dir, "TST-001.json", "{\"card_set_id\":\"TST-001\",\"reason\":\"draws 2, not 1\",\"abilities\":" + ABILITIES + "}");
        Map<String, CardOverrides.Override> overrides = CardOverrides.load(dir);

        ObjectNode card = MAPPER.createObjectNode();
        card.put("card_set_id", "TST-001");
        card.set("abilities", MAPPER.createArrayNode());
        assertTrue(CardOverrides.apply(card, overrides));
        assertEquals("MAIN", card.at("/abilities/0/triggerType").asText());
        assertEquals(2, card.at("/abilities/0/effects/0/value").asInt());

        ObjectNode other = MAPPER.createObjectNode();
        other.put("card_set_id", "TST-002");
        assertFalse(CardOverrides.apply(other, overrides));
    }

    @Test
    void aMalformedOverride_isRefused_namingTheFile() throws Exception {
        assertRefused("TST-001.json", "{\"card_set_id\":\"TST-009\",\"reason\":\"r\",\"abilities\":[]}", "match");
        assertRefused("TST-001.json", "{\"card_set_id\":\"TST-001\",\"abilities\":[]}", "reason");
        assertRefused("TST-001.json", "{\"card_set_id\":\"TST-001\",\"reason\":\"r\",\"card_text\":\"x\",\"abilities\":[]}",
                "card_text");
        assertRefused("TST-001.json", "{\"card_set_id\":\"TST-001\",\"reason\":\"r\",\"abilities\":"
                + ABILITIES.replace("\"MAIN\"", "\"NOT_A_TRIGGER\"") + "}", "don't load");
    }

    @Test
    void noFolder_meansNoOverrides() throws Exception {
        assertTrue(CardOverrides.load(dir.resolve("missing")).isEmpty());
    }

    @TempDir
    Path dir;

    private void assertRefused(String file, String json, String why) throws Exception {
        Path sub = Files.createTempDirectory(dir, "o");
        write(sub, file, json);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> CardOverrides.load(sub));
        assertTrue(e.getMessage().contains(file), e.getMessage());
        assertTrue(e.getMessage().contains(why), e.getMessage());
    }
}
