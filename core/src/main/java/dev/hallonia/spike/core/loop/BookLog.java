package dev.hallonia.spike.core.loop;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * What one companion's Book of Life needs of the decision log, kept for a visit so that only what is new is read again.
 * The logins are counted back over the log at the visit's first look at the book. Never {@link #read} on the server's
 * main thread; {@link #heard} and {@link #hasNews} are for any thread. The logins and the diary are read in one go, which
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
    private final Part logins = new Part(BookLog::isLogin, Integer.MAX_VALUE);
    private final Part entries;

    /** The log's lines for one part of the book: those known, and those that the read under way has found. */
    private static final class Part {
        private final Predicate<Map<String, Object>> wanted;
        private final int most;
        /** The newest first. */
        private DiaryReader.Found known = NOTHING;
        private List<Map<String, Object>> newer = List.of();
        private boolean metTheKnown;

        private Part(Predicate<Map<String, Object>> wanted, int most) {
            this.wanted = wanted;
            this.most = most;
        }

        private void begin() {
            newer = new ArrayList<>();
            metTheKnown = false;
        }

        /** Nothing older is wanted: it has the most there may be, or is back at the newest line known. */
        private boolean isDone() {
            return metTheKnown || newer.size() >= most;
        }

        private boolean takes(Map<String, Object> line) {
            if (isDone() || !wanted.test(line)) {
                return false;
            }
            newer.add(line);
            metTheKnown = !known.lines().isEmpty() && line.equals(known.lines().getFirst());
            return true;
        }

        /** If the bound came before the newest line known, there may be others between the two. */
        private void end(boolean readCutOff) {
            if (metTheKnown || readCutOff && !isDone()) {
                known = new DiaryReader.Found(Stream.concat(newer.stream(),
                        known.lines().stream().skip(metTheKnown ? 1 : 0)).limit(most).toList(),
                        known.cutOff() || !metTheKnown);
            } else {
                known = new DiaryReader.Found(List.copyOf(newer), false);
            }
            newer = List.of();
        }
    }

    public BookLog(DiaryReader reader, String companion, String name, boolean placesAndWords) {
        this.reader = reader;
        this.companion = companion;
        this.name = name;
        this.placesAndWords = placesAndWords;
        this.entries = new Part(line -> Diary.isEntry(line, placesAndWords), MOST_ENTRIES);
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
        boolean countsLogins = newLogin;
        newLogin = false;
        boolean counted = false;
        try {
            readOn(countsLogins ? List.of(logins, entries) : List.of(entries));
            counted = true;
        } finally {
            if (countsLogins && !counted) {
                newLogin = true;
            }
        }
        return reader.firstDay(companion).map(this::fromLog).orElse(LifeBook.FromLog.nothingBut(List.of()));
    }

    /** The last read found no entry before its bound, so that none is known and the book can't say that there is none. */
    public synchronized boolean hasNoEntryInReach() {
        return entries.known.lines().isEmpty() && entries.known.cutOff();
    }

    private LifeBook.FromLog fromLog(LocalDate firstDay) {
        boolean mayBeOlder = entries.known.cutOff() || entries.known.lines().size() >= MOST_ENTRIES;
        return new LifeBook.FromLog(Optional.of(firstDay), logins.known.lines().size(), logins.known.cutOff(),
                logins.known.lines().stream().limit(LifeBook.LOGINS_SHOWN).map(BookLog::time).toList(),
                hasNoEntryInReach() ? List.of(Diary.cannotBeRead(name))
                        : new Diary(name, firstDay, placesAndWords).told(entries.known.lines(), mayBeOlder));
    }

    /** Reads back until each part is back at what it knew, or has its most; no line is read twice for two parts. */
    private void readOn(List<Part> parts) throws IOException {
        parts.forEach(Part::begin);
        DiaryReader.Found read = reader.newest(companion, line -> isTaken(line, parts),
                found -> parts.stream().allMatch(Part::isDone));
        parts.forEach(part -> part.end(read.cutOff()));
    }

    private static boolean isTaken(Map<String, Object> line, List<Part> parts) {
        boolean taken = false;
        for (Part part : parts) {
            taken |= part.takes(line);
        }
        return taken;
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
