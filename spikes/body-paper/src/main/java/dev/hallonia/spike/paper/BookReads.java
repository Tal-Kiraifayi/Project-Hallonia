package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.Diary;
import dev.hallonia.spike.core.loop.DiaryReader;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * {@code /companion book}: the newest entries of the Book of Life, drawn from the decision log. Read off the main
 * thread, as a long log takes time, and told on it.
 *
 * @platform.paper book-read: BukkitScheduler#runTaskAsynchronously for the read, then runTask for the telling. Not run
 *     yet (companion_book_tells_a_death_and_a_return).
 * @platform.neoforge book-read: Not built: the mod keeps no decision log. Util.ioPool and the server's own execute
 *     would do the same.
 */
final class BookReads {
    private final Plugin plugin;
    private final DiaryReader reader;
    private final Set<UUID> underWay = ConcurrentHashMap.newKeySet();

    BookReads(Plugin plugin, Path logFolder) {
        this.plugin = plugin;
        this.reader = new DiaryReader(logFolder, new GsonJson()::parse);
    }

    /** Asked again by the same owner while their book is being read, nothing more is begun. */
    void tell(UUID ownerId, String name, boolean placesAndWords, Consumer<String> owner) {
        if (!underWay.add(ownerId)) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<String> lines = lines(ownerId.toString(), name, placesAndWords);
            underWay.remove(ownerId);
            Bukkit.getScheduler().runTask(plugin, () -> lines.forEach(owner));
        });
    }

    private List<String> lines(String companion, String name, boolean placesAndWords) {
        try {
            List<Map<String, Object>> newest =
                    reader.newest(companion, line -> Diary.isEntry(line, placesAndWords), Diary.NEWEST_TOLD);
            if (newest.isEmpty()) {
                return List.of(Diary.nothingYet(name));
            }
            LocalDate firstDay = reader.firstDay(companion).orElseThrow();
            return Stream.concat(Stream.of(Diary.heading(name)),
                    new Diary(name, firstDay, placesAndWords).sentences(newest).stream()).toList();
        } catch (IOException | RuntimeException unreadable) {
            plugin.getLogger().warning("HALLONIA|book|not read: " + unreadable);
            return List.of(Diary.cannotBeRead(name));
        }
    }
}
