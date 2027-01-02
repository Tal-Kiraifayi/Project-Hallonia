package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.OneAtATime;
import dev.hallonia.spike.core.loop.Diary;
import dev.hallonia.spike.core.loop.DiaryReader;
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
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * {@code /companion book}: the newest entries of the Book of Life, drawn from the decision log. Read off the main
 * thread, as a long log takes time, and told on it.
 *
 * @platform.paper book-read: BukkitScheduler#runTaskAsynchronously for the read, then runTask for the telling. Not run
 *     yet (companion_book_tells_a_death_and_a_return). runTaskLater ends the pause.
 * @platform.neoforge book-read: Not built: the mod keeps no decision log. Util.ioPool and the server's own execute
 *     would do the same.
 */
final class BookReads {
    /** From an answer to the same owner's next read: 3 seconds (Proposed), as a read of a long log costs the disk. */
    static final long PAUSE_TICKS = 60L;
    private final Plugin plugin;
    private final DiaryReader reader;
    /** All owners' reads: one at a time on the server, however many ask. */
    private final OneAtATime reads;
    /** Whose book is being read, or was within the pause. */
    private final Set<UUID> underWay = ConcurrentHashMap.newKeySet();
    /** What each of them was told last, until the pause is over; the main thread's only. */
    private final Map<UUID, List<String>> lastTold = new HashMap<>();

    BookReads(Plugin plugin, Path logFolder) {
        this.plugin = plugin;
        this.reader = new DiaryReader(logFolder, new GsonJson()::parse);
        this.reads = new OneAtATime(read -> Bukkit.getScheduler().runTaskAsynchronously(plugin, read),
                next -> Bukkit.getScheduler().runTask(plugin, next));
    }

    /**
     * Asked again by the same owner in the pause after an answer, that answer is told again from memory; while their book
     * is still being read, or waits for another owner's to be, the one answer is on its way. Main thread only.
     */
    void tell(UUID ownerId, String name, boolean placesAndWords, Consumer<String> owner) {
        if (!underWay.add(ownerId)) {
            lastTold.getOrDefault(ownerId, List.of()).forEach(owner);
            return;
        }
        reads.run(() -> {
            try {
                List<String> lines = lines(ownerId.toString(), name, placesAndWords);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    lastTold.put(ownerId, lines);
                    lines.forEach(owner);
                });
            } finally {
                // Also after an Error, which the scheduler logs: the owner can ask again.
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    lastTold.remove(ownerId);
                    underWay.remove(ownerId);
                }, PAUSE_TICKS);
            }
        });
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
                plugin.getLogger().warning("HALLONIA|book|not read: no entry of this companion in the newest "
                        + (DiaryReader.MOST_BYTES >> 20) + " MB of the decision log");
            }
            return diary.answer(newest);
        } catch (IOException | RuntimeException unreadable) {
            plugin.getLogger().warning("HALLONIA|book|not read: " + unreadable);
            return List.of(Diary.cannotBeRead(name));
        }
    }
}
