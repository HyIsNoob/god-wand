package net.godwand.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BuildTagTest {
    @Test void labelMatchesTheBuildAndReleasesCarryNoRevision() throws Exception {
        var gradle = new Properties();
        try (var in = Files.newInputStream(Path.of("..", "gradle.properties"))) { gradle.load(in); }
        assertEquals(gradle.getProperty("mod_version"), BuildTag.VERSION);
        assertEquals(BuildTag.VERSION.endsWith("-dev"), !BuildTag.REVISION.isEmpty());
    }
}
