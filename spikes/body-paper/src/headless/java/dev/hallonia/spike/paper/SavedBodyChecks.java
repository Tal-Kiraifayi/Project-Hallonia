package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.paper.body.CompanionBody;
import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.body.SavedBodies;
import dev.hallonia.spike.paper.body.Skins;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Mannequin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The rule for a tagged mannequin that came back from a save ({@link SavedBodies}): removed and logged, while what the
 * plugin made, a mannequin without the tag and another type with the tag all stay. A saved one is staged as a mannequin
 * whose id is held only while it is added, so the entry rule lets it in and nothing then says the plugin made it.
 */
final class SavedBodyChecks {
    private static final int LOAD_WITHIN = 200;
    /** Ticks from the chunk being full to the count, so that a removal made in the load has shown. */
    private static final int SETTLE = 2;

    private SavedBodyChecks() {
    }

    /**
     * The look at the start goes through the whole world, and the checks start in the list's order, none before the one
     * before it. So this one is listed before every check that puts a tagged mannequin the plugin did not make
     * ({@link BodyEntryChecks} and {@link #all}): after them, it would remove theirs before they judge, and they would
     * pass with the entry rule broken.
     */
    static Check atTheStart() {
        return new RemovedAtTheStart();
    }

    static List<Check> all() {
        return List.of(new RemovedAndLogged(), new CompanionStays());
    }

    private static SpikePlugin plugin() {
        return JavaPlugin.getPlugin(SpikePlugin.class);
    }

    private static Mannequin notMadeByThePlugin(Arena arena, Location at) {
        HeldBodies held = arena.held;
        Mannequin made = arena.track(at.getWorld().spawn(at, Mannequin.class, false, fresh -> {
            held.add(fresh.getUniqueId());
            Companions.mark(fresh);
        }));
        held.drop(made.getUniqueId());
        return made;
    }

    private static Mannequin untagged(Arena arena, Location at) {
        return arena.track(at.getWorld().spawn(at, Mannequin.class, false, fresh -> { }));
    }

    /** The line written out here, not taken from the rule. */
    private static String removedLine(Location at) {
        return String.format(Locale.ROOT, "Removed a saved companion that Hallonia did not make, in world %s at %d %d %d.",
                at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    private static int timesSaid(String line) {
        return Collections.frequency(plugin().savedBodyLines(), line);
    }

    private static long tagged(Arena arena, Location at) {
        return BodyEntryChecks.counted(arena, at, Mannequin.class, true);
    }

    private static long plain(Arena arena, Location at) {
        return BodyEntryChecks.counted(arena, at, Mannequin.class, false);
    }

    /** A floor whose chunk is let go once the scene stands on it, then held again, and judged once it is full. */
    abstract static class LoadedAgain implements Check {
        private final double floorDz;
        HeldArea area;
        private int letGoAt = -1;
        private int heldAgainAt = -1;
        private int fullAt = -1;

        LoadedAgain(double floorDz) {
            this.floorDz = floorDz;
        }

        abstract void put(Arena arena);

        /** Why the scene is not as it must be before the chunk is let go, or null. */
        abstract String notStaged(Arena arena);

        /** True once the chunk's entities went where this check needs them to be. */
        abstract boolean isAway();

        abstract Outcome judge(Arena arena);

        Location spot(int dx, int dz) {
            return area.place().add(dx, 0.0, dz);
        }

        @Override
        public final int timeoutTicks() {
            return SETTLE + HeldArea.UNLOAD_WITHIN + LOAD_WITHIN + 20;
        }

        @Override
        public final void start(Arena arena) {
            area = HeldArea.at(arena, floorDz);
            put(arena);
        }

        @Override
        public final Outcome tick(Arena arena, int tick) {
            if (letGoAt < 0) {
                if (tick < SETTLE) {
                    return null;
                }
                String wrong = notStaged(arena);
                if (wrong != null) {
                    return finish(arena, Outcome.fail("cannot stage: " + wrong));
                }
                area.letGo();
                letGoAt = tick;
                return null;
            }
            if (heldAgainAt < 0) {
                if (!area.isFull() && isAway()) {
                    area.hold();
                    heldAgainAt = tick;
                }
                return null;
            }
            if (fullAt < 0) {
                fullAt = area.isFull() ? tick : -1;
                return null;
            }
            return tick < fullAt + SETTLE ? null : finish(arena, judge(arena));
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            return finish(arena, Outcome.fail(Checks.fmt("timed out; let go at t%d, held again at t%d, full at t%d",
                    letGoAt, heldAgainAt, fullAt)));
        }

        @Override
        public final void onThrow(Arena arena) {
            if (area != null) {
                finish(arena, null);
            }
        }

        /** What the scene put is removed while its chunk is held, so that no save keeps it; then the floor goes. */
        private Outcome finish(Arena arena, Outcome outcome) {
            area.hold();
            try {
                area.place().getNearbyEntitiesByType(Mannequin.class, 8.0).forEach(arena::track);
                area.place().getNearbyEntitiesByType(ArmorStand.class, 8.0).forEach(arena::track);
                arena.cleanup();
            } finally {
                area.putBack();
            }
            return outcome;
        }
    }

    /** Written to the save and read back: the tagged mannequin is removed and logged; the other two are there again. */
    private static final class RemovedAndLogged extends LoadedAgain {
        private Mannequin plainPut;
        private Mannequin taggedPut;

        RemovedAndLogged() {
            super(HeldArea.FAR);
        }

        @Override
        public String id() {
            return "saved_tagged_mannequin_is_removed_and_logged";
        }

        @Override
        public String claim() {
            return "Read back from a save with its chunk, a mannequin with the companion's tag that the plugin did not make"
                    + " is removed (0 counted) and logged once with its world and place; a mannequin without the tag and an"
                    + " armour stand with it, saved beside it, are there again (1 each)";
        }

        @Override
        void put(Arena arena) {
            taggedPut = notMadeByThePlugin(arena, spot(-3, -3));
            plainPut = untagged(arena, spot(3, -3));
            arena.track(area.place().getWorld().spawn(spot(-3, 3), ArmorStand.class, Companions::mark));
        }

        @Override
        String notStaged(Arena arena) {
            long tagged = tagged(arena, spot(-3, -3));
            long plain = plain(arena, spot(3, -3));
            long stands = BodyEntryChecks.counted(arena, spot(-3, 3), ArmorStand.class, true);
            return tagged == 1 && plain == 1 && stands == 1 ? null
                    : Checks.fmt("put, tagged %d (1), untagged %d (1), armour stands %d (1)", tagged, plain, stands);
        }

        /** Unloaded with the chunk, so what is there after the load was read from the save. */
        @Override
        boolean isAway() {
            return taggedPut.isDead() && plainPut.isDead();
        }

        @Override
        Outcome judge(Arena arena) {
            long tagged = tagged(arena, spot(-3, -3));
            List<Mannequin> plain = new ArrayList<>(spot(3, -3).getNearbyEntitiesByType(Mannequin.class, 1.5));
            long stands = BodyEntryChecks.counted(arena, spot(-3, 3), ArmorStand.class, true);
            boolean readBack = plain.size() == 1 && plain.getFirst() != plainPut
                    && plain.getFirst().getUniqueId().equals(plainPut.getUniqueId());
            int said = timesSaid(removedLine(spot(-3, -3)));
            String detail = Checks.fmt("after the load: tagged mannequins %d (0); untagged %d (1), read back from the save"
                    + " %b (true); tagged armour stands %d (1); the line said %d times (1)", tagged, plain.size(),
                    readBack, stands, said);
            return tagged == 0 && readBack && stands == 1 && said == 1 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * The chunk goes below full and becomes full again with the three still in it, so one load names them all. That the
     * load reached the rule is shown by the tagged one beside the companion, which it removes.
     */
    private static final class CompanionStays extends LoadedAgain {
        private Mannequin companion;

        CompanionStays() {
            super(HeldArea.NEAR);
        }

        @Override
        public String id() {
            return "companion_stays_as_its_chunk_loads_again";
        }

        @Override
        public String claim() {
            return "In one load of a chunk, a companion's body made by the plugin's maker stays, the same one, its id held,"
                    + " with nothing logged of it; the tagged mannequin the plugin did not make, beside it, is removed and"
                    + " logged once; the mannequin without the tag stays";
        }

        @Override
        void put(Arena arena) {
            notMadeByThePlugin(arena, spot(-3, -3));
            untagged(arena, spot(3, -3));
            companion = arena.track(CompanionBody.spawn(arena.held, "Ranger", spot(3, 3),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
        }

        @Override
        String notStaged(Arena arena) {
            long tagged = tagged(arena, spot(-3, -3));
            long plain = plain(arena, spot(3, -3));
            return tagged == 1 && plain == 1 && companion.isValid() ? null
                    : Checks.fmt("put, tagged %d (1), untagged %d (1), the companion in the world %b (true)", tagged, plain,
                            companion.isValid());
        }

        @Override
        boolean isAway() {
            return !companion.isValid();
        }

        @Override
        Outcome judge(Arena arena) {
            long tagged = tagged(arena, spot(-3, -3));
            long plain = plain(arena, spot(3, -3));
            boolean stays = companion.isValid() && arena.held.holds(companion.getUniqueId());
            int said = timesSaid(removedLine(spot(-3, -3)));
            String place = Checks.fmt(" at %d %d %d.", spot(3, 3).getBlockX(), spot(3, 3).getBlockY(),
                    spot(3, 3).getBlockZ());
            long saidOfIt = plugin().savedBodyLines().stream().filter(line -> line.endsWith(place)).count();
            String detail = Checks.fmt("after the load: the companion in the world and held %b (true), lines of it %d (0);"
                    + " tagged, not the plugin's: %d (0), the line said %d times (1); untagged %d (1)", stays, saidOfIt,
                    tagged, said, plain);
            return stays && saidOfIt == 0 && tagged == 0 && said == 1 && plain == 1 ? Outcome.pass(detail)
                    : Outcome.fail(detail);
        }
    }

    /** What the plugin does once as it starts, asked again by the check on its own arena. */
    private static final class RemovedAtTheStart implements Check {
        private Location taggedAt;
        private Location plainAt;
        private Mannequin companion;

        @Override
        public String id() {
            return "saved_tagged_mannequin_is_removed_at_the_start";
        }

        @Override
        public String claim() {
            return "Looking through the loaded worlds as the plugin does when it starts, a tagged mannequin it did not make"
                    + " is removed and logged once; its own companion and a mannequin without the tag stay";
        }

        @Override
        public int timeoutTicks() {
            return SETTLE + 5;
        }

        @Override
        public void start(Arena arena) {
            taggedAt = arena.at(-4, 0, Arena.FACING_PLUS_X);
            plainAt = arena.at(4, 0, Arena.FACING_PLUS_X);
            notMadeByThePlugin(arena, taggedAt);
            untagged(arena, plainAt);
            companion = arena.track(CompanionBody.spawn(arena.held, "Ranger", arena.at(0, 0, Arena.FACING_PLUS_X),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            plugin().savedBodies().atStart(List.of(arena.world));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < SETTLE) {
                return null;
            }
            long tagged = tagged(arena, taggedAt);
            long plain = plain(arena, plainAt);
            int said = timesSaid(removedLine(taggedAt));
            String detail = Checks.fmt("tagged, not the plugin's: %d (0), the line said %d times (1); the companion in the"
                    + " world %b (true); untagged %d (1)", tagged, said, companion.isValid(), plain);
            return tagged == 0 && said == 1 && companion.isValid() && plain == 1 ? Outcome.pass(detail)
                    : Outcome.fail(detail);
        }
    }
}
