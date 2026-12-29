package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
}
