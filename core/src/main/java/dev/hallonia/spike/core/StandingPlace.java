package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.BiPredicate;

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
 * <p>The usual spot is just in front of the owner ({@link #usualSpot}). Under it, and under the owner, it looks straight
 * down for the first standing place, as far as the bottom of the world, and takes the one of the two nearer the usual
 * spot. A standing place is what the way-finding stands a body on ({@link Terrain#standingHeight}: one rule for both),
 * and the body is put in the middle of its block, where that rule looked. Nothing under the owner but the void, or
 * lava, fire or the like, or a block the body would land in and cannot stand on, as the first thing below, is no
 * standing place: then the body is not put anywhere.
 *
 * <p>Every block is read through the {@link Terrain}, which loads nothing. A chunk is loaded only by {@link #nearest},
 * through {@link Ground#loadChunkAt}, after its world is found loaded.
 */
public final class StandingPlace {
    /** Hallonia's own: how far in front of the owner the usual spot is, in blocks. */
    public static final double IN_FRONT = 2.0;

    private StandingPlace() {
    }

    /**
     * The usual spot just in front of an owner who is here and looks this way, at their height, facing them, level.
     * Where a body is put is {@link #besideOwner}'s call: this spot if there is ground under it. The game's yaw faces
     * +Z at 0 and turns towards -X as it grows, so in front is (-sin, cos) of it.
     */
    public static Standing usualSpot(Position owner, Facing looks) {
        double radians = Math.toRadians(looks.yaw());
        return new Standing(owner.offset(-Math.sin(radians) * IN_FRONT, 0.0, Math.cos(radians) * IN_FRONT),
                new Facing(looks.yaw() + 180.0F, 0.0F));
    }

    /**
     * Where to put the body beside its owner, facing them; empty if there is no standing place. The ground under the
     * usual spot, or under the owner, facing as the usual spot does, whichever is nearer the usual spot; the usual spot's
     * when they are as near. Nothing is loaded to look.
     */
    public static Optional<Standing> besideOwner(Ground ground, Owner owner) {
        Position at = owner.position();
        Standing usual = usualSpot(at, owner.facing());
        Standing underOwner = new Standing(at, usual.facing());
        Optional<Terrain> terrain = ground.terrainOf(at.world());
        if (terrain.isEmpty()) {
            return Optional.empty();
        }
        Optional<Standing> underUsual = groundBelow(terrain.get(), usual);
        Optional<Standing> underThem = groundBelow(terrain.get(), underOwner);
        if (underUsual.isEmpty()) {
            return underThem;
        }
        if (underThem.isPresent() && distanceFrom(usual, underThem.get()) < distanceFrom(usual, underUsual.get())) {
            return underThem;
        }
        return underUsual;
    }

    private static double distanceFrom(Standing spot, Standing place) {
        return place.at().squaredDistanceTo(spot.at());
    }

    /**
     * The first standing place straight down from the spot, in the middle of its block, facing as the spot does; empty if
     * the first thing a body falling there would land on or in is no standing place, or is harmful. Whether a body can
     * stand is the way-finding's rule ({@link Terrain#standingHeight}), so a body is never put where it could not walk.
     * Water under its surface is floated in, half a block up, as the game floats a mob, where the body has room there as
     * a standing place has ({@link Terrain#hasRoomAt}); under a roof lower than that, it is not put there. A column in a
     * chunk that is not loaded is in the way at its first cell, so no place is found there.
     */
    public static Optional<Standing> groundBelow(Terrain terrain, Standing spot) {
        Cell cell = spot.at().cell();
        int x = cell.x();
        int z = cell.z();
        for (int y = cell.y(); y >= terrain.lowestHeight(); y--) {
            OptionalDouble floor = terrain.standingHeight(x, y, z);
            if (floor.isPresent()) {
                return Optional.of(spot.atMiddle(x, floor.getAsDouble(), z));
            }
            if (terrain.isWater(x, y, z) && terrain.hasRoomAt(x, z, y + 0.5)) {
                return Optional.of(spot.atMiddle(x, y + 0.5, z));
            }
            if (terrain.isHarmful(x, y, z) || terrain.isInTheWay(x, y, z)) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * The nearest standing place to a spot that is not at the owner's side: where the companion's body last stood,
     * their owner's bed, the world's spawn. The spot's own block first, then the blocks round it, nearest first, as far
     * as 3 blocks across and 2 up or down ({@link NearbyCells}); empty if none within that is one. The chunk is loaded
     * to look, as a player's arrival there would load it, after the spot's world is found loaded. A spot in a world that
     * is not loaded has none, and nothing is loaded: there is no ground there to stand on.
     */
    public static Optional<Standing> nearest(Ground ground, Standing spot) {
        Optional<Terrain> terrain = ground.terrainOf(spot.at().world());
        if (terrain.isEmpty()) {
            return Optional.empty();
        }
        ground.loadChunkAt(spot.at());
        return firstPlaceAround(terrain.get(), spot, NearbyCells.around(spot.at().cell()));
    }

    /**
     * The nearest standing place within 16 blocks of an owner who has joined, for their companion when there is none
     * beside them (the Epic 0 design, decision 38, "within 1 chunk": {@link JoinRule}), facing as the owner does; empty
     * if there is none. A reach of its own, for this use only: every block whose middle is within 16 blocks, straight
     * across, of where the owner stands in their own block, the measure {@link JoinRule#withinAChunk} uses, and the same
     * 2 up or down as {@link #nearest}; the nearest to where they stand first ({@link NearbyCells#withinReachOf}).
     * (Decision 38, as ruled for its build: a companion appears within 16 blocks of their owner, by the rule's own
     * measure.) Nothing is loaded to look: a chunk not loaded is neither stood in nor passed ({@link Terrain}), as the
     * work area's search skips one too, and the next try a second later sees it once the owner's arrival has loaded it.
     *
     * <p>What it costs, on the server thread: 794 to 812 columns, by where in their block the owner stands, of 5 cells,
     * so 4,060 cells at most, put in order at each try, then each asked whether its chunk is loaded and read for a
     * floor and the room above it; nearest first, so it stops at the first. It is asked only when there is no standing
     * place beside the owner: once at the join, then once a second while the companion waits.
     */
    public static Optional<Standing> withinAChunkOf(Ground ground, Standing owner) {
        Optional<Terrain> terrain = ground.terrainOf(owner.at().world());
        if (terrain.isEmpty()) {
            return Optional.empty();
        }
        Position at = owner.at();
        return firstPlaceAround(terrain.get(), owner, NearbyCells.withinReachOf(at.x(), at.cell().y(), at.z(),
                JoinRule.WITHIN_BLOCKS, NearbyCells.UP_OR_DOWN));
    }

    /** The first of the cells, in their order, that is a standing place that {@code fits}. */
    public static Optional<Cell> firstAmong(Terrain terrain, List<Cell> cells, BiPredicate<Cell, Double> fits) {
        for (Cell cell : cells) {
            OptionalDouble floor = terrain.standingHeight(cell);
            if (floor.isPresent() && fits.test(cell, floor.getAsDouble())) {
                return Optional.of(cell);
            }
        }
        return Optional.empty();
    }

    /** The first standing place among {@code cells}, in the middle of its block and facing as {@code spot} does. */
    private static Optional<Standing> firstPlaceAround(Terrain terrain, Standing spot, List<Cell> cells) {
        return firstAmong(terrain, cells, (cell, floor) -> true)
                .map(cell -> spot.atMiddle(cell.x(), terrain.standingHeight(cell).getAsDouble(), cell.z()));
    }
}
