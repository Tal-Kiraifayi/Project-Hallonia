package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Saved data of an earlier test build is moved, never lost, never in the way of the plugin's start. */
class EarlierDataFolderTest {
    @TempDir
    Path plugins;
    private final List<String> lines = new ArrayList<>();

    private Path earlier() throws IOException {
        Path folder = Files.createDirectories(plugins.resolve("HalloniaBodySpike"));
        Files.writeString(folder.resolve("config.yml"), "ai-loop:\n  enabled: true\n");
        return folder;
    }

    @Test
    void theEarlierFolderWithItsFilesIsMovedToTheNewOne() throws IOException {
        Path old = earlier();
        EarlierDataFolder.moveTo(plugins.resolve("Hallonia"), "operator-rights-given.txt", lines::add);
        assertFalse(Files.exists(old));
        assertEquals("ai-loop:\n  enabled: true\n", Files.readString(plugins.resolve("Hallonia").resolve("config.yml")));
        assertEquals(1, lines.size());
        assertTrue(lines.getFirst().startsWith("HALLONIA|data folder|"), lines.getFirst());
    }

    @Test
    void aNewFolderThatIsThereIsLeftAloneAndSoIsTheEarlierOne() throws IOException {
        Path old = earlier();
        Files.createDirectories(plugins.resolve("Hallonia"));
        EarlierDataFolder.moveTo(plugins.resolve("Hallonia"), "operator-rights-given.txt", lines::add);
        assertTrue(Files.exists(old.resolve("config.yml")));
        assertEquals(1, lines.size());
    }

    @Test
    void withNoEarlierFolderNothingHappensAndNothingIsSaid() {
        EarlierDataFolder.moveTo(plugins.resolve("Hallonia"), "operator-rights-given.txt", lines::add);
        assertFalse(Files.exists(plugins.resolve("Hallonia")));
        assertEquals(List.of(), lines);
    }

    @Test
    void anEarlierFolderLeftBehindIsLookedIntoForItsRightsRecord() throws IOException {
        Path old = earlier();
        Files.createDirectories(plugins.resolve("Hallonia"));
        assertEquals(java.util.Optional.of(old), EarlierDataFolder.leftBehind(plugins.resolve("Hallonia"),
                "operator-rights-given.txt", lines::add));
        assertEquals(List.of(), lines);
    }

    @Test
    void anEarlierFolderThatIsALinkIsNotFollowed() throws IOException {
        Path target = Files.createDirectories(plugins.resolve("elsewhere"));
        try {
            Files.createSymbolicLink(plugins.resolve("HalloniaBodySpike"), target);
        } catch (IOException | UnsupportedOperationException noLinksHere) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links on this machine");
        }
        assertEquals(java.util.Optional.empty(), EarlierDataFolder.leftBehind(plugins.resolve("Hallonia"),
                "operator-rights-given.txt", lines::add));
        assertEquals(1, lines.size());
    }

    @Test
    void withNoEarlierFolderThereIsNothingLeftBehind() {
        assertEquals(java.util.Optional.empty(), EarlierDataFolder.leftBehind(plugins.resolve("Hallonia"),
                "operator-rights-given.txt", lines::add));
    }

    @Test
    void anEarlierFolderWithALinkedRightsRecordIsNeitherRenamedNorReplayed() throws IOException {
        Path old = earlier();
        Path target = Files.writeString(plugins.resolve("elsewhere.txt"), "x");
        try {
            Files.createSymbolicLink(old.resolve("operator-rights-given.txt"), target);
        } catch (IOException | UnsupportedOperationException noLinksHere) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links on this machine");
        }
        EarlierDataFolder.moveTo(plugins.resolve("Hallonia"), "operator-rights-given.txt", lines::add);
        assertTrue(Files.exists(old));
        assertFalse(Files.exists(plugins.resolve("Hallonia")));
        assertEquals(java.util.Optional.empty(), EarlierDataFolder.leftBehind(plugins.resolve("Hallonia"),
                "operator-rights-given.txt", lines::add));
        assertEquals(1, lines.size());
    }

    @Test
    void aLinkedStagingFileIsALinkToo() throws IOException {
        Path old = earlier();
        Path target = Files.writeString(plugins.resolve("elsewhere.txt"), "x");
        try {
            Files.createSymbolicLink(old.resolve("operator-rights-given.txt.next"), target);
        } catch (IOException | UnsupportedOperationException noLinksHere) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links on this machine");
        }
        assertTrue(EarlierDataFolder.isOrHoldsALink(old, "operator-rights-given.txt"));
    }

    @Test
    void theOwnFolderWithALinkedStagingFileIsNotReplayedEitherAndSaysSoOnce() throws IOException {
        Path own = Files.createDirectories(plugins.resolve("Hallonia"));
        Path target = Files.writeString(plugins.resolve("elsewhere.txt"), "x");
        try {
            Files.createSymbolicLink(own.resolve("operator-rights-given.txt.next"), target);
        } catch (IOException | UnsupportedOperationException noLinksHere) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links on this machine");
        }
        assertFalse(EarlierDataFolder.mayBeReplayed(own, "operator-rights-given.txt", lines::add));
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains("the folder Hallonia is or holds a link"), lines.get(0));
        assertTrue(EarlierDataFolder.mayBeReplayed(Files.createDirectories(plugins.resolve("Plain")),
                "operator-rights-given.txt", lines::add));
    }

    @Test
    void aPathThatCannotBeReadIsUnsafeAndOneThatIsAbsentIsNot() {
        Path any = plugins.resolve("nothing");
        assertTrue(EarlierDataFolder.isLink(any, path -> {
            throw new java.nio.file.AccessDeniedException(path.toString());
        }));
        assertTrue(EarlierDataFolder.isLink(any, path -> {
            throw new IOException("unreadable");
        }));
        assertFalse(EarlierDataFolder.isLink(any, path -> {
            throw new java.nio.file.NoSuchFileException(path.toString());
        }));
    }
}
