package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A stop and a quit over a rights record that is, or sits in, a link leave what the link points at as it was. */
class LinkSafeKeptIdsTest {
    private static final UUID A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final String RECORD = "operator-rights-given.txt";

    @TempDir
    Path tmp;

    private Path data;
    private FakeOperatorRights game;
    private VisitOperatorRights rule;

    private void aVisitIsUnderWayOverARealFolder() throws IOException {
        data = Files.createDirectories(tmp.resolve("data"));
        List<String> calls = new ArrayList<>();
        game = new FakeOperatorRights(calls, Map.of(A, "A"));
        rule = new VisitOperatorRights(true, new LinkSafeKeptIds(new KeptIdsFile(data.resolve(RECORD)), data.resolve(RECORD)),
                game, line -> { }, line -> { });
        rule.joined(A, false);
        assertEquals(Set.of(A), game.operators);
    }

    private static void linkFile(Path link, Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException noRights) {
            Assumptions.abort("no file links on this machine");
        }
    }

    private static void junction(Path link, Path target) throws IOException {
        try {
            Process made = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
                    .redirectErrorStream(true).start();
            made.getInputStream().readAllBytes();
            if (made.waitFor() == 0) {
                return;
            }
        } catch (IOException | InterruptedException notWindows) {
            // Fall through to a symbolic link.
        }
        linkFile(link, target);
    }

    private static List<String> contents(Path folder) throws IOException {
        try (Stream<Path> all = Files.walk(folder)) {
            return all.filter(Files::isRegularFile).sorted().map(file -> file + "=" + read(file)).toList();
        }
    }

    private static String read(Path file) {
        try {
            return new String(Files.readAllBytes(file));
        } catch (IOException unreadable) {
            return "?";
        }
    }

    private void stopAndQuitLeaveTargetsAsTheyWere(Path targetFolder) throws IOException {
        List<String> before = contents(targetFolder);
        rule.left(A);
        rule.stopping();
        assertEquals(before, contents(targetFolder));
    }

    @Test
    void aLinkedRecordIsNeitherReadNorWritten() throws IOException {
        aVisitIsUnderWayOverARealFolder();
        Path target = Files.createDirectories(tmp.resolve("elsewhere"));
        Files.writeString(target.resolve("secret.txt"), "x");
        Files.delete(data.resolve(RECORD));
        linkFile(data.resolve(RECORD), target.resolve("secret.txt"));
        stopAndQuitLeaveTargetsAsTheyWere(target);
    }

    @Test
    void aLinkedStagingFileIsNotEmptied() throws IOException {
        aVisitIsUnderWayOverARealFolder();
        Path target = Files.createDirectories(tmp.resolve("elsewhere"));
        Files.writeString(target.resolve("secret.txt"), "x");
        linkFile(data.resolve(RECORD + ".next"), target.resolve("secret.txt"));
        stopAndQuitLeaveTargetsAsTheyWere(target);
    }

    @Test
    void aLinkedFolderIsNotLookedInto() throws IOException {
        aVisitIsUnderWayOverARealFolder();
        Path real = tmp.resolve("data-real");
        Files.move(data, real);
        junction(data, real);
        stopAndQuitLeaveTargetsAsTheyWere(real);
    }

    @Test
    void aNormalRecordStillWorks() throws IOException {
        aVisitIsUnderWayOverARealFolder();
        assertEquals(A.toString() + "\n", Files.readString(data.resolve(RECORD)));
        rule.stopping();
        assertEquals("", Files.readString(data.resolve(RECORD)));
        assertEquals(Set.of(), game.operators);
    }

    @Test
    void theGateThrowsBeforeAnythingIsOpened() throws IOException {
        Path target = Files.writeString(tmp.resolve("t.txt"), "x");
        linkFile(tmp.resolve(RECORD), target);
        LinkSafeKeptIds ids = new LinkSafeKeptIds(new KeptIdsFile(tmp.resolve(RECORD)), tmp.resolve(RECORD));
        assertThrows(IOException.class, ids::read);
        assertThrows(IOException.class, () -> ids.write(Set.of(A)));
        assertArrayEquals("x".getBytes(), Files.readAllBytes(target));
    }

    @Test
    void aHardLinkedStagingFileIsNotWrittenThrough() throws IOException {
        Path target = Files.writeString(tmp.resolve("t.txt"), "x");
        try {
            Files.createLink(tmp.resolve(RECORD + ".next"), target);
        } catch (IOException | UnsupportedOperationException noHardLinks) {
            Assumptions.abort("no hard links here");
        }
        new KeptIdsFile(tmp.resolve(RECORD)).write(Set.of(A));
        assertArrayEquals("x".getBytes(), Files.readAllBytes(target));
        assertEquals(A + "\n", Files.readString(tmp.resolve(RECORD)));
        assertArrayEquals("x".getBytes(), Files.readAllBytes(tmp.resolve(RECORD + ".next")));
    }

    @Test
    void aFailedWriteLeavesNoStagingFileOfItsOwn() throws IOException {
        Files.createDirectory(tmp.resolve(RECORD));
        assertThrows(IOException.class, () -> new KeptIdsFile(tmp.resolve(RECORD)).write(Set.of(A)));
        try (Stream<Path> left = Files.list(tmp)) {
            assertEquals(List.of(RECORD), left.map(path -> path.getFileName().toString()).toList());
        }
    }
}
