package dev.hallonia.spike.core;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Which of the owner's {@link FullPackLines} a full-pack ending tells. The owner, 2026-12-07: "This verbose should be 1x
 * every 30 mins. Each issue after will simply say, \"Aren't you gonna get that?\"" (the Epic 0 design's decision 34 and
 * the loop contract's W4, section 11). The first ending tells the long line; an ending 30 minutes or more after the long
 * line was last told tells it again, and the 30 minutes count from there; any ending before that tells the short line,
 * which does not move the count. Proposed in the design: the time is wall-clock time, given by the caller.
 *
 * <p>One rule holds one count. Whoever holds it decides how long the count lasts: the demo keeps one with a companion's
 * state for its owner's visit, in memory only, so that leaving and joining again, or a restart, starts it again.
 */
public final class FullPackLineRule {
    /** How long after the long line the short line is told instead: 30 minutes (the owner's "1x every 30 mins"). */
    public static final Duration LONG_LINE_INTERVAL = Duration.ofMinutes(30);

    /** When the long line was last told; null before the first ending. */
    private Instant longLineToldAt;

    /**
     * Records that a full pack has ended an errand at this time, and returns the line to tell. Telling the long line starts
     * the 30 minutes again. Recording and answering are one step on purpose, so that no caller can ask without counting.
     * Two endings at the same instant tell the long line once and then the short line, on purpose: they are two endings.
     * An ending timed before the last long line, as after the clock is set back, tells the short line and leaves the count
     * where it is, on purpose: a clock set back neither repeats the long line nor moves the count back.
     */
    public FullPackLines recordEnding(Instant endedAt) {
        Objects.requireNonNull(endedAt, "endedAt");
        if (longLineToldAt != null && endedAt.isBefore(longLineToldAt.plus(LONG_LINE_INTERVAL))) {
            return FullPackLines.SHORT;
        }
        longLineToldAt = endedAt;
        return FullPackLines.LONG;
    }
}
