package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.TimeAway;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.ItemStack;

/**
 * Where the demo companion's body is put: on ground it can stand on, never in the air or inside a block, and not at
 * all while there is none. Beside its owner only when made fresh (as {@link ScriptedCompanionCheck} makes it) and on
 * {@code /companion come}; after dying, at its owner's respawn point. They prove what the server does with a
 * stand-in owner, not what a client draws.
 */
final class ArrivalChecks {
    /** The lines the owner is told, written out in full, not read from the code that says them. */
    private static final String KILLED_AT_BED =
            "Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.";
    private static final String WAITING_AT_BED = "Ranger is waiting: there is no ground they can stand on at your bed.";
    private static final String WAITING = "Ranger is waiting: there is no ground under you they can stand on.";

    private ArrivalChecks() {
    }

    static List<Check> all() {
        return List.of(
                new JoinsOnGroundUnderHoveringOwner(),
                new ReturnsOnGroundAfterKill(),
                new WaitsForGround(),
                new FacingAWall(false),
                new FacingAWall(true),
                new ReturnsAtRespawnPointAndWalks(),
                new UnloadedBodyWaitsWhereItStood(),
                new BodyTakenOutWithoutBeingKilled(),
                new InsideAFenceSeenFromAbove(),
                new WaitingNamesTheBedItTries(),
                new ComeWhileDeadKeepsTheReturnNotice(),
                new PackTidiedWithNoBody(),
                new ComeNotUnderAFloodedRoof(),
                new FreshFacesItsOwner(),
                new ComeIntoDeepWater(),
                new ComeBesideAnUnloadedChunk());
    }

    /**
     * Made fresh, the demo companion faces its owner, level, whichever way the owner looks: its yaw is the owner's plus
     * 180 and its pitch 0. Two owners stand in one arena, each looking 60 degrees round from +X towards +Z and 30 degrees
     * down. The first is on open floor, so the body is put at the usual spot 2 blocks in front of them. The second has a
     * stone wall two blocks high, conjured by command, in the usual spot's block, so the body is put on the ground under
     * the owner, in the owner's own column, and still faces as the usual spot does. Each body's facing is read as it is
     * made, before anything of the companion's turns it, from {@code getLocation}, as the code that places it sets it.
     * The body's own yaw is printed beside it and not asserted: it is 0 at the moment the body is made, and the steering
     * turns head and body from its first tick ({@code setRotation}, {@code setBodyYaw}).
     */
    private static final class FreshFacesItsOwner implements Check {
        private static final float OWNER_YAW = -60.0F;
        private static final float OWNER_PITCH = 30.0F;
        private final List<String> wrong = new ArrayList<>();
        private final List<String> seen = new ArrayList<>();
        private final List<DemoCompanion> made = new ArrayList<>();
        private final List<Block> built = new ArrayList<>();

        @Override
        public String id() {
            return "demo_fresh_faces_its_owner";
        }

        @Override
        public String claim() {
            return "Made fresh, the demo companion faces its owner, level: its yaw is the owner's plus 180 and its pitch 0, on"
                    + " open ground and with a wall in the usual spot, where it is put under its owner";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            scene(arena, "open ground", ownerAt(arena, -8), false);
            Location walled = ownerAt(arena, 4);
            Block wallFoot = usualSpotBlock(walled);
            wallFoot.setType(Material.STONE);
            wallFoot.getRelative(0, 1, 0).setType(Material.STONE);
            built.add(wallFoot);
            built.add(wallFoot.getRelative(0, 1, 0));
            scene(arena, "a wall in the usual spot", walled, true);
        }

        /** An owner on the arena's floor at {@code dx}, 3 blocks to -Z, looking as this check's owners look. */
        private static Location ownerAt(Arena arena, double dx) {
            Location at = arena.at(dx, -3, OWNER_YAW);
            at.setPitch(OWNER_PITCH);
            return at;
        }

        /**
         * The block 2 blocks in front of the owner, level, by the API's own reading of a facing
         * ({@link Location#getDirection}), not by the code under test.
         */
        private static Block usualSpotBlock(Location owner) {
            Location level = owner.clone();
            level.setPitch(0.0F);
            return level.add(level.getDirection().multiply(2.0)).getBlock();
        }

        private void scene(Arena arena, String called, Location ownerAt, boolean walled) {
            StandInOwner owner = new StandInOwner(ownerAt);
            DemoCompanion companion = ScriptedCompanionCheck.makeCompanion(owner, line -> { }, CompanionEvents.TABLE);
            made.add(companion);
            Mannequin body = companion.body();
            if (body == null) {
                wrong.add(called + ": no body was made");
                return;
            }
            arena.track(body);
            Location at = body.getLocation();
            Block expectedBlock = walled ? ownerAt.getBlock() : usualSpotBlock(ownerAt);
            float turn = Location.normalizeYaw(at.getYaw() - (OWNER_YAW + 180.0F));
            String what = Checks.fmt("%s: yaw %.3f, pitch %.3f, body yaw %.3f, in block (%d, %d, %d) where (%d, %d, %d) was"
                            + " looked for", called, at.getYaw(), at.getPitch(), body.getBodyYaw(), at.getBlockX(),
                    at.getBlockY(), at.getBlockZ(), expectedBlock.getX(), expectedBlock.getY(), expectedBlock.getZ());
            seen.add(what);
            if (Math.abs(turn) > 0.01F || Math.abs(at.getPitch()) > 0.01F || !at.getBlock().equals(expectedBlock)) {
                wrong.add(what);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            made.forEach(DemoCompanion::remove);
            built.forEach(block -> block.setType(Material.AIR));
            String detail = Checks.fmt("owners look yaw %.1f, pitch %.1f; %s", OWNER_YAW, OWNER_PITCH, String.join("; ", seen));
            return wrong.isEmpty() ? Outcome.pass(detail) : Outcome.fail("wrong: " + String.join("; ", wrong));
        }
    }

    /**
     * Its owner swimming in a pool of water four blocks deep under the arena's roof, conjured by command on the arena's
     * floor (water at dx -10 to -2 and dz -2 to 2, stone round it): called with {@code /companion come}, the demo
     * companion is put at the usual spot 2 blocks in front of them, in the water under its surface, its feet half a block
     * up from the bottom of its block, as the game floats a mob. It was on hold 12 blocks off on dry floor.
     */
    private static final class ComeIntoDeepWater extends ScriptedCompanionCheck {
        private static final int HELD_AT = 5;
        private static final int CALLED_AT = 10;
        private final List<Block> water = new ArrayList<>();
        private final List<Block> walls = new ArrayList<>();

        @Override
        public String id() {
            return "demo_come_into_deep_water_floats_half_a_block_up";
        }

        @Override
        public String claim() {
            return "Called with /companion come by an owner swimming in water four blocks deep, the demo companion is put at the"
                    + " usual spot under the water's surface, half a block up from the bottom of its block";
        }

        @Override
        public int timeoutTicks() {
            return CALLED_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -11; dx <= -1; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    boolean inside = dx > -11 && dx < -1 && Math.abs(dz) < 3;
                    for (int dy = 1; dy <= 4; dy++) {
                        arena.block(dx, dy, dz, inside ? Material.WATER : Material.STONE);
                        Block set = arena.at(dx, dz, 0.0F).getBlock().getRelative(0, dy - 1, 0);
                        (inside ? water : walls).add(set);
                    }
                }
            }
            startCompanion(arena, 6, 0);
        }

        /** The owner swimming with their feet in the second block of water from the bottom, facing +X. */
        private static Location swimming(Arena arena) {
            return arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X).add(0.0, 1.0, 0.0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HELD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick < CALLED_AT) {
                return null;
            }
            Location owner = swimming(arena);
            this.owner.moveTo(owner);
            boolean brought = companion.comeToOwner();
            Location at = body().getLocation();
            Block usualBlock = owner.getBlock().getRelative(2, 0, 0);
            double aboveTheBlock = at.getY() - usualBlock.getY();
            boolean inTheUsualColumn = at.getBlockX() == usualBlock.getX() && at.getBlockZ() == usualBlock.getZ();
            String detail = Checks.fmt("brought: %b; put at %.2f %.2f %.2f from the arena's middle on its floor, %.4f above the"
                            + " bottom of block dy %d; in the usual spot's column: %b; in water: %b; owner told: %s; log: %s",
                    brought, at.getX() - arena.x(0), at.getY() - Arena.FLOOR_Y, at.getZ() - arena.z(0), aboveTheBlock,
                    usualBlock.getY() - Arena.FLOOR_Y, inTheUsualColumn, at.getBlock().getType() == Material.WATER,
                    this.owner.told(), log());
            water.forEach(block -> block.setType(Material.AIR));
            walls.forEach(block -> block.setType(Material.AIR));
            return verdict(brought && inTheUsualColumn && Math.abs(aboveTheBlock - 0.5) < 1.0E-6
                    && this.owner.told().isEmpty(), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            water.forEach(block -> block.setType(Material.AIR));
            walls.forEach(block -> block.setType(Material.AIR));
            return Outcome.fail("timed out; log: " + log());
        }
    }

    /**
     * Called with {@code /companion come} when the usual spot in front of its owner is in a chunk that is not loaded
     * while the owner's own chunk is, the demo companion is put at once under its owner, in the owner's own column, facing
     * as the usual spot does, and its owner is told nothing more; the look for ground there loads nothing, so that chunk
     * is still not loaded after the call. In play the case does not arise (the chunks round a
     * player are loaded); a stand-in owner, who holds no chunk, reaches it.
     *
     * <p>The scene, 54 blocks along +Z from the arena's middle: a stone floor, conjured by command, 5 blocks across at
     * the arena's middle and running from z 58 to z 68, so that it crosses from chunk z 3 into chunk z 4. The owner
     * stands on it at z 62.5, 14 blocks into chunk z 3, facing +Z, so the usual spot (z 64.5) is in chunk z 4. The
     * arenas' forced chunks reach chunk z 1; the game keeps chunk z 3, two beyond, full, and chunk z 4, three beyond,
     * loaded below full, which {@code World#isChunkLoaded} reads as not loaded. Building the floor loads chunk z 4 for
     * a moment, so the check waits until it has seen it not loaded again.
     *
     * <p>The companion has no body when it is called: it was made fresh with its owner over the lava pit, where there is
     * no ground, and waits there, trying again every 20 ticks. It is called on a tick its own try has just failed, so
     * its next own try comes 20 ticks after the call. Also printed: whether chunk z 4 is loaded 21 ticks later, and
     * where the body is then.
     *
     * @platform.paper chunk-unload-by-scene: The arenas' forced chunks (World#setChunkForceLoaded, ticket level 31) keep
     *     a chunk two away full (33) and one three away below full (34), so World#isChunkLoaded is true in the first and
     *     false in the second with no ticket of the check's own. Read from the game's ticket levels; Tested headless.
     */
    private static final class ComeBesideAnUnloadedChunk extends ScriptedCompanionCheck {
        private static final int SCENE_CHUNK_Z = 3;
        private static final int OWNER_IN_CHUNK_Z = 14;
        private static final int FLOOR_FROM_Z = 58;
        private static final int FLOOR_TO_Z = 68;
        private static final int FLOOR_HALF = 2;
        /** The arrival's own wait between tries: a body that has none tries every 20 ticks. */
        private static final int RETRY_TICKS = 20;
        private static final int WATCH_FOR = 21;
        private final List<Block> built = new ArrayList<>();
        private Location ownerAt;
        private int seenNotLoadedAt = -1;
        private int calledAt = -1;
        private int toldBeforeTheCall;
        private boolean foundAtTheFirstTry;
        private boolean underTheOwnerFacingAsPut;
        private boolean usualChunkLoadedAfterTheCall;
        private String afterTheCall = "";

        @Override
        public String id() {
            return "demo_come_beside_an_unloaded_chunk";
        }

        @Override
        public String claim() {
            return "Called with /companion come by an owner whose usual spot in front of them is in a chunk that is not loaded,"
                    + " the demo companion is put at once under its owner, facing as the usual spot does, its owner is told"
                    + " nothing more, and that chunk is not loaded by it";
        }

        @Override
        public int timeoutTicks() {
            return UNLOAD_WITHIN + RETRY_TICKS + WATCH_FOR + 10;
        }

        @Override
        public void start(Arena arena) {
            built.addAll(WaitsForGround.lavaPit(arena));
            startCompanion(WaitsForGround.overThePit(arena));
            int x = (int) Math.floor(arena.x(0));
            for (int dx = -FLOOR_HALF; dx <= FLOOR_HALF; dx++) {
                for (int z = FLOOR_FROM_Z; z <= FLOOR_TO_Z; z++) {
                    Block floor = arena.world.getBlockAt(x + dx, Arena.FLOOR_Y, z);
                    floor.setType(Material.STONE);
                    built.add(floor);
                    for (int dy = 1; dy <= 3; dy++) {
                        floor.getRelative(0, dy, 0).setType(Material.AIR);
                    }
                }
            }
            ownerAt = new Location(arena.world, arena.x(0), Arena.FLOOR_Y + 1, SCENE_CHUNK_Z * 16 + OWNER_IN_CHUNK_Z + 0.5,
                    0.0F, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (seenNotLoadedAt < 0) {
                if (usualChunkLoaded()) {
                    return tick > UNLOAD_WITHIN ? finish(Outcome.fail("chunk z 4 was never seen not loaded")) : null;
                }
                seenNotLoadedAt = tick;
            }
            if (calledAt < 0) {
                if (tick % RETRY_TICKS != 0) {
                    return null;
                }
                if (usualChunkLoaded() || !ownerChunkLoaded()) {
                    return finish(Outcome.fail(Checks.fmt("the scene: at the call chunk z 4 loaded %b, the owner's chunk"
                            + " loaded %b", usualChunkLoaded(), ownerChunkLoaded())));
                }
                toldBeforeTheCall = owner.told().size();
                owner.moveTo(ownerAt);
                foundAtTheFirstTry = companion.comeToOwner();
                calledAt = tick;
                underTheOwnerFacingAsPut = isUnderTheOwnerFacingAsPut();
                usualChunkLoadedAfterTheCall = usualChunkLoaded();
                afterTheCall = Checks.fmt("a place found at the first try: %b; chunk z 4 loaded after it: %b; the body after"
                        + " it: %s", foundAtTheFirstTry, usualChunkLoadedAfterTheCall, where());
                return null;
            }
            if (tick < calledAt + WATCH_FOR) {
                return null;
            }
            String detail = Checks.fmt("chunk z 4 seen not loaded at tick %d; called at tick %d with the owner's chunk loaded;"
                            + " %s; %d ticks later: the body %s, chunk z 4 loaded %b; owner told after the call: %s; owner told"
                            + " in all: %s; log: %s", seenNotLoadedAt, calledAt, afterTheCall, WATCH_FOR, where(),
                    usualChunkLoaded(), owner.told().subList(toldBeforeTheCall, owner.told().size()), owner.told(), log());
            boolean toldNothingMore = owner.told().size() == toldBeforeTheCall;
            return finish(verdict(foundAtTheFirstTry && underTheOwnerFacingAsPut && toldNothingMore
                    && !usualChunkLoadedAfterTheCall, detail));
        }

        /**
         * True if the body is in the owner's own column, on the floor, facing as the usual spot in front of an owner facing
         * +Z does: yaw 180, pitch 0.
         */
        private boolean isUnderTheOwnerFacingAsPut() {
            Mannequin body = body();
            if (body == null) {
                return false;
            }
            Location at = body.getLocation();
            return at.getBlockX() == ownerAt.getBlockX() && at.getBlockZ() == ownerAt.getBlockZ()
                    && at.getY() == ownerAt.getY() && Math.abs(Location.normalizeYaw(at.getYaw() - 180.0F)) < 0.01F
                    && Math.abs(at.getPitch()) < 0.01F;
        }

        /** Where the body is: none, the usual spot's column, the owner's own column, or elsewhere, from the owner. */
        private String where() {
            Mannequin body = body();
            if (body == null) {
                return "none";
            }
            Location at = body.getLocation();
            Block usual = ownerAt.getBlock().getRelative(0, 0, 2);
            String column = at.getBlockX() == usual.getX() && at.getBlockZ() == usual.getZ() ? "in the usual spot's column"
                    : at.getBlockX() == ownerAt.getBlockX() && at.getBlockZ() == ownerAt.getBlockZ() ? "in the owner's own column"
                    : "elsewhere";
            return Checks.fmt("%s, %.2f %.2f %.2f from the owner, yaw %.1f, valid %b", column, at.getX() - ownerAt.getX(),
                    at.getY() - ownerAt.getY(), at.getZ() - ownerAt.getZ(), at.getYaw(), body.isValid());
        }

        private boolean usualChunkLoaded() {
            return ownerAt.getWorld().isChunkLoaded(ownerAt.getBlockX() >> 4, SCENE_CHUNK_Z + 1);
        }

        private boolean ownerChunkLoaded() {
            return ownerAt.getWorld().isChunkLoaded(ownerAt.getBlockX() >> 4, SCENE_CHUNK_Z);
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            built.forEach(block -> block.setType(Material.AIR));
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; seen not loaded at tick " + seenNotLoadedAt + "; " + afterTheCall + "; log: "
                    + log()));
        }
    }

    /** A spot 40 blocks over the arena's middle, in open air on the flat world: no standing place within 3 across and 2 up or down. */
    static Location inTheAir(Arena arena) {
        return arena.at(0, 0, 0.0F).add(0.0, 40.0, 0.0);
    }

    /**
     * Killed while its owner has no bed, so that it is to come back at the world's spawn; then, while it is dead, its
     * owner sleeps in a bed with no ground near it (in the stand-in's word, 40 blocks up in the air over the arena).
     * It comes back where its owner's respawn point is now, and while there is no ground there, the line its owner
     * gets names that place, the bed, not the world's spawn it was aimed at when it died. Since the owner's parts of
     * 2026-12-07, the hold for lack of ground is then told as "Ranger cannot manifest here".
     */
    private static final class WaitingNamesTheBedItTries extends ScriptedCompanionCheck {
        private static final int KILLED_AT = 5;
        private static final int BED_SET_AT = 40;
        private static final int VERDICT_AT = 140;

        @Override
        public String id() {
            return "demo_waiting_names_the_place_it_tries";
        }

        @Override
        public String claim() {
            return "Killed with no bed set, its owner sleeping in a bed with no ground near it while it is dead, the demo companion"
                    + " waits to come back at the bed, and its owner is told it waits for ground at their bed";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        private World world;
        private Location spawnBefore;

        @Override
        public void start(Arena arena) {
            // Its owner is within 128 blocks of the world's spawn (#419: farther, it comes back beside them): the
            // spawn is put 10 blocks from them for this check and put back at its end.
            world = arena.world;
            spawnBefore = world.getSpawnLocation();
            world.setSpawnLocation(arena.at(OWNER_DX + 10, 0, 0.0F));
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (tick == BED_SET_AT) {
                owner.sleptIn(inTheAir(arena));
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            List<String> expected = List.of(
                    "Ranger was killed. They come back at the world's spawn in 5 seconds, once no monster is within 10 blocks there.",
                    WAITING_AT_BED, "Ranger cannot manifest here");
            String detail = Checks.fmt("owner told: %s; log: %s", owner.told(), log());
            putSpawnBack();
            return verdict(owner.told().equals(expected) && timesSaid("body spawned") == 1, detail);
        }

        private void putSpawnBack() {
            if (spawnBefore != null) {
                world.setSpawnLocation(spawnBefore);
            }
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            putSpawnBack();
            return Outcome.fail("timed out");
        }

        @Override
        public void onThrow(Arena arena) {
            putSpawnBack();
        }
    }

    /**
     * Killed while its owner's bed has no ground near it (40 blocks up in the air over the arena, in the stand-in's
     * word); while it is dead its owner, standing over the lava pit, calls it with {@code /companion come}, on tick 30,
     * with 76 ticks left on its countdown. There is no ground beside them either; since the owner's parts of 2026-12-07
     * a call while it is dead is answered that it is dead and when it comes back, "00:04", not with the ground beside
     * them. When its time to come back is up, there is still no ground at the bed, and they are told that: the call
     * that failed does not stand in for the wait at the bed.
     */
    private static final class ComeWhileDeadKeepsTheReturnNotice extends ScriptedCompanionCheck {
        private static final int KILLED_AT = 5;
        private static final int CALLED_AT = 30;
        private static final int VERDICT_AT = 140;
        private final List<Block> built = new ArrayList<>();

        @Override
        public String id() {
            return "demo_come_while_dead_keeps_the_return_notice";
        }

        @Override
        public String claim() {
            return "Called with /companion come while dead and with no ground beside its owner, the demo companion's owner is told"
                    + " it is dead and when it comes back, and told again when there is no ground at their bed to come back at";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            built.addAll(WaitsForGround.lavaPit(arena));
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(inTheAir(arena));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (tick == CALLED_AT) {
                owner.moveTo(WaitsForGround.overThePit(arena));
                companion.comeToOwner();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            built.forEach(block -> block.setType(Material.AIR));
            List<String> expected = List.of(KILLED_AT_BED, "Ranger is dead. Resurrection at your bed in 00:04",
                    WAITING_AT_BED, "Ranger cannot manifest here");
            String detail = Checks.fmt("owner told: %s; log: %s", owner.told(), log());
            return verdict(owner.told().equals(expected), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            built.forEach(block -> block.setType(Material.AIR));
            return Outcome.fail("timed out; owner told: " + owner.told() + "; log: " + log());
        }
    }

    /**
     * Its pack tidied while it has no body, as the pack screen does when it is closed one tick after its body has gone
     * with its chunk. The harness cannot keep a chunk unloaded, so the body is absent the other way it can be: its
     * owner over the lava pit, it has not yet been put anywhere. A diamond helmet is put in the pack's helmet slot by
     * the check, and the pack tidied. Nothing is thrown; once the lava has turned to stone it is put there wearing the
     * diamond helmet.
     */
    private static final class PackTidiedWithNoBody extends ScriptedCompanionCheck {
        private static final int TIDIED_AT = 5;
        private static final int GROUND_AT = 10;
        private static final int VERDICT_AT = 40;
        private static final int HELMET_SLOT = 36;
        private final List<Block> built = new ArrayList<>();
        private String thrown = "nothing";
        private boolean absentWhenTidied;

        @Override
        public String id() {
            return "demo_pack_tidied_with_no_body";
        }

        @Override
        public String claim() {
            return "Its pack tidied while it has no body, the demo companion throws nothing, and the body it is put in later wears"
                    + " what the pack says";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            built.addAll(WaitsForGround.lavaPit(arena));
            startCompanion(WaitsForGround.overThePit(arena));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == TIDIED_AT) {
                absentWhenTidied = companion.presence() == Presence.NOT_ARRIVED;
                companion.pack().getInventory().setItem(HELMET_SLOT, new ItemStack(Material.DIAMOND_HELMET));
                try {
                    companion.dress();
                } catch (RuntimeException trouble) {
                    thrown = trouble.toString();
                }
            }
            if (tick == GROUND_AT) {
                built.stream().filter(block -> block.getType() == Material.LAVA).forEach(block -> block.setType(Material.STONE));
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            built.forEach(block -> block.setType(Material.AIR));
            boolean putSomewhere = companion.presence() != Presence.NOT_ARRIVED;
            ItemStack helmet = putSomewhere ? body().getEquipment().getHelmet() : null;
            String detail = Checks.fmt("no body when tidied: %b; thrown: %s; put somewhere since: %b; wears on its head: %s; log: %s",
                    absentWhenTidied, thrown, putSomewhere, helmet == null ? "nothing" : helmet.getType(), log());
            return verdict(absentWhenTidied && thrown.equals("nothing") && helmet != null && helmet.getType() == Material.DIAMOND_HELMET,
                    detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            built.forEach(block -> block.setType(Material.AIR));
            return Outcome.fail("timed out; thrown: " + thrown + "; log: " + log());
        }
    }

    /**
     * Its owner swimming in a tunnel of water one block high, roofed with stone, as under a dock or in a flooded
     * passage: called with {@code /companion come}, there is no place there with room for its body, so it is not put
     * there, into the roof, and its owner is told it is waiting. It was on hold 14 blocks off, and stays there. The
     * tunnel (water at dx -9 to -1 along dz 0, stone round it and over it) is conjured by command on the arena's floor.
     */
    private static final class ComeNotUnderAFloodedRoof extends ScriptedCompanionCheck {
        private static final int HELD_AT = 5;
        private static final int CALLED_AT = 10;
        private Location heldAt;

        @Override
        public String id() {
            return "demo_come_not_under_a_flooded_roof";
        }

        @Override
        public String claim() {
            return "Called with /companion come by an owner swimming in a water tunnel one block high, the demo companion is not put"
                    + " there inside the roof; it stays where it was and its owner is told it is waiting";
        }

        @Override
        public int timeoutTicks() {
            return CALLED_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -10; dx <= 0; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    boolean water = dz == 0 && dx > -10 && dx < 0;
                    arena.block(dx, 1, dz, water ? Material.WATER : Material.STONE);
                    arena.block(dx, 2, dz, Material.STONE);
                }
            }
            startCompanion(arena, 6, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HELD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick == CALLED_AT) {
                heldAt = body().getLocation();
                owner.moveTo(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X));
                companion.comeToOwner();
            }
            if (tick < CALLED_AT + 1) {
                return null;
            }
            double moved = body().getLocation().distance(heldAt);
            boolean inside = Checks.isInsideABlock(body());
            String detail = Checks.fmt("moved %.2f blocks when called, to %.2f %.2f %.2f; inside a block: %b; owner told: %s; log: %s",
                    moved, body().getX() - arena.x(0), body().getY() - Arena.FLOOR_Y, body().getZ() - arena.z(0), inside, owner.told(),
                    log());
            return verdict(moved < 0.5 && !inside && owner.told().equals(List.of(WAITING)), detail);
        }
    }

    /**
     * The checks' own test for being inside a block ({@link Checks#isInsideABlock}), which the checks above rely on: a
     * fence's post reaches half a block into the block above it, so a body whose feet are a quarter block into that
     * block, over the post, is inside the fence, and one standing on the post's top is not. The fence is conjured by
     * command on the arena's floor; the body is a bare one with no gravity, put there by the check.
     */
    private static final class InsideAFenceSeenFromAbove implements Check {
        private Mannequin into;
        private Mannequin onTop;

        @Override
        public String id() {
            return "inside_a_block_sees_a_fence_below";
        }

        @Override
        public String claim() {
            return "A body a quarter block down into the top of a fence post, its feet in the block above the fence, is found"
                    + " inside a block; one standing on the post's top is not";
        }

        @Override
        public int timeoutTicks() {
            return 10;
        }

        @Override
        public void start(Arena arena) {
            arena.block(-4, 1, 0, Material.OAK_FENCE);
            arena.block(4, 1, 0, Material.OAK_FENCE);
            into = overThePost(arena, -4, 1.25);
            onTop = overThePost(arena, 4, 1.5);
        }

        /** A bare body over the fence post at dx, its feet this far above the post's base. */
        private static Mannequin overThePost(Arena arena, int dx, double feetAbove) {
            Mannequin body = arena.mannequin(dx, 0);
            body.setGravity(false);
            body.teleport(arena.at(dx, 0, Arena.FACING_PLUS_X).add(0.0, feetAbove, 0.0));
            return body;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 2) {
                return null;
            }
            boolean intoFound = Checks.isInsideABlock(into);
            boolean onTopFound = Checks.isInsideABlock(onTop);
            String detail = Checks.fmt("feet %.2f above the post's base: inside a block %b; feet %.2f above it: inside a block %b",
                    into.getY() - (Arena.FLOOR_Y + 1), intoFound, onTop.getY() - (Arena.FLOOR_Y + 1), onTopFound);
            return intoFound && !onTopFound ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * Issue 7 in the body test plan, as it was seen on the played world: the owner stands facing a dirt wall about
     * 2 blocks ahead, with a lattice over it, and the companion is put at the usual spot 2 blocks in front of
     * them. Where in its block the owner stood is kept from what was seen (0.43 across, 0.83 along, facing +Z), so
     * that the usual spot is in the last block before the wall, 0.17 from the wall's face: closer than half a
     * body's width. The wall (dirt two high) and the lattice (an oak fence over it) are conjured by command on the
     * arena's stone floor. Being made fresh puts the body there; so does {@code /companion come}, from 10 blocks
     * away. (Until joining stopped placing it beside its owner, the first of these was a join.)
     */
    private static final class FacingAWall extends ScriptedCompanionCheck {
        private static final int WALL_DZ = 3;
        private static final int CALLED_AT = 5;
        private static final int WATCH_FOR = 100;
        private final boolean called;
        private int placedAt = -1;
        private double lowestHealth = Double.MAX_VALUE;
        private int ticksInsideABlock;
        private String placedWhere = "";

        FacingAWall(boolean called) {
            this.called = called;
        }

        @Override
        public String id() {
            return called ? "demo_come_facing_wall" : "demo_fresh_facing_wall";
        }

        @Override
        public String claim() {
            return (called ? "Called with /companion come" : "Made fresh") + " beside an owner who faces a wall 2 blocks ahead, the"
                    + " demo companion is put where it takes no damage for 100 ticks and is never inside a block";
        }

        @Override
        public int timeoutTicks() {
            return CALLED_AT + WATCH_FOR + 10;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -4; dx <= 4; dx++) {
                arena.block(dx, 1, WALL_DZ, Material.DIRT);
                arena.block(dx, 2, WALL_DZ, Material.DIRT);
                arena.block(dx, 3, WALL_DZ, Material.OAK_FENCE);
            }
            if (called) {
                startCompanion(arena.at(-10, -4, 0.0F));
            } else {
                startCompanion(facingTheWall(arena));
                placedAt = 0;
            }
        }

        /** Where the owner stood, in its block as seen: 0.43 across and 0.83 along, facing +Z (yaw 0). */
        private static Location facingTheWall(Arena arena) {
            return arena.at(-0.07, 0.33, 0.0F);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (called && tick == CALLED_AT) {
                owner.moveTo(facingTheWall(arena));
                companion.comeToOwner();
                placedAt = tick;
            }
            if (placedAt < 0) {
                return null;
            }
            if (tick == placedAt || placedWhere.isEmpty()) {
                Location at = body().getLocation();
                placedWhere = Checks.fmt("(%.2f, %.2f, %.2f)", at.getX() - arena.x(0), at.getY() - arena.at(0, 0, 0.0F).getY(),
                        at.getZ() - arena.z(0));
            }
            lowestHealth = Math.min(lowestHealth, body().isDead() ? 0.0 : body().getHealth());
            ticksInsideABlock += Checks.isInsideABlock(body()) ? 1 : 0;
            if (tick < placedAt + WATCH_FOR) {
                return null;
            }
            String detail = Checks.fmt("put at %s from the owner's block; over %d ticks: lowest health %.1f, ticks inside a block %d,"
                    + " deaths %d; log: %s", placedWhere, WATCH_FOR, lowestHealth, ticksInsideABlock, timesSaid("killed"), log());
            return verdict(lowestHealth == 20.0 && ticksInsideABlock == 0 && timesSaid("took") == 0, detail);
        }
    }

    /**
     * The owner hovers 20 blocks over the arena's floor, with the roof taken off, as a player in creative
     * flight does. A body put beside them in the air would fall 20 blocks.
     */
    private abstract static class HoveringOwner extends ScriptedCompanionCheck {
        static final int HOVER = 20;
        private static final int ROOF_DY = 5;
        private static final int HALF_LENGTH = 15;
        private static final int HALF_WIDTH = 6;
        double floorY;
        double lowestHealth = Double.MAX_VALUE;

        @Override
        public void start(Arena arena) {
            for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
                for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                    arena.block(dx, ROOF_DY, dz, Material.AIR);
                }
            }
            floorY = arena.at(0, 0, 0.0F).getY();
            startCompanion(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X).add(0.0, HOVER, 0.0));
        }

        /** Its health, every tick it has a living body, so that a fall shows even if it healed since. */
        void watchHealth() {
            if (body() != null && !body().isDead()) {
                lowestHealth = Math.min(lowestHealth, body().getHealth());
            }
        }

        boolean onTheFloor() {
            return body() != null && !body().isDead() && body().getY() == floorY;
        }
    }

    /**
     * Made fresh beside a hovering owner, as {@code /companion fresh} does: on the floor below, unhurt, and still there
     * 100 ticks on. Until joining stopped placing it beside its owner, this was the join.
     */
    private static final class JoinsOnGroundUnderHoveringOwner extends HoveringOwner {
        private static final int VERDICT_AT = 100;
        private boolean onFloorAtFirst;

        @Override
        public String id() {
            return "demo_fresh_owner_in_air";
        }

        @Override
        public String claim() {
            return "Made fresh beside an owner who hovers 20 blocks over the ground, the demo companion is put on the ground below,"
                    + " not in the air, takes no damage and is still alive 100 ticks later";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == 1) {
                onFloorAtFirst = onTheFloor();
            }
            watchHealth();
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("on the floor on its first tick: %b; at tick %d alive: %b, %.2f above the floor, lowest"
                            + " health %.1f, deaths: %d; owner told: %s; log: %s",
                    onFloorAtFirst, VERDICT_AT, !body().isDead(), body().getY() - floorY, lowestHealth, timesSaid("killed"),
                    owner.told(), log());
            return verdict(onFloorAtFirst && onTheFloor() && lowestHealth == 20.0 && timesSaid("killed") == 0
                    && timesSaid("body spawned") == 1 && owner.told().isEmpty(), detail);
        }
    }

    /**
     * Killed beside a hovering owner who slept in a bed on the floor 3 blocks along: it comes back there, on the
     * floor, not beside them in the air, and does not die again. Until it came back at the respawn point, it came
     * back on the floor below them.
     */
    private static final class ReturnsOnGroundAfterKill extends HoveringOwner {
        private static final int KILLED_AT = 5;
        private static final int VERDICT_AT = 220;

        @Override
        public String id() {
            return "demo_return_owner_in_air";
        }

        @Override
        public String claim() {
            return "Killed beside an owner who hovers 20 blocks over the ground, the demo companion comes back after 5 seconds"
                    + " at its owner's bed on the ground, not in the air, and does not die again";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        private Location bedSide;
        private double cameBackFromBed = -1.0;

        @Override
        public void start(Arena arena) {
            super.start(arena);
            bedSide = arena.at(OWNER_DX + 3, 0, 0.0F);
            owner.sleptIn(bedSide);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (fresh.contains("body spawned") && tick > KILLED_AT) {
                cameBackFromBed = body().getLocation().distance(bedSide);
            }
            if (tick > KILLED_AT && timesSaid("body spawned") == 2) {
                watchHealth();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("killed at tick %d; came back: %b, %.2f blocks from its owner's bed; at tick %d alive: %b,"
                            + " %.2f above the floor, lowest health since it came back %.1f; deaths: %d; owner told: %s; log: %s",
                    KILLED_AT, timesSaid("body spawned") == 2, cameBackFromBed, VERDICT_AT, !body().isDead(), body().getY() - floorY,
                    lowestHealth, timesSaid("killed"), owner.told(), log());
            return verdict(timesSaid("body spawned") == 2 && cameBackFromBed >= 0.0 && cameBackFromBed < 0.01 && onTheFloor()
                    && lowestHealth == 20.0 && timesSaid("killed") == 1
                    && owner.told().equals(List.of(KILLED_AT_BED, "Ranger is resurrected now at your bed.")), detail);
        }
    }

    /**
     * The owner hovers just over a pit of lava beyond the arena's edge, with nothing else below: no standing
     * place. The companion is not put anywhere; its owner is told once; once the lava has turned to stone it
     * is put there within a second.
     */
    static final class WaitsForGround extends ScriptedCompanionCheck {
        private static final int PIT_DZ = 10;
        private static final int PIT_FROM_DX = (int) OWNER_DX;
        private static final int PIT_TO_DX = (int) OWNER_DX + 2;
        private static final int GROUND_AT = 60;
        private static final int VERDICT_AT = 120;
        private static final int ONE_SECOND = 20;
        private final List<Block> built = new ArrayList<>();
        private boolean placedBeforeGround;
        private int placedAt = -1;
        private double floorY;

        @Override
        public String id() {
            return "demo_waits_for_ground";
        }

        @Override
        public String claim() {
            return "Beside an owner over a pit of lava, the demo companion is not put anywhere, its owner is told once that it"
                    + " is waiting for ground, and it is put on the ground within a second of there being some";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            built.addAll(lavaPit(arena));
            floorY = arena.at(0, 0, 0.0F).getY();
            startCompanion(arena, OWNER_DX, PIT_DZ);
        }

        /**
         * A pit of lava 3 blocks long at dz {@link #PIT_DZ}, beyond the arena's edge, with stone round it and under it:
         * an owner standing over it at dx {@link #PIT_FROM_DX}, facing +X, has no standing place under them or in front
         * of them. Conjured by command; the blocks it set are returned, to be cleared afterwards.
         */
        static List<Block> lavaPit(Arena arena) {
            return lavaPit(arena, new PutBack());
        }

        /** As {@link #lavaPit(Arena)}, with what was in each block written down in {@code putBack} before it is set. */
        static List<Block> lavaPit(Arena arena, PutBack putBack) {
            List<Block> built = new ArrayList<>();
            for (int dx = PIT_FROM_DX - 1; dx <= PIT_TO_DX + 1; dx++) {
                for (int dz = PIT_DZ - 1; dz <= PIT_DZ + 1; dz++) {
                    boolean inside = dz == PIT_DZ && dx >= PIT_FROM_DX && dx <= PIT_TO_DX;
                    built.add(build(arena, dx, -1, dz, Material.STONE, putBack));
                    built.add(build(arena, dx, 0, dz, inside ? Material.LAVA : Material.STONE, putBack));
                }
            }
            return built;
        }

        private static Block build(Arena arena, int dx, int dy, int dz, Material material, PutBack putBack) {
            Block block = putBack.record(arena.at(dx, dz, 0.0F).getBlock().getRelative(0, dy - 1, 0));
            arena.block(dx, dy, dz, material);
            return block;
        }

        /** Where an owner stands over the pit, facing along it. */
        static Location overThePit(Arena arena) {
            return arena.at(PIT_FROM_DX, PIT_DZ, Arena.FACING_PLUS_X);
        }

        /**
         * Where an owner stands 30 blocks up over the pit, facing along it: no standing place beside them or under
         * them, and none within 16 blocks across and 2 up or down, the arena's roof being 25 blocks below. A companion
         * who joins them waits for ground (the Epic 0 design, decision 38).
         */
        static Location highOverThePit(Arena arena) {
            return overThePit(arena).add(0.0, 30.0, 0.0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < GROUND_AT) {
                placedBeforeGround |= companion.presence() != Presence.NOT_ARRIVED;
            }
            if (tick == GROUND_AT) {
                built.stream().filter(block -> block.getType() == Material.LAVA).forEach(block -> block.setType(Material.STONE));
            }
            if (placedAt < 0 && companion.presence() != Presence.NOT_ARRIVED) {
                placedAt = tick;
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String waiting = WAITING;
            boolean alive = companion.presence() != Presence.NOT_ARRIVED && !body().isDead();
            String detail = Checks.fmt("put anywhere before the lava turned to stone at tick %d: %b; put on the ground at tick %d;"
                            + " at tick %d alive: %b, %.2f above the floor, on fire: %b, health %.1f; owner told: %s; log: %s",
                    GROUND_AT, placedBeforeGround, placedAt, VERDICT_AT, alive, alive ? body().getY() - floorY : -1.0,
                    alive && body().getFireTicks() > 0, alive ? body().getHealth() : 0.0, owner.told(), log());
            built.forEach(block -> block.setType(Material.AIR));
            return verdict(!placedBeforeGround && placedAt >= GROUND_AT && placedAt <= GROUND_AT + ONE_SECOND && alive
                    && body().getY() == floorY && body().getFireTicks() <= 0 && body().getHealth() == 20.0
                    && owner.told().equals(List.of(waiting)) && timesSaid("waiting: no ground") == 1, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            built.forEach(block -> block.setType(Material.AIR));
            return Outcome.fail("timed out; log: " + log());
        }
    }

    /**
     * Killed beside its owner, who slept in a bed 20 blocks away along the arena: after 5 seconds it comes back at
     * the bed, not beside them, and walks to them on foot, never moving more than a block in a tick. The bed is
     * the stand-in owner's word; no bed block is set down.
     */
    private static final class ReturnsAtRespawnPointAndWalks extends ScriptedCompanionCheck {
        private static final int KILLED_AT = 5;
        private static final int BED_DX = -12;
        private static final int OWNER_AT_DX = 8;
        private static final int ARRIVE_WITHIN = 300;
        private Location bedSide;
        private int backAt = -1;
        private double cameBackFromBed = -1.0;
        private Location last;
        private double mostInOneTick;
        private int arrivedAt = -1;

        @Override
        public String id() {
            return "demo_return_at_respawn_point";
        }

        @Override
        public String claim() {
            return "Killed beside its owner, the demo companion comes back at their bed 20 blocks away, not beside them, its owner"
                    + " told so, and walks to them on foot";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + 120 + ARRIVE_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_AT_DX, 0);
            bedSide = arena.at(BED_DX, 0, 0.0F);
            owner.sleptIn(bedSide);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (backAt < 0 && tick > KILLED_AT && fresh.contains("body spawned")) {
                backAt = tick;
                cameBackFromBed = body().getLocation().distance(bedSide);
                last = body().getLocation();
            }
            if (backAt < 0) {
                return null;
            }
            mostInOneTick = Math.max(mostInOneTick, body().getLocation().distance(last));
            last = body().getLocation();
            if (arrivedAt < 0 && FollowSteering.horizontalDistance(body().getLocation(), owner.location()) <= FollowSteering.STOP_DISTANCE) {
                arrivedAt = tick;
            }
            if (arrivedAt < 0) {
                return null;
            }
            String detail = Checks.fmt("back at tick %d, %.2f blocks from its owner's bed and %.1f from them; walked to them in %d"
                            + " ticks; most moved in one tick %.3f; owner told: %s; log: %s", backAt, cameBackFromBed,
                    bedSide.distance(owner.location()), arrivedAt - backAt, mostInOneTick, owner.told(), log());
            return verdict(cameBackFromBed >= 0.0 && cameBackFromBed < 0.01 && mostInOneTick <= 1.0 && arrivedAt - backAt <= ARRIVE_WITHIN
                    && owner.told().equals(List.of(KILLED_AT_BED, "Ranger is resurrected now at your bed."))
                    && timesSaid("body spawned") == 2, detail);
        }
    }

    /**
     * Their body gone with their area, a real unload: the demo companion stands on the floor of a {@link HeldArea},
     * their owner beside them (a stand-in, who holds no chunk loaded), and on tick 10 the check lets the floor's chunk
     * go, so that it drops below full and their body stops being valid without being killed. The wait for that is
     * bounded and its ticks are in the detail; the area is read as not full on the tick the body is first seen gone,
     * before the companion's tick, so that the body is known to have gone because the area unloaded. 40 ticks after the
     * companion finds their body gone the area is held again. They are not taken for dead; no body is made while their
     * area is let go; their next body stands where they stood at the next try, within 20 ticks of the area being full
     * again, as the arrival tries once a second while it has no place ({@link Arrival}), and it is their one body: once
     * the floor is full again, the only mannequin on it ({@link FloorCount}); and, back before 10 seconds away, their
     * owner is told nothing, watched for 10 seconds and more after the unload (the owner, 2026-12-07: told only once
     * they have been gone 10 seconds; the loop contract, W3). A body taken out of the world without being killed, the
     * chunk staying loaded, is staged in {@link BodyTakenOutWithoutBeingKilled}. Noted, not judged (decision 10): on
     * the tick the companion finds their body gone, after its tick, whether Paper's ground reads the chunk where they
     * stood as loaded, which would make this real loss a suspect one.
     */
    private static final class UnloadedBodyWaitsWhereItStood extends ScriptedCompanionCheck {
        private static final int LET_GO_AT = 10;
        private static final int HELD_AGAIN_AFTER = 40;
        /** The arrival tries once a second, 20 ticks, while it has no place to put the body ({@link Arrival}). */
        private static final int NEXT_TRY_WITHIN = 20;
        private HeldArea area;
        private FloorCount floor;
        private GoneWithItsArea watch;
        private Location lastAt;
        private Location stood;
        private int wentAt = -1;
        private int heldAgainAt = -1;
        private int backAt = -1;
        private int madeWhileLetGo;
        private double backFromWhereItStood = -1.0;
        private String groundWhenFound = "not read";

        @Override
        public String id() {
            return "demo_unloaded_body_comes_back_where_it_stood";
        }

        @Override
        public String claim() {
            return "Their body gone with their area unloaded, the demo companion is not taken for dead, no body is made"
                    + " while that area is unloaded, their next body stands where they stood, their one body there, at"
                    + " the next try, within 20 ticks of their area being loaded again, and, back before 10 seconds"
                    + " away, their owner is told nothing";
        }

        @Override
        public int timeoutTicks() {
            return LET_GO_AT + UNLOAD_WITHIN + TimeAway.TOO_FAR_AWAY_TICKS + 30;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            watch = new GoneWithItsArea(area);
            startCompanion(area.place());
        }

        @Override
        void beforeCompanionTick(int tick) {
            watch.look(tick, body());
            if (body() != null) {
                lastAt = body().getLocation();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == LET_GO_AT) {
                watch.letGo(tick);
            }
            if (wentAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("unloaded with its chunk"))) {
                wentAt = tick;
                stood = lastAt;
                if (stood != null) {
                    groundWhenFound = new WorldGround().isChunkLoadedAt(Locations.position(stood)) ? "loaded"
                            : "not loaded";
                }
            }
            if (wentAt < 0) {
                return tick > LET_GO_AT + UNLOAD_WITHIN ? finish(Outcome.fail(Checks.fmt("their body never"
                        + " went with their area, let go at tick %d, %d ticks before; the area still full: %b; log: %s",
                        LET_GO_AT, tick - LET_GO_AT, area.isFull(), log()))) : null;
            }
            if (heldAgainAt < 0 && fresh.contains("body spawned")) {
                madeWhileLetGo++;
            }
            if (tick == wentAt + HELD_AGAIN_AFTER) {
                floor.holdAgain(tick);
                heldAgainAt = tick;
            } else if (heldAgainAt >= 0 && backAt < 0 && fresh.contains("body spawned")) {
                backAt = tick;
                backFromWhereItStood = FollowSteering.horizontalDistance(body().getLocation(), stood);
            }
            if (tick < wentAt + TimeAway.TOO_FAR_AWAY_TICKS + 20) {
                return null;
            }
            if (!floor.isFull()) {
                return floor.gaveUp(tick) ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log()))
                        : null;
            }
            List<Mannequin> onTheFloor = floor.mannequins();
            int fullAt = floor.fullAt();
            String detail = Checks.fmt("let go at tick %d; their body first seen gone at tick %d, the area full then:"
                            + " %b; went with the area at tick %d, %d ticks after the let-go; bodies made while it was"
                            + " let go: %d; held again at tick %d, full at tick %d; back at tick %d, %d ticks after it"
                            + " was full, %.2f blocks from where they stood; on the floor at tick %d: %s; killed: %d;"
                            + " unloaded: %d; owner told: %s; noted, not judged: on the tick the loss was found, the"
                            + " ground read the chunk where they stood as %s; log: %s", LET_GO_AT, watch.seenAt(),
                    watch.fullWhenGone(), wentAt, wentAt - LET_GO_AT, madeWhileLetGo, heldAgainAt, fullAt, backAt,
                    backAt - fullAt, backFromWhereItStood, tick, bodiesFound(onTheFloor), timesSaid("killed"),
                    timesSaid("unloaded with its chunk"), owner.told(), groundWhenFound, log());
            return finish(verdict(watch.seen() && !watch.fullWhenGone() && madeWhileLetGo == 0 && fullAt >= 0
                    && backAt >= fullAt && backAt - fullAt <= NEXT_TRY_WITHIN && backFromWhereItStood >= 0.0
                    && backFromWhereItStood < 0.75 && isOnlyItsBody(onTheFloor) && timesSaid("killed") == 0
                    && timesSaid("unloaded with its chunk") == 1 && timesSaid("body spawned") == 2
                    && owner.told().isEmpty(), detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: let go at tick %d, went at tick %d, held again at tick"
                    + " %d, back at tick %d; owner told: %s; log: %s", LET_GO_AT, wentAt, heldAgainAt, backAt,
                    owner.told(), log())));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * Their body taken out of the world without being killed, the chunk staying loaded: here by Entity#remove, as
     * another plugin could take it out. Not a chunk unloading: {@link UnloadedBodyWaitsWhereItStood} stages that with a
     * real unload. The companion answers a body gone this way as one gone with its area (a body removed with health
     * above 0 is away, not dead: BodyPresence#presence): they are not dead, their next body stands where this one stood
     * as soon as that place is loaded, here at once, as the chunk never went, and their owner is told nothing, watched
     * for 10 seconds and more: back at once, they are never too far away (the owner, 2026-12-07: told only once they
     * have been gone 10 seconds; the loop contract, W3). Both halves of the scene are read, not assumed: the body's
     * chunk is loaded on the tick it is taken out, and the next body is made on the companion's next tick, the tick
     * after.
     */
    private static final class BodyTakenOutWithoutBeingKilled extends ScriptedCompanionCheck {
        private static final int TAKEN_OUT_AT = 10;
        private static final int VERDICT_AT = TAKEN_OUT_AT + TimeAway.TOO_FAR_AWAY_TICKS + 20;
        private Location stood;
        private boolean chunkLoadedWhenTakenOut;
        private int backAt = -1;
        private double backFromWhereItStood = -1.0;

        @Override
        public String id() {
            return "demo_body_taken_out_of_the_world_without_being_killed_comes_back_where_it_stood";
        }

        @Override
        public String claim() {
            return "Their body taken out of the world without being killed, the chunk staying loaded (a real unload is"
                    + " demo_unloaded_body_comes_back_where_it_stood), the demo companion is not taken for dead, their"
                    + " next body stands where they stood at once, and, back at once, their owner is told nothing";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == TAKEN_OUT_AT) {
                stood = body().getLocation();
                chunkLoadedWhenTakenOut = stood.getWorld().isChunkLoaded(stood.getBlockX() >> 4,
                        stood.getBlockZ() >> 4);
                body().remove();
            }
            if (stood != null && backAt < 0 && fresh.contains("body spawned")) {
                backAt = tick;
                backFromWhereItStood = FollowSteering.horizontalDistance(body().getLocation(), stood);
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("taken out at tick %d, its chunk loaded then: %b; back at tick %d, %.2f blocks"
                            + " from where they stood; killed: %d; taken for gone with its chunk: %d; owner told: %s;"
                            + " log: %s", TAKEN_OUT_AT, chunkLoadedWhenTakenOut, backAt, backFromWhereItStood,
                    timesSaid("killed"), timesSaid("unloaded with its chunk"), owner.told(), log());
            return verdict(chunkLoadedWhenTakenOut && backAt == TAKEN_OUT_AT + 1 && backFromWhereItStood >= 0.0
                    && backFromWhereItStood < 0.75 && timesSaid("killed") == 0
                    && timesSaid("unloaded with its chunk") == 1 && timesSaid("body spawned") == 2
                    && owner.told().isEmpty(), detail);
        }
    }
}
