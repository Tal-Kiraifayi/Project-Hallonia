package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.TimeAway;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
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
                new ComeNotUnderAFloodedRoof());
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

        @Override
        public void start(Arena arena) {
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
            return verdict(owner.told().equals(expected) && timesSaid("body spawned") == 1, detail);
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
            List<Block> built = new ArrayList<>();
            for (int dx = PIT_FROM_DX - 1; dx <= PIT_TO_DX + 1; dx++) {
                for (int dz = PIT_DZ - 1; dz <= PIT_DZ + 1; dz++) {
                    boolean inside = dz == PIT_DZ && dx >= PIT_FROM_DX && dx <= PIT_TO_DX;
                    built.add(build(arena, dx, -1, dz, Material.STONE));
                    built.add(build(arena, dx, 0, dz, inside ? Material.LAVA : Material.STONE));
                }
            }
            return built;
        }

        private static Block build(Arena arena, int dx, int dy, int dz, Material material) {
            arena.block(dx, dy, dz, material);
            return arena.at(dx, dz, 0.0F).getBlock().getRelative(0, dy - 1, 0);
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
     * chunk staying loaded, is staged in {@link BodyTakenOutWithoutBeingKilled}.
     */
    private static final class UnloadedBodyWaitsWhereItStood extends ScriptedCompanionCheck {
        private static final int LET_GO_AT = 10;
        private static final int HELD_AGAIN_AFTER = 40;
        /** The arrival tries once a second, 20 ticks, while it has no place to put the body ({@link Arrival}). */
        private static final int NEXT_TRY_WITHIN = 20;
        private HeldArea area;
        private FloorCount floor;
        private Location lastAt;
        private Location stood;
        private int goneSeenAt = -1;
        private boolean fullWhenGone;
        private int wentAt = -1;
        private int heldAgainAt = -1;
        private int backAt = -1;
        private int madeWhileLetGo;
        private double backFromWhereItStood = -1.0;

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
            startCompanion(area.place());
        }

        @Override
        void beforeCompanionTick(int tick) {
            if (goneSeenAt < 0 && tick > LET_GO_AT && body() != null && !body().isValid()) {
                goneSeenAt = tick;
                fullWhenGone = area.isFull();
            }
            if (body() != null) {
                lastAt = body().getLocation();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == LET_GO_AT) {
                area.letGo();
            }
            if (wentAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("unloaded with its chunk"))) {
                wentAt = tick;
                stood = lastAt;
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
                            + " unloaded: %d; owner told: %s; log: %s", LET_GO_AT, goneSeenAt, fullWhenGone, wentAt,
                    wentAt - LET_GO_AT, madeWhileLetGo, heldAgainAt, fullAt, backAt, backAt - fullAt,
                    backFromWhereItStood, tick, bodiesFound(onTheFloor), timesSaid("killed"),
                    timesSaid("unloaded with its chunk"), owner.told(), log());
            return finish(verdict(goneSeenAt >= 0 && !fullWhenGone && madeWhileLetGo == 0 && fullAt >= 0
                    && backAt >= fullAt && backAt - fullAt <= NEXT_TRY_WITHIN && backFromWhereItStood >= 0.0
                    && backFromWhereItStood < 0.75 && isOnlyItsBody(onTheFloor) && timesSaid("killed") == 0
                    && timesSaid("unloaded with its chunk") == 1 && timesSaid("body spawned") == 2
                    && owner.told().isEmpty(), detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.clear();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: let go at tick %d, went at tick %d, held again at tick"
                    + " %d, back at tick %d; owner told: %s; log: %s", LET_GO_AT, wentAt, heldAgainAt, backAt,
                    owner.told(), log())));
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
