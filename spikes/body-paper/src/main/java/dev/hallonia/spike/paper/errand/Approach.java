package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.WalkAllowance;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Workplaces;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;

/**
 * Walking up to a block a companion works at, and staying in reach of it. Asked every tick, so a companion
 * that a fight has pulled away walks back before it carries on.
 */
public final class Approach {
    public enum State {
        /** On its way. */
        WALKING,
        /** In reach, standing still and facing the block. */
        THERE,
        /** The block is no longer what it was: someone broke or replaced it. */
        GONE,
        /** It has walked for too long without arriving: something is in the way. */
        NO_WAY
    }

    /** How near the middle of the block it stands to work: well inside a player's reach of 4.5 blocks. */
    public static final double WORK_DISTANCE = 2.0;
    private static final double STOP_DISTANCE = 1.5;
    private static final double WORK_HEIGHT = 2.5;
    /**
     * Eight blocks take about 40 ticks at a walk, so this is a generous allowance for a detour or a jump.
     * {@link WalkToSpot} allows the same. Counted by {@link WalkAllowance}.
     */
    public static final int MOST_WALKING_TICKS = 200;

    private final Block block;
    private final Material type;
    private final WalkAllowance allowance = new WalkAllowance(MOST_WALKING_TICKS);

    /** The block is handed by {@link Workplaces#nearest}, which takes only a block whose column is loaded. */
    public Approach(Block block) {
        this.block = block;
        this.type = block.getType();
    }

    public Block block() {
        return block;
    }

    /**
     * A block whose column is no longer loaded is gone, as a block someone broke is, and is not read
     * ({@link LoadedColumn}).
     */
    public State tick(Worker worker) {
        if (!LoadedColumn.isLoaded(block) || block.getType() != type) {
            worker.steering().stop();
            return State.GONE;
        }
        Location middle = Workplaces.middleOf(block);
        if (isInReach(worker.body().getLocation(), middle)) {
            allowance.restart();
            worker.steering().closeIn(middle, WORK_DISTANCE);
            return State.THERE;
        }
        allowance.count(worker.body().getTicksLived());
        if (allowance.isSpent() || !worker.steering().closeIn(middle, STOP_DISTANCE)) {
            worker.steering().stop();
            return State.NO_WAY;
        }
        return State.WALKING;
    }

    private static boolean isInReach(Location body, Location middle) {
        return FollowSteering.horizontalDistance(body, middle) <= WORK_DISTANCE
                && Math.abs(body.getY() - middle.getY()) <= WORK_HEIGHT;
    }
}
