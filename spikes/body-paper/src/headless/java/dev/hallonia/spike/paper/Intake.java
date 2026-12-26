package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;

/**
 * Which arenas may be taken in hand now: in the order of the list, as many as there is room for. An arena is in hand
 * from the tick it is admitted until it is let go ({@link #released}). No game type: unit-tested alone (issue #411).
 */
final class Intake {
    private final int limit;
    private final int total;
    private int inHand;
    private int next;

    Intake(int limit, int total) {
        if (limit < 1) {
            throw new IllegalArgumentException("room for at least one arena, not " + limit);
        }
        this.limit = limit;
        this.total = total;
    }

    /** The indexes of the arenas to take in hand now; each is returned once. */
    List<Integer> admit() {
        List<Integer> admitted = new ArrayList<>();
        while (next < total && inHand < limit) {
            admitted.add(next++);
            inHand++;
        }
        return admitted;
    }

    /** One arena in hand was let go: room for the next. */
    void released() {
        if (inHand == 0) {
            throw new IllegalStateException("no arena is in hand to let go");
        }
        inHand--;
    }
}
