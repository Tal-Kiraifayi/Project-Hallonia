package dev.hallonia.spike.core.loop;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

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

    /**
     * The work's result, or empty if the main thread did not finish it within the limit: it would not take the work (the
     * plugin disabled), the work was cancelled, the limit ran out, or this thread was interrupted.
     */
    <T> Optional<T> run(Callable<T> work) {
        Future<T> result;
        try {
            result = game.onMainThread(work);
        } catch (RuntimeException refused) {
            return Optional.empty();
        }
        try {
            return Optional.of(result.get(limit.toNanos(), TimeUnit.NANOSECONDS));
        } catch (TimeoutException late) {
            result.cancel(false);
            return Optional.empty();
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            result.cancel(false);
            return Optional.empty();
        } catch (CancellationException cancelled) {
            return Optional.empty();
        } catch (ExecutionException failed) {
            throw failedOnTheMainThread(failed);
        }
    }

    /**
     * As {@link #run}, for work that changes the game: empty means it was not done and never will be. All this needs from
     * the platform is a future for the work handed to its main thread; cancelling that future may not stop work already
     * begun (a Java future only cancels work not yet started), so the work and the limit race for one flag: the main thread does the work only if it takes the
     * flag first, and once the limit has run out this thread takes it, or, if the work has begun, waits for its end and
     * reports what it did. So {@code server_busy} always means nothing was applied (contract, section 6).
     */
    <T> Optional<T> runUnlessLate(Callable<T> work) {
        AtomicBoolean taken = new AtomicBoolean();
        Future<Optional<T>> result;
        try {
            result = game.onMainThread(() -> taken.compareAndSet(false, true) ? Optional.of(work.call()) : Optional.empty());
        } catch (RuntimeException refused) {
            return Optional.empty();
        }
        try {
            return result.get(limit.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException late) {
            return calledOffOrEnded(taken, result);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            return calledOffOrEnded(taken, result);
        } catch (CancellationException cancelled) {
            return Optional.empty();
        } catch (ExecutionException failed) {
            throw failedOnTheMainThread(failed);
        }
    }

    /** The work's own failure, named in the message too, so the one line the listener logs for the call says why. */
    private static IllegalStateException failedOnTheMainThread(ExecutionException failed) {
        return new IllegalStateException("the main server thread failed the loop's work: " + failed.getCause(),
                failed.getCause());
    }

    /** Past the limit: the flag taken here calls the work off; taken already, the work has begun and is waited for. */
    private static <T> Optional<T> calledOffOrEnded(AtomicBoolean taken, Future<Optional<T>> result) {
        if (taken.compareAndSet(false, true)) {
            result.cancel(false);
            return Optional.empty();
        }
        return endOfBegunWork(result);
    }

    /**
     * The work had begun when the limit ran out, so it is waited for to its end, with no limit: it is short, and runs on
     * the main thread already. An interrupt meanwhile (the listener stopping with the server) is kept for the caller.
     */
    private static <T> Optional<T> endOfBegunWork(Future<Optional<T>> result) {
        boolean interrupted = Thread.interrupted();
        try {
            while (true) {
                try {
                    return result.get();
                } catch (InterruptedException again) {
                    interrupted = true;
                }
            }
        } catch (CancellationException | ExecutionException ended) {
            throw new IllegalStateException("the main server thread did not finish the loop's work", ended);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
