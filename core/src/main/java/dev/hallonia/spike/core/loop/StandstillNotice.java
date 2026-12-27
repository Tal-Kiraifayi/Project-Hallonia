package dev.hallonia.spike.core.loop;

import java.util.Optional;

/**
 * When a companion says by itself that it stands still: once for each uninterrupted standstill, however long it is and
 * however often its reason ends and begins again between two asks.
 */
public final class StandstillNotice {
    private boolean told;

    /**
     * Asked at each tick.
     *
     * @param now why it stands still now; empty if it doesn't
     * @return the line to tell the owner now. It counts as told once it is returned, so one that can't be sent isn't
     *     tried again at each tick
     */
    public Optional<String> toTell(Optional<Standstill> now) {
        boolean begins = now.isPresent() && !told;
        told = now.isPresent();
        return begins ? now.map(Standstill::line) : Optional.empty();
    }
}
