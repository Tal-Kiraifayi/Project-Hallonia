package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.OwnerPages;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.Resurrection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The pages of the Book of Life, by the owner's template of 2027-01-01 (its design, section 2): the name and the first
 * day; the logins; facts about the companion; six pages for its owner; then the diary. All of it is plain text.
 */
public final class LifeBook {
    /** To so many pages in the companion's pack, the most a book of the game holds. */
    public static final int PAGES_IN_THE_PACK = 100;
    /** Proposed (section 8, question 5), for the size guard: a copy ends here. */
    public static final int PAGES_IN_A_COPY = 30;
    /** The owner's answer of 2027-01-01 (Confirmed): page 2 shows the newest 13 under a count; the log keeps all. */
    public static final int LOGINS_SHOWN = 13;
    public static final String NOT_KEPT = "What you wrote in the Book of Life could not be kept: your companion isn't"
            + " here, or can't save anything now.";
    public static final String NOT_SIGNED = "The Book of Life can't be signed, so nothing of this was kept. Write"
            + " again, and press \"Done\".";
    public static final String NOT_READ_YET = "The Book of Life is still being read. Try again in a moment.";
    /** Under its name in the pack's window. */
    public static final List<String> HOW_TO_USE = List.of("Left click: take a copy", "Right click: read it here");
    private static final int LINES = OwnerPages.LINES;
    /** A page is 114 pixels wide, and nearly every letter takes 6. */
    static final int LETTERS = 19;

    /**
     * What the decision log says for the book.
     *
     * @param firstDay the day the companion was first made; empty if the log says nothing or can't be read
     * @param logins how many visits of its owner it came to, as far back as the log was read
     * @param loginsCutOff the log was not read to its start, so there may be more: no full count is claimed
     * @param newestLogins the newest of them, each as date and time (UTC), the newest first
     * @param diary its sentences, the newest first
     */
    public record FromLog(Optional<LocalDate> firstDay, int logins, boolean loginsCutOff, List<String> newestLogins,
                          List<String> diary) {
        /** Nothing but this one line in the place of the diary, if there is one. */
        public static FromLog nothingBut(List<String> line) {
            return new FromLog(Optional.empty(), 0, false, List.of(), line);
        }
    }

    private LifeBook() {
    }

    public static String title(String name) {
        return name + "'s Book of Life";
    }

    /** What its owner is told of a page whose end was left out. */
    public static String cutLine(int page) {
        return "Page " + page + " of the Book of Life was too long, so its end was left out.";
    }

    /** What its owner is told of a page of which nothing could be kept. */
    public static String unreadLine(int page) {
        return "Page " + page + " of the Book of Life could not be read, so it stays as it was.";
    }

    /** @param most the book ends at this page; older days are then in the log only */
    public static List<String> pages(String name, FromLog log, OwnerPages owners, CompanionSettings settings,
                                     int most) {
        List<String> pages = new ArrayList<>();
        pages.add(page(Stream.concat(Stream.of(name), log.firstDay().map(day -> "Since " + day).stream())));
        pages.add(logins(log));
        pages.add(page(aboutMe(settings)));
        pages.addAll(owners.pages());
        pages.addAll(diary(log.diary().isEmpty() ? List.of(Diary.nothingYet(name)) : log.diary(),
                most - pages.size()));
        return List.copyOf(pages);
    }

    /**
     * Page 2. Its first line is not broken by the count of {@link #LETTERS}, or the oldest login shown would fall off the
     * page: {@code Logins: at least 99999} takes 111 pixels of 114 by the game's own letters (computed, not seen).
     */
    private static String logins(FromLog log) {
        return Stream.concat(Stream.of("Logins: " + count(log)), log.newestLogins().stream().limit(LOGINS_SHOWN))
                .collect(Collectors.joining("\n"));
    }

    private static String count(FromLog log) {
        if (log.firstDay().isEmpty() || log.loginsCutOff() && log.logins() == 0) {
            return "?";
        }
        return (log.loginsCutOff() ? "at least " : "") + log.logins();
    }

    /** The owner, 2027-01-01: "what the companion does, when it comes back, how long it waits for you". */
    private static Stream<String> aboutMe(CompanionSettings settings) {
        List<String> facts = new ArrayList<>(List.of("About me",
                "I follow you, fight beside you, gather, farm, craft and smelt.",
                "If I die, I am back after " + Plural.of(Resurrection.countdownSeconds(), "second")
                        + ", once it is safe."));
        if (settings.secondLoginWaitSeconds() > 0) {
            facts.add("I wait " + Plural.of(settings.secondLoginWaitSeconds(), "second") + " for your second login.");
        }
        if (settings.keptPlaceMinutes() > 0) {
            facts.add("I remember where I stood for " + Plural.of(settings.keptPlaceMinutes(), "minute") + ".");
        }
        return facts.stream();
    }

    private static String page(Stream<String> sentences) {
        return String.join("\n", sentences.flatMap(sentence -> lines(sentence).stream()).limit(LINES).toList());
    }

    private static List<String> diary(List<String> sentences, int mostPages) {
        List<String> lines = new ArrayList<>();
        for (String sentence : sentences) {
            if (lines.size() >= mostPages * LINES) {
                break;
            }
            lines.addAll(lines(sentence));
        }
        List<String> pages = new ArrayList<>();
        for (int from = 0; from < lines.size() && pages.size() < mostPages; from += LINES) {
            pages.add(String.join("\n", lines.subList(from, Math.min(from + LINES, lines.size()))));
        }
        return pages;
    }

    /** The sentence in lines as wide as a page, broken between words; a longer word is broken where the line ends. */
    static List<String> lines(String sentence) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : OwnerPages.plain(sentence).split("\\s+")) {
            if (!line.isEmpty() && letters(line) + 1 + letters(word) > LETTERS) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
            while (letters(line) > LETTERS) {
                int end = line.offsetByCodePoints(0, LETTERS);
                lines.add(line.substring(0, end));
                line.delete(0, end);
            }
        }
        lines.add(line.toString());
        return lines;
    }

    private static int letters(CharSequence text) {
        return Character.codePointCount(text, 0, text.length());
    }
}
