package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Turns for the search for a way, across all companions: how many may start one on a tick of the server. The owner's
 * ruling, 2026-12-27: "I think you need to do a middle-of-the-road solution here. If it's a small group, say 5 or
 * less, they all at once should go. But when you get above 5, then you can do a sort of round-robin procking where 1
 * and then 2 and then 3 and then 4 and then 5 across all 5 groups in that instant."
 *
 * <p>Read as: {@link #MOST_AT_ONCE} or fewer asking on a tick all start on it. With more, the waiting ones are dealt
 * into five groups in the order they first asked, and the groups take turns: each tick starts one search from each
 * group that has one. That is a first-in first-out queue that lets five through a tick (admission control,
 * {@code docs/search-cost-design.md}, section 6), so it is kept as one queue. Nobody is passed over: the queue is
 * served in the order of asking, and a body that asks later stands behind those already waiting.
 *
 * <p>A body asks on every tick it wants to search ({@link #take}), and its place is kept while it does. A place not
 * asked for on the tick before lapses, so a body that left or no longer needs its search holds up the others for one
 * tick at most ({@link #leave} frees it at once); it is taken off the list when the next body asks. Only the server's
 * tick counts, never a world's time, as for {@link SearchTurns}. Asked on the server thread only.
 */
public final class WayTurns {
    /** The ruling's five: searches that start on one tick, and the groups the waiting ones are dealt into. */
    public static final int MOST_AT_ONCE = 5;

    private final IntSupplier serverTick;
    private final int mostAtOnce;
    /** Waiting bodies, in the order they first asked. Compared by identity. */
    private final List<Place> queue = new ArrayList<>();
    private int tick = Integer.MIN_VALUE;
    private int startedOnTick;

    private static final class Place {
        private final Object body;
        private int lastAsked;

        Place(Object body, int lastAsked) {
            this.body = body;
            this.lastAsked = lastAsked;
        }
    }

    /** {@code serverTick} answers with the number of the server's tick now. */
    public WayTurns(IntSupplier serverTick) {
        this(serverTick, MOST_AT_ONCE);
    }

    private WayTurns(IntSupplier serverTick, int mostAtOnce) {
        this.serverTick = serverTick;
        this.mostAtOnce = mostAtOnce;
    }

    /** No limit: every body starts when it asks. For a body that has no other to share a server with. */
    public static WayTurns unlimited() {
        return new WayTurns(() -> 0, Integer.MAX_VALUE);
    }

    /**
     * True, and the turn is spent, if this body may start a search on this tick; false, and its place in the queue
     * is kept, if not. Asking again on the same tick, or on the next, keeps the one place. One that was let in and asks
     * again on the same tick has no place, so it takes a new one at the end, or a turn if one is left: what holds is
     * that no more than {@link #MOST_AT_ONCE} turns are taken on a tick, whoever asks.
     */
    public boolean take(Object body) {
        int now = serverTick.getAsInt();
        if (now != tick) {
            tick = now;
            startedOnTick = 0;
        }
        queue.removeIf(place -> place.lastAsked != now && place.lastAsked != now - 1);
        int position = positionOf(body);
        if (position < 0) {
            queue.add(new Place(body, now));
            position = queue.size() - 1;
        } else {
            queue.get(position).lastAsked = now;
        }
        if (position >= mostAtOnce - startedOnTick) {
            return false;
        }
        queue.remove(position);
        startedOnTick++;
        return true;
    }

    /** This body no longer needs its search, or its body or order changed: its place is freed at once. */
    public void leave(Object body) {
        queue.removeIf(place -> place.body == body);
    }

    /** How many bodies hold a place in the queue, for the checks. */
    public int waiting() {
        return queue.size();
    }

    private int positionOf(Object body) {
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).body == body) {
                return i;
            }
        }
        return -1;
    }
}
