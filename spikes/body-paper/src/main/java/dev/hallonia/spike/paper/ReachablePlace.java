package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.NearbyCells;
import dev.hallonia.spike.core.StandingPlace;
import dev.hallonia.spike.core.Steps;
import java.util.Optional;
import org.bukkit.Location;

/**
 * The nearest standing place a body can walk to from where it is: what walking still needs on the Paper side, until
 * walking moves into the core. The standing places themselves are the core's rule ({@link StandingPlace}).
 */
final class ReachablePlace {
    private ReachablePlace() {
    }

    /**
     * The nearest standing place, by {@link StandingPlace#nearest}'s order, that a body standing at {@code at} can get to
     * in one straight walk: no more than a jump above its feet or a safe drop below them ({@link Steps}), with nothing in
     * the way of its body between ({@link BlockTerrain#hasRoomFrom}, at the higher of the two floors). For a body whose
     * middle is where it cannot stand and that has nowhere it remembers standing (issue 10 in the body test plan).
     * Hallonia's own: without the last test the nearest can be on the far side of the fence it is pressed against.
     *
     * @platform.paper standing-reach: BlockTerrain's sweep from the body's own place, over Block#getCollisionShape.
     *     Tested headless.
     * @platform.neoforge standing-reach: The same sweep over BlockState.getCollisionShape(level, pos). Not built.
     */
    static Optional<Cell> nearestItCanGetTo(Location at) {
        BlockTerrain terrain = new BlockTerrain(at.getWorld());
        Cell cell = new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        return StandingPlace.firstAmong(terrain, NearbyCells.around(cell), (place, floor) -> {
            double rise = floor - at.getY();
            return rise <= Steps.JUMP_HEIGHT && -rise <= Steps.SAFE_DROP
                    && terrain.hasRoomFrom(at.getX(), at.getZ(), place, Math.max(at.getY(), floor));
        });
    }
}
