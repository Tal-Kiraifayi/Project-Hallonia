package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Fault: the product asks the world without the memory. {@code WayFinder.findWithoutMemory} is for the tests and the
 * measurement; no source the product is built from, in the core or on either platform, may call it.
 */
class NoMemoryInTheProductTest {
    private static Path repositoryRoot() {
        Path folder = Path.of("").toAbsolutePath();
        while (folder != null && !Files.exists(folder.resolve("CLAUDE.md"))) {
            folder = folder.getParent();
        }
        assertTrue(folder != null, "the repository's root (CLAUDE.md) was not found above the test's folder");
        return folder;
    }

    private static List<Path> sources(Path folder) throws IOException {
        assertTrue(Files.isDirectory(folder), folder + " is not there");
        try (Stream<Path> walk = Files.walk(folder)) {
            return new ArrayList<>(walk.filter(path -> path.toString().endsWith(".java")).toList());
        }
    }

    @Test
    void noProductSourceCallsFindWithoutMemory() throws IOException {
        Path root = repositoryRoot();
        List<Path> product = new ArrayList<>();
        product.addAll(sources(root.resolve("core/src/main")));
        product.addAll(sources(root.resolve("spikes/body-paper/src/main")));
        product.addAll(sources(root.resolve("spikes/body-neoforge/src")));
        assertTrue(product.size() > 50, "too few sources found: " + product.size());
        List<String> callers = new ArrayList<>();
        for (Path source : product) {
            String text = Files.readString(source);
            if (text.contains("findWithoutMemory") && !source.getFileName().toString().equals("WayFinder.java")) {
                callers.add(source.getFileName().toString());
            }
        }
        assertEquals(List.of(), callers);
        String finder = Files.readString(root.resolve("core/src/main/java/dev/hallonia/spike/core/WayFinder.java"));
        assertEquals(1, finder.split("findWithoutMemory\\(", -1).length - 1, "only its own definition may name it");
    }
}
