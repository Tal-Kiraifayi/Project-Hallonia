package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.KnownError;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Expectations: the Book of Life's design, section 2 (the count of all logins, the newest first; the diary, newest
 * first) and section 3 (the log is read backwards, and no more of it than needed, 64 MB at most: LIM-37). A line in the
 * file names its companion as the log's own do, then has {@code |<number>}, which stands for the core's own line of that
 * number.
 */
class BookLogTest {
    private static final String WREN = "wren-key";
    private static final Instant START = Instant.parse("2026-12-30T20:55:10.000Z");
    /** Bytes: each of the first ten lines has 25 with its end. */
    private static final long OVER_TWO_LINES = 55;

    @TempDir
    private Path folder;

    private final List<LogLine> lines = new ArrayList<>();
    private int parsed;
    private BookLog book;

    private BookLog newBook() {
        return newBook(DiaryReader.MOST_BYTES);
    }

    private BookLog newBook(long mostBytes) {
        book = new BookLog(new DiaryReader(folder, text -> {
            parsed++;
            return lines.get(Integer.parseInt(text.split("\\|")[1])).toMap();
        }, mostBytes), WREN, "Ranger", true);
        return book;
    }

    /** Written to the log, then told of, as the game does it; each line a minute after the one before. */
    private void write(LogLine line) throws IOException {
        lines.add(line);
        Files.writeString(folder.resolve("2026-12-30.jsonl"),
                "\"companion\":\"" + WREN + "\"|" + (lines.size() - 1) + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (book != null) {
            book.heard(line);
        }
    }

    private Instant next() {
        return START.plusSeconds(60L * lines.size());
    }

    private void made(DecisionLines.Made why) throws IOException {
        write(DecisionLines.companionMade(next(), WREN, why));
    }

    private void error(KnownError which) throws IOException {
        write(DecisionLines.lifeEvent(next(), WREN, LifeEvent.error(which)));
    }

    @Test
    void loginsAreTheVisitsAndTheirTimesAsTheOwnerAskedForThem() throws IOException {
        made(DecisionLines.Made.JOINED);
        made(DecisionLines.Made.FRESH);
        made(DecisionLines.Made.REPLACED);
        made(DecisionLines.Made.JOINED);
        LifeBook.FromLog read = newBook().read();
        assertEquals(2, read.logins());
        assertEquals(List.of("2026-12-30,20:58", "2026-12-30,20:55"), read.newestLogins());
        assertEquals("2026-12-30", read.firstDay().orElseThrow().toString());
    }

    @Test
    void allLoginsAreCountedAndOnlyTheShownAreHandedOut() throws IOException {
        for (int visit = 0; visit < 20; visit++) {
            made(DecisionLines.Made.JOINED);
        }
        LifeBook.FromLog read = newBook().read();
        assertEquals(20, read.logins());
        assertFalse(read.loginsCutOff());
        assertEquals(LifeBook.LOGINS_SHOWN, read.newestLogins().size());
    }

    @Test
    void whatIsNewComesFirstAndNothingOlderIsReadAgain() throws IOException {
        made(DecisionLines.Made.JOINED);
        error(KnownError.BODY_REFUSED);
        newBook().read();
        error(KnownError.UNKNOWN);
        assertTrue(book.hasNews());
        parsed = 0;
        assertEquals(List.of("Day 1: Ranger met an error: unknown.", "Day 1: Ranger met an error: body-refused."),
                book.read().diary());
        assertEquals(2, parsed, "the new line and the newest known one");
        made(DecisionLines.Made.JOINED);
        LifeBook.FromLog read = book.read();
        assertEquals(2, read.logins());
        assertEquals(2, read.diary().size());
    }

    /** So the bound of a read is the bound of an opening of the book (LIM-37). */
    @Test
    void theLoginsAndTheDiaryAreReadInOneGo() throws IOException {
        made(DecisionLines.Made.JOINED);
        error(KnownError.UNKNOWN);
        made(DecisionLines.Made.JOINED);
        LifeBook.FromLog read = newBook().read();
        assertEquals(2, read.logins());
        assertEquals(List.of("Day 1: Ranger met an error: unknown."), read.diary());
        assertEquals(3, parsed, "each line once");
    }

    /** The diary is back at what it knew before the bound ended the look for older logins: its count is exact. */
    @Test
    void aBoundThatCutsTheLoginsOnlyLeavesTheDiaryWhole() throws IOException {
        made(DecisionLines.Made.JOINED);
        error(KnownError.UNKNOWN);
        newBook(OVER_TWO_LINES).read();
        error(KnownError.UNKNOWN);
        book.read();
        made(DecisionLines.Made.JOINED);
        LifeBook.FromLog read = book.read();
        assertEquals(2, read.logins());
        assertTrue(read.loginsCutOff());
        assertEquals(List.of("Day 1: Ranger met an error: unknown. (2 times)"), read.diary());
    }

    @Test
    void onlyALoginOrAnEntryIsNews() throws IOException {
        made(DecisionLines.Made.JOINED);
        newBook().read();
        made(DecisionLines.Made.FRESH);
        assertFalse(book.hasNews());
        made(DecisionLines.Made.JOINED);
        assertTrue(book.hasNews());
        book.read();
        assertFalse(book.hasNews());
    }

    /** No login is lost by a read that failed once. */
    @Test
    void aReadThatThrewCountsItsLoginsAtTheNext() throws IOException {
        made(DecisionLines.Made.JOINED);
        newBook();
        Path noFile = Files.createDirectory(folder.resolve("2026-12-29.jsonl"));
        assertThrows(IOException.class, book::read);
        Files.delete(noFile);
        error(KnownError.UNKNOWN);
        assertTrue(book.hasNews());
        assertEquals(1, book.read().logins());
    }

    @Test
    void noMoreThanTheMostEntriesAreKept() throws IOException {
        for (int entry = 0; entry < BookLog.MOST_ENTRIES + 5; entry++) {
            error(entry % 2 == 0 ? KnownError.UNKNOWN : KnownError.BODY_REFUSED);
        }
        assertEquals(BookLog.MOST_ENTRIES, newBook().read().diary().size());
        error(KnownError.BODY_REFUSED);
        List<String> diary = book.read().diary();
        assertEquals(BookLog.MOST_ENTRIES, diary.size());
        assertEquals("Day 2: Ranger met an error: body-refused.", diary.getFirst());
    }

    /** With no entry found before the bound, that nothing is written would not be true. */
    @Test
    void aReadThatEndsAtItsBoundClaimsNoFullCountAndNoEmptyDiary() throws IOException {
        for (int visit = 0; visit < 3; visit++) {
            made(DecisionLines.Made.JOINED);
        }
        LifeBook.FromLog read = newBook(OVER_TWO_LINES).read();
        assertEquals(2, read.logins());
        assertTrue(read.loginsCutOff());
        assertEquals(List.of(Diary.cannotBeRead("Ranger")), read.diary());
        assertTrue(book.hasNoEntryInReach());
    }

    /** What was known stays though the next read does not get back to it, and there may be more between the two. */
    @Test
    void whatIsKnownStaysIfTheNextReadEndsBeforeIt() throws IOException {
        made(DecisionLines.Made.JOINED);
        error(KnownError.BODY_REFUSED);
        LifeBook.FromLog whole = newBook(OVER_TWO_LINES).read();
        assertEquals(1, whole.logins());
        assertFalse(whole.loginsCutOff());
        for (int fresh = 0; fresh < 3; fresh++) {
            made(DecisionLines.Made.FRESH);
        }
        made(DecisionLines.Made.JOINED);
        LifeBook.FromLog read = book.read();
        assertEquals(2, read.logins());
        assertTrue(read.loginsCutOff());
        assertEquals(List.of("Day 1: Ranger met an error: body-refused."), read.diary());
        assertFalse(book.hasNoEntryInReach());
    }

    @Test
    void aCompanionTheLogDoesNotKnowHasNothing() throws IOException {
        assertEquals(LifeBook.FromLog.nothingBut(List.of()), newBook().read());
    }
}
