package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.NearbyCells;
import dev.hallonia.spike.core.Steps;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * Where a companion's body may be put: on ground it can stand on, never in the air and never inside a block.
 * Every placement of the body goes through here. In play, beside the companion's owner ({@link #besideOwner}) only for
 * {@code /companion come} and {@code /companion fresh} (owner, 2026-12-05, asked which arrivals may still place
 * it beside them: "Only on /companion come"; fresh is an operator's test command). Joining is the Epic 0 design's
 * decision 38, within 1 chunk of the owner: where they last stood, or near that ({@link #nearest}), if the join rule
 * says so; else beside their owner; else the nearest standing place within 16 blocks of the owner
 * ({@link #withinAChunkOf}). Coming back after death puts them at a place of their own ({@link #nearest}): their
 * owner's respawn point or the world's spawn. Following never places them: they walk.
 *
 * <p>The usual spot is just in front of the owner ({@link CompanionBody#besideOwner}). Under it, and under the
 * owner, it looks straight down for the first standing place, as far as the bottom of the world, and takes the
 * one of the two nearer the usual spot. A standing place is what the way-finding stands a body on
 * ({@link BlockTerrain}: one rule for both), and the body is put in the middle of its block, where that rule
 * looked. Nothing under the owner but the void, or lava, fire or the like, or a block the body would land in
 * and cannot stand on, as the first thing below, is no standing place: then the body is not put anywhere.
 *
 * @platform.paper standing-place: BlockTerrain's standing height and its footprint test, Block#getCollisionShape
 *     underneath; World#getMinHeight for the bottom of the world. Tested over flat stone, a lava pit, with the
 *     owner in the air and with the owner facing a wall.
 * @platform.neoforge standing-place: BlockState.getCollisionShape(level, pos) under the same footprint rule;
 *     Level.getMinY. Not built.
 */
final class StandingPlace {
    /** Blocks that hurt a body standing on them or in them. */
    private static final Set<Material> HARMFUL = Set.of(
            Material.LAVA, Material.FIRE, Material.SOUL_FIRE, Material.MAGMA_BLOCK, Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE, Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.POWDER_SNOW, Material.POINTED_DRIPSTONE);

    private StandingPlace() {
    }

    /** True if this block hurts a body standing on it or in it. The way-finding keeps out of it too ({@link BlockTerrain}). */
    static boolean isHarmful(Block block) {
        return HARMFUL.contains(block.getType());
    }

    /** Where to put the body beside its owner, facing them; null if there is no standing place. */
    static Location besideOwner(Owner owner) {
        Location usual = CompanionBody.besideOwner(owner);
        Location underOwner = owner.location();
        underOwner.setYaw(usual.getYaw());
        underOwner.setPitch(usual.getPitch());
        return Stream.of(groundBelow(usual), groundBelow(underOwner))
                .filter(Objects::nonNull)
                .min(Comparator.comparingDouble(place -> place.distanceSquared(usual)))
                .orElse(null);
    }

    /**
     * The first standing place straight down from the spot, in the middle of its block; null if the first thing
     * a body falling there would land on or in is no standing place, or is harmful. Whether a body can stand is
     * the way-finding's rule ({@link BlockTerrain#standingHeight}), so a body is never put where it could not walk.
     * Water under its surface is floated in, half a block up, as the game floats a mob, where the body has room there
     * as a standing place has ({@link BlockTerrain#hasRoomAt}); under a roof lower than that, it is not put there.
     */
    static Location groundBelow(Location spot) {
        World world = spot.getWorld();
        BlockTerrain terrain = new BlockTerrain(world);
        int x = spot.getBlockX();
        int z = spot.getBlockZ();
        for (int y = spot.getBlockY(); y >= world.getMinHeight(); y--) {
            OptionalDouble floor = terrain.standingHeight(x, y, z);
            if (floor.isPresent()) {
                return atMiddle(spot, x, floor.getAsDouble(), z);
            }
            Block block = world.getBlockAt(x, y, z);
            if (block.getType() == Material.WATER && terrain.hasRoomAt(x, z, y + 0.5)) {
                return atMiddle(spot, x, y + 0.5, z);
            }
            if (isHarmful(block) || terrain.isInTheWay(x, y, z)) {
                return null;
            }
        }
        return null;
    }

    /**
     * The nearest standing place to a spot that is not at the owner's side: where the companion's body last stood,
     * their owner's bed, the world's spawn. The spot's own block first, then the blocks round it, nearest first, as far
     * as 3 blocks across and 2 up or down ({@link NearbyCells}); null if none within that is one. The chunk is loaded
     * to look, as a player's arrival there would load it. A spot in a world that is not loaded has none: there is no
     * ground there to stand on.
     *
     * @platform.paper standing-near: World#getChunkAt loads the chunk before BlockTerrain reads it. Tested headless.
     * @platform.neoforge standing-near: ServerLevel.getChunk(x, z) loads it. Not built.
     * @platform.paper home-world-loaded: Location#isWorldLoaded first; the world is not loaded to look. Tested headless.
     */
    static Location nearest(Location spot) {
        if (!spot.isWorldLoaded()) {
            return null;
        }
        World world = spot.getWorld();
        world.getChunkAt(spot.getBlockX() >> 4, spot.getBlockZ() >> 4);
        return firstPlaceAround(spot, NearbyCells.around(cellOf(spot)), (cell, floor) -> true);
    }

    /**
     * The nearest standing place within 16 blocks of an owner who has joined, for their companion when there is none
     * beside them (the Epic 0 design, decision 38, "within 1 chunk": {@link JoinRule}); null if there is none. A reach
     * of its own, for this use only: 16 blocks across, counted as the work area's search counts its 16 blocks (block
     * columns whose offset from the owner's is within 16 straight across, {@link NearbyCells#around(Cell, int, int)}),
     * and the same 2 up or down as {@link #nearest}. Nearest first, as {@link #nearest} orders them. Counting whole
     * columns from the owner's block reaches a little further than 16 from where the owner is, up to about 16.7, so a
     * place is taken only if the middle of its block is {@link JoinRule#withinAChunk} of the owner's own position
     * (decision 38, as ruled for its build: a companion appears within 16 blocks of their owner, by the rule's own
     * measure). Nothing is loaded to look: a chunk not loaded is neither stood in nor passed ({@link BlockTerrain}), as
     * the work area's search skips one too, and the next try a second later sees it once the owner's arrival has loaded
     * it.
     *
     * <p>What it costs, on the server thread: 797 columns of 5 cells, 3,985 cells at most, each asked whether its chunk
     * is loaded and then read for a floor and the room above it; nearest first, so it stops at the first. The sorted
     * cells are worked out once ({@link NearbyCells}). It is asked only when there is no standing place beside the
     * owner: once at the join, then once a second while the companion waits.
     *
     * @platform.paper standing-within-a-chunk: BlockTerrain's standing height over Block#getCollisionShape, which reads
     *     no block of a chunk World#isChunkLoaded says is not loaded. Tested headless
     *     (demo_join_search_reads_no_unloaded_chunk_and_loads_none).
     * @platform.neoforge standing-within-a-chunk: The same over BlockState.getCollisionShape(level, pos), with
     *     Level.hasChunk(x, z) for a loaded chunk. Not built.
     */
    static Location withinAChunkOf(Location owner) {
        JoinRule.Spot ownerAt = joinSpot(owner);
        return firstPlaceAround(owner, NearbyCells.around(cellOf(owner), JoinRule.WITHIN_BLOCKS,
                NearbyCells.UP_OR_DOWN), (cell, floor) -> JoinRule.withinAChunk(
                        new JoinRule.Spot(ownerAt.world(), cell.middleX(), cell.middleZ()), ownerAt));
    }

    /**
     * A place as the join rule reads it: its world's name and where it is across.
     *
     * @platform.paper join-world: World#getName, unique among a server's loaded worlds. Tested headless in one world;
     *     a kept place in another world only by the core's unit tests.
     * @platform.neoforge join-world: Level.dimension().identifier(), the dimension's key, as text. Not built.
     */
    static JoinRule.Spot joinSpot(Location place) {
        return new JoinRule.Spot(place.getWorld().getName(), place.getX(), place.getZ());
    }

    /**
     * The first standing place among {@code cells} that {@code fits}, in the middle of its block and facing as
     * {@code spot} does; or null.
     */
    private static Location firstPlaceAround(Location spot, List<Cell> cells, BiPredicate<Cell, Double> fits) {
        BlockTerrain terrain = new BlockTerrain(spot.getWorld());
        return firstAmong(terrain, cells, fits)
                .map(cell -> atMiddle(spot, cell.x(), terrain.standingHeight(cell).getAsDouble(), cell.z()))
                .orElse(null);
    }

    /**
     * The nearest standing place, by {@link #nearest}'s order, that a body standing at {@code at} can get to in one
     * straight walk: no more than a jump above its feet or a safe drop below them ({@link Steps}), with nothing in the
     * way of its body between ({@link BlockTerrain#hasRoomFrom}, at the higher of the two floors). For a body whose
     * middle is where it cannot stand and that has nowhere it remembers standing (issue 10 in the body test plan).
     * Hallonia's own: without the last test the nearest can be on the far side of the fence it is pressed against.
     *
     * @platform.paper standing-reach: BlockTerrain's sweep from the body's own place, over Block#getCollisionShape.
     *     Tested headless.
     * @platform.neoforge standing-reach: The same sweep over BlockState.getCollisionShape(level, pos). Not built.
     */
    static Optional<Cell> nearestItCanGetTo(Location at) {
        BlockTerrain terrain = new BlockTerrain(at.getWorld());
        return firstAmong(terrain, NearbyCells.around(cellOf(at)), (cell, floor) -> {
            double rise = floor - at.getY();
            return rise <= Steps.JUMP_HEIGHT && -rise <= Steps.SAFE_DROP
                    && terrain.hasRoomFrom(at.getX(), at.getZ(), cell, Math.max(at.getY(), floor));
        });
    }

    /** The first of {@code cells}, in their order, that is a standing place {@code fits}. */
    private static Optional<Cell> firstAmong(BlockTerrain terrain, List<Cell> cells, BiPredicate<Cell, Double> fits) {
        for (Cell cell : cells) {
            OptionalDouble floor = terrain.standingHeight(cell);
            if (floor.isPresent() && fits.test(cell, floor.getAsDouble())) {
                return Optional.of(cell);
            }
        }
        return Optional.empty();
    }

    private static Cell cellOf(Location spot) {
        return new Cell(spot.getBlockX(), spot.getBlockY(), spot.getBlockZ());
    }

    /**
     * The middle of the block at this height, facing as the spot does. The middle, not the spot itself: the rule
     * that a body can stand is about its footprint there, and a body put off the middle can reach into the next
     * block, as it did into a wall (issue 7 in the body test plan).
     */
    private static Location atMiddle(Location spot, int x, double height, int z) {
        return new Location(spot.getWorld(), x + 0.5, height, z + 0.5, spot.getYaw(), spot.getPitch());
    }
}
