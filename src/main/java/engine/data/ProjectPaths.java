package engine.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Where the project's data folders are, wherever a program is started from.
 *
 * <p>The tools and {@link CardDatabase} used to open paths like {@code "csv/…"} and
 * {@code "src/main/resources/compiled/data/"} relative to the current folder. Started
 * from any other folder (an editor whose workspace is the folder above the project,
 * for example), they wrote a second set of output there and read whatever card data
 * happened to be there, without saying so. Every path now starts from the project
 * root, found by walking up from the current folder to this project's
 * {@code pom.xml}. If there is none, it fails with a message instead of guessing.
 *
 * <p>This serves the tools and development runs. The released jar has no project
 * folder; it reads card data from a data folder instead (#40).
 */
public final class ProjectPaths {

    /** The artifactId in this project's pom.xml, so another project's pom above it isn't mistaken for it. */
    static final String ARTIFACT_ID_TAG = "<artifactId>tcg-engine</artifactId>";

    private ProjectPaths() {}

    /**
     * The project root: the nearest folder, starting at the current folder and going
     * up, that holds this project's {@code pom.xml}.
     *
     * @throws IllegalStateException if there is no such folder
     */
    public static Path root() {
        return findRoot(Path.of(System.getProperty("user.dir")));
    }

    /** Raw card JSON written by the scraper: {@code src/main/resources/raw/data}. */
    public static Path rawData() {
        return root().resolve("src/main/resources/raw/data");
    }

    /** Compiled card JSON read by {@link CardDatabase}: {@code src/main/resources/compiled/data}. */
    public static Path compiledData() {
        return root().resolve("src/main/resources/compiled/data");
    }

    /**
     * Hand-written ability data, one file per card ID, used by the compiler in place of what
     * it parsed: {@code src/main/resources/overrides}. Committed; it holds no card text.
     */
    public static Path overrides() {
        return root().resolve("src/main/resources/overrides");
    }

    /** The deck lists that ship with the game (card IDs only): {@code decks/preset}. */
    public static Path presetDecks() {
        return root().resolve("decks/preset");
    }

    /** Reports and checklists written by the tools: {@code csv}. */
    public static Path csv() {
        return root().resolve("csv");
    }

    /**
     * The nearest folder from {@code start} upward that holds this project's {@code pom.xml}.
     *
     * @throws IllegalStateException if there is none
     */
    static Path findRoot(Path start) {
        Path dir = start.toAbsolutePath().normalize();
        for (Path d = dir; d != null; d = d.getParent()) {
            if (isProjectRoot(d)) {
                return d;
            }
        }
        throw new IllegalStateException("Can't find the optcg project folder: no pom.xml for tcg-engine in "
                + dir + " or any folder above it. Run from inside the project folder (the one with pom.xml).");
    }

    private static boolean isProjectRoot(Path dir) {
        Path pom = dir.resolve("pom.xml");
        if (!Files.isRegularFile(pom)) {
            return false;
        }
        try {
            return Files.readString(pom).contains(ARTIFACT_ID_TAG);
        } catch (IOException e) {
            return false;
        }
    }
}
