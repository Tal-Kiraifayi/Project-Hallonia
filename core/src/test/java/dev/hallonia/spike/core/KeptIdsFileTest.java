package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Expectations: the kept record in docs/known-issues.md HAL-DEF-5 (ids only; a missing file is an empty record; a file
 * that cannot be read is left as it is for a person to look at) and the KeptIds Javadoc. Ids are made up for the test.
 */
class KeptIdsFileTest {
    private static final UUID A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-4000-8000-00000000000b");

    @TempDir
    Path folder;

    @Test
    void aMissingFileIsAnEmptyRecord() throws IOException {
        assertEquals(Set.of(), new KeptIdsFile(folder.resolve("record.txt")).read());
    }

    @Test
    void idsWrittenAreReadBackByTheNextRun() throws IOException {
        Path file = folder.resolve("record.txt");
        new KeptIdsFile(file).write(Set.of(A, B));
        assertEquals(Set.of(A, B), new KeptIdsFile(file).read());
    }

    @Test
    void theFileHoldsOneIdALineAndNothingElse() throws IOException {
        Path file = folder.resolve("record.txt");
        new KeptIdsFile(file).write(Set.of(A));
        assertEquals(List.of(A.toString()), Files.readAllLines(file, StandardCharsets.UTF_8));
    }

    @Test
    void anEmptyRecordIsAnEmptyFile() throws IOException {
        Path file = folder.resolve("record.txt");
        KeptIdsFile record = new KeptIdsFile(file);
        record.write(Set.of(A));
        record.write(Set.of());
        assertEquals(0, Files.size(file));
        assertEquals(Set.of(), record.read());
    }

    @Test
    void writingMakesTheFolderAndLeavesNoOtherFile() throws IOException {
        Path file = folder.resolve("plugin").resolve("record.txt");
        new KeptIdsFile(file).write(Set.of(A));
        try (var inFolder = Files.list(file.getParent())) {
            assertEquals(List.of(file), inFolder.toList());
        }
    }

    @Test
    void aLineThatIsNoIdMakesTheRecordUnreadableAndItIsLeftAsItIs() throws IOException {
        Path file = folder.resolve("record.txt");
        String written = A + "\nnot an id\n";
        Files.writeString(file, written, StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> new KeptIdsFile(file).read());
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void anIdInAShortFormIsNoId() throws IOException {
        Path file = folder.resolve("record.txt");
        Files.writeString(file, "1-2-3-4-5\n", StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> new KeptIdsFile(file).read());
    }

    @Test
    void windowsLineEndsAreRead() throws IOException {
        Path file = folder.resolve("record.txt");
        Files.writeString(file, A + "\r\n" + B + "\r\n", StandardCharsets.UTF_8);
        assertEquals(Set.of(A, B), new KeptIdsFile(file).read());
    }

    @Test
    void aRepeatedIdIsOneId() throws IOException {
        Path file = folder.resolve("record.txt");
        Files.writeString(file, A + "\n" + A + "\n", StandardCharsets.UTF_8);
        assertEquals(Set.of(A), new KeptIdsFile(file).read());
    }

    @Test
    void blankLinesAreSkipped() throws IOException {
        Path file = folder.resolve("record.txt");
        Files.writeString(file, "\n" + A + "\n\n   \n" + B + "\n\n", StandardCharsets.UTF_8);
        assertEquals(Set.of(A, B), new KeptIdsFile(file).read());
    }

    @Test
    void aByteOrderMarkAtTheFilesStartIsSkipped() throws IOException {
        Path file = folder.resolve("record.txt");
        Files.writeString(file, "\uFEFF" + A + "\r\n", StandardCharsets.UTF_8);
        assertEquals(Set.of(A), new KeptIdsFile(file).read());
    }

    @Test
    void aByteOrderMarkAnywhereElseMakesTheRecordUnreadableAndItIsLeftAsItIs() throws IOException {
        Path file = folder.resolve("record.txt");
        String written = A + "\n\uFEFF" + B + "\n";
        Files.writeString(file, written, StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> new KeptIdsFile(file).read());
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void aNextFileLeftByAWriteThatDidNotFinishIsNotReadAndIsLeftAloneByTheNextWrite() throws IOException {
        Path file = folder.resolve("record.txt");
        KeptIdsFile record = new KeptIdsFile(file);
        record.write(Set.of(A));
        // Created directly: what a process killed in the middle of a write leaves beside the record.
        Files.writeString(folder.resolve("record.txt.next"), "half a li", StandardCharsets.UTF_8);
        assertEquals(Set.of(A), record.read());
        record.write(Set.of(B));
        assertEquals(Set.of(B), record.read());
        try (var inFolder = Files.list(folder)) {
            assertEquals(List.of(file, folder.resolve("record.txt.next")), inFolder.sorted().toList());
        }
    }

    @Test
    void aFolderWhereTheFileShouldBeIsUnreadable() throws IOException {
        Path file = folder.resolve("record.txt");
        Files.createDirectory(file);
        assertThrows(IOException.class, () -> new KeptIdsFile(file).read());
    }

    private static void makeOld(Path path) throws IOException {
        Instant old = Instant.now().minus(KeptIdsFile.LEFTOVER_AFTER).minusSeconds(60);
        Files.setLastModifiedTime(path, FileTime.from(old));
    }

    private Path staged(String name, boolean old) throws IOException {
        Path leftover = folder.resolve(name);
        Files.writeString(leftover, "half", StandardCharsets.UTF_8);
        if (old) {
            makeOld(leftover);
        }
        return leftover;
    }

    private void writeRecord() throws IOException {
        new KeptIdsFile(folder.resolve("record.txt")).write(Set.of(A));
    }

    @Test
    void anOldLeftoverOfTheRecordsOwnNamingGoesAtTheNextWrite() throws IOException {
        Path leftover = staged("record.txt.123456789.next", true);
        writeRecord();
        assertEquals(false, Files.exists(leftover));
    }

    @Test
    void theRecordIsWrittenWhenAnOldLeftoverWentFirst() throws IOException {
        staged("record.txt.123456789.next", true);
        writeRecord();
        assertEquals(Set.of(A), new KeptIdsFile(folder.resolve("record.txt")).read());
    }

    @Test
    void aYoungLeftoverStays() throws IOException {
        Path young = staged("record.txt.123456789.next", false);
        writeRecord();
        assertEquals(true, Files.exists(young));
    }

    @Test
    void aFileOfAnotherRecordsNamingStays() throws IOException {
        Path other = staged("other.txt.123456789.next", true);
        writeRecord();
        assertEquals(true, Files.exists(other));
    }

    @Test
    void aNameWithNoNumberStays() throws IOException {
        Path alike = staged("record.txt.abc.next", true);
        writeRecord();
        assertEquals(true, Files.exists(alike));
    }

    @Test
    void aNameWithSomethingBeforeItStays() throws IOException {
        Path before = staged("xrecord.txt.1.next", true);
        writeRecord();
        assertEquals(true, Files.exists(before));
    }

    @Test
    void aNameWithSomethingAfterItStays() throws IOException {
        Path after = staged("record.txt.1.next.bak", true);
        writeRecord();
        assertEquals(true, Files.exists(after));
    }

    @Test
    void aFolderOfTheNamingStays() throws IOException {
        Path inFolder = Files.createDirectory(folder.resolve("record.txt.5.next"));
        makeOld(inFolder);
        writeRecord();
        assertEquals(true, Files.isDirectory(inFolder));
    }

    @Test
    void aLinkOfTheNamingStaysAndSoDoesWhatItPointsAt() throws IOException {
        Path target = staged("target.txt", true);
        Path link = folder.resolve("record.txt.7.next");
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException noRights) {
            Assumptions.assumeTrue(false, "no file links on this machine");
        }
        writeRecord();
        assertEquals(List.of(true, true), List.of(Files.isSymbolicLink(link), Files.exists(target)));
    }
}
