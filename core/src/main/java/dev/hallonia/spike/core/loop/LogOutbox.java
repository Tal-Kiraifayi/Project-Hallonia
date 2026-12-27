package dev.hallonia.spike.core.loop;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Where the loop's decision-log lines wait between being made, with the loop's lock held, and being written, with it
 * let go (TD-17). Lines are {@link #gather staged} as made and {@link #publish published} as the lock is let go, in the
 * order the lock gave them, and {@link #write} hands them to
 * the log in that order, one thread at a time, whichever thread makes them: a thread that finds another writing leaves
 * its lines to that one, which does not stop until none is left. So a log that is slow holds up only the thread
 * writing, never the lock and never the others' answers. A line the log cannot take is lost, never silently: one
 * warning for each run of failures, and one when a line is written again. {@link #flush} is for the moment a thread
 * must not leave its lines to another: it waits, for a limit, until none is left.
 */
final class LogOutbox {
    /** Lines made by the holder of the loop's lock, not yet published; touched only with that lock held. */
    private final List<LogLine> staged = new ArrayList<>();
    private final Queue<LogLine> gathered = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean writing = new AtomicBoolean();
    private final Object idle = new Object();
    private final Consumer<LogLine> log;
    private final Consumer<String> warn;
    /** Only the thread that is writing reads or changes this; the {@link #writing} flag passes it on. */
    private boolean failing;

    LogOutbox(Consumer<LogLine> log, Consumer<String> warn) {
        this.log = log;
        this.warn = warn;
    }

    /**
     * Takes a line made with the loop's lock held. It is staged: it joins the lines to be written only at {@link
     * #publish}, which the lock does as it is let go, still holding it, so that the lines are published in the order
     * the lock gave them and no writer takes a line before the call that made it has let go.
     */
    void gather(LogLine line) {
        staged.add(line);
    }

    /** True if the lock holder has lines made and not yet published. Call with the lock held. */
    boolean hasStaged() {
        return !staged.isEmpty();
    }

    /**
     * Publishes the lines the lock holder staged, in the order made. Call with the lock held, as it is let go for good.
     *
     * @return true if there were lines: the caller that made them is then the one to {@link #write}
     */
    boolean publish() {
        if (staged.isEmpty()) {
            return false;
        }
        gathered.addAll(staged);
        staged.clear();
        return true;
    }

    boolean hasLines() {
        return !gathered.isEmpty();
    }

    /** Writes every line gathered, oldest first, unless another thread is writing already, which then writes them. */
    void write() {
        while (hasLines() && writing.compareAndSet(false, true)) {
            try {
                for (LogLine line = gathered.poll(); line != null; line = gathered.poll()) {
                    writeOne(line);
                }
            } finally {
                writing.set(false);
                synchronized (idle) {
                    idle.notifyAll();
                }
            }
        }
    }

    /**
     * Returns when no line is gathered and none is being written, or when the limit, counted on the clock, has run out,
     * with one warning that says how many lines are left. This thread writes what it can; it waits only for another
     * thread's write.
     */
    void flush(LoopClock clock, Duration limit) {
        long deadline = clock.nanos() + limit.toNanos();
        while (true) {
            write();
            synchronized (idle) {
                if (!writing.get() && !hasLines()) {
                    return;
                }
                long left = deadline - clock.nanos();
                if (left <= 0L) {
                    say("the decision log did not finish in " + limit.toMillis() + " ms; " + gathered.size()
                            + " lines are still waiting to be written");
                    return;
                }
                long millis = Math.max(1L, (clock.waitSlice(left) + 999_999L) / 1_000_000L);
                try {
                    idle.wait(millis);
                } catch (InterruptedException stopping) {
                    Thread.currentThread().interrupt();
                    say("the decision log was not waited for; " + gathered.size() + " lines are still waiting");
                    return;
                }
            }
        }
    }

    private void writeOne(LogLine line) {
        try {
            log.accept(line);
            if (failing) {
                failing = false;
                say("decision-log lines are being written again");
            }
        } catch (RuntimeException failed) {
            if (!failing) {
                failing = true;
                say("a decision-log line could not be written and is lost: " + failed);
            }
        }
    }

    private void say(String warning) {
        try {
            warn.accept(warning);
        } catch (RuntimeException ignored) {
            // A warning that cannot be given has nowhere else to go.
        }
    }
}
