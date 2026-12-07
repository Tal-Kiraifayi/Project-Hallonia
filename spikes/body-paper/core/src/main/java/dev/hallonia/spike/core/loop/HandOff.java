package dev.hallonia.spike.core.loop;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Work handed to the main server thread, waited for at most a limit (loop contract, section 6: 2 seconds). Past it the
 * work is called off if it has not begun, so nothing is applied, and the caller answers {@code server_busy}.
 */
final class HandOff {
    /** Contract, section 6. */
    static final Duration LIMIT = Duration.ofSeconds(2);

    private final LoopGame game;
    private final Duration limit;

    HandOff(LoopGame game, Duration limit) {
        this.game = game;
        this.limit = limit;
    }

    /** The work's result, or empty if the main thread did not finish it within the limit. */
    <T> Optional<T> run(Callable<T> work) {
        Future<T> result = game.onMainThread(work);
        try {
            return Optional.of(result.get(limit.toNanos(), TimeUnit.NANOSECONDS));
        } catch (TimeoutException late) {
            result.cancel(false);
            return Optional.empty();
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            result.cancel(false);
            return Optional.empty();
        } catch (ExecutionException failed) {
            throw new IllegalStateException("the main server thread failed the loop's work", failed.getCause());
        }
    }
}
