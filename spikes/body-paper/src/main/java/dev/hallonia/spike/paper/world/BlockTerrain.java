package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Doors;
import dev.hallonia.spike.core.StandingPlace;
import dev.hallonia.spike.core.Terrain;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.VoxelShape;

/**
 * The world as the way-finding sees it ({@link Terrain}), for a body 0.6 wide and 1.8 tall standing at the middle
 * of a cell: the game's own walk-node rules for a mob, restated over the collision shapes the Paper API can read.
 * Made fresh for each search, since blocks change between searches. {@link StandingPlace} asks it too, so that
 * where a body is put and where it walks follow one rule: every block it reads, it reads here.
 *
 * <p><b>Where a body stands</b> (one rule, stated once). A body stands on a surface only if that surface holds
 * it: the top of a collision box that lies under its footprint, the 0.6 by 0.6 square about the cell's middle,
 * by at least half the body's width each way ({@link #HOLDING}); and only if the 1.8 above that surface, over the
 * footprint, is free of collision. Which box that is follows from the collision boxes, not from a block's name:
 * <ul>
 *   <li>A slab, a carpet, a snow layer, a trapdoor lying flat, a stair's lower step: under the whole footprint,
 *       stood on.</li>
 *   <li>The top of a stair, a wall post: under at least half the footprint each way, stood on. A wall is 1.5
 *       tall, so its top is still out of a jump's reach.</li>
 *   <li>A lantern standing on the ground: its body holds, but the knob on top, narrower than that, is in the room
 *       over it. Neither stood on nor walked through.</li>
 *   <li>A trapdoor set upright, a pane, iron bars, a fence post and its arms, an open gate's leaves: thinner than
 *       half the body, or at the edge of the cell away from the footprint. Not a floor. If it is in the footprint
 *       the body has no room there either, so a pane or bars one block high is neither stood in nor climbed; if
 *       it is at the cell's edge, the body stands on the ground inside that cell, and crossing the edge is
 *       {@link #hasRoomAcross}'s to answer.</li>
 * </ul>
 * The game's rule is close to this and is followed where it holds: {@code WalkNodeEvaluator.getFloorLevel} takes
 * the highest point of the collision shape below, and {@code findAcceptedNode} never jumps onto a fence, a wall, a
 * closed gate ({@code FENCE}) or a trapdoor ({@code DROP_DOWN}). It does let a mob jump onto a pane or bars; that it
 * is not climbed here is Hallonia's own, from player heuristic M7: a wall is gone round, not hopped.
 *
 * <p>Since 26.4 the game takes a block's path type from block tags, {@code data/minecraft/tags/block/pathfinding/}
 * ({@code PathType.isForState}, read in {@code WalkNodeEvaluator.getPathTypeFromState} in the 26.4 source), where
 * 26.3 had them in code. Renamed with that: {@code TRAPDOOR} is now {@code DROP_DOWN} (trapdoors, lily pads, big
 * dripleaf), {@code STICKY_HONEY} is now {@code STICKY} (honey blocks) and {@code COCOA} is now {@code AVOID_IN_AIR}.
 * The tags hold the blocks 26.3's code named, so the rules followed here are unchanged; a data pack can now change
 * them, and this class does not read the tags.
 *
 * <p>The rest, following {@code WalkNodeEvaluator} in the 26.1.2 source:
 * <ul>
 *   <li>A floor in the body's own block (a carpet, a slab, a snow layer, a lantern) is stood on there; a cell
 *       whose block holds the footprint to its top is not stood in, and the cell above it is. A block below that
 *       reaches up into this one counts too: on a carpet laid on a wall a body stands on the wall's top, and on a
 *       carpet laid on a fence not at all, since the fence post is in its footprint.</li>
 *   <li>Floating in water whose surface is in this cell, at half a block up ({@code getFloorLevel} for a mob that
 *       can float). Not under water.</li>
 *   <li>Not in or on anything harmful, by this class's list ({@link #HARMFUL}).</li>
 *   <li>A door is thin, so its shape alone would let a body through a closed one: a closed door is a wall here,
 *       as the game marks {@code DOOR_WOOD_CLOSED} and {@code DOOR_IRON_CLOSED} unpassable for a mob that does not
 *       open doors. An open door is passed ({@code DOOR_OPEN}).</li>
 * </ul>
 *
 * <p>Left out of the game's rules: the extra cost of water and of cells beside fire or harm, rails, honey, lily
 * pads as their own kinds, and big mobs. A shape the API gives as several boxes, each thinner than half the body,
 * is not taken as a floor even where together they would hold it. The mod's terrain, {@code LevelTerrain} in the
 * NeoForge spike, is this class's twin over the game's own shapes: the same rules in the same order, held to the same
 * checks by the same ids; its half of the tags below is in that class.
 *
 * @platform.paper way-terrain: Block#getCollisionShape with VoxelShape#getBoundingBoxes for the floor and
 *     VoxelShape#overlaps for the body's room, and the boxes for its sweep across an edge or from where it stands,
 *     Tag.DOORS with Openable for a closed door. The API has no pathfinding type for a block, so the 26.4
 *     pathfinding block tags, and a data pack's changes to them, are not followed here. Tested headless
 *     (way_terrain_thin_shapes, way_terrain_under_a_low_floor, way_terrain_room_above_a_floor,
 *     way_terrain_closed_door_is_a_wall, way_terrain_closed_gate_stops, way_terrain_in_the_way_of_a_fall,
 *     way_terrain_no_floor_under_the_worlds_bottom).
 * @platform.paper way-terrain-chunk: World#isChunkLoaded before a block is read (isLoaded), which loads nothing; a
 *     cell in a chunk that is not loaded is neither stood in nor passed, and a sweep across an edge or a corner asks it
 *     of every column of the swept footprint's hull that the sweep enters or passes within 0.002, the two beside a
 *     corner step too, and passes over a column of the hull that lies clear of it by more.
 *     Tested headless (terrain_refuses_an_unloaded_chunk: every question of the port of one cell in a chunk not loaded,
 *     and two steps across a corner beside one). The skip of an unloaded column of the hull that lies 0.002 or more
 *     clear of the sweep, so that a footprint entering it by a hair is refused: terrain_room_beside_an_unloaded_chunk,
 *     its first two queries Tested in GitHub run 52097595314 (5 of 5), its third query (the hair) Tested in one local
 *     run on 2026-12-27 (failed before the second mend, passed after it). Known limit: where the body's outer 0.001
 *     reaches beyond the hull, this method does not look at that extra column, as before; the body's edge can reach
 *     up to 0.001 into a column not loaded, and no block is read there.
 * @platform.paper standing-place: This class's standing height and its footprint test, Block#getCollisionShape
 *     underneath; World#getMinHeight for the bottom of the world, which the core's look down a column stops at. Tested
 *     over flat stone, a lava pit, with the owner in the air and with the owner facing a wall.
 * @platform.neoforge standing-place: BlockState.getCollisionShape(level, pos) under the same footprint rule;
 *     Level.getMinY. Not built.
 * @platform.paper standing-within-a-chunk: This class's standing height over Block#getCollisionShape, which reads no
 *     block of a chunk World#isChunkLoaded says is not loaded. Tested headless
 *     (demo_join_search_reads_no_unloaded_chunk_and_loads_none).
 * @platform.neoforge standing-within-a-chunk: The same over BlockState.getCollisionShape(level, pos), with the mod's
 *     FullChunks.isFull (ServerChunkCache#getChunkNow) for a loaded chunk, true only once the full chunk is there (a
 *     chunk the server thread's own task is making full counts as there, on Paper too; FullChunks), as
 *     World#isChunkLoaded. Not built.
 * @platform.paper harmful-blocks: Material by name, in the list {@link #HARMFUL}: lava, fire, soul fire, magma block,
 *     campfire, soul campfire, cactus, sweet berry bush, wither rose, powder snow, pointed dripstone. Tested headless
 *     (way_terrain_keeps_out_of_harm, each of the eleven; demo_waits_for_ground, lava).
 * @platform.paper water-cell: Material.WATER by Block#getType, after World#isChunkLoaded; the scan floats a body in
 *     water under its surface. Tested headless (way_terrain_floats_at_a_water_surface,
 *     demo_come_into_deep_water_floats_half_a_block_up, demo_come_not_under_a_flooded_roof).
 */
public final class BlockTerrain implements Terrain {
    /** Blocks that hurt a body standing on them or in them. Hallonia's own list, held on each platform's side. */
    private static final Set<Material> HARMFUL = Set.of(
            Material.LAVA, Material.FIRE, Material.SOUL_FIRE, Material.MAGMA_BLOCK, Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE, Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.POWDER_SNOW, Material.POINTED_DRIPSTONE);
    private static final double HALF_WIDTH = 0.3;
    private static final double BODY_HEIGHT = 1.8;
    /** A floor this close under the body is under it, not in it. */
    private static final double TOUCHING = 1.0E-3;
    /**
     * How far a column of the hull that is not loaded must lie from the sweep, across the line of the move (the scaled
     * axis on a slant), before it is passed over: the body's box is {@link #TOUCHING} wider each side than the
     * footprint {@code hasRoomFrom} sweeps, across that line by at most twice that. The 1e-9 is a small guard that
     * goes towards refusing; the 0.002 itself is far above round-off at the world's edge (one step of a double near
     * 30 million is about 3.7e-9). A loaded shape is judged with {@link #TOUCHING} taken off instead.
     */
    private static final double UNLOADED_MARGIN = 2 * TOUCHING + 1.0E-9;
    /**
     * Passing through a cell, the body rises over what is lower than this without a jump: the game's step height.
     * Hallonia's reading of "room to pass": below it is floor to step on, above it is in the way.
     */
    private static final double STEP_HEIGHT = 0.6;
    /**
     * Hallonia's own: a box holds a body standing over it when it lies under the body's footprint by at least
     * this much across and along: half the body's width.
     */
    private static final double HOLDING = HALF_WIDTH;
    /**
     * The most a block's collision reaches above its own block: a fence, a wall or a closed gate is 1.5 tall (24
     * sixteenths in the game's {@code FenceBlock}, {@code WallBlock} and {@code FenceGateBlock} collision shapes,
     * 26.1.2
     * source), half a block into the one above.
     */
    private static final double REACH_ABOVE = 0.5;
    /**
     * How high the block under a gate holds a body, at the least, for the gate to be read as opened: a slab. A body on
     * a slab, on farmland or on a dirt path has its feet in that block, and the gate in the cell above them.
     */
    private static final double FLOOR_UNDER_A_GATE = 0.5;

    private final World world;
    /** The doors to read as they stand, all others being read as opened; empty if every one is read as it stands. */
    private final Optional<Set<Doors.Place>> asTheyStand;

    public BlockTerrain(World world) {
        this(world, Optional.empty());
    }

    private BlockTerrain(World world, Optional<Set<Doors.Place>> asTheyStand) {
        this.world = world;
        this.asTheyStand = asTheyStand;
    }

    /**
     * The world as if every shut wooden door and fence gate ({@link HandDoor}) stood open, but for these. An open leaf
     * is in the way at the side of its cell, as it is in the world. One with no floor under it is read as it stands,
     * since a body does not walk through it at its feet, where {@link dev.hallonia.spike.core.DoorsOnTheWay} opens: a
     * gate at the height of a head, or the upper one of two.
     *
     * @platform.paper way-terrain-opened: BlockData#getCollisionShape of a copy of the block's data, set open, at the
     *     block's place; no block is changed. Tested headless by way_terrain_opened_wooden_door_is_a_way (GitHub run
     *     53070047511).
     * @platform.neoforge way-terrain-opened: BlockState#getCollisionShape of the state with OPEN set, in the mod's
     *     LevelTerrain. Tested headless by way_terrain_opened_wooden_door_is_a_way (GitHub run 53077029701).
     */
    static BlockTerrain asIfOpened(World world, Set<Doors.Place> butFor) {
        return new BlockTerrain(world, Optional.of(butFor));
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        if (!isLoaded(x, z)) {
            return OptionalDouble.empty();
        }
        Block here = world.getBlockAt(x, y, z);
        OptionalDouble floor = here.getType() == Material.WATER ? surfaceOf(here) : floorFor(here);
        if (floor.isEmpty() || !hasRoomAt(x, z, floor.getAsDouble())) {
            return OptionalDouble.empty();
        }
        return floor;
    }

    /**
     * True if a body with its feet at this height, in the middle of this column, has nothing it collides with and
     * nothing harmful over its whole height: the room a standing place has over its floor. {@link StandingPlace}
     * asks it too, for a body floated under a water surface.
     */
    @Override
    public boolean hasRoomAt(int x, int z, double feet) {
        return isLoaded(x, z) && isFree(x, z, feet + TOUCHING, feet + BODY_HEIGHT);
    }

    @Override
    public boolean hasRoom(int x, int y, int z) {
        return isLoaded(x, z) && isFree(x, z, y + STEP_HEIGHT, y + BODY_HEIGHT);
    }

    /**
     * True if a body at the middle of this block, anywhere in its height, would collide with something in it: a body
     * falling down this column lands on it or in it. For {@link StandingPlace}, which looks down a column.
     */
    @Override
    public boolean isInTheWay(int x, int y, int z) {
        return !isLoaded(x, z) || collides(world.getBlockAt(x, y, z), y, y + 1.0);
    }

    /** The bottom of the world: World#getMinHeight. */
    @Override
    public int lowestHeight() {
        return world.getMinHeight();
    }

    @Override
    public boolean isWater(int x, int y, int z) {
        return isLoaded(x, z) && world.getBlockAt(x, y, z).getType() == Material.WATER;
    }

    @Override
    public boolean isHarmful(int x, int y, int z) {
        return isLoaded(x, z) && isHarmful(world.getBlockAt(x, y, z));
    }

    /** True if this block hurts a body standing on it or in it. */
    private static boolean isHarmful(Block block) {
        return HARMFUL.contains(block.getType());
    }

    /**
     * The body's box swept from the middle of one column to the middle of the next, from {@code feet} up 1.8,
     * against every collision box in its way, and any closed door. Across a side the sweep is one box: the two
     * footprints and the space between. Across a corner it is a six-sided prism, the hull of the two footprints;
     * a box meets it when they overlap across, along, and across the line of the step (the separating axis
     * theorem, with the prism's three edge directions).
     */
    @Override
    public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
        if (asTheyStand.isPresent() && dx != 0 && dz != 0 && isADoorShutRoundTheCorner(x, z, dx, dz, feet)) {
            return false;
        }
        return isClearBetween(x + 0.5, z + 0.5, x + dx + 0.5, z + dz + 0.5, feet, HALF_WIDTH);
    }

    /** A body goes straight through a doorway: a shut one in either cell of the step, or at either corner, bars it. */
    private boolean isADoorShutRoundTheCorner(int x, int z, int dx, int dz, double feet) {
        int y = (int) Math.floor(feet + TOUCHING);
        return isADoorShutAt(x, y, z) || isADoorShutAt(x + dx, y, z + dz) || isADoorShutAt(x + dx, y, z)
                || isADoorShutAt(x, y, z + dz);
    }

    /** At the feet, or in the cell above them, as over a dirt path. */
    private boolean isADoorShutAt(int x, int y, int z) {
        return isLoaded(x, z) && (HandDoor.in(world.getBlockAt(x, y, z)).filter(HandDoor::isShut).isPresent()
                || HandDoor.in(world.getBlockAt(x, y + 1, z)).filter(HandDoor::isShut).isPresent());
    }

    /**
     * True if a body standing where it is, its middle at (x, z) and its feet at {@code feet}, can move straight across
     * to the middle of the cell's column touching nothing it would collide with: the sweep of {@link #hasRoomAcross},
     * from the body's own place rather than a cell's middle. Its sides are taken in by {@link #TOUCHING}, so that a
     * rail the body is pressed against, and moves away from, does not count. For
     * {@link dev.hallonia.spike.core.ReachablePlace}.
     */
    @Override
    public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
        return isClearBetween(x, z, to.middleX(), to.middleZ(), feet, HALF_WIDTH - TOUCHING);
    }

    /**
     * The body's box, {@code halfWidth} each side of its middle and 1.8 tall from its feet, swept from one point to
     * another.
     * Each column of the box that holds the sweep (the hull) is asked whether it is loaded before any block of that
     * column is read, and one that is not means no room where the sweep enters it or passes within the margin of it:
     * the start's and the end's
     * columns, and across a one-cell corner the two beside them too, which can lie in a chunk that is neither the
     * start's nor the end's where four chunks meet. Among the columns of that hull (the footprint's, {@code halfWidth}
     * each side), one that is not loaded is passed over, nothing in it read (issue #237), only if it lies clear of the
     * sweep by {@link #UNLOADED_MARGIN} across the line of the move; one that is loaded is read as any other. Where the
     * outer {@link #TOUCHING} of the body reaches beyond the hull, this method does not look at that extra column, as
     * before: the body's edge can reach up to 0.001 into a column not loaded, and no block is read there. A closed door
     * refuses
     * room only in a column the sweep enters. Every other block is judged by its shape and not by its column:
     * one that a piston is moving reaches into the next.
     */
    private boolean isClearBetween(double fromX, double fromZ, double toX, double toZ, double feet, double halfWidth) {
        BoundingBox footprint = new BoundingBox(fromX - halfWidth, feet + TOUCHING, fromZ - halfWidth,
                fromX + halfWidth, feet + BODY_HEIGHT, fromZ + halfWidth);
        BoundingBox hull = footprint.clone().union(new BoundingBox(toX - halfWidth, feet + TOUCHING, toZ - halfWidth,
                toX + halfWidth, feet + BODY_HEIGHT, toZ + halfWidth));
        for (int bx = (int) Math.floor(hull.getMinX()); bx < hull.getMaxX(); bx++) {
            for (int bz = (int) Math.floor(hull.getMinZ()); bz < hull.getMaxZ(); bz++) {
                BoundingBox column = new BoundingBox(bx, hull.getMinY(), bz, bx + 1, hull.getMaxY(), bz + 1);
                if (!isLoaded(bx, bz)) {
                    if (isInSweep(column, hull, footprint, toX - fromX, toZ - fromZ, -UNLOADED_MARGIN)) {
                        return false;
                    }
                    continue;
                }
                boolean isEntered = isInSweep(column, hull, footprint, toX - fromX, toZ - fromZ, TOUCHING);
                for (int by = (int) Math.floor(hull.getMinY()); by < hull.getMaxY(); by++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (isEntered && isClosedDoor(block)) {
                        return false;
                    }
                    for (BoundingBox local : shapeOf(block).getBoundingBoxes()) {
                        if (isInSweep(local.clone().shift(bx, by, bz), hull, footprint, toX - fromX, toZ - fromZ,
                            TOUCHING)) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    /**
     * True if a box meets the sweep by more than {@code allowance} across the line of the move (negative: even a box
     * that lies short of it by up to that much counts as meeting it). On a slant the third axis runs across the line
     * of the move, where the sweep spans no more than one footprint does. It is scaled so that its larger part is 1
     * and its x part is not negative: across a corner, x + z or x - z, as for a step from one cell to the next.
     */
    private static boolean isInSweep(BoundingBox box, BoundingBox hull, BoundingBox footprint, double moveX,
            double moveZ, double allowance) {
        if (!box.overlaps(hull)) {
            return false;
        }
        if (moveX == 0.0 || moveZ == 0.0) {
            return true;
        }
        double sign = moveZ > 0.0 ? 1.0 : -1.0;
        double scale = Math.max(Math.abs(moveX), Math.abs(moveZ));
        double acrossX = sign * moveZ / scale;
        double acrossZ = -sign * moveX / scale;
        return acrossTheLine(box, acrossX, acrossZ, true)
                        < acrossTheLine(footprint, acrossX, acrossZ, false) - allowance
                && acrossTheLine(footprint, acrossX, acrossZ, true)
                        < acrossTheLine(box, acrossX, acrossZ, false) - allowance;
    }

    /** The least, or the most, of acrossX * x + acrossZ * z over a box: its shadow on the axis across the line of a move. */
    private static double acrossTheLine(BoundingBox box, double acrossX, double acrossZ, boolean least) {
        double alongX = least ? Math.min(acrossX * box.getMinX(), acrossX * box.getMaxX()) : Math.max(acrossX * box.getMinX(), acrossX * box.getMaxX());
        double alongZ = least ? Math.min(acrossZ * box.getMinZ(), acrossZ * box.getMaxZ()) : Math.max(acrossZ * box.getMinZ(), acrossZ * box.getMaxZ());
        return alongX + alongZ;
    }

    /** Swimming: the surface is in this cell when the block over it is not water too. */
    private static OptionalDouble surfaceOf(Block water) {
        Block above = water.getRelative(0, 1, 0);
        return above.getType() == Material.WATER ? OptionalDouble.empty() : OptionalDouble.of(water.getY() + 0.5);
    }

    /**
     * The floor a body in this block stands on: the higher of something low in it that holds it and the top of the
     * block below, which reaches up into this block when it is a wall (1.5 tall) and holds a carpet on top of it.
     */
    private OptionalDouble floorFor(Block here) {
        if (isHarmful(here) || isClosedDoor(here)) {
            return OptionalDouble.empty();
        }
        double inHere = holdingTop(here);
        if (inHere >= 1.0) {
            return OptionalDouble.empty();
        }
        Block below = here.getRelative(0, -1, 0);
        double belowTop = holdingTop(below);
        OptionalDouble fromBelow = belowTop < 1.0 || isHarmful(below)
                ? OptionalDouble.empty() : OptionalDouble.of(below.getY() + belowTop);
        if (inHere == 0.0) {
            return fromBelow;
        }
        double fromHere = here.getY() + inHere;
        return OptionalDouble.of(Math.max(fromHere, fromBelow.orElse(fromHere)));
    }

    /** The highest top, from the block's bottom, of what in this block holds a body standing at its middle; 0 if nothing. */
    private double holdingTop(Block block) {
        double top = 0.0;
        for (BoundingBox box : shapeOf(block).getBoundingBoxes()) {
            if (holds(box)) {
                top = Math.max(top, box.getMaxY());
            }
        }
        return top;
    }

    /** True if this box, in its block, lies under the footprint by at least {@link #HOLDING} across and along. */
    private static boolean holds(BoundingBox box) {
        return underFootprint(box.getMinX(), box.getMaxX()) >= HOLDING - TOUCHING
                && underFootprint(box.getMinZ(), box.getMaxZ()) >= HOLDING - TOUCHING;
    }

    /** How much of the footprint's width, 0.2 to 0.8 of its block, the span from {@code min} to {@code max} lies under. */
    private static double underFootprint(double min, double max) {
        return Math.max(0.0, Math.min(max, 0.5 + HALF_WIDTH) - Math.max(min, 0.5 - HALF_WIDTH));
    }

    /**
     * True if a body standing in this column has nothing it collides with, and nothing harmful, between the two
     * heights.
     * The block under the lowest is asked too, for its collision only, when what it is can reach that high: a fence or
     * a wall under a carpet.
     */
    private boolean isFree(int x, int z, double bottom, double top) {
        int lowest = (int) Math.floor(bottom);
        if (bottom - lowest < REACH_ABOVE && collides(world.getBlockAt(x, lowest - 1, z), bottom, top)) {
            return false;
        }
        for (int y = lowest; y < top; y++) {
            Block block = world.getBlockAt(x, y, z);
            if (isHarmful(block) || isClosedDoor(block) || collides(block, bottom, top)) {
                return false;
            }
        }
        return true;
    }

    /** The body's box, as seen from inside this block, against the block's own collision shape. */
    private boolean collides(Block block, double bottom, double top) {
        BoundingBox body = new BoundingBox(0.5 - HALF_WIDTH, bottom - block.getY(), 0.5 - HALF_WIDTH,
                0.5 + HALF_WIDTH, top - block.getY(), 0.5 + HALF_WIDTH);
        return shapeOf(block).overlaps(body);
    }

    private boolean isClosedDoor(Block block) {
        BlockData data = block.getBlockData();
        return Tag.DOORS.isTagged(block.getType()) && data instanceof Openable door && !door.isOpen()
                && readAsOpened(block).isEmpty();
    }

    /** What a body collides with in this block; of a door read as opened, its open shape. */
    private VoxelShape shapeOf(Block block) {
        return readAsOpened(block).map(door -> door.asIf(true).getCollisionShape(block.getLocation()))
                .orElseGet(block::getCollisionShape);
    }

    /** The shut door or gate this block is a half of, if this terrain reads it as if it stood open. */
    private Optional<HandDoor> readAsOpened(Block block) {
        return asTheyStand.flatMap(butFor -> HandDoor.in(block).filter(HandDoor::isShut)
                .filter(door -> !butFor.contains(WorldDoors.placeOf(door.lower())))
                .filter(door -> isFloorUnderAGate(door.lower().getRelative(0, -1, 0))));
    }

    /**
     * True if what is under a gate holds a body as high as a slab, or is water, where a body floats with its feet half
     * a block up, as {@link #standingHeight} reads the same cell with no gate over it (an irrigated farm's gate).
     */
    private boolean isFloorUnderAGate(Block under) {
        return under.getType() == Material.WATER || holdingTop(under) >= FLOOR_UNDER_A_GATE;
    }

    /**
     * True if this column's chunk is loaded, so its blocks may be read; asking loads nothing (the class's
     * way-terrain-chunk note). Every question here asks it before a block is read; {@code TreeDrops} asks
     * {@code LoadedColumn.isLoaded} for the straight way to a drop.
     */
    boolean isLoaded(int x, int z) {
        return world.isChunkLoaded(x >> 4, z >> 4);
    }
}
