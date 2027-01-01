package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A log with a bound, for work that must never be a nuisance: at most {@code limit} lines in all, and a line for a
 * cause once until that cause is {@link #cleared}. At the limit one last line says that more are left out, and then it
 * is quiet. A sink that throws changes nothing here: the work it logs for goes on.
 */
public final class BoundedLog {
    private final Consumer<String> sink;
    private final int limit;
    private final Set<String> said = new HashSet<>();
    private int lines;

    public BoundedLog(Consumer<String> sink, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("a log of fewer than one line is no log");
        }
        this.sink = sink;
        this.limit = limit;
    }

    /** Says the line unless this cause has been said and not cleared, or the limit is reached. True if it was said. */
    public boolean once(String cause, String line) {
        if (!said.add(cause)) {
            return false;
        }
        return emit(line);
    }

    /** The cause is over: the next time it comes up it is said again. */
    public void cleared(String cause) {
        said.remove(cause);
    }

    /** How many lines were said, the last one about the limit included. */
    public int lines() {
        return lines;
    }

    private boolean emit(String line) {
        if (lines > limit) {
            return false;
        }
        lines++;
        String text = lines > limit ? "more lines of this log are left out" : line;
        try {
            sink.accept(text);
        } catch (RuntimeException sinkThrew) {
            // The work this logs for goes on.
        }
        return lines <= limit;
    }
}
