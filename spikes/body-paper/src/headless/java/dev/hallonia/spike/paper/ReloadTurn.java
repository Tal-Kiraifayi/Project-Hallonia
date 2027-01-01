package dev.hallonia.spike.paper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import org.bukkit.Bukkit;

/**
 * The four reload checks take turns. A reload changes the whole server, and a later reload heals what an earlier one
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
            "hallonia_reload_removed", "hallonia_reload_begun");
    private static final boolean[] FINISHED = new boolean[NAMESPACES.size()];

    private ReloadTurn() {
    }

    /** The roster's one look at the folders, with its outcome, a refusal too. */
    private static final Looked ROSTER = new Looked();

    /**
     * Looks once for the whole roster, at the first start, before any check has made a pack, and every start gets that
     * outcome: starts may be a tick apart, and a later start must not take the pack of a check that began before it for
     * one left by a killed run. Throws "inconclusive", and nothing changed, if this is not the reload world or any
     * pack folder was there before.
     */
    static void preflight() {
        String refusal = ROSTER.outcome(() -> refusal(Bukkit.getWorlds().get(0).getName(),
                Bukkit.getWorldContainer().toPath().resolve(WORLD).resolve("datapacks")));
        if (refusal != null) {
            throw new IllegalStateException(refusal);
        }
    }

    /** The reason for a refusal, or null: the world is the reload world and none of the pack folders is there. */
    static String refusal(String world, Path packs) {
        if (!world.equals(WORLD)) {
            return "inconclusive: started in the world " + world + ", not in " + WORLD;
        }
        for (String namespace : NAMESPACES) {
            if (Files.exists(packs.resolve(namespace))) {
                return "inconclusive: the pack " + packs.resolve(namespace) + " is there already, perhaps from a run"
                        + " that was killed; no check changed anything (README, \"A reload check\")";
            }
        }
        return null;
    }

    /** One look, made at the first ask; every ask after it gets the same outcome. */
    static final class Looked {
        private boolean looked;
        private String refusal;

        String outcome(Supplier<String> look) {
            if (!looked) {
                refusal = look.get();
                looked = true;
            }
            return refusal;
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
