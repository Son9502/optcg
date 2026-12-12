package engine.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProjectPathsTest {

    private static void pom(Path dir, String artifactId) throws IOException {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("pom.xml"), "<project><artifactId>" + artifactId + "</artifactId></project>");
    }

    @Test
    void findRoot_walksUpFromASubfolder(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("optcg");
        pom(project, "tcg-engine");
        Path deep = Files.createDirectories(project.resolve("src/main/java/tools"));

        assertEquals(project, ProjectPaths.findRoot(deep));
        assertEquals(project, ProjectPaths.findRoot(project));
    }

    @Test
    void findRoot_failsFromTheFolderAboveTheProject(@TempDir Path tmp) throws IOException {
        pom(tmp.resolve("optcg"), "tcg-engine");

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> ProjectPaths.findRoot(tmp));
        assertTrue(e.getMessage().contains("Run from inside the project folder"), e.getMessage());
    }

    @Test
    void findRoot_skipsAnotherProjectsPom(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("optcg");
        pom(project, "tcg-engine");
        Path other = project.resolve("vendor/other");
        pom(other, "something-else");

        assertEquals(project, ProjectPaths.findRoot(other));
    }

    @Test
    void paths_startFromTheRealProjectRoot() {
        Path root = ProjectPaths.root();
        assertTrue(Files.isRegularFile(root.resolve("pom.xml")));
        assertEquals(root.resolve("src/main/resources/compiled/data"), ProjectPaths.compiledData());
        assertEquals(root.resolve("src/main/resources/raw/data"), ProjectPaths.rawData());
        assertEquals(root.resolve("csv"), ProjectPaths.csv());
    }
}
