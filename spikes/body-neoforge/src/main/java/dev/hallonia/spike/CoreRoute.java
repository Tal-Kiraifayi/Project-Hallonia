package dev.hallonia.spike;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Destination;
import dev.hallonia.spike.core.Route;
import dev.hallonia.spike.core.WayFinder;
import net.minecraft.server.level.ServerLevel;

/**
 * The mod's way to a place, found by the shared core's way-finding over the server's own blocks: the one call from
 * the mod into the core so far (docs/shared-core-story.md, section 5). The server check
 * {@code core_way_finder_finds_a_route} asks it, so taking the call out fails that check.
 */
final class CoreRoute {
    private CoreRoute() {
    }

    static Route find(ServerLevel level, Cell start, Destination destination) {
        return WayFinder.find(new LevelTerrain(level), start, destination);
    }

    /** Where the core's classes were loaded from, by the last part of its location only, and by which loader. */
    static String coreSource() {
        var source = WayFinder.class.getProtectionDomain().getCodeSource();
        String location = source == null ? "unknown" : source.getLocation().getPath().replaceAll("/+$", "");
        return location.substring(location.lastIndexOf('/') + 1) + " by "
                + WayFinder.class.getClassLoader().getClass().getSimpleName();
    }
}
