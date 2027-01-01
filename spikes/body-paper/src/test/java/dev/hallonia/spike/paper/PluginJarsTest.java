package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** The two JARs of one build (docs/design/normal-start.md): the owner's holds no check, the checks' holds both. */
class PluginJarsTest {
    private static final Path OWNERS = Path.of(System.getProperty("hallonia.ownersJar"));
    private static final Path CHECKS = Path.of(System.getProperty("hallonia.checksJar"));
    private static final Path HEADLESS_CLASSES = Path.of(System.getProperty("hallonia.headlessClasses"));

    @Test
    void theOwnersJarHoldsNoClassOfTheChecks() throws IOException {
        Set<String> ofTheChecks = headlessClasses();
        assertTrue(ofTheChecks.contains("dev/hallonia/spike/paper/SpikeRun.class"),
                "the checks' classes were not found");
        Set<String> found = entries(OWNERS);
        found.retainAll(ofTheChecks);
        assertEquals(Set.of(), found);
    }

    @Test
    void theChecksJarHoldsTheOwnersAndTheChecksAndNothingElse() throws IOException {
        Set<String> expected = entries(OWNERS);
        expected.addAll(headlessClasses());
        assertEquals(expected, entries(CHECKS));
    }

    @Test
    void eachStartsWithItsOwnClassWhichIsInIt() throws IOException {
        assertStartsWith(OWNERS, "dev.hallonia.spike.paper.CompanionPlugin");
        assertStartsWith(CHECKS, "dev.hallonia.spike.paper.SpikePlugin");
    }

    /** One plugin by name and build: the stamp the deploy gate reads, and the data folder, are the same. */
    @Test
    void theDescriptorsDifferInTheStartClassAlone() throws IOException {
        YamlConfiguration owners = descriptor(OWNERS);
        YamlConfiguration checks = descriptor(CHECKS);
        assertFalse(owners.getString("version", "").contains("$"), "the version was not filled in");
        owners.set("main", null);
        checks.set("main", null);
        assertEquals(owners.saveToString(), checks.saveToString());
    }

    private static void assertStartsWith(Path jar, String mainClass) throws IOException {
        assertEquals(mainClass, descriptor(jar).getString("main"));
        assertTrue(entries(jar).contains(mainClass.replace('.', '/') + ".class"), mainClass + " is not in its JAR");
    }

    private static YamlConfiguration descriptor(Path jar) throws IOException {
        try (JarFile opened = new JarFile(jar.toFile())) {
            ZipEntry entry = opened.getEntry("plugin.yml");
            assertNotNull(entry, "no plugin.yml");
            try (Reader text = new InputStreamReader(opened.getInputStream(entry), StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(text);
            }
        }
    }

    /** Every file of the JAR, each once: an entry that is there twice fails. */
    private static Set<String> entries(Path jar) throws IOException {
        try (JarFile opened = new JarFile(jar.toFile())) {
            Set<String> names = new TreeSet<>();
            opened.stream().filter(entry -> !entry.isDirectory()).forEach(entry ->
                    assertTrue(names.add(entry.getName()), entry.getName() + " is there twice"));
            return names;
        }
    }

    private static Set<String> headlessClasses() throws IOException {
        try (Stream<Path> files = Files.walk(HEADLESS_CLASSES)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> HEADLESS_CLASSES.relativize(file).toString().replace('\\', '/'))
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }
}
