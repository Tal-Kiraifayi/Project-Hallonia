package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The backward read of the decision log. Expectations: the Book of Life's design, section 3 ("the server reads
 * backwards from the newest file, until the book is full"). A line here names its companion as the log's own do, then
 * has {@code |<what>}; it is read by a reader of the test's own that throws for a text with no bar, as a JSON reader does
 * for a line cut off.
 */
class DiaryReaderTest {
    private static final String KEY = "wren-key";
    /** How a line of Wren's begins, and one of another companion's. */
    private static final String WREN = "{\"companion\":\"" + KEY + "\"";
    private static final String OTHER = "{\"companion\":\"other\"";
    private static final DiaryReader.Found NOTHING = new DiaryReader.Found(List.of(), false);

    @TempDir
    private Path folder;

    private static Object parse(String text) {
        String[] parts = text.split("\\|");
        if (parts.length != 2) {
            throw new IllegalStateException("not whole: " + text.length());
        }
        return Map.of("companion", parts[0].split("\"")[3], "what", parts[1]);
    }

    private void day(String date, String... lines) throws IOException {
        Files.writeString(folder.resolve(date + ".jsonl"), String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private List<Object> newest(int most) throws IOException {
        return new DiaryReader(folder, DiaryReaderTest::parse)
                .newest(KEY, line -> !"unwanted".equals(line.get("what")), found -> found.size() == most).lines().stream()
                .map(line -> line.get("what")).toList();
    }

    @Test
    void theNewestComeFirst_overTheDayFiles_ofThisCompanionOnly() throws IOException {
        day("2026-12-30", WREN + "|1", OTHER + "|x", WREN + "|2");
        day("2027-01-01", OTHER + "|" + KEY, WREN + "|3", WREN + "|unwanted", WREN + "|4");
        assertEquals(List.of("4", "3", "2", "1"), newest(10));
        assertEquals(List.of("4", "3", "2"), newest(3));
    }

    /** Nothing older is read once there are enough, in the same file or an older one. */
    @Test
    void readingStopsOnceThereAreEnough() throws IOException {
        day("2026-12-30", WREN + "|1");
        day("2027-01-01", WREN + "|2", WREN + "|3", WREN + "|4");
        List<String> read = new ArrayList<>();
        new DiaryReader(folder, text -> {
            read.add(text);
            return parse(text);
        }).newest(KEY, line -> true, found -> found.size() == 2);
        assertEquals(List.of(WREN + "|4", WREN + "|3"), read);
    }

    /** Lines and characters of two bytes across the blocks' borders come out whole, at each place a border can fall. */
    @Test
    void linesAcrossTheBordersOfBlocksAreWhole() throws IOException {
        for (int shift = 0; shift < 4; shift++) {
            String wide = "\u00e9".repeat(DiaryReader.BLOCK / 2 - 5);
            String shifted = "a".repeat(shift);
            day("2027-01-01", WREN + "|first", WREN + "|" + wide, WREN + "|" + shifted + wide, WREN + "|last" + shifted);
            assertEquals(List.of("last" + shifted, shifted + wide, wide, "first"), newest(10), "shift " + shift);
        }
    }

    @Test
    void aLineCutOffAndOneTooLongArePassedOver() throws IOException {
        Files.writeString(folder.resolve("2027-01-01.jsonl"), WREN + "|1\n" + WREN + "|"
                + "x".repeat(DiaryReader.LONGEST_LINE) + "\n" + WREN + "|2\n" + WREN + " cut o", StandardCharsets.UTF_8);
        assertEquals(List.of("2", "1"), newest(10));
    }

    @Test
    void theFirstDayIsThatOfTheOldestFileWithALineOfTheirOwn() throws IOException {
        day("2026-12-20", OTHER + "|" + KEY);
        day("2026-12-21", OTHER + "|1", WREN + "|1");
        day("2027-01-01", WREN + "|2");
        DiaryReader inTheFolder = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(Optional.of(LocalDate.of(2026, 12, 21)), inTheFolder.firstDay(KEY));
        assertEquals(Optional.empty(), inTheFolder.firstDay("nobody"));
    }

    /** Seen by what is put in an older file afterwards, which the log itself never does: it is not read again. */
    @Test
    void theFirstDayIsLookedUpOnceAndNothingOlderIsReadAgain() throws IOException {
        day("2026-12-20", OTHER + "|1");
        day("2026-12-21", WREN + "|1");
        DiaryReader reader = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(1, reader.newest(KEY, line -> true, found -> found.size() == 10).lines().size());
        day("2026-12-20", WREN + "|0");
        assertEquals(1, reader.newest(KEY, line -> true, found -> found.size() == 10).lines().size());
        assertEquals(Optional.of(LocalDate.of(2026, 12, 21)), reader.firstDay(KEY));
    }

    /** Seen by the files being gone, which the log's own never are while the server runs: nothing is read for the second. */
    @Test
    void oneLookFindsTheFirstDayOfEveryCompanionItMeets() throws IOException {
        day("2026-12-20", OTHER + "|1", WREN + "|1", OTHER + "|2");
        day("2026-12-21", WREN + "|2");
        day("2027-01-01", "{\"companion\":\"late\"|1", WREN + "|3");
        DiaryReader reader = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(Optional.of(LocalDate.of(2026, 12, 20)), reader.firstDay(KEY));
        Files.delete(folder.resolve("2026-12-20.jsonl"));
        assertEquals(Optional.of(LocalDate.of(2026, 12, 20)), reader.firstDay("other"));
        assertEquals(Optional.of(LocalDate.of(2027, 1, 1)), reader.firstDay("late"), "the look goes on where it ended");
        assertEquals(Optional.of(LocalDate.of(2026, 12, 20)), reader.firstDay(KEY), "a later day does not move a first");
    }

    /** A line about nobody, with a companion's key in the words an AI wrote later, counts for that companion not at all. */
    @Test
    void aLineWithNullThenAKeyInAnAIsWordsCountsForNobody() throws IOException {
        day("2026-12-20", "{\"companion\":null,\"note\":\"x\"companion\":\"" + KEY + "\"|1");
        day("2026-12-21", WREN + "|2");
        DiaryReader reader = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(Optional.of(LocalDate.of(2026, 12, 21)), reader.firstDay(KEY));
    }

    @Test
    void thatNothingNamesThemIsNotRemembered() throws IOException {
        DiaryReader reader = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(NOTHING, reader.newest(KEY, line -> true, found -> found.size() == 10));
        day("2027-01-01", WREN + "|1");
        assertEquals(1, reader.newest(KEY, line -> true, found -> found.size() == 10).lines().size());
    }

    /** Seen by what is put in a past day's file afterwards, which the log itself never does. */
    @Test
    void aPastDayThatDoesNotNameThemIsNotReadForThemAgain() throws IOException {
        day("2026-12-31", OTHER + "|1");
        day("2027-01-01", OTHER + "|1");
        DiaryReader reader = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(Optional.empty(), reader.firstDay(KEY));
        day("2026-12-31", WREN + "|0");
        assertEquals(Optional.empty(), reader.firstDay(KEY));
        day("2027-01-01", OTHER + "|1", WREN + "|1");
        assertEquals(Optional.of(LocalDate.of(2027, 1, 1)), reader.firstDay(KEY));
    }

    /** A line of 100 bytes with its end: of this companion if it has words, of another if not. */
    private static String of100Bytes(String words) {
        String start = (words.isEmpty() ? OTHER : WREN) + "|" + words;
        return start + "x".repeat(99 - start.length());
    }

    private DiaryReader.Found foundIn(long mostBytes, int enough) throws IOException {
        return new DiaryReader(folder, DiaryReaderTest::parse, mostBytes)
                .newest(KEY, line -> true, found -> found.size() == enough);
    }

    /** The bound is over all files of one read, and the newest are read first. */
    @Test
    void aReadEndsAtItsBound_andSaysSo() throws IOException {
        day("2026-12-31", of100Bytes("1"), of100Bytes(""), of100Bytes(""));
        day("2027-01-01", of100Bytes("2"), of100Bytes("3"));
        assertEquals(500, Files.size(folder.resolve("2026-12-31.jsonl")) + Files.size(folder.resolve("2027-01-01.jsonl")));
        DiaryReader.Found cut = foundIn(450, 10);
        assertEquals(2, cut.lines().size());
        assertTrue(cut.cutOff());
        DiaryReader.Found whole = foundIn(500, 10);
        assertEquals(3, whole.lines().size());
        assertFalse(whole.cutOff());
        assertFalse(foundIn(200, 2).cutOff(), "there were enough before the bound");
    }

    /** With nothing found the bound is told too: "nothing" would not be true. */
    @Test
    void aBoundBeforeTheFirstLineFoundIsToldToo() throws IOException {
        day("2026-12-31", of100Bytes("1"));
        day("2027-01-01", of100Bytes(""), of100Bytes(""));
        assertEquals(new DiaryReader.Found(List.of(), true), foundIn(200, 10));
    }

    @Test
    void withNoFolderYetThereIsNothing() throws IOException {
        DiaryReader reader = new DiaryReader(folder.resolve("none"), DiaryReaderTest::parse);
        assertEquals(NOTHING, reader.newest(KEY, line -> true, found -> found.size() == 10));
        assertEquals(Optional.empty(), reader.firstDay(KEY));
    }

    /** Only files of the log's own form: a person may keep a copy beside them. */
    @Test
    void aFileOfAnotherNameIsNotRead() throws IOException {
        Files.writeString(folder.resolve("2027-01-01 copy.jsonl"), WREN + "|1\n", StandardCharsets.UTF_8);
        assertEquals(List.of(), newest(10));
    }
}
