package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.OneAtATime;
import dev.hallonia.spike.core.loop.BookLog;
import dev.hallonia.spike.core.loop.Diary;
import dev.hallonia.spike.core.loop.DiaryReader;
import dev.hallonia.spike.core.loop.LifeBook;
import dev.hallonia.spike.core.loop.LogLine;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * What the Book of Life draws from the decision log: the newest entries for {@code /companion book}, and all the book as
 * an item shows. Read off the main thread, as a long log takes time; the entries are told on it.
 *
 * @platform.paper book-read: BukkitScheduler#runTaskAsynchronously for the read, then runTask for the telling and for the
 *     next read. runTaskLater ends the pause. Tested on Paper in server run 199 at a0906d39, before the reads went one
 *     at a time (companion_book_tells_a_death_and_a_return, life_book_draws_its_pages_from_the_log); not run since.
 * @platform.neoforge book-read: Not built: the mod keeps no decision log. Util.ioPool and the server's own execute
 *     would do the same.
 */
final class BookReads {
    /** From an answer to the same owner's next read: 3 seconds (Proposed), as a read of a long log costs the disk. */
    static final long PAUSE_TICKS = 60L;
    private final Plugin plugin;
    private final DiaryReader reader;
    /** All owners' reads, told in chat or for the item: one at a time on the server, however many ask. */
    private final OneAtATime reads;
    /** Whose book is being read, or was within the pause. */
    private final Set<UUID> underWay = ConcurrentHashMap.newKeySet();
    /** What each of them was told last, until the pause is over; the main thread's only. */
    private final Map<UUID, List<String>> lastTold = new HashMap<>();
    private final Map<String, Book> books = new ConcurrentHashMap<>();

    /** One companion's book as an item, for its owner's visit: what was read last, and whether a read is under way. */
    private static final class Book {
        private final BookLog log;
        private final AtomicBoolean underWay = new AtomicBoolean();
        private volatile LifeBook.FromLog last;

        private Book(BookLog log) {
            this.log = log;
        }
    }

    BookReads(Plugin plugin, Path logFolder) {
        this.plugin = plugin;
        this.reader = new DiaryReader(logFolder, new GsonJson()::parse);
        this.reads = new OneAtATime(read -> Bukkit.getScheduler().runTaskAsynchronously(plugin, read),
                next -> Bukkit.getScheduler().runTask(plugin, next));
    }

    /**
     * Asked again by the same owner in the pause after an answer, that answer is told again from memory; while their book
     * is still being read, or waits for another owner's to be, the one answer is on its way. With the line of reads
     * full it can't be read now. For one who has left ({@code isHere}) when their turn comes nothing is read. Main
     * thread only.
     */
    void tell(UUID ownerId, String name, boolean placesAndWords, BooleanSupplier isHere, Consumer<String> owner) {
        if (!underWay.add(ownerId)) {
            lastTold.getOrDefault(ownerId, List.of()).forEach(owner);
            return;
        }
        boolean inLine = reads.run(isHere, () -> {
            try {
                List<String> lines = lines(ownerId.toString(), name, placesAndWords);
                Bukkit.getScheduler().runTask(plugin, () -> answer(ownerId, lines, owner));
            } finally {
                // Also after an Error, which the scheduler logs: the owner can ask again.
                endThePauseLater(ownerId);
            }
        }, () -> underWay.remove(ownerId));
        if (!inLine) {
            plugin.getLogger().warning("HALLONIA|book|not read: " + OneAtATime.MOST_IN_LINE + " reads wait already");
            answer(ownerId, List.of(Diary.cannotBeRead(name)), owner);
            endThePauseLater(ownerId);
        }
    }

    private void answer(UUID ownerId, List<String> lines, Consumer<String> owner) {
        lastTold.put(ownerId, lines);
        lines.forEach(owner);
    }

    /** Any thread. */
    private void endThePauseLater(UUID ownerId) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            lastTold.remove(ownerId);
            underWay.remove(ownerId);
        }, PAUSE_TICKS);
    }

    private List<String> lines(String companion, String name, boolean placesAndWords) {
        try {
            Optional<LocalDate> firstDay = reader.firstDay(companion);
            if (firstDay.isEmpty()) {
                return List.of(Diary.nothingYet(name));
            }
            Diary diary = new Diary(name, firstDay.get(), placesAndWords);
            DiaryReader.Found newest =
                    reader.newest(companion, line -> Diary.isEntry(line, placesAndWords), diary::isEnough);
            if (newest.cutOff() && newest.lines().isEmpty()) {
                warnOfNoEntryInReach();
            }
            return diary.answer(newest);
        } catch (IOException | RuntimeException unreadable) {
            plugin.getLogger().warning("HALLONIA|book|not read: " + unreadable);
            return List.of(Diary.cannotBeRead(name));
        }
    }

    /** Why the owner is told that the book can't be read ({@link Diary#cannotBeRead}) though nothing threw. */
    private void warnOfNoEntryInReach() {
        plugin.getLogger().warning("HALLONIA|book|not read: no entry of this companion in the newest "
                + (DiaryReader.MOST_BYTES >> 20) + " MB of the decision log");
    }

    /**
     * What is known now, empty before the first read is done; news are read in their turn, for the next question,
     * unless the companion has ended by then, as when its owner left. With the line of reads full the next question asks
     * for them again. Main thread only.
     */
    Optional<LifeBook.FromLog> forTheItem(UUID ownerId, String name, boolean placesAndWords) {
        String companion = ownerId.toString();
        Book book = books.computeIfAbsent(companion,
                id -> new Book(new BookLog(reader, id, name, placesAndWords)));
        if (book.log.hasNews() && book.underWay.compareAndSet(false, true)) {
            Runnable notRead = () -> book.underWay.set(false);
            if (!reads.run(() -> books.get(companion) == book, () -> read(book, name), notRead)) {
                notRead.run();
            }
        }
        return Optional.ofNullable(book.last);
    }

    private void read(Book book, String name) {
        try {
            book.last = book.log.read();
            if (book.log.hasNoEntryInReach()) {
                warnOfNoEntryInReach();
            }
        } catch (IOException | RuntimeException unreadable) {
            plugin.getLogger().warning("HALLONIA|book|not read: " + unreadable);
            if (book.last == null) {
                book.last = LifeBook.FromLog.nothingBut(List.of(Diary.cannotBeRead(name)));
            }
        } finally {
            book.underWay.set(false);
        }
    }

    /** A line was written to the log. Any thread. */
    void heard(LogLine line) {
        Book book = line.companion() == null ? null : books.get(line.companion());
        if (book != null) {
            book.log.heard(line);
        }
    }

    /** The companion ended: nothing of its book is kept in memory. */
    void ended(UUID ownerId) {
        books.remove(ownerId.toString());
    }
}
