package dev.hallonia.spike.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Pages 4 to 9 of a companion's Book of Life, which its owner writes (the book's design, sections 2 and 5). They are
 * kept in the stored record. No AI reads them. Whatever they are made from, a player's packet or a player's file, they
 * hold plain text within the limits.
 *
 * @param pages always {@link #COUNT}, each cleaned and cut ({@link #fitting})
 */
public record OwnerPages(List<String> pages) {
    /** The number of the first of them in the book, counted from 1. */
    public static final int FIRST = 4;
    public static final int COUNT = 6;
    /** Lines the client shows on one page of a book. */
    public static final int LINES = 14;
    /** The size guard of a page, in UTF-8 bytes. */
    static final int MOST_BYTES = 1024;
    public static final OwnerPages BLANK = new OwnerPages(Collections.nCopies(COUNT, ""));
    /** A page break, between the pages in the stored record: {@link #plain} leaves none in a page. */
    private static final String BREAK = "\f";
    /** What the game takes for the start of a formatting code. */
    private static final char FORMATTING = '\u00a7';

    /**
     * @param pages what is kept from now on
     * @param cut the numbers, in the book, of the pages whose end was left out
     * @param unread the numbers of the pages that stay as they were, as nothing that was sent for them can be kept
     */
    public record Edit(OwnerPages pages, List<Integer> cut, List<Integer> unread) {
    }

    public OwnerPages {
        if (pages.size() != COUNT) {
            throw new IllegalArgumentException(pages.size() + " pages, not " + COUNT);
        }
        pages = pages.stream().map(OwnerPages::fitting).toList();
    }

    /** The owner's pages of a whole book; one that ends before them has them blank. */
    public static OwnerPages in(List<String> book) {
        return new OwnerPages(sixFrom(FIRST - 1, book));
    }

    /** From the stored record. */
    static OwnerPages of(byte[] stored) {
        return new OwnerPages(sixFrom(0, List.of(new String(stored, StandardCharsets.UTF_8).split(BREAK, -1))));
    }

    /** For the stored record; none if all are blank. */
    byte[] bytes() {
        return equals(BLANK) ? new byte[0] : String.join(BREAK, pages).getBytes(StandardCharsets.UTF_8);
    }

    private static List<String> sixFrom(int first, List<String> pages) {
        return IntStream.range(first, first + COUNT).mapToObj(at -> at < pages.size() ? pages.get(at) : "").toList();
    }

    /**
     * These pages after their owner pressed "Done" in a copy, which sends the whole book. Only a page they changed is
     * taken: a copy from a chest may have older pages than these, and would else put them back. A page becomes blank
     * only if it was sent, and sent blank: one that is missing or has nothing to keep stays as it is.
     *
     * @param opened the pages the copy had as it was opened; several if it is not known which of them the client showed
     * @param book all pages as they were sent; the client leaves out the blank ones at its end
     */
    public Edit edited(List<OwnerPages> opened, List<String> book) {
        List<String> kept = new ArrayList<>(pages);
        List<Integer> cut = new ArrayList<>();
        List<Integer> unread = new ArrayList<>();
        for (int at = 0; at < COUNT; at++) {
            int number = FIRST + at;
            boolean sent = number <= book.size();
            String typed = sent ? book.get(number - 1) : "";
            String fits = fitting(typed);
            boolean changed = !isAt(at, fits, opened);
            if (changed && !sent || fits.isEmpty() && !typed.isBlank()) {
                unread.add(number);
                continue;
            }
            if (changed) {
                kept.set(at, fits);
            }
            if (!fits.equals(plain(typed))) {
                cut.add(number);
            }
        }
        return new Edit(new OwnerPages(kept), List.copyOf(cut), List.copyOf(unread));
    }

    private static boolean isAt(int at, String page, List<OwnerPages> anyOf) {
        return anyOf.stream().anyMatch(opened -> opened.pages.get(at).equals(page));
    }

    /** Text with no formatting code, no control character but the new line, and no half of a character. */
    public static String plain(String text) {
        StringBuilder kept = new StringBuilder(text.length());
        text.codePoints().filter(OwnerPages::isPlain).forEach(kept::appendCodePoint);
        return kept.toString().stripTrailing();
    }

    private static boolean isPlain(int point) {
        return point == '\n' || point != FORMATTING && !Character.isISOControl(point)
                && Character.getType(point) != Character.SURROGATE;
    }

    private static String fitting(String page) {
        return firstBytes(firstLines(plain(page))).stripTrailing();
    }

    private static String firstLines(String page) {
        int end = -1;
        for (int line = 0; line < LINES; line++) {
            end = page.indexOf('\n', end + 1);
            if (end < 0) {
                return page;
            }
        }
        return page.substring(0, end);
    }

    /** As much as {@link #MOST_BYTES} hold; a character of several bytes is there whole or not at all. */
    private static String firstBytes(String page) {
        StringBuilder kept = new StringBuilder();
        int bytes = 0;
        for (int point : page.codePoints().toArray()) {
            String character = Character.toString(point);
            bytes += character.getBytes(StandardCharsets.UTF_8).length;
            if (bytes > MOST_BYTES) {
                break;
            }
            kept.append(character);
        }
        return kept.toString();
    }
}
