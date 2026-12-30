package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Set;

/**
 * Which beds a companion still tries on one night, and when it looks again (owner, 2026-12-26: "It looks again every so
 * often and lies down once it's safe. It still guards for as long as there is danger."). Beds are tried in rounds. A
 * bed that failed is left out and the others are tried; after {@link #MOST_TRIED} the round is over, and it stands
 * guard. After {@link #LOOK_AGAIN_AFTER} ticks on guard a new round begins.
 *
 * <p>A bed that was taken, broken or had a monster near it, or on the way to which the companion got stuck, may be
 * tried again in the next round. One that a search found no way to, or that it was refused, because the move onto it was
 * or because its owner may not use it ({@link BedVerdict}), stays closed for the night: nothing says that has changed,
 * and trying it again would send the companion to and fro between that bed and its post. It does not count among the four of a later round, so beds with no way to them never keep it from one that is farther
 * and good.
 *
 * <p>The numbers are ours, not the owner's. While it stands guard a companion makes one regular scan of the beds' range
 * in 200 ticks. Once it has set off, each bed that fails can cost another scan, also on ticks in a row, up to
 * {@link #MOST_TRIED} beds a round. The server never makes more than one on a tick ({@link SearchTurns}).
 */
public final class NightBeds {
    /** Beds tried in one round, each by a walk or a search for a way. */
    public static final int MOST_TRIED = 4;
    /** Ticks on guard between two looks: 10 seconds. */
    public static final int LOOK_AGAIN_AFTER = 200;

    private final Set<Cell> failedThisRound = new HashSet<>();
    private final Set<Cell> closedForTheNight = new HashSet<>();

    /** True if the bed whose head is here may be tried now. */
    public boolean isOpen(Cell head) {
        return !failedThisRound.contains(head) && !closedForTheNight.contains(head);
    }

    /** It did not get to lie in this bed, for a reason that can pass: the next round may try it again. */
    public void failed(Cell head) {
        failedThisRound.add(head);
    }

    /** A search found no way to this bed, or it was refused: not tried again tonight. */
    public void closeForTheNight(Cell head) {
        failedThisRound.add(head);
        closedForTheNight.add(head);
    }

    /** True once a bed has failed in this round: it is out looking for another. */
    public boolean hasFailedOne() {
        return !failedThisRound.isEmpty();
    }

    public boolean isRoundOver() {
        return failedThisRound.size() >= MOST_TRIED;
    }

    public void newRound() {
        failedThisRound.clear();
    }

    /** The owner is up: the next night knows nothing of this one. */
    public void forget() {
        failedThisRound.clear();
        closedForTheNight.clear();
    }
}
