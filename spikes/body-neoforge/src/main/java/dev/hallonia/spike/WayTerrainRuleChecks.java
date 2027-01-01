package dev.hallonia.spike;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Doors;
import dev.hallonia.spike.core.Terrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;

/**
 * The way-finding's port ({@link LevelTerrain}) asked directly, one of its rules for reading blocks to each check: the
 * water surface, the room over a floor, a door, a gate, harm, the bottom of the world and a fall. Each scene is made by
 * command on the arena's stone floor, block by block without the updates a placement sends
 * ({@link Arena#blockWithoutUpdates}), so that no block is changed by its neighbours or taken away for want of support
 * before it is asked about. Every expected answer is written in the check, none read from the code under test. The ids,
 * scenes and expected answers are the Paper spike's ({@code WayTerrainRuleChecks}), which its terrain is held to too.
 *
 * <p>A check first finds its scene as it made it, block by block; if a block is not there, nothing can be shown, and
 * it fails as "cannot stage".
 */
final class WayTerrainRuleChecks {
    private WayTerrainRuleChecks() {
    }

    static List<Check> all() {
        return List.of(new FloatsAtAWaterSurface(), new RoomAboveAFloor(), new ClosedDoorIsAWall(), new ClosedGateStops(),
                new KeepsOutOfHarm(), new NoFloorUnderTheWorldsBottom(), new InTheWayOfAFall(),
                new ClosedDoorBesideTheWay());
    }

    private static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    /** A block's registry name without its namespace, as the detail names it: "oak_door". */
    private static String name(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }

    /**
     * One rule's answers: the scene made at the start, every answer asked on the second tick, and each written with
     * whether it is the one expected. Heights are given as dy, from the bottom of the arena's floor block: a body on
     * the bare floor stands at dy 1.
     */
    private abstract static class TerrainAnswers implements Check {
        private final List<String> answers = new ArrayList<>();
        private final List<String> notStaged = new ArrayList<>();
        private final List<String> notes = new ArrayList<>();
        private boolean asExpected = true;
        Arena arena;
        Terrain terrain;

        /** Makes the scene, by command. */
        abstract void build();

        /** Asks the port every question of the rule, with the answer expected written beside each. */
        abstract void ask();

        /** The level as it stands, unless a check asks the other one. */
        Terrain terrainToAsk() {
            return new LevelTerrain(arena.level);
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            build();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 2) {
                return null;
            }
            if (!notStaged.isEmpty()) {
                return Outcome.fail("cannot stage: " + String.join("; ", notStaged));
            }
            terrain = terrainToAsk();
            ask();
            String detail = String.join("; ", answers)
                    + (notes.isEmpty() ? "" : "; noted, not judged: " + String.join("; ", notes))
                    + (notStaged.isEmpty() ? "" : "; cannot stage: " + String.join("; ", notStaged));
            return asExpected && notStaged.isEmpty() ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        BlockState stateAt(BlockPos pos) {
            return arena.level.getBlockState(pos);
        }

        /** Notes that the scene is not as made, and why. */
        void cannotStage(String why) {
            notStaged.add(why);
        }

        /** Notes that the scene is not as made if the block here is not what was set there. */
        void expectBlock(BlockPos pos, Block block, String what) {
            Block found = stateAt(pos).getBlock();
            if (found != block) {
                cannotStage(fmt("%s is %s, not %s", what, name(found), name(block)));
            }
        }

        /** Notes that the scene is not as made if this door or gate is not open, or not closed, as it was set. */
        void expectOpen(BlockPos pos, boolean open, String what) {
            BlockState state = stateAt(pos);
            if (!state.hasProperty(BlockStateProperties.OPEN) || state.getValue(BlockStateProperties.OPEN) != open) {
                cannotStage(fmt("%s is not %s", what, open ? "open" : "closed"));
            }
        }

        /** Writes what was seen into the detail, outside the verdict: printed only, it proves nothing. */
        void note(String what) {
            notes.add(what);
        }

        void record(String what, boolean expected) {
            answers.add(what + (expected ? "" : " (not as expected)"));
            asExpected &= expected;
        }

        void stands(String what, int dx, int dy, int dz, double expectedHeight) {
            OptionalDouble at = terrain.standingHeight(x(dx), y(dy), z(dz));
            record(fmt("%s: %s (dy %.4f expected)", what, heightOf(at), expectedHeight - Arena.FLOOR_Y),
                    at.isPresent() && Math.abs(at.getAsDouble() - expectedHeight) < 1.0E-6);
        }

        void standsNot(String what, int dx, int dy, int dz) {
            OptionalDouble at = terrain.standingHeight(x(dx), y(dy), z(dz));
            record(fmt("%s: %s (not stood in expected)", what, heightOf(at)), at.isEmpty());
        }

        /** Asks it by the level's own height, for a cell outside the arena's offsets. */
        void standsNotAt(String what, int x, int y, int z) {
            OptionalDouble at = terrain.standingHeight(x, y, z);
            record(fmt("%s: %s (not stood in expected)", what, heightOf(at)), at.isEmpty());
        }

        void room(String what, int dx, int dy, int dz, boolean expected) {
            record(what, "room", terrain.hasRoom(x(dx), y(dy), z(dz)), expected);
        }

        void roomAt(String what, int dx, int dz, double feet, boolean expected) {
            record(what, "room at a height", terrain.hasRoomAt(x(dx), z(dz), feet), expected);
        }

        /** From the middle of the cell at offset (0, 0) to the middle of the one at (2, 2). */
        void roomFrom(String what, double feet, boolean expected) {
            record(what, "room from where a body stands", terrain.hasRoomFrom(arena.x(0), arena.z(0),
                    new Cell(x(2), (int) feet, z(2)), feet), expected);
        }

        void across(String what, int dx, int dz, int stepX, int stepZ, double feet, boolean expected) {
            record(what, "room across", terrain.hasRoomAcross(x(dx), z(dz), stepX, stepZ, feet), expected);
        }

        void water(String what, int dx, int dy, int dz, boolean expected) {
            record(what, "water", terrain.isWater(x(dx), y(dy), z(dz)), expected);
        }

        void harmful(String what, int dx, int dy, int dz, boolean expected) {
            record(what, "harmful", terrain.isHarmful(x(dx), y(dy), z(dz)), expected);
        }

        void inTheWay(String what, int dx, int dy, int dz, boolean expected) {
            record(what, "in the way", terrain.isInTheWay(x(dx), y(dy), z(dz)), expected);
        }

        private void record(String what, String question, boolean answer, boolean expected) {
            record(fmt("%s: %s %s (%s expected)", what, question, answer ? "yes" : "no", expected ? "yes" : "no"),
                    answer == expected);
        }

        private static String heightOf(OptionalDouble at) {
            return at.isPresent() ? fmt("stood in at dy %.4f", at.getAsDouble() - Arena.FLOOR_Y) : "not stood in";
        }

        int x(int dx) {
            return (int) Math.floor(arena.x(dx));
        }

        /** The level's height of this offset: dy 0 is the floor block, dy 1 the block a body stands in. */
        static int y(int dy) {
            return Arena.FLOOR_Y + dy;
        }

        int z(int dz) {
            return (int) Math.floor(arena.z(dz));
        }
    }

    /**
     * A pool one block across and two deep, its water made by command in the two blocks over the floor, with stone round
     * both and the floor under them, and air over it; beside it a bottom slab holding water. A body floats in the top
     * water block at half a block up, the game's {@code WalkNodeEvaluator.getFloorLevel} for a mob that can float, and
     * not in the one under it, whose surface is not its own. Water is the water block alone: a block holding water is
     * not water.
     */
    private static final class FloatsAtAWaterSurface extends TerrainAnswers {
        @Override
        public String id() {
            return "way_terrain_floats_at_a_water_surface";
        }

        @Override
        public String claim() {
            return "The way-finding's terrain floats a body in the top block of a pool two deep at half a block up and not in the"
                    + " block under it; both are water, the air over them and a waterlogged slab are not";
        }

        @Override
        void build() {
            for (int dy = 1; dy <= 2; dy++) {
                for (Direction side : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
                    arena.blockWithoutUpdates(side.getStepX(), dy, side.getStepZ(), Blocks.STONE.defaultBlockState());
                }
            }
            expectBlock(arena.blockWithoutUpdates(0, 1, 0, Blocks.WATER.defaultBlockState()), Blocks.WATER, "the lower water block");
            expectBlock(arena.blockWithoutUpdates(0, 2, 0, Blocks.WATER.defaultBlockState()), Blocks.WATER, "the top water block");
            BlockState slab = Blocks.STONE_SLAB.defaultBlockState()
                    .setValue(SlabBlock.TYPE, SlabType.BOTTOM).setValue(SlabBlock.WATERLOGGED, true);
            BlockPos held = arena.blockWithoutUpdates(4, 1, 0, slab);
            expectBlock(held, Blocks.STONE_SLAB, "the waterlogged slab");
            BlockState kept = stateAt(held);
            if (!kept.hasProperty(SlabBlock.WATERLOGGED) || !kept.getValue(SlabBlock.WATERLOGGED)) {
                cannotStage("the slab holds no water");
            }
        }

        @Override
        void ask() {
            stands("in the top water block, floated", 0, 2, 0, Arena.FLOOR_Y + 2.5);
            standsNot("in the lower water block, under the surface", 0, 1, 0);
            water("the top water block", 0, 2, 0, true);
            water("the lower water block", 0, 1, 0, true);
            water("the air over the pool", 0, 3, 0, false);
            water("a bottom slab holding water", 4, 1, 0, false);
        }
    }

    /**
     * Stone one block over a standing cell on the bare floor, leaving 1.0 of room, and stone two blocks over another,
     * leaving 2.0. A body is 1.8 tall: it stands in the second and not in the first, and the room at the floor's top
     * is asked directly with the same two answers.
     */
    private static final class RoomAboveAFloor extends TerrainAnswers {
        @Override
        public String id() {
            return "way_terrain_room_above_a_floor";
        }

        @Override
        public String claim() {
            return "The way-finding's terrain stands no body under stone one block over the floor (1.0 of room) and stands one"
                    + " under stone two blocks over (2.0), and answers the room at the floor's top the same two ways";
        }

        @Override
        void build() {
            expectBlock(arena.blockWithoutUpdates(-2, 2, 0, Blocks.STONE.defaultBlockState()), Blocks.STONE, "the stone one over");
            expectBlock(arena.blockWithoutUpdates(2, 3, 0, Blocks.STONE.defaultBlockState()), Blocks.STONE, "the stone two over");
        }

        @Override
        void ask() {
            standsNot("on the floor under stone one block over, 1.0 of room", -2, 1, 0);
            stands("on the floor under stone two blocks over, 2.0 of room", 2, 1, 0, Arena.FLOOR_Y + 1.0);
            roomAt("at the floor's top under stone one block over", -2, 0, Arena.FLOOR_Y + 1.0, false);
            roomAt("at the floor's top under stone two blocks over", 2, 0, Arena.FLOOR_Y + 1.0, true);
        }
    }

    /**
     * An oak door, both halves, facing east with its hinge on the left, its lower half in the standing cell, asked
     * closed and then, in the same tick, open. Its way through is along x. A door is thin, so its shape alone would let
     * a body through a closed one: closed it is a wall (the game marks it {@code DOOR_WOOD_CLOSED}); open it is passed
     * ({@code DOOR_OPEN}). Open, its leaf lies along the cell's north edge, which is crossed no more than a wall is: the
     * game's {@code DoorBlock.getShape} turns an open door with its hinge on the left to its facing's clockwise turn,
     * south, and {@code DoorBlock.SHAPES} gives south the board at z 0 to 3 sixteenths (26.3 game jar).
     */
    private static final class ClosedDoorIsAWall extends TerrainAnswers {
        @Override
        public String id() {
            return "way_terrain_closed_door_is_a_wall";
        }

        @Override
        public String claim() {
            return "The way-finding's terrain takes a closed oak door as a wall, not stood in, no room and no room across into or out"
                    + " of it; open, it is stood in and crossed both ways along its way through, and not across its open leaf";
        }

        @Override
        void build() {
            setDoor(false);
        }

        private void setDoor(boolean open) {
            for (DoubleBlockHalf half : List.of(DoubleBlockHalf.UPPER, DoubleBlockHalf.LOWER)) {
                BlockState door = Blocks.OAK_DOOR.defaultBlockState()
                        .setValue(DoorBlock.FACING, Direction.EAST)
                        .setValue(DoorBlock.HINGE, DoorHingeSide.LEFT)
                        .setValue(DoorBlock.HALF, half)
                        .setValue(DoorBlock.OPEN, open);
                int dy = half == DoubleBlockHalf.LOWER ? 1 : 2;
                String which = half == DoubleBlockHalf.LOWER ? "bottom" : "top";
                BlockPos pos = arena.blockWithoutUpdates(0, dy, 0, door);
                expectBlock(pos, Blocks.OAK_DOOR, "the door's " + which + " half");
                expectOpen(pos, open, "the door's " + which + " half");
            }
        }

        @Override
        void ask() {
            double feet = Arena.FLOOR_Y + 1.0;
            standsNot("closed, in its block", 0, 1, 0);
            room("closed, in its block", 0, 1, 0, false);
            across("closed, into it from the west", -1, 0, 1, 0, feet, false);
            across("closed, into it from the east", 1, 0, -1, 0, feet, false);
            across("closed, out of it to the east", 0, 0, 1, 0, feet, false);
            across("closed, out of it to the west", 0, 0, -1, 0, feet, false);
            setDoor(true);
            stands("open, in its block", 0, 1, 0, Arena.FLOOR_Y + 1.0);
            room("open, in its block", 0, 1, 0, true);
            across("open, into it from the west", -1, 0, 1, 0, feet, true);
            across("open, into it from the east", 1, 0, -1, 0, feet, true);
            across("open, out of it to the east", 0, 0, 1, 0, feet, true);
            across("open, out of it to the west", 0, 0, -1, 0, feet, true);
            across("open, out of it across the north edge, where its leaf lies", 0, 0, 0, -1, feet, false);
            across("open, into it across the north edge, where its leaf lies", 0, -1, 0, 1, feet, false);
            note("the open door's collision boxes in its block: " + boxes(arena.level, arena.pos(0, 1, 0)));
        }

        private static String boxes(ServerLevel level, BlockPos pos) {
            List<String> each = new ArrayList<>();
            for (AABB box : level.getBlockState(pos).getCollisionShape(level, pos).toAabbs()) {
                each.add(fmt("x %.4f-%.4f z %.4f-%.4f", box.minX, box.maxX, box.minZ, box.maxZ));
            }
            return String.join(", ", each);
        }
    }

    /**
     * An oak fence gate with oak fence each side of it along x, two posts a side, their rails set toward their neighbours
     * and the gate; the gate faces south, so its bar lies along x, across the passage, which runs along z. The gate's
     * facing and the fence each side are read back before anything is asked, and the check fails as "cannot stage" if
     * either is not as set. Asked closed and then, in the same tick, open. A closed gate has no code of its own in the
     * port: its collision box, 1.5 tall across the cell's middle, stops a body. An open gate has no collision
     * ({@code FenceGateBlock.getCollisionShape}, 26.3 game jar).
     */
    private static final class ClosedGateStops extends TerrainAnswers {
        @Override
        public String id() {
            return "way_terrain_closed_gate_stops";
        }

        @Override
        public String claim() {
            return "With an oak fence gate between two lengths of fence, its bar across the passage, the way-finding's terrain"
                    + " gives no room across through it closed, either way, and stands no body in it; open, it is stood in and"
                    + " crossed both ways";
        }

        @Override
        void build() {
            for (int dx : new int[] {-2, -1, 1, 2}) {
                BlockState fence = Blocks.OAK_FENCE.defaultBlockState()
                        .setValue(FenceBlock.WEST, dx > -2)
                        .setValue(FenceBlock.EAST, dx < 2);
                expectBlock(arena.blockWithoutUpdates(dx, 1, 0, fence), Blocks.OAK_FENCE, "the fence at dx " + dx);
            }
            expectRailToTheGate(-1, FenceBlock.EAST);
            expectRailToTheGate(1, FenceBlock.WEST);
            setGate(false);
        }

        /** Notes that the scene is not as made unless the block beside the gate is a fence with its rail toward the gate. */
        private void expectRailToTheGate(int dx, BooleanProperty towardTheGate) {
            BlockState fence = stateAt(arena.pos(dx, 1, 0));
            if (!fence.is(Blocks.OAK_FENCE) || !fence.getValue(towardTheGate)) {
                cannotStage(fmt("the fence at dx %d has no rail toward the gate", dx));
            }
        }

        private void setGate(boolean open) {
            BlockState gate = Blocks.OAK_FENCE_GATE.defaultBlockState()
                    .setValue(FenceGateBlock.FACING, Direction.SOUTH)
                    .setValue(FenceGateBlock.IN_WALL, false)
                    .setValue(FenceGateBlock.OPEN, open);
            BlockPos pos = arena.blockWithoutUpdates(0, 1, 0, gate);
            expectBlock(pos, Blocks.OAK_FENCE_GATE, "the gate");
            expectOpen(pos, open, "the gate");
            BlockState set = stateAt(pos);
            if (!set.is(Blocks.OAK_FENCE_GATE) || set.getValue(FenceGateBlock.FACING) != Direction.SOUTH) {
                cannotStage("the gate does not face south");
            }
        }

        @Override
        void ask() {
            double feet = Arena.FLOOR_Y + 1.0;
            standsNot("closed, in its block", 0, 1, 0);
            across("closed, into it from the north", 0, -1, 0, 1, feet, false);
            across("closed, into it from the south", 0, 1, 0, -1, feet, false);
            across("closed, out of it to the south", 0, 0, 0, 1, feet, false);
            across("closed, out of it to the north", 0, 0, 0, -1, feet, false);
            setGate(true);
            stands("open, in its block", 0, 1, 0, Arena.FLOOR_Y + 1.0);
            across("open, into it from the north", 0, -1, 0, 1, feet, true);
            across("open, into it from the south", 0, 1, 0, -1, feet, true);
            across("open, out of it to the south", 0, 0, 0, 1, feet, true);
            across("open, out of it to the north", 0, 0, 0, -1, feet, true);
        }
    }

    /**
     * Each block the port takes as harmful, the list written here, set by command in the standing cell, asked, and taken
     * away again, all in the one tick, so that nothing burns out, flows or falls before it is asked. Then stone (the
     * floor) and air are not harmful; the cell over a floor of magma is not stood in; a sweet berry bush's cell is not
     * stood in and has no room, though nothing in it collides. Each set block is first found as it was set: one the game
     * does not keep there is named in the detail, and the check fails.
     */
    private static final class KeepsOutOfHarm extends TerrainAnswers {
        /** Hallonia's own list of harmful blocks, written here as the check's own. */
        private static final List<Block> HARMFUL = List.of(Blocks.LAVA, Blocks.FIRE, Blocks.SOUL_FIRE,
                Blocks.MAGMA_BLOCK, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.CACTUS, Blocks.SWEET_BERRY_BUSH,
                Blocks.WITHER_ROSE, Blocks.POWDER_SNOW, Blocks.POINTED_DRIPSTONE);

        @Override
        public String id() {
            return "way_terrain_keeps_out_of_harm";
        }

        @Override
        public String claim() {
            return "The way-finding's terrain takes each of the eleven harmful blocks as harmful and stone and air as not; it stands"
                    + " no body over magma or in a sweet berry bush, and gives no room in the bush";
        }

        @Override
        void build() {
        }

        @Override
        void ask() {
            for (Block block : HARMFUL) {
                try {
                    BlockPos pos = arena.blockWithoutUpdates(0, 1, 0, block.defaultBlockState());
                    Block found = stateAt(pos).getBlock();
                    if (found == block) {
                        harmful(name(block), 0, 1, 0, true);
                    } else {
                        record(fmt("%s could not be held in place: the block is %s", name(block), name(found)), false);
                    }
                } finally {
                    clear(0, 1, 0);
                }
            }
            harmful("stone, the floor", 0, 0, 0, false);
            harmful("air", 0, 1, 0, false);
            try {
                Block floor = stateAt(arena.blockWithoutUpdates(2, 0, 0, Blocks.MAGMA_BLOCK.defaultBlockState())).getBlock();
                if (floor == Blocks.MAGMA_BLOCK) {
                    standsNot("over a floor of magma", 2, 1, 0);
                } else {
                    record("the magma floor could not be held in place: the block is " + name(floor), false);
                }
            } finally {
                arena.blockWithoutUpdates(2, 0, 0, Blocks.STONE.defaultBlockState());
            }
            try {
                Block bush = stateAt(arena.blockWithoutUpdates(-2, 1, 0, Blocks.SWEET_BERRY_BUSH.defaultBlockState())).getBlock();
                if (bush == Blocks.SWEET_BERRY_BUSH) {
                    standsNot("in a sweet berry bush's block", -2, 1, 0);
                    room("in a sweet berry bush's block", -2, 1, 0, false);
                } else {
                    record("the sweet berry bush could not be held in place: the block is " + name(bush), false);
                }
            } finally {
                clear(-2, 1, 0);
            }
        }

        private void clear(int dx, int dy, int dz) {
            arena.blockWithoutUpdates(dx, dy, dz, Blocks.AIR.defaultBlockState());
        }
    }

    /**
     * The two lowest blocks of one column under the arena, set to air by command without block updates and put back as
     * they were in the same tick, whatever happens between. Under the lowest there is nothing: the game gives an empty
     * block below the world's bottom, so its lowest cell is not stood in. The port's lowest height is the check world's,
     * a flat world whose lowest block is at -64.
     */
    private static final class NoFloorUnderTheWorldsBottom extends TerrainAnswers {
        /** The lowest block height of the check world, as the game makes a flat world. */
        private static final int LOWEST_HEIGHT = -64;

        @Override
        public String id() {
            return "way_terrain_no_floor_under_the_worlds_bottom";
        }

        @Override
        public String claim() {
            return "The way-finding's terrain stands no body in the lowest cell of the world, cleared to air, and gives the world's"
                    + " lowest height as -64";
        }

        @Override
        void build() {
        }

        @Override
        void ask() {
            ServerLevel level = arena.level;
            int bottom = level.getMinY();
            BlockPos lowest = new BlockPos(x(0), bottom, z(0));
            BlockPos next = lowest.above();
            BlockState keptLowest = level.getBlockState(lowest);
            BlockState keptNext = level.getBlockState(next);
            try {
                arena.blockWithoutUpdates(lowest, Blocks.AIR.defaultBlockState());
                arena.blockWithoutUpdates(next, Blocks.AIR.defaultBlockState());
                standsNotAt(fmt("in the lowest cell, at %d, cleared to air with the one over it", bottom), x(0), bottom, z(0));
                int answered = terrain.lowestHeight();
                record(fmt("lowest height: %d (%d expected)", answered, LOWEST_HEIGHT), answered == LOWEST_HEIGHT);
            } finally {
                arena.blockWithoutUpdates(lowest, keptLowest);
                arena.blockWithoutUpdates(next, keptNext);
            }
            record(fmt("put back: %s and %s", name(level.getBlockState(lowest).getBlock()), name(level.getBlockState(next).getBlock())),
                    level.getBlockState(lowest).equals(keptLowest) && level.getBlockState(next).equals(keptNext));
        }
    }

    /**
     * An oak fence post by command in the standing cell, with nothing round it. A body falling down its column lands on
     * it, though no body stands on it: it is in the way. The empty cell beside it is not.
     */
    private static final class InTheWayOfAFall extends TerrainAnswers {
        @Override
        public String id() {
            return "way_terrain_in_the_way_of_a_fall";
        }

        @Override
        public String claim() {
            return "The way-finding's terrain takes an oak fence as in the way of a falling body, and the empty cell beside it as not";
        }

        @Override
        void build() {
            expectBlock(arena.blockWithoutUpdates(0, 1, 0, Blocks.OAK_FENCE.defaultBlockState()), Blocks.OAK_FENCE, "the fence");
        }

        @Override
        void ask() {
            inTheWay("an oak fence's block", 0, 1, 0, true);
            inTheWay("the empty block beside it", 1, 1, 0, false);
        }
    }

    /**
     * The sweep from the middle of a cell to the middle of the cell two over along both axes ({@code hasRoomFrom}: the
     * body's half width less {@code TOUCHING} each side). The box that holds it covers nine columns; the sweep enters
     * seven and never the corner columns (2, 0) and (0, 2). A block, then a closed oak door, in the corner column
     * (2, 0) gives room; the same block in (1, 0), which the sweep does enter, gives none. The arena clear is the
     * control. The scene is changed between the questions, by command (issue #237).
     */
    private static final class ClosedDoorBesideTheWay extends TerrainAnswers {
        @Override
        public String id() {
            return "way_terrain_closed_door_beside_the_way";
        }

        @Override
        public String claim() {
            return "The way-finding's terrain gives room from the middle of a cell to the middle of the one two over"
                    + " along both axes, past a block or a closed door in a corner column the body never enters, and"
                    + " none past the same block in a column it does enter";
        }

        @Override
        void build() {
        }

        @Override
        void ask() {
            double feet = Arena.FLOOR_Y + 1.0;
            roomFrom("nothing in the way, from (0, 0) to (2, 2)", feet, true);
            stone(2, 0, true);
            roomFrom("a block in the corner column (2, 0), which the sweep never enters", feet, true);
            stone(2, 0, false);
            door(true);
            roomFrom("a closed door in the corner column (2, 0), which the sweep never enters", feet, true);
            door(false);
            stone(1, 0, true);
            roomFrom("the same block in the column (1, 0), which the sweep enters", feet, false);
        }

        /** Sets, or clears, a block of stone in the feet's row at this offset, and reads it back. */
        private void stone(int dx, int dz, boolean set) {
            Block block = set ? Blocks.STONE : Blocks.AIR;
            BlockPos pos = arena.blockWithoutUpdates(dx, 1, dz, block.defaultBlockState());
            expectBlock(pos, block, "the block at (" + dx + ", " + dz + ")");
        }

        /** Sets, or clears, a closed oak door in the corner column (2, 0), both halves, and reads it back. */
        private void door(boolean set) {
            for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
                int dy = half == DoubleBlockHalf.LOWER ? 1 : 2;
                String what = "the door's " + (half == DoubleBlockHalf.LOWER ? "bottom" : "top") + " half";
                if (!set) {
                    expectBlock(arena.blockWithoutUpdates(2, dy, 0, Blocks.AIR.defaultBlockState()), Blocks.AIR, what);
                    continue;
                }
                BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, half)
                        .setValue(DoorBlock.OPEN, false);
                BlockPos pos = arena.blockWithoutUpdates(2, dy, 0, door);
                expectBlock(pos, Blocks.OAK_DOOR, what);
                expectOpen(pos, false, what);
                if (stateAt(pos).getValue(DoorBlock.HALF) != half) {
                    cannotStage(what + " is the other half");
                }
            }
        }
    }

    /**
     * The terrain as if opened, which a companion's search reads (docs/doors-and-gates-design.md, D1): shut doors and
     * gates in a row along x, 4 blocks apart and free on every side, all passed along x, hinges on the left, so that an
     * open leaf lies on the cell's north edge ({@link ClosedDoorIsAWall}). The oak door is asked about once more as one
     * that was refused. Listed on its own in {@link Checks}, so that no arena before it moves.
     */
    static final class OpenedWoodenDoorIsAWay extends TerrainAnswers {
        private static final int OAK_DX = -10;
        private static final int GATE_DX = 2;
        /** Another row, for gates that are not at the height of the floor. */
        private static final int GATES_DZ = 5;
        private static final int STACKED_DX = -10;
        private static final int AT_THE_HEAD_DX = -6;
        private static final int OVER_A_SLAB_DX = -2;
        private static final int OVER_WATER_DX = 2;
        private static final List<Block> DOORS = List.of(Blocks.OAK_DOOR, Blocks.BAMBOO_DOOR, Blocks.CRIMSON_DOOR);
        private static final List<Block> METAL_DOORS = List.of(Blocks.COPPER_DOOR.weathering().unaffected(),
                Blocks.IRON_DOOR);
        private final List<BlockPos> placed = new ArrayList<>();
        private List<BlockState> asPlaced;

        @Override
        public String id() {
            return "way_terrain_opened_wooden_door_is_a_way";
        }

        @Override
        public String claim() {
            return "Read as if opened, shut oak, bamboo and crimson doors and a fence gate are stood in and passed"
                    + " straight on, not across a corner and not through the open leaf; so is a gate over a slab, and"
                    + " one over water, where a body floats; one"
                    + " that was refused, a copper door, an iron door, two gates one on the other and a gate at the"
                    + " height of the head are not passed; and no block is changed by asking";
        }

        @Override
        void build() {
            int dx = OAK_DX;
            for (Block kind : DOORS) {
                door(kind, dx);
                dx += 4;
            }
            gate(GATE_DX, 1, 0);
            gate(STACKED_DX, 1, GATES_DZ);
            gate(STACKED_DX, 2, GATES_DZ);
            gate(AT_THE_HEAD_DX, 2, GATES_DZ);
            arena.blockWithoutUpdates(OVER_A_SLAB_DX, 1, GATES_DZ, Blocks.STONE_SLAB.defaultBlockState());
            gate(OVER_A_SLAB_DX, 2, GATES_DZ);
            arena.blockWithoutUpdates(OVER_WATER_DX, 1, GATES_DZ, Blocks.WATER.defaultBlockState());
            gate(OVER_WATER_DX, 2, GATES_DZ);
            for (Block kind : METAL_DOORS) {
                dx += 4;
                door(kind, dx);
            }
            placed.forEach(pos -> expectOpen(pos, false, name(stateAt(pos).getBlock())));
            asPlaced = placedNow();
        }

        private void gate(int dx, int dy, int dz) {
            placed.add(arena.blockWithoutUpdates(dx, dy, dz, Blocks.OAK_FENCE_GATE.defaultBlockState()
                    .setValue(FenceGateBlock.FACING, Direction.EAST)));
        }

        private void door(Block kind, int dx) {
            for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
                BlockPos pos = arena.blockWithoutUpdates(dx, half == DoubleBlockHalf.LOWER ? 1 : 2, 0,
                        kind.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST)
                                .setValue(DoorBlock.HINGE, DoorHingeSide.LEFT).setValue(DoorBlock.HALF, half));
                expectBlock(pos, kind, name(kind));
                placed.add(pos);
            }
        }

        private List<BlockState> placedNow() {
            return placed.stream().map(this::stateAt).toList();
        }

        @Override
        Terrain terrainToAsk() {
            return asIfOpenedButFor(Set.of());
        }

        private Terrain asIfOpenedButFor(Set<Doors.Place> refused) {
            return new LevelGround(arena.level.getServer())
                    .terrainAsIfOpened(Levels.nameOf(arena.level), refused).orElseThrow();
        }

        @Override
        void ask() {
            double feet = Arena.FLOOR_Y + 1.0;
            int dx = OAK_DX;
            for (Block kind : DOORS) {
                isPassedStraightOn(name(kind), dx, feet);
                across(name(kind) + ", across the edge where its open leaf lies", dx, -1, 0, 1, feet, false);
                dx += 4;
            }
            isPassedStraightOn("the gate", GATE_DX, feet);
            isNotPassed("two gates one on the other", STACKED_DX, feet);
            isNotPassed("a gate at the height of the head", AT_THE_HEAD_DX, feet);
            stands("a gate over a slab, in it", OVER_A_SLAB_DX, 1, GATES_DZ, feet + 0.5);
            stands("a gate over water, floating in the water", OVER_WATER_DX, 1, GATES_DZ, feet + 0.5);
            across("a gate over water, into it from the land", OVER_WATER_DX - 1, GATES_DZ, 1, 0, feet, true);
            across("a gate over water, out of it to the land", OVER_WATER_DX, GATES_DZ, 1, 0, feet, true);
            for (Block kind : METAL_DOORS) {
                dx += 4;
                standsNot(name(kind) + ", in it", dx, 1, 0);
                across(name(kind) + ", into it", dx - 1, 0, 1, 0, feet, false);
            }
            terrain = asIfOpenedButFor(Set.of(new Doors.Place(Levels.nameOf(arena.level),
                    new Cell(x(OAK_DX), y(1), z(0)))));
            across("the oak door once refused, into it", OAK_DX - 1, 0, 1, 0, feet, false);
            across("the bamboo door then, into it", OAK_DX + 3, 0, 1, 0, feet, true);
            record("no block is changed by asking", placedNow().equals(asPlaced));
        }

        private void isNotPassed(String what, int dx, double feet) {
            standsNot(what + ", in it", dx, 1, GATES_DZ);
            across(what + ", into it", dx - 1, GATES_DZ, 1, 0, feet, false);
        }

        private void isPassedStraightOn(String what, int dx, double feet) {
            stands(what + ", in it", dx, 1, 0, feet);
            across(what + ", into it from the west", dx - 1, 0, 1, 0, feet, true);
            across(what + ", out of it to the east", dx, 0, 1, 0, feet, true);
            across(what + ", into it across a corner", dx - 1, 1, 1, -1, feet, false);
            across(what + ", out of it across a corner", dx, 0, 1, 1, feet, false);
            across(what + ", past it across a corner", dx - 1, 0, 1, 1, feet, false);
        }
    }
}
