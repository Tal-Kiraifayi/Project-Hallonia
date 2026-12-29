package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.FullPackLineRule;
import java.time.InstantSource;

/**
 * What its owner hears after a full pack has ended gathering wood or crops: one of the owner's lines, as the next chat
 * line after the errand's own stop line, in the same tick, with the companion's name and a colon in front (the owner,
 * 2026-12-07; the Epic 0 design's decision 34 and the loop contract's W4, section 11). Which line is
 * {@link FullPackLineRule}'s answer; the line is no part of the errand's reason or tally.
 *
 * <p>A companion holds one for its owner's visit ({@code DemoCompanion}), in memory only: the count ends with it, when
 * the owner leaves or the server stops (Proposed in the design: logging out and in, or a restart, starts the 30 minutes
 * again). Since the count is the companion's, {@code /companion fresh}, which makes a new companion, starts them again
 * too: a design detail, to be recorded in the loop contract's W4. The wall clock is read here and nowhere else, through
 * the clock it is given.
 */
public final class FullPackNotice {
    private final FullPackLineRule rule = new FullPackLineRule();
    /** The name of the companion whose pack it is, in front of the owner's line. */
    private final String name;
    private final Owner owner;
    private final InstantSource clock;

    public FullPackNotice(String name, Owner owner, InstantSource clock) {
        this.name = name;
        this.owner = owner;
        this.clock = clock;
    }

    /** A full pack has just ended an errand, and its stop line has been told: the owner's line follows it. */
    public void tell() {
        owner.tell(name + ": " + rule.recordEnding(clock.instant()).words());
    }
}
