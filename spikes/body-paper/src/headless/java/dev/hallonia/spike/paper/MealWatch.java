package dev.hallonia.spike.paper;

import org.bukkit.entity.Mannequin;

/**
 * Reads a companion's meal as the game counts it: a meal is under way while the companion holds the piece and its
 * body uses the item. Paper ends a meal by the wall clock (1650 ms for bread) when the server falls behind, so a
 * check that sees a meal under way in one tick and acts in the next can find it eaten. A check acts in the call that
 * sees the meal under way, and when it still fails, {@link #detail} says what the game said and for how long.
 *
 * <p>The look that sees a meal begin also switches the wall-clock rule off for that one use of the item: the rule
 * asks that the body's {@code eatStartTime} is not -1 (LivingEntity#updateUsingItem in the Paper 26.3 jar, read with
 * javap), so with the field at -1 the body ends its meal by the game's own count of ticks only. A server that stood still between
 * the start of the meal and the look (a paused machine, a possible cause of run 123; a staged pause of 1.7 s is enough to cause it) would otherwise have the body's next tick end the
 * meal, after the check had acted and before the game had handled what the check asked for. A new use of the item
 * sets the start time again, so only this meal is affected.
 */
final class MealWatch {
    private long seenAtNanos = -1;

    /** True while the companion holds the piece and its body uses the item. */
    boolean underWay(DemoCompanion companion) {
        return companion.mealInHand() != null && inUse(companion);
    }

    /** The same, for the look a check waits with: the look that sees the meal is taken as its start. */
    boolean seenToBegin(DemoCompanion companion) {
        boolean underWay = underWay(companion);
        if (underWay) {
            seenAtNanos = System.nanoTime();
            if (companion.body() != null) {
                RealPlayer.withNoWallClockOnTheMeal(companion.body());
            }
        }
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
