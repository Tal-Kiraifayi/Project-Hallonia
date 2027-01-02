package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.OwnerPages;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Expectations: the template of the Book of Life's design, section 2, and the page limits of its section 6. */
class LifeBookTest {
    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 12, 21);
    private static final OwnerPages OWNERS = OwnerPages.in(List.of("", "", "", "four", "", "", "", "", "nine"));

    private static LifeBook.FromLog log(int logins, int sentences) {
        return log(logins, false, sentences);
    }

    private static LifeBook.FromLog log(int logins, boolean loginsCutOff, int sentences) {
        return new LifeBook.FromLog(Optional.of(FIRST_DAY), logins, loginsCutOff,
                IntStream.range(0, logins).mapToObj(at -> "2026-12-30,20:%02d".formatted(at)).toList(),
                IntStream.range(0, sentences).mapToObj(at -> "Day %d: nothing much".formatted(at)).toList());
    }

    private static List<String> book(LifeBook.FromLog log, int most) {
        return LifeBook.pages("Ranger", log, OWNERS, CompanionSettings.DEFAULTS, most);
    }

    @Test
    void theFirstPagesAreTheTemplates() {
        List<String> book = book(log(2, 1), 100);
        assertEquals("Ranger\nSince 2026-12-21", book.get(0));
        assertEquals("Logins: 2\n2026-12-30,20:00\n2026-12-30,20:01", book.get(1));
        assertTrue(book.get(2).startsWith("About me\n"), book.get(2));
        assertEquals(OWNERS.pages(), book.subList(3, 9));
        assertEquals(List.of("Day 0: nothing much"), book.subList(9, book.size()));
    }

    @Test
    void pageTwoShowsTheNewestThirteenAndCountsAll() {
        List<String> lines = book(log(20, 0), 100).get(1).lines().toList();
        assertEquals(14, lines.size());
        assertEquals("Logins: 20", lines.getFirst());
        assertEquals("2026-12-30,20:12", lines.getLast());
    }

    /** The bound of a read (LIM-37): the count is not told as a full one, and the thirteen still have their lines. */
    @Test
    void pageTwoSaysAtLeastIfTheLogWasNotReadToItsStart() {
        List<String> lines = book(log(12345, true, 0), 100).get(1).lines().toList();
        assertEquals(14, lines.size());
        assertEquals("Logins: at least 12345", lines.getFirst());
        assertEquals("2026-12-30,20:12", lines.getLast());
        assertEquals("Logins: ?", book(log(0, true, 0), 100).get(1));
    }

    /** The owner, 2027-01-01: "what the companion does, when it comes back, how long it waits for you". */
    @Test
    void pageThreeHasTheSettingsInUseAndFitsWithTheLongest() {
        String usual = book(log(1, 0), 100).get(2).replace('\n', ' ');
        assertTrue(usual.contains("back after 5 seconds"), usual);
        assertTrue(usual.contains("I wait 120 seconds for your second login."), usual);
        String longest = LifeBook.pages("Ranger", log(1, 0), OWNERS, new CompanionSettings(1440, 600, true), 100)
                .get(2);
        assertTrue(longest.replace('\n', ' ').endsWith("for 1440 minutes."), longest);
        String none = LifeBook.pages("Ranger", log(1, 0), OWNERS, new CompanionSettings(0, 0, true), 100).get(2);
        assertTrue(!none.contains("second login") && !none.contains("minute"), none);
    }

    @Test
    void aBookEndsAtItsLastPageAndTheNewestDaysStay() {
        List<String> copy = book(log(1, 2000), LifeBook.PAGES_IN_A_COPY);
        assertEquals(30, copy.size());
        assertTrue(copy.get(9).startsWith("Day 0: nothing much\nDay 1:"), copy.get(9));
        assertEquals(100, book(log(1, 2000), LifeBook.PAGES_IN_THE_PACK).size());
    }

    @Test
    void noServersPageHasMoreThanFourteenLinesOfNineteenLetters() {
        LifeBook.FromLog log = new LifeBook.FromLog(Optional.of(FIRST_DAY), 1, false, List.of(), List.of(
                "Day 3: you asked: \"" + "\ud83d\ude00".repeat(50) + " \u00a7k" + "word ".repeat(99) + "\""));
        List<String> book = book(log, 100);
        IntStream.range(0, book.size()).filter(at -> at < 3 || at > 8).forEach(at -> {
            List<String> lines = book.get(at).lines().toList();
            assertTrue(lines.size() <= 14, book.get(at));
            lines.forEach(line -> assertTrue(line.codePointCount(0, line.length()) <= 19, line));
            assertTrue(!book.get(at).contains("\u00a7"), book.get(at));
        });
    }

    @Test
    void aSentenceIsBrokenBetweenWords() {
        assertEquals(List.of("Day 12: Ranger died", "at 120, 64, -310 by", "a creeper."),
                LifeBook.lines("Day 12: Ranger died at 120, 64, -310 by a creeper."));
        assertEquals(List.of("so", "a".repeat(19), "aa end"), LifeBook.lines("so " + "a".repeat(21) + " end"));
    }

    @Test
    void withNothingInTheLogTheBookSaysSo() {
        List<String> book = book(LifeBook.FromLog.nothingBut(List.of()), 100);
        assertEquals("Ranger", book.get(0));
        assertEquals("Logins: ?", book.get(1));
        assertEquals(Diary.nothingYet("Ranger"), book.get(9).replace('\n', ' '));
    }
}
