package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Expectations: the Book of Life's design, sections 2, 5 and 6 (six pages from page 4 on, 14 lines and 1,024 bytes for
 * each, never half a character, every other page the server's), and that a player's text is not trusted.
 */
class OwnerPagesTest {
    /** A whole book of ten pages with these from page 4 on. */
    private static List<String> book(String... fromPageFour) {
        List<String> book = new ArrayList<>(Collections.nCopies(10, ""));
        for (int at = 0; at < fromPageFour.length; at++) {
            book.set(3 + at, fromPageFour[at]);
        }
        return book;
    }

    private static String pageFour(String typed) {
        return OwnerPages.in(book(typed)).pages().getFirst();
    }

    @Test
    void onlyPagesFourToNineAreTheOwners() {
        List<String> book = List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11");
        assertEquals(List.of("4", "5", "6", "7", "8", "9"), OwnerPages.in(book).pages());
        assertEquals(List.of("4", "5", "", "", "", ""), OwnerPages.in(book.subList(0, 5)).pages());
        assertEquals(OwnerPages.BLANK, OwnerPages.in(List.of()));
    }

    @Test
    void noFormattingCodeControlCharacterOrHalfACharacterComesThrough() {
        assertEquals("red and l", pageFour("\u00a7red and \u00a7l"));
        assertEquals("ab\ncd", pageFour("a\u0000\u001bb\r\nc\u0085\fd\u007f"));
        assertEquals("xy", pageFour("x\ud83dy\ude00"));
        assertEquals("\ud83d\ude00 \u00e9", pageFour("\ud83d\ude00 \u00e9"));
    }

    /** Characters of one, two, three and four bytes. */
    @ParameterizedTest
    @ValueSource(strings = {"a", "\u00e9", "\u4e00", "\ud83d\ude00"})
    void aPageIsCutAt1024BytesBetweenTwoCharacters(String character) {
        int bytes = character.getBytes(StandardCharsets.UTF_8).length;
        assertEquals(character.repeat(1024 / bytes), pageFour(character.repeat(1024)));
    }

    @Test
    void aPageIsCutAfterFourteenLines() {
        String fourteen = String.join("\n", Collections.nCopies(14, "line"));
        assertEquals(fourteen, pageFour(fourteen));
        assertEquals(fourteen, pageFour(fourteen + "\nline"));
    }

    @Test
    void anEditNamesThePagesWhoseEndWasLeftOut() {
        OwnerPages.Edit edit = OwnerPages.BLANK.edited(List.of(OwnerPages.BLANK),
                book("fits", "a".repeat(1025), "ends blank \n\n"));
        assertEquals(List.of(5), edit.cut());
        assertEquals(List.of(), edit.unread());
        assertEquals(List.of("fits", "a".repeat(1024), "ends blank"), edit.pages().pages().subList(0, 3));
    }

    /** A copy from a chest: page 4 was written since in another copy, and only page 5 is changed in this one. */
    @Test
    void anOldCopyPutsNoOldPageBack() {
        OwnerPages now = OwnerPages.in(book("new", ""));
        OwnerPages old = OwnerPages.in(book("old", ""));
        assertEquals(OwnerPages.in(book("new", "mine")), now.edited(List.of(old), book("old", "mine")).pages());
        assertEquals(OwnerPages.in(book("", "")), now.edited(List.of(old), book("", "")).pages());
    }

    /** The copy was renewed as it was opened, so the client may show the pages from before or after. */
    @Test
    void aPageIsChangedOnlyIfItIsNoneOfThoseThatMayHaveBeenOpened() {
        OwnerPages now = OwnerPages.in(book("new", "five"));
        OwnerPages old = OwnerPages.in(book("old", "five"));
        assertEquals(OwnerPages.in(book("new", "mine")), now.edited(List.of(now, old), book("old", "mine")).pages());
        assertEquals(OwnerPages.in(book("mine", "five")), now.edited(List.of(now, old), book("mine", "five")).pages());
    }

    /** Only codes, or text that begins below the last line: nothing of it can be kept, and it is not blank either. */
    @Test
    void aPageWithNothingToKeepStaysAsItWasAndIsNamed() {
        OwnerPages now = OwnerPages.in(book("four", "five", "six"));
        OwnerPages.Edit edit = now.edited(List.of(now), book("\u00a7\u0007", "\n".repeat(20) + "low", " \n"));
        assertEquals(OwnerPages.in(book("four", "five")), edit.pages());
        assertEquals(List.of(4, 5), edit.unread());
        assertEquals(List.of(), edit.cut());
    }

    /** What a signed copy leaves, and a client that cuts the blank pages off at the end. */
    @Test
    void aBookThatEndsBeforeAPageEmptiesNothing() {
        OwnerPages now = OwnerPages.in(book("four", "five", "six"));
        assertEquals(now, now.edited(List.of(now), List.of()).pages());
        OwnerPages.Edit edit = now.edited(List.of(now), List.of("1", "2", "3", "four", "mine"));
        assertEquals(OwnerPages.in(book("four", "mine", "six")), edit.pages());
        assertEquals(List.of(6), edit.unread());
    }

    @Test
    void storedBytesComeBackAndBlankPagesHaveNone() {
        OwnerPages pages = OwnerPages.in(book("a\nb", "", "\u00e9", "", "", "last"));
        assertEquals(pages, OwnerPages.of(pages.bytes()));
        assertArrayEquals(new byte[0], OwnerPages.BLANK.bytes());
        assertEquals(OwnerPages.BLANK, OwnerPages.of(new byte[0]));
    }

    /** A player's file that was changed by hand is no more trusted than their client. */
    @Test
    void storedBytesAreCleanedToo() {
        byte[] changed = ("\u00a7c" + "a".repeat(2000) + "\f2\f3\f4\f5\f6\f7").getBytes(StandardCharsets.UTF_8);
        assertEquals(List.of("c" + "a".repeat(1023), "2", "3", "4", "5", "6"), OwnerPages.of(changed).pages());
    }

    @Test
    void thereAreAlwaysSix() {
        assertThrows(IllegalArgumentException.class, () -> new OwnerPages(List.of("one")));
    }
}
