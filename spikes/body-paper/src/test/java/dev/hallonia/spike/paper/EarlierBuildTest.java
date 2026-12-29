package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The plugin does not run beside the earlier test build, whichever of the two the server loaded first. */
class EarlierBuildTest {
    @TempDir
    Path plugins;

    @Test
    void anOldJarInThePluginsFolderRefuses() throws IOException {
        Files.writeString(plugins.resolve("hallonia-body-spike.jar"), "x");
        Optional<String> line = EarlierBuild.refusal(name -> false, plugins);
        assertTrue(line.orElseThrow().contains("Delete hallonia-body-spike.jar from the plugins folder"), line.toString());
    }

    @Test
    void anOldPluginLoadedRefusesEvenWithNoJarToBeFound() {
        String line = EarlierBuild.refusal("HalloniaBodySpike"::equals, plugins).orElseThrow();
        assertTrue(line.contains("Remove the plugin HalloniaBodySpike from the plugins folder"), line);
        assertFalse(line.contains(".jar"), line);
    }

    @Test
    void nothingOfTheEarlierBuildIsNoRefusal() {
        assertEquals(Optional.empty(), EarlierBuild.refusal(name -> false, plugins));
    }

    @Test
    void theOldChecksJarRefusesToo() throws IOException {
        Files.writeString(plugins.resolve("hallonia-body-spike-checks.jar"), "x");
        assertTrue(EarlierBuild.refusal(name -> false, plugins).orElseThrow().contains("hallonia-body-spike-checks.jar"));
    }
}
