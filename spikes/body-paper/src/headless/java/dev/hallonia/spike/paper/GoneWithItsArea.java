package dev.hallonia.spike.paper;

import org.bukkit.entity.Entity;

/**
 * The watch a check keeps for a body gone with its area. Each tick, before the companion's tick, a check asks
 * {@link #look}: on the first tick after the area is let go ({@link #letGo}) on which the body is no longer valid, the
 * watch reads whether the area is full then, so that the body is known to have gone because the area unloaded, does
 * what the check asked (moves its owner, notes a place) and keeps the tick. A later {@link #letGo} starts the watch
 * again for the next departure; what the last one kept is kept until then.
 */
final class GoneWithItsArea {
    private final HeldArea area;
    private int letGoAt = -1;
    private int seenAt = -1;
    private boolean fullWhenGone;

    GoneWithItsArea(HeldArea area) {
        this.area = area;
    }

    /** Lets the area go on this tick and watches for the body to go with it, again if it was watching before. */
    void letGo(int tick) {
        area.letGo();
        letGoAt = tick;
        seenAt = -1;
    }

    /** As {@link #look(int, Entity, Runnable)}, with nothing to do on the tick the body is seen gone. */
    void look(int tick, Entity body) {
        look(tick, body, () -> { });
    }

    /**
     * Call every tick before the companion's: on the first tick after the area is let go on which the body, if there
     * is one, is not valid, reads whether the area is full, runs {@code act}, then keeps the tick. If {@code act}
     * throws, the tick is not kept.
     */
    void look(int tick, Entity body, Runnable act) {
        if (letGoAt >= 0 && seenAt < 0 && tick > letGoAt && body != null && !body.isValid()) {
            fullWhenGone = area.isFull();
            act.run();
            seenAt = tick;
        }
    }

    /** True once the body has been seen gone since the area was let go. */
    boolean seen() {
        return seenAt >= 0;
    }

    /** The tick the body was first seen gone since the area was let go; -1 until then. */
    int seenAt() {
        return seenAt;
    }

    /** Whether the area was full on that tick: a body gone because the area unloaded was not. */
    boolean fullWhenGone() {
        return fullWhenGone;
    }
}
