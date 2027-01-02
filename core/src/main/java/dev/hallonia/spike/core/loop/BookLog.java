package dev.hallonia.spike.core.loop;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * What one companion's Book of Life needs of the decision log, kept for a visit so that only what is new is read again.
 * The logins are counted back over the log at the visit's first look at the book. Never {@link #read} on the server's
 * main thread; {@link #heard} and {@link #hasNews} are for any thread. The logins and the diary are a read each, and each
 * ends at the reader's bound (LIM-37): what was known before is kept then, and a count says "at least".
 */
public final class BookLog {
    /** So many entries at most are read for the diary (Proposed): a count cut off there says "at least". */
    static final int MOST_ENTRIES = 600;
    private static final DiaryReader.Found NOTHING = new DiaryReader.Found(List.of(), false);
    private final DiaryReader reader;
    private final String companion;
    private final String name;
    private final boolean placesAndWords;
    private volatile boolean news = true;
    private volatile boolean newLogin = true;
    /** The log's own lines, the newest first. */
    private DiaryReader.Found logins = NOTHING;
    private DiaryReader.Found entries = NOTHING;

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
        return reader.firstDay(companion).map(this::fromLog).orElse(LifeBook.FromLog.nothingBut(List.of()));
    }

    /** The last read found no entry before its bound, so that none is known and the book can't say that there is none. */
    public synchronized boolean hasNoEntryInReach() {
        return entries.lines().isEmpty() && entries.cutOff();
    }

    private LifeBook.FromLog fromLog(LocalDate firstDay) {
        boolean mayBeOlder = entries.cutOff() || entries.lines().size() >= MOST_ENTRIES;
        return new LifeBook.FromLog(Optional.of(firstDay), logins.lines().size(), logins.cutOff(),
                logins.lines().stream().limit(LifeBook.LOGINS_SHOWN).map(BookLog::time).toList(),
                hasNoEntryInReach() ? List.of(Diary.cannotBeRead(name))
                        : new Diary(name, firstDay, placesAndWords).told(entries.lines(), mayBeOlder));
    }

    /**
     * What is known, with what the log has since; read back only to the newest line known. If the bound comes before
     * that line, there may be others between the two.
     */
    private DiaryReader.Found withNewer(DiaryReader.Found known, Predicate<Map<String, Object>> wanted, int most)
            throws IOException {
        DiaryReader.Found newer = reader.newest(companion, wanted,
                found -> found.size() >= most || isNewestOf(known, found.getLast()));
        boolean metTheKnown = !newer.lines().isEmpty() && isNewestOf(known, newer.lines().getLast());
        if (!metTheKnown && !newer.cutOff()) {
            return newer;
        }
        return new DiaryReader.Found(Stream.concat(newer.lines().stream(),
                known.lines().stream().skip(metTheKnown ? 1 : 0)).limit(most).toList(), known.cutOff() || !metTheKnown);
    }

    private static boolean isNewestOf(DiaryReader.Found known, Map<String, Object> line) {
        return !known.lines().isEmpty() && line.equals(known.lines().getFirst());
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
