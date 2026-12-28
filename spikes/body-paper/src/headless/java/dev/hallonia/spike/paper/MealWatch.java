package dev.hallonia.spike.paper;

import org.bukkit.entity.Mannequin;

/**
 * Reads a companion's meal as the game counts it: a meal is under way while the companion holds the piece and its
 * body uses the item. Paper ends a meal by the wall clock (1650 ms for bread) when the server falls behind, so a
 * check that sees a meal under way in one tick and acts in the next can find it eaten. A check acts in the call that
 * sees the meal under way, and when it still fails, {@link #detail} says what the game said and for how long.
 */
final class MealWatch {
    private long seenAtNanos = -1;
    private boolean underWayAtTheLastLook;

    /**
     * True while the companion holds the piece and its body uses the item. The first look that sees it after one that
     * did not is taken as the meal's start, so a second meal is timed anew.
     */
    boolean underWay(DemoCompanion companion) {
        boolean underWay = companion.mealInHand() != null && inUse(companion);
        if (underWay && !underWayAtTheLastLook) {
            seenAtNanos = System.nanoTime();
        }
        underWayAtTheLastLook = underWay;
        return underWay;
    }

    /** For a failing check: what the body says of the item, and the time since the last meal was seen to begin. */
    String detail(DemoCompanion companion) {
        String since = seenAtNanos < 0 ? "no meal seen to begin"
                : (System.nanoTime() - seenAtNanos) / 1_000_000 + " ms since the meal was seen to begin";
        return "item in use " + inUse(companion) + ", " + since;
    }

    private static boolean inUse(DemoCompanion companion) {
        Mannequin body = companion.body();
        return body != null && body.hasActiveItem();
    }
}
