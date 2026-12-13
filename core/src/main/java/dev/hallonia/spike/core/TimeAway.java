package dev.hallonia.spike.core;

/**
 * A companion's time away with its area, with no game class: asked each of its ticks whether its body is gone with its
 * chunk, it answers whether its owner is told {@link DeathLines#tooFarAway} on this tick. The owner, 2026-12-07: the
 * line is told only once the companion has been gone with its area for 10 seconds; if it is back sooner, nothing is
 * said (the loop contract, W3). The 10 seconds are counted in the companion's own ticks from the tick it finds its body
 * gone, as its return after dying is counted; once for each time away, and a time away that ends starts the count
 * over (Proposed).
 */
public final class TimeAway {
    /** 10 seconds of game ticks, at 20 a second. */
    public static final int TOO_FAR_AWAY_TICKS = 200;

    /** Ticks since the tick it found its body gone, up to 200, where the count stops; -1 while its body is there. */
    private int ticksGone = -1;

    /**
     * One of its ticks: whether its body is gone with its chunk now. True on the one tick of this time away on which its
     * owner is told it is too far away: the 200th tick after the tick it found its body gone.
     */
    public boolean tick(boolean gone) {
        if (!gone) {
            ticksGone = -1;
            return false;
        }
        if (ticksGone >= TOO_FAR_AWAY_TICKS) {
            return false;
        }
        ticksGone++;
        return ticksGone == TOO_FAR_AWAY_TICKS;
    }
}
