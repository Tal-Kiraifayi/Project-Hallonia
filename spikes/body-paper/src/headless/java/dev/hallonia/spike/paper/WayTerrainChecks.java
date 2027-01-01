package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Steps;
import dev.hallonia.spike.paper.world.BlockTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Snow;
import org.bukkit.block.data.type.TrapDoor;

/**
 * What the way-finding's port answers about thin and low shapes ({@link BlockTerrain}), asked directly: the rule
 * that a body stands only on what lies under its footprint, and crosses an edge only where its box has room. Each
 * shape stands on its own on the arena's stone floor, conjured by command, with open floor round it.
 */
final class WayTerrainChecks {
    private WayTerrainChecks() {
    }

    static List<Check> all() {
        return List.of(new ThinAndLowShapes(), new UnderALowFloor());
    }

    /**
     * A low floor on top of a shape that reaches up into its block: a carpet laid on a fence and on a wall, each
     * conjured by command on the arena's stone floor. A fence and a wall are 1.5 tall, so they reach half a block up
     * into the carpet's block. The fence post is thinner than half a body: it is no floor, and it is in the body's
     * footprint, so a body has no room there. The wall's post holds a body: it stands on the wall's top, not on the
     * carpet's.
     */
    private static final class UnderALowFloor implements Check {
        private final List<String> answers = new ArrayList<>();
        private boolean asExpected = true;
        private Arena arena;

        @Override
        public String id() {
            return "way_terrain_under_a_low_floor";
        }

        @Override
        public String claim() {
            return "The way-finding stands no body on a carpet laid on a fence, where the fence post is in its footprint, and"
                    + " stands a body on a carpet laid on a wall at the wall's top, not the carpet's";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            arena.block(-2, 1, 0, Material.OAK_FENCE);
            arena.block(-2, 2, 0, Material.WHITE_CARPET);
            arena.block(2, 1, 0, Material.COBBLESTONE_WALL);
            arena.block(2, 2, 0, Material.WHITE_CARPET);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 2) {
                return null;
            }
            BlockTerrain terrain = new BlockTerrain(arena.world);
            int y = Arena.FLOOR_Y + 2;
            int z = (int) Math.floor(arena.z(0));
            OptionalDouble onFence = terrain.standingHeight((int) Math.floor(arena.x(-2)), y, z);
            OptionalDouble onWall = terrain.standingHeight((int) Math.floor(arena.x(2)), y, z);
            note("on a carpet on a fence", onFence, onFence.isEmpty());
            note("on a carpet on a wall", onWall, onWall.isPresent() && Math.abs(onWall.getAsDouble() - (y + 0.5)) < 1.0E-6);
            String detail = Checks.fmt("laid: %s; %s; %s", laid(-2), laid(2), String.join("; ", answers));
            return asExpected ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        /** What stands at dy 1 and dy 2 at this offset, as the game holds it: the carpet stays only if the block under it holds it. */
        private String laid(int dx) {
            Block low = arena.at(dx, 0, 0.0F).getBlock();
            return low.getType() + " under " + low.getRelative(0, 1, 0).getType();
        }

        private void note(String what, OptionalDouble at, boolean expected) {
            answers.add(Checks.fmt("%s: %s%s", what, at.isPresent() ? Checks.fmt("stands at %.4f above its block", at.getAsDouble() - (Arena.FLOOR_Y + 2))
                    : "not stood in", expected ? "" : " (not as expected)"));
            asExpected &= expected;
        }
    }

    /** Every shape asked about at once; the detail lists each answer that was not as expected. */
    private static final class ThinAndLowShapes implements Check {
        private final List<String> wrong = new ArrayList<>();
        private int asked;
        private BlockTerrain terrain;
        private Arena arena;

        @Override
        public String id() {
            return "way_terrain_thin_shapes";
        }

        @Override
        public String claim() {
            return "The way-finding stands a body on a slab, a carpet, a trapdoor laid flat, two snow layers and a stair, and on the"
                    + " ground beside an upright trapdoor's board; never on or in a pane, bars, a fence or a lantern, in a stair's own"
                    + " block or in the block over a slab; gives room to pass through a slab's block; gives no room across a board;"
                    + " and gives room across a corner past a lone fence post";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            WayRoundChecks.RoundTrapdoorYard.upright(arena, -12, 0, BlockFace.SOUTH);
            TrapDoor flat = (TrapDoor) Material.OAK_TRAPDOOR.createBlockData();
            flat.setHalf(Bisected.Half.BOTTOM);
            cell(-10, 0).setBlockData(flat, false);
            WayRoundChecks.RoundTrapdoorYard.flatInTheGround(arena, -8, 0);
            arena.block(-6, 1, 0, Material.GLASS_PANE);
            arena.block(-4, 1, 0, Material.IRON_BARS);
            for (int dz = -1; dz <= 1; dz++) {
                arena.block(-2, 1, dz, Material.GLASS_PANE);
            }
            Slab slab = (Slab) Material.STONE_SLAB.createBlockData();
            slab.setType(Slab.Type.BOTTOM);
            cell(0, 0).setBlockData(slab, false);
            arena.block(2, 1, 0, Material.WHITE_CARPET);
            arena.block(4, 1, 0, Material.LANTERN);
            arena.block(6, 1, 0, Material.OAK_STAIRS);
            arena.block(8, 1, 0, Material.OAK_FENCE);
            Snow snow = (Snow) Material.SNOW.createBlockData();
            snow.setLayers(2);
            cell(10, 0).setBlockData(snow, false);
            terrain = new BlockTerrain(arena.world);
        }

        private Block cell(int dx, int dz) {
            return arena.at(dx, dz, 0.0F).getBlock();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 2) {
                return null;
            }
            double ground = arena.at(0, 0, 0.0F).getY();
            stands("beside an upright trapdoor's board, in its block", -12, 0, ground);
            standsNot("on top of an upright trapdoor", -12, 0, 1);
            crosses("along an upright trapdoor's board", -13, 0, 1, 0, true);
            crosses("across an upright trapdoor's board, from outside", -12, 1, 0, -1, false);
            crosses("past the end of an upright trapdoor's board, on a corner", -11, 1, -1, -1, false);
            stands("on a trapdoor laid flat on the floor", -10, 0, ground + 0.1875);
            steps("onto a trapdoor laid flat, with no jump", -11, 0, 1, 0, true);
            stands("on a trapdoor laid flat in the floor, flush with it", -8, 0, ground);
            standsNot("in a pane's block", -6, 0, 0);
            standsNot("on a pane", -6, 0, 1);
            steps("into or onto a pane", -7, 0, 1, 0, false);
            standsNot("in iron bars' block", -4, 0, 0);
            standsNot("on iron bars", -4, 0, 1);
            steps("into or onto iron bars", -5, 0, 1, 0, false);
            standsNot("on a line of panes", -2, 0, 1);
            steps("into or onto a line of panes", -3, 0, 1, 0, false);
            stands("on a slab", 0, 0, ground + 0.5);
            standsNot("in the block over a slab: the slab is its floor, not this block's", 0, 0, 1);
            room("to pass through a slab's block, lower than a step", 0, 0, true);
            steps("onto a slab, with no jump", -1, 0, 1, 0, true);
            stands("on a carpet", 2, 0, ground + 0.0625);
            steps("onto a carpet", 1, 0, 1, 0, true);
            standsNot("in a lantern's block: its body holds a body but its top knob, narrower than half a body, is in the way", 4, 0, 0);
            steps("into, through or onto a lantern", 3, 0, 1, 0, false);
            stands("on a stair's top", 6, 0, 1, ground + 1.0);
            standsNot("in a stair's own block: its top step holds a body to the block's top", 6, 0, 0);
            standsNot("on a fence", 8, 0, 1);
            steps("into or onto a fence", 7, 0, 1, 0, false);
            crosses("across a corner past a fence post in the block beside it, which the corner's sweep does not meet", 7, 0, 1, 1, true);
            stands("on two snow layers", 10, 0, ground + 0.125);
            String detail = Checks.fmt("%d answers asked, %d not as expected%s", asked, wrong.size(),
                    wrong.isEmpty() ? "" : ": " + String.join("; ", wrong));
            return wrong.isEmpty() ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private void stands(String what, int dx, int dz, double height) {
            stands(what, dx, dz, 0, height);
        }

        private void stands(String what, int dx, int dz, int dy, double height) {
            OptionalDouble at = terrain.standingHeight(x(dx), y(dy), z(dz));
            check(what + " (stood at " + (at.isPresent() ? Checks.fmt("%.4f", at.getAsDouble() - y(0)) : "nothing") + ")",
                    at.isPresent() && Math.abs(at.getAsDouble() - height) < 1.0E-6);
        }

        private void standsNot(String what, int dx, int dz, int dy) {
            OptionalDouble at = terrain.standingHeight(x(dx), y(dy), z(dz));
            check("not " + what + (at.isPresent() ? Checks.fmt(" (stood at %.4f)", at.getAsDouble() - y(0)) : ""), at.isEmpty());
        }

        private void crosses(String what, int dx, int dz, int stepX, int stepZ, boolean expected) {
            check((expected ? "" : "not ") + what, terrain.hasRoomAcross(x(dx), z(dz), stepX, stepZ, y(0)) == expected);
        }

        private void room(String what, int dx, int dz, boolean expected) {
            check((expected ? "room " : "no room ") + what, terrain.hasRoom(x(dx), y(0), z(dz)) == expected);
        }

        private void steps(String what, int dx, int dz, int stepX, int stepZ, boolean expected) {
            Optional<Cell> next = Steps.next(terrain, new Cell(x(dx), y(0), z(dz)), stepX, stepZ);
            check((expected ? "a step " : "no step ") + what + " (" + next.map(Cell::toString).orElse("none") + ")",
                    next.isPresent() == expected);
        }

        private void check(String what, boolean asExpected) {
            asked++;
            if (!asExpected) {
                wrong.add(what);
            }
        }

        private int x(int dx) {
            return (int) Math.floor(arena.x(dx));
        }

        private int y(int dy) {
            return Arena.FLOOR_Y + 1 + dy;
        }

        private int z(int dz) {
            return (int) Math.floor(arena.z(dz));
        }
    }
}
