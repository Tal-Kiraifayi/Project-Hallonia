package dev.hallonia.spike;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Doors;
import dev.hallonia.spike.core.Steps;
import dev.hallonia.spike.core.Terrain;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The world as the way-finding sees it ({@link Terrain}), for a body 0.6 wide and 1.8 tall standing at the middle of a
 * cell, answered from a server level's own blocks: the mod's twin of the Paper spike's {@code BlockTerrain}. The rules
 * are that class's, rule for rule, in the same order and under the same names, over the collision shapes the game
 * gives; that class states them (where a body stands, the floor in its own block or reaching up from the one below,
 * the water surface, harm, a closed door, the sweep across an edge). Both are held to the same checks, by the same
 * ids. Made fresh for each search, since blocks change between searches.
 *
 * @platform.neoforge way-terrain: BlockState.getCollisionShape(level, pos) with VoxelShape#toAabbs for the floor, the
 *     body's room and the boxes of its sweep across an edge, AABB#intersects for an overlap, and BlockTags.DOORS with
 *     the OPEN block state property for a closed door; Shapes and the game's WalkNodeEvaluator are not used. Tested
 *     headless (way_terrain_thin_shapes, way_terrain_under_a_low_floor, way_terrain_room_above_a_floor,
 *     way_terrain_closed_door_is_a_wall, way_terrain_closed_gate_stops, way_terrain_in_the_way_of_a_fall,
 *     way_terrain_no_floor_under_the_worlds_bottom, core_way_finder_finds_a_route). The same sweep from where a body
 *     stands (hasRoomFrom): Tested headless by way_terrain_closed_door_beside_the_way
 *     (GitHub run 53077029701). Since 26.4 the game takes a block's path type from block tags
 *     (PathType#isForState, WalkNodeEvaluator#getPathTypeFromState, read in the 26.4 source), so a data pack can
 *     change what the game's own search treats as a drop or a hazard; this class reads no tags. Not built.
 * @platform.neoforge way-terrain-chunk: FullChunks.isFull for the column's chunk before a block is read (isLoaded):
 *     ServerChunkCache#getChunkNow, true only once the full chunk is there, as Paper's World#isChunkLoaded; it never
 *     loads and never waits, and a chunk ticketed for full load and still loading is refused (26.3 source). A chunk the
 *     server thread's own task is making full right now counts as there (NeoForge's currentlyLoading marker): a block
 *     read from it comes back at once, so nothing loads and nothing waits; only code called from inside that chunk's
 *     own load can meet it, and no check stages it. A block outside the build height is read as void air before any
 *     chunk is asked (Level.getBlockState, isInValidBounds), so it loads nothing either. A cell in a chunk that is not
 *     loaded is neither stood in nor passed, and a sweep across an edge or a corner asks it of every column of
 *     the swept footprint's hull that the sweep enters or passes within 0.002, the two beside a corner step too, and
 *     passes over a column of the hull that lies clear of it by more. Tested headless
 *     (terrain_refuses_an_unloaded_chunk: every question of the port of one cell in a chunk not loaded, and a step
 *     across a corner beside one; terrain_refuses_a_chunk_still_loading, a mod-only id: every question of one cell in
 *     a chunk ticketed for full load and not yet full, and none waits for it). The skip of an unloaded column of the
 *     hull that lies 0.002 or more clear of the sweep, so that a footprint entering it by a hair is refused:
 *     terrain_room_beside_an_unloaded_chunk, its first two queries Tested here in GitHub run 52097595314 (5 of 5), its
 *     third query (a footprint entering the column by a hair) Tested here in GitHub run 53077029701 (5 of 5: refused,
 *     the chunk still not loaded; Tested on Paper in one local run). Known limit: where the body's outer 0.001 reaches
 *     beyond the hull, this method does not look at that
 *     extra column, as before; the body's edge can reach up to 0.001 into a column not loaded, and no block is read
 *     there.
 */
final class LevelTerrain implements Terrain {
    /** Blocks that hurt a body standing on them or in them. Hallonia's own list, held on each platform's side. */
    private static final Set<Block> HARMFUL = Set.of(
            Blocks.LAVA, Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.MAGMA_BLOCK, Blocks.CAMPFIRE,
            Blocks.SOUL_CAMPFIRE, Blocks.CACTUS, Blocks.SWEET_BERRY_BUSH, Blocks.WITHER_ROSE,
            Blocks.POWDER_SNOW, Blocks.POINTED_DRIPSTONE);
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
     * Passing through a cell, the body rises over what is lower than this without a jump: the core's step height.
     * Hallonia's reading of "room to pass": below it is floor to step on, above it is in the way.
     */
    private static final double STEP_HEIGHT = Steps.STEP_HEIGHT;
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

    private final ServerLevel level;
    /** The doors to read as they stand, all others being read as opened; empty if every one is read as it stands. */
    private final Optional<Set<Doors.Place>> asTheyStand;

    LevelTerrain(ServerLevel level) {
        this(level, Optional.empty());
    }

    private LevelTerrain(ServerLevel level, Optional<Set<Doors.Place>> asTheyStand) {
        this.level = level;
        this.asTheyStand = asTheyStand;
    }

    /**
     * The level as if every shut wooden door and fence gate ({@link HandDoor}) stood open, but for these. An open leaf
     * is in the way at the side of its cell, as it is in the level. One with no floor under it is read as it stands,
     * since a body does not walk through it at its feet, where {@link dev.hallonia.spike.core.DoorsOnTheWay} opens: a
     * gate at the height of a head, or the upper one of two.
     *
     * @platform.neoforge way-terrain-opened: BlockState#getCollisionShape of the state with OPEN set, at the block's
     *     place; no block is changed. Tested headless by way_terrain_opened_wooden_door_is_a_way (GitHub run
     *     53077029701).
     */
    static LevelTerrain asIfOpened(ServerLevel level, Set<Doors.Place> butFor) {
        return new LevelTerrain(level, Optional.of(butFor));
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        if (!isLoaded(x, z)) {
            return OptionalDouble.empty();
        }
        BlockPos here = new BlockPos(x, y, z);
        OptionalDouble floor = isWater(here) ? surfaceOf(here) : floorFor(here);
        if (floor.isEmpty() || !hasRoomAt(x, z, floor.getAsDouble())) {
            return OptionalDouble.empty();
        }
        return floor;
    }

    /**
     * True if a body with its feet at this height, in the middle of this column, has nothing it collides with and
     * nothing harmful over its whole height: the room a standing place has over its floor.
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
     * falling down this column lands on it or in it.
     */
    @Override
    public boolean isInTheWay(int x, int y, int z) {
        return !isLoaded(x, z) || collides(new BlockPos(x, y, z), y, y + 1.0);
    }

    /** The bottom of the level: Level.getMinY. */
    @Override
    public int lowestHeight() {
        return level.getMinY();
    }

    /**
     * True if this block is the water block itself, not a block holding water.
     *
     * @platform.neoforge water-cell: BlockState.is(Blocks.WATER), the block and not its FluidState, after the loaded
     * test;
     *     the twin of Paper's Material.WATER. Tested headless (way_terrain_floats_at_a_water_surface).
     */
    @Override
    public boolean isWater(int x, int y, int z) {
        return isLoaded(x, z) && isWater(new BlockPos(x, y, z));
    }

    /**
     * True if this block hurts a body standing on it or in it.
     *
     * @platform.neoforge harmful-blocks: The Blocks constants named for the blocks' registry names, in the list
     *     {@link #HARMFUL}: lava, fire, soul
     *     fire, magma block, campfire, soul campfire, cactus, sweet berry bush, wither rose, powder snow, pointed
     *     dripstone. Tested headless (way_terrain_keeps_out_of_harm, each of the eleven).
     */
    @Override
    public boolean isHarmful(int x, int y, int z) {
        return isLoaded(x, z) && isHarmful(new BlockPos(x, y, z));
    }

    /** No loaded test here: every caller has asked {@link #isLoaded} for this column first. */
    private boolean isWater(BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.WATER);
    }

    /** True if this block hurts a body standing on it or in it. No loaded test here, as for {@link #isWater(BlockPos)}. */
    private boolean isHarmful(BlockPos pos) {
        return HARMFUL.contains(level.getBlockState(pos).getBlock());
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
        return isLoaded(x, z) && (HandDoor.in(level, new BlockPos(x, y, z)).filter(HandDoor::isShut).isPresent()
                || HandDoor.in(level, new BlockPos(x, y + 1, z)).filter(HandDoor::isShut).isPresent());
    }

    /**
     * The sweep of {@link #hasRoomAcross} from where the body stands, its middle at (x, z), to the middle of the cell's
     * column. Its sides are taken in by {@link #TOUCHING}, so that a rail the body is pressed against, and moves away
     * from, does not count.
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
        AABB footprint = new AABB(fromX - halfWidth, feet + TOUCHING, fromZ - halfWidth,
                fromX + halfWidth, feet + BODY_HEIGHT, fromZ + halfWidth);
        AABB hull = footprint.minmax(new AABB(toX - halfWidth, feet + TOUCHING, toZ - halfWidth,
                toX + halfWidth, feet + BODY_HEIGHT, toZ + halfWidth));
        for (int bx = (int) Math.floor(hull.minX); bx < hull.maxX; bx++) {
            for (int bz = (int) Math.floor(hull.minZ); bz < hull.maxZ; bz++) {
                AABB column = new AABB(bx, hull.minY, bz, bx + 1, hull.maxY, bz + 1);
                if (!isLoaded(bx, bz)) {
                    if (isInSweep(column, hull, footprint, toX - fromX, toZ - fromZ, -UNLOADED_MARGIN)) {
                        return false;
                    }
                    continue;
                }
                boolean isEntered = isInSweep(column, hull, footprint, toX - fromX, toZ - fromZ, TOUCHING);
                for (int by = (int) Math.floor(hull.minY); by < hull.maxY; by++) {
                    BlockPos pos = new BlockPos(bx, by, bz);
                    if (isEntered && isClosedDoor(pos)) {
                        return false;
                    }
                    for (AABB local : shapeOf(pos).toAabbs()) {
                        if (isInSweep(local.move(bx, by, bz), hull, footprint, toX - fromX, toZ - fromZ, TOUCHING)) {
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
    private static boolean isInSweep(AABB box, AABB hull, AABB footprint, double moveX,
            double moveZ, double allowance) {
        if (!box.intersects(hull)) {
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
    private static double acrossTheLine(AABB box, double acrossX, double acrossZ, boolean least) {
        double alongX = least ? Math.min(acrossX * box.minX, acrossX * box.maxX) : Math.max(acrossX * box.minX, acrossX * box.maxX);
        double alongZ = least ? Math.min(acrossZ * box.minZ, acrossZ * box.maxZ) : Math.max(acrossZ * box.minZ, acrossZ * box.maxZ);
        return alongX + alongZ;
    }

    /** Swimming: the surface is in this cell when the block over it is not water too. */
    private OptionalDouble surfaceOf(BlockPos water) {
        return isWater(water.above()) ? OptionalDouble.empty() : OptionalDouble.of(water.getY() + 0.5);
    }

    /**
     * The floor a body in this block stands on: the higher of something low in it that holds it and the top of the
     * block below, which reaches up into this block when it is a wall (1.5 tall) and holds a carpet on top of it.
     */
    private OptionalDouble floorFor(BlockPos here) {
        if (isHarmful(here) || isClosedDoor(here)) {
            return OptionalDouble.empty();
        }
        double inHere = holdingTop(here);
        if (inHere >= 1.0) {
            return OptionalDouble.empty();
        }
        BlockPos below = here.below();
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
    private double holdingTop(BlockPos pos) {
        double top = 0.0;
        for (AABB box : shapeOf(pos).toAabbs()) {
            if (holds(box)) {
                top = Math.max(top, box.maxY);
            }
        }
        return top;
    }

    /** True if this box, in its block, lies under the footprint by at least {@link #HOLDING} across and along. */
    private static boolean holds(AABB box) {
        return underFootprint(box.minX, box.maxX) >= HOLDING - TOUCHING
                && underFootprint(box.minZ, box.maxZ) >= HOLDING - TOUCHING;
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
        if (bottom - lowest < REACH_ABOVE && collides(new BlockPos(x, lowest - 1, z), bottom, top)) {
            return false;
        }
        for (int y = lowest; y < top; y++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (isHarmful(pos) || isClosedDoor(pos) || collides(pos, bottom, top)) {
                return false;
            }
        }
        return true;
    }

    /** The body's box, as seen from inside this block, against the block's own collision shape. */
    private boolean collides(BlockPos pos, double bottom, double top) {
        AABB body = new AABB(0.5 - HALF_WIDTH, bottom - pos.getY(), 0.5 - HALF_WIDTH,
                0.5 + HALF_WIDTH, top - pos.getY(), 0.5 + HALF_WIDTH);
        for (AABB box : shapeOf(pos).toAabbs()) {
            if (box.intersects(body)) {
                return true;
            }
        }
        return false;
    }

    private boolean isClosedDoor(BlockPos pos) {
        BlockState block = level.getBlockState(pos);
        return block.is(BlockTags.DOORS) && block.hasProperty(BlockStateProperties.OPEN)
                && !block.getValue(BlockStateProperties.OPEN) && readAsOpened(pos).isEmpty();
    }

    /** What a body collides with in this block; of a door read as opened, its open shape. */
    private VoxelShape shapeOf(BlockPos pos) {
        return readAsOpened(pos).map(door -> door.asIf(true)).orElseGet(() -> level.getBlockState(pos))
                .getCollisionShape(level, pos);
    }

    /** The shut door or gate this block is a half of, if this terrain reads it as if it stood open. */
    private Optional<HandDoor> readAsOpened(BlockPos pos) {
        return asTheyStand.flatMap(butFor -> HandDoor.in(level, pos).filter(HandDoor::isShut)
                .filter(door -> !butFor.contains(LevelDoors.placeOf(level, door.lower())))
                .filter(door -> isFloorUnderAGate(door.lower().below())));
    }

    /**
     * True if what is under a gate holds a body as high as a slab, or is water, where a body floats with its feet half
     * a block up, as {@link #standingHeight} reads the same cell with no gate over it (an irrigated farm's gate).
     */
    private boolean isFloorUnderAGate(BlockPos under) {
        return isWater(under) || holdingTop(under) >= FLOOR_UNDER_A_GATE;
    }

    /**
     * True if this column's chunk is full, so its blocks may be read without loading it or waiting for it
     * ({@link FullChunks#isFull}); a chunk ticketed for full load and still loading is not. Every question here asks it
     * before a block is read.
     */
    private boolean isLoaded(int x, int z) {
        return FullChunks.isFull(level, x >> 4, z >> 4);
    }
}
