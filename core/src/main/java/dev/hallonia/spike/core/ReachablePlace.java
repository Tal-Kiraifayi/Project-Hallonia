package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * The nearest standing place a body can walk to from where it is. The standing places themselves are
 * {@link StandingPlace}'s rule.
 */
public final class ReachablePlace {
    private ReachablePlace() {
    }

    /**
     * The nearest standing place, by {@link StandingPlace#nearest}'s order, that a body standing at {@code at} can
     * get to in one straight walk: no more than a jump above its feet or a safe drop below them ({@link Steps}), with
     * nothing in the way of its body between ({@link Terrain#hasRoomFrom}, at the higher of the two floors). For a body
     * whose middle is where it cannot stand and that has nowhere it remembers standing (issue 10 in the body test
     * plan).
     * Hallonia's own: without the last test the nearest can be on the far side of the fence it is pressed against.
     *
     * @platform.paper standing-reach: BlockTerrain's sweep from the body's own place, over Block#getCollisionShape.
     *     Tested headless.
     * @platform.neoforge standing-reach: LevelTerrain's sweep from the body's own place, over
     *     BlockState.getCollisionShape(level, pos). Not tested headless.
     */
    public static Optional<Cell> nearestItCanGetTo(Terrain terrain, Position at) {
        return StandingPlace.firstAmong(terrain, NearbyCells.around(at.cell()), (place, floor) -> {
            double rise = floor - at.y();
            return rise <= Steps.JUMP_HEIGHT && -rise <= Steps.SAFE_DROP
                    && terrain.hasRoomFrom(at.x(), at.z(), place, Math.max(at.y(), floor));
        });
    }
}
