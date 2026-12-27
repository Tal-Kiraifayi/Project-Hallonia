package dev.hallonia.spike.paper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.Bukkit;

/**
 * The three reload checks take turns. A reload changes the whole server, and a later reload heals what an earlier one
 * left stale, so while one of them waits for its verdict no other may change a pack or reload. Each check holds a
 * {@link Place}: it makes its pack and reloads only when every check before it has had its verdict and has taken its
 * pack away ({@link Place#done()}, whatever the ending was). Until then it only waits, and its time budget is its own
 * plus those of the checks before it. {@link #preflight()} looks at all the pack folders before any of them is made.
 */
final class ReloadTurn {
    /** The world the build starts for the reload checks (build.gradle.kts). */
    static final String WORLD = "reload-check";
    /** The namespace, and so the pack folder, of each check in its turn. */
    static final List<String> NAMESPACES = List.of("hallonia_reload_check", "hallonia_reload_changed",
            "hallonia_reload_removed");
    private static final boolean[] FINISHED = new boolean[NAMESPACES.size()];

    private ReloadTurn() {
    }

    /** Throws "inconclusive", and changes nothing, if this is not the reload world or any of the packs is there. */
    static void preflight() {
        String world = Bukkit.getWorlds().get(0).getName();
        if (!world.equals(WORLD)) {
            throw new IllegalStateException("inconclusive: started in the world " + world + ", not in " + WORLD);
        }
        Path packs = Bukkit.getWorldContainer().toPath().resolve(WORLD).resolve("datapacks");
        for (String namespace : NAMESPACES) {
            if (Files.exists(packs.resolve(namespace))) {
                throw new IllegalStateException("inconclusive: the pack " + packs.resolve(namespace) + " is there"
                        + " already, perhaps from a run that was killed; no check changed anything (README, \"A reload"
                        + " check\")");
            }
        }
    }

    /** The place of the check with this namespace. */
    static final class Place {
        private final int index;

        Place(String namespace) {
            this.index = NAMESPACES.indexOf(namespace);
        }

        boolean myTurn() {
            for (int before = 0; before < index; before++) {
                if (!FINISHED[before]) {
                    return false;
                }
            }
            return true;
        }

        /** Its own verdict is in and its files are gone (or it ended in any other way); the next may begin. */
        void done() {
            FINISHED[index] = true;
        }
    }
}
