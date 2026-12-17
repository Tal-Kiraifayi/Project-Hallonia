package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.entity.Mannequin;

/**
 * Counts the mannequins on a {@link HeldArea}'s floor only once the floor's chunk is full again after the check held
 * it. The game's entity lookup passes over a chunk below full (Paper's Moonrise EntityLookup#getEntities skips entity
 * slices whose status is not FULL or above), so a count taken before would find nothing whether a body is there or not. From the tick the area is held again, each tick asks whether the chunk is full and keeps the
 * first tick it is; a check that wants its count waits for that, up to {@link #FULL_WITHIN} ticks, and fails after.
 */
final class FloorCount {
    /** A cap, not a wait: a check counts on the first tick the floor is full, and fails only if it never is. */
    static final int FULL_WITHIN = 100;
    private final HeldArea area;
    private int heldAt = -1;
    private int fullAt = -1;

    FloorCount(HeldArea area) {
        this.area = area;
    }

    /** Holds the area again on this tick, and asks from now on whether its chunk is full. */
    void holdAgain(int tick) {
        area.hold();
        heldAt = tick;
        fullAt = -1;
        watch(tick);
    }

    /** Call every tick: notes the first tick the floor's chunk is full since it was held again. */
    void watch(int tick) {
        if (heldAt >= 0 && fullAt < 0 && area.isFull()) {
            fullAt = tick;
        }
    }

    /** True once the check has held the area again. */
    boolean wasHeldAgain() {
        return heldAt >= 0;
    }

    /** True once the floor's chunk has been full since it was held again: a count now reads what is on it. */
    boolean isFull() {
        return fullAt >= 0;
    }

    /** The first tick the floor's chunk was full since it was held again; -1 until then. */
    int fullAt() {
        return fullAt;
    }

    /** True if the floor's chunk is still not full {@link #FULL_WITHIN} ticks after it was held again. */
    boolean gaveUp(int tick) {
        return heldAt >= 0 && fullAt < 0 && tick > heldAt + FULL_WITHIN;
    }

    /** Every mannequin on the floor now. Only meaningful once {@link #isFull}. */
    List<Mannequin> mannequins() {
        return ScriptedCompanionCheck.mannequinsNear(area.place());
    }

    /** For a check's detail: the tick the area was held again and the tick its chunk was full. */
    String detail() {
        return fullAt >= 0 ? Checks.fmt("held again at tick %d, full at tick %d", heldAt, fullAt)
                : Checks.fmt("held again at tick %d, not full within %d ticks", heldAt, FULL_WITHIN);
    }
}
