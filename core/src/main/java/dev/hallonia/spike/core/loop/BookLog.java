package dev.hallonia.spike.core.loop;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * What one companion's Book of Life needs of the decision log, kept for a visit so that only what is new is read again.
 * The logins are counted by one read of the whole log, at the visit's first look at the book. Never {@link #read} on the
 * server's main thread; {@link #heard} and {@link #hasNews} are for any thread.
 */
public final class BookLog {
    /** So many entries at most are read for the diary (Proposed): a count cut off there says "at least". */
    static final int MOST_ENTRIES = 600;
    private final DiaryReader reader;
    private final String companion;
    private final String name;
    private final boolean placesAndWords;
    private volatile boolean news = true;
    private volatile boolean newLogin = true;
    /** The log's own lines, the newest first. */
    private List<Map<String, Object>> logins = List.of();
    private List<Map<String, Object>> entries = List.of();

    public BookLog(DiaryReader reader, String companion, String name, boolean placesAndWords) {
        this.reader = reader;
        this.companion = companion;
        this.name = name;
        this.placesAndWords = placesAndWords;
    }

    /** A line of this companion's was written to the log. */
    public void heard(LogLine line) {
        Map<String, Object> fields = line.toMap();
        if (isLogin(fields)) {
            newLogin = true;
            news = true;
        } else if (Diary.isEntry(fields, placesAndWords)) {
            news = true;
        }
    }

    /** Whether {@link #read} would say anything else than the last time. */
    public boolean hasNews() {
        return news;
    }

    /** One at a time. After a throw the next line heard of is news again, and nothing is missed then. */
    public synchronized LifeBook.FromLog read() throws IOException {
        news = false;
        if (newLogin) {
            newLogin = false;
            boolean counted = false;
            try {
                logins = withNewer(logins, BookLog::isLogin, Integer.MAX_VALUE);
                counted = true;
            } finally {
                if (!counted) {
                    newLogin = true;
                }
            }
        }
        entries = withNewer(entries, line -> Diary.isEntry(line, placesAndWords), MOST_ENTRIES);
        return reader.firstDay(companion).map(firstDay -> new LifeBook.FromLog(Optional.of(firstDay), logins.size(),
                logins.stream().limit(LifeBook.LOGINS_SHOWN).map(BookLog::time).toList(),
                new Diary(name, firstDay, placesAndWords).told(entries, MOST_ENTRIES)))
                .orElse(LifeBook.FromLog.nothingBut(List.of()));
    }

    /** What is known, with what the log has since; read back only to the newest line known. */
    private List<Map<String, Object>> withNewer(List<Map<String, Object>> known,
                                                Predicate<Map<String, Object>> wanted, int most) throws IOException {
        List<Map<String, Object>> newest = reader.newest(companion, wanted,
                found -> found.size() >= most || isKnown(found.getLast(), known));
        boolean metTheKnown = !newest.isEmpty() && isKnown(newest.getLast(), known);
        return metTheKnown
                ? Stream.concat(newest.stream(), known.stream().skip(1)).limit(most).toList() : List.copyOf(newest);
    }

    private static boolean isKnown(Map<String, Object> line, List<Map<String, Object>> known) {
        return !known.isEmpty() && line.equals(known.getFirst());
    }

    /** One for each visit: a second login the companion waited for makes no line, nor does {@code /companion fresh}. */
    private static boolean isLogin(Map<String, Object> line) {
        return LogLine.Kind.COMPANION_MADE.wire().equals(line.get("line"))
                && DecisionLines.Made.JOINED.wire().equals(line.get("why"));
    }

    /** {@code 2026-12-30T20:55:10.123Z} as the owner asked for it: {@code 2026-12-30,20:55}. */
    private static String time(Map<String, Object> line) {
        return String.valueOf(line.get("t")).substring(0, "yyyy-mm-ddThh:mm".length()).replace('T', ',');
    }
}
