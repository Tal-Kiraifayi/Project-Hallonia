package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * How many bodies a companion has once its area has unloaded and loaded again: one, its own. Every mannequin on the
 * area's floor is counted, the companion's and any other. Each scene unloads the area by the check's own chunk ticket,
 * never by chance: the companion follows its owner on the floor of a {@link HeldArea}; its owner goes 200 blocks off and
 * the check takes the ticket away; once the companion has found its body gone with the chunk, the owner walks back after
 * the scene's time and the ticket is put back; 30 ticks after its next body is made, the bodies on the floor are counted.
 * Each line of the detail says which body is which, how many ticks it has lived and whether the game holds it valid.
 */
final class BodyCountChecks {
    private static final int LET_GO_AT = 20;
    /** The unload checks' own bound for a body to go once its chunk is let go. */
    private static final int UNLOAD_WITHIN = 200;
    /** Longer than the 10 seconds after which its owner hears that it is too far away, as in the play that showed it. */
    private static final int ELEVEN_SECONDS = 220;
    /** About 7 seconds, as the area unloaded while a tester respawned in play. */
    private static final int SEVEN_SECONDS = 140;
    private static final int WATCH_AFTER_BACK = 30;
    /** The floor is 9 blocks square; a body that stood anywhere on it is inside this reach of its middle. */
    private static final double COUNTED_WITHIN = 8.0;
    private static final String UNLOADED = "unloaded with its chunk";

    private BodyCountChecks() {
    }

    static List<Check> all() {
        return List.of(
                new OneBodyAfterItsAreaLoadsAgain(Scene.HELD_AGAIN_AFTER_ELEVEN_SECONDS),
                new OneBodyAfterItsAreaLoadsAgain(Scene.HELD_AGAIN_AFTER_SEVEN_SECONDS),
                new OneBodyAfterItsAreaLoadsAgain(Scene.LET_GO_AS_ITS_FIRST_BODY_IS_MADE),
                new OneBodyAfterItsAreaLoadsAgain(Scene.UNLOADED_FAR_FROM_EVERY_HELD_CHUNK));
    }

    /** How the area is unloaded, and how long it stays so. */
    enum Scene {
        /** Let go on tick 20, held again 11 seconds after its body went: as a long walk away and back in play. */
        HELD_AGAIN_AFTER_ELEVEN_SECONDS("demo_one_body_after_its_area_loads_again",
                "Its area unloaded behind its owner and loaded again 11 seconds later", HeldArea.NEAR, false, ELEVEN_SECONDS),
        /** Let go on tick 20, held again within 140 ticks of its body going: as the short unload seen in play. */
        HELD_AGAIN_AFTER_SEVEN_SECONDS("demo_one_body_after_its_area_loads_again_within_seven_seconds",
                "Its area unloaded behind its owner and loaded again 7 seconds later", HeldArea.NEAR, false, SEVEN_SECONDS),
        /**
         * Let go in the tick its first body is made, before the companion's first tick: as its area unloading at once
         * after its owner joined, in play. Held again 11 seconds after its body went.
         */
        LET_GO_AS_ITS_FIRST_BODY_IS_MADE("demo_one_body_after_its_area_unloads_as_its_first_body_is_made",
                "Its area unloaded in the tick its first body was made and loaded again 11 seconds later", HeldArea.NEAR, true,
                ELEVEN_SECONDS),
        /**
         * As the first scene, with the area so far from every other held chunk that nothing keeps it loaded once the
         * check lets it go: the one scene in which the chunk is unloaded outright, not only left below full. A mannequin
         * saved with the world left on this floor would be saved with the chunk, kept in the check world and counted in
         * the next run; a companion's body is never saved with the world.
         */
        UNLOADED_FAR_FROM_EVERY_HELD_CHUNK("demo_one_body_after_its_area_unloads_far_from_every_held_chunk",
                "Its area unloaded far from every held chunk and loaded again 11 seconds later", HeldArea.FAR, false,
                ELEVEN_SECONDS);

        final String id;
        final String how;
        final double placeDz;
        final boolean letGoAsMade;
        final int heldAgainAfter;

        Scene(String id, String how, double placeDz, boolean letGoAsMade, int heldAgainAfter) {
            this.id = id;
            this.how = how;
            this.placeDz = placeDz;
            this.letGoAsMade = letGoAsMade;
            this.heldAgainAfter = heldAgainAfter;
        }
    }

    /** One scene: unload, load again, and count the bodies on the floor. */
    private static final class OneBodyAfterItsAreaLoadsAgain extends ScriptedCompanionCheck {
        private final Scene scene;
        private HeldArea area;
        private Location place;
        /** Where its owner goes when the area is let go: 200 blocks off on the arena's own line, as in the unload checks. */
        private Location away;
        /** The body the companion had on its last tick with one: the body that went with the chunk. */
        private Mannequin lastBody;
        private Mannequin wentBody;
        private int letGoAt = -1;
        private int wentAt = -1;
        private int heldAgainAt = -1;
        private int newBodyAt = -1;
        private String wentBodyWhenHeldAgain = "not held again";

        OneBodyAfterItsAreaLoadsAgain(Scene scene) {
            this.scene = scene;
        }

        @Override
        public String id() {
            return scene.id;
        }

        @Override
        public String claim() {
            return scene.how + ", the demo companion has exactly one body there, its own: no other mannequin stands on its"
                    + " area's floor";
        }

        @Override
        public int timeoutTicks() {
            return LET_GO_AT + UNLOAD_WITHIN + scene.heldAgainAfter + WATCH_AFTER_BACK + 40;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, scene.placeDz);
            place = area.place();
            away = arena.at(200, 0, 90.0F);
            startCompanion(place);
            lastBody = body();
            if (scene.letGoAsMade) {
                letGo(0);
            }
        }

        private void letGo(int tick) {
            owner.moveTo(away);
            area.letGo();
            letGoAt = tick;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (!scene.letGoAsMade && tick == LET_GO_AT) {
                letGo(tick);
            }
            if (wentAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                wentAt = tick;
                wentBody = lastBody;
            }
            if (body() != null) {
                lastBody = body();
            }
            if (wentAt < 0) {
                return letGoAt >= 0 && tick > letGoAt + UNLOAD_WITHIN
                        ? finish(Outcome.fail(Checks.fmt("its body never went with its chunk, let go at tick %d; log: %s", letGoAt,
                                log())))
                        : null;
            }
            if (tick == wentAt + scene.heldAgainAfter) {
                wentBodyWhenHeldAgain = Checks.fmt("valid %b, dead %b, health %.1f", wentBody.isValid(), wentBody.isDead(),
                        wentBody.getHealth());
                owner.moveTo(place);
                area.hold();
                heldAgainAt = tick;
            }
            if (heldAgainAt >= 0 && newBodyAt < 0 && fresh.contains("body spawned")) {
                newBodyAt = tick;
            }
            if (newBodyAt < 0 || tick < newBodyAt + WATCH_AFTER_BACK) {
                return null;
            }
            return finish(count(tick));
        }

        /** Every mannequin on the area's floor now: the companion's own body, and any other. */
        private Outcome count(int tick) {
            List<Mannequin> found = List.copyOf(place.getWorld().getNearbyEntitiesByType(Mannequin.class, place, COUNTED_WITHIN));
            boolean ownThere = found.stream().anyMatch(companion::hasBody);
            long others = found.stream().filter(body -> !companion.hasBody(body)).count();
            String detail = Checks.fmt("let go at tick %d; its body went with the chunk at tick %d; held again at tick %d, the body"
                            + " that went then: %s; new body at tick %d; mannequins on the floor at tick %d: %d [%s]; log: %s", letGoAt,
                    wentAt, heldAgainAt, wentBodyWhenHeldAgain, newBodyAt, tick, found.size(), describe(found), log());
            return verdict(ownThere && others == 0, detail);
        }

        private String describe(List<Mannequin> found) {
            List<String> each = new ArrayList<>();
            for (Mannequin body : found) {
                String which = companion.hasBody(body) ? "its body" : body.equals(wentBody) ? "the body that went with the chunk"
                        : "another mannequin";
                each.add(Checks.fmt("%s: named %s, companion's mark %b, lived %d ticks, valid %b", which, body.getName(),
                        Companions.isCompanion(body), body.getTicksLived(), body.isValid()));
            }
            return String.join("; ", each);
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.clear();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: let go at tick %d, its body went at tick %d, held again at tick %d,"
                    + " new body at tick %d; log: %s", letGoAt, wentAt, heldAgainAt, newBodyAt, log())));
        }
    }

    /**
     * A stone floor to the side of an arena, held loaded by the check's own plugin ticket until it lets go. Conjured by
     * command, and cleared by {@link #clear}. Copied from the death and return checks' held area, which is private to
     * them, with the distance from the arena made a parameter so that one scene can stand far from every held chunk.
     *
     * @platform.paper chunk-unload-by-scene: World#addPluginChunkTicket loads and holds a chunk at the forced ticket's
     *     level, 31; removePluginChunkTicket lets it go. 80 blocks off, an arena's forced chunks 4 chunks away keep it
     *     loaded below full, so its entities stop being tracked (Entity#isValid false) but stay in it; 400 blocks off,
     *     nothing keeps it and it is unloaded outright. Tested headless.
     */
    private static final class HeldArea {
        /** 80 blocks off: 4 chunks from the arena's forced chunks, as the death and return checks' area. */
        static final double NEAR = 80.0;
        /** 400 blocks off: 24 chunks from the arenas' forced chunks and 20 from any other check's held area. */
        static final double FAR = 400.0;
        private static final int FLOOR_HALF = 4;
        private final List<Block> built = new ArrayList<>();
        private final World world;
        private final Location place;
        private final int chunkX;
        private final int chunkZ;

        private HeldArea(Arena arena, double placeDz) {
            world = arena.world;
            place = arena.at(0, placeDz, Arena.FACING_PLUS_X);
            chunkX = place.getBlockX() >> 4;
            chunkZ = place.getBlockZ() >> 4;
        }

        static HeldArea at(Arena arena, double placeDz) {
            HeldArea area = new HeldArea(arena, placeDz);
            area.hold();
            area.build();
            return area;
        }

        private void build() {
            for (int dx = -FLOOR_HALF; dx <= FLOOR_HALF; dx++) {
                for (int dz = -FLOOR_HALF; dz <= FLOOR_HALF; dz++) {
                    Block floor = place.getBlock().getRelative(dx, -1, dz);
                    floor.setType(Material.STONE);
                    built.add(floor);
                    for (int dy = 0; dy <= 2; dy++) {
                        floor.getRelative(0, dy + 1, 0).setType(Material.AIR);
                    }
                }
            }
        }

        /** Where an owner stands on the floor, facing +X. */
        Location place() {
            return place.clone();
        }

        void hold() {
            world.addPluginChunkTicket(chunkX, chunkZ, JavaPlugin.getPlugin(SpikePlugin.class));
        }

        void letGo() {
            world.removePluginChunkTicket(chunkX, chunkZ, JavaPlugin.getPlugin(SpikePlugin.class));
        }

        /** Takes the floor away and lets the chunk go. */
        void clear() {
            hold();
            built.forEach(block -> block.setType(Material.AIR));
            letGo();
        }
    }
}
