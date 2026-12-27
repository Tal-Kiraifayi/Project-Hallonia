package dev.hallonia.spike.core.loop;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Where the loop's decision-log lines wait between being made, with the loop's lock held, and being written, with it
 * let go (TD-17). Lines are {@link #gather gathered} in the order the lock gave them, and {@link #write} hands them to
 * the log in that order, one thread at a time, whichever thread makes them: a thread that finds another writing leaves
 * its lines to that one, which does not stop until none is left. So a log that is slow holds up only the thread
 * writing, never the lock and never the others' answers, and a log that fails loses that one line and nothing else.
 */
final class LogOutbox {
    private final Queue<LogLine> gathered = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean writing = new AtomicBoolean();
    private final Consumer<LogLine> log;

    LogOutbox(Consumer<LogLine> log) {
        this.log = log;
    }

    /** Takes a line to be written after the lock is let go; call with the lock held, so the lines keep its order. */
    void gather(LogLine line) {
        gathered.add(line);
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
            }
        }
    }

    private void writeOne(LogLine line) {
        try {
            log.accept(line);
        } catch (RuntimeException failed) {
            // A line the log cannot take is lost; what the line records has happened, and the answer stands.
        }
    }
}
