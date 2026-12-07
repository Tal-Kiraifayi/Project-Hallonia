package dev.hallonia.spike.core.loop;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

/**
 * The one interface through which the loop's core reaches the game (Epic 0 design, "What the one interface carries";
 * NeoForge postponed features, rule 2). It speaks only the loop contract's terms. S0.2.1 gives it what waiting needs;
 * later stories add to it. The game, for its part, tells the core when a companion is made or ends by calling
 * {@link Loop#companionMade} and {@link Loop#companionEnded}.
 */
public interface LoopGame {
    /**
     * The keys of the candidate companions now (contract, section 1): those whose owners are online, and of those only
     * the named owner's when the {@code owner} setting names one. Called from the listener's threads, so it must not
     * touch the game.
     */
    List<String> candidates();

    /**
     * A snapshot of this companion now, or empty if the game no longer knows it (it ended meanwhile). Call only on the
     * main server thread (G-08).
     */
    Optional<Snapshot> snapshot(String companionKey);

    /** Hands work to the main server thread (G-08); the future holds its result. */
    <T> Future<T> onMainThread(Callable<T> work);

    /** The server's time, in UTC, to the millisecond. */
    Instant now();
}
