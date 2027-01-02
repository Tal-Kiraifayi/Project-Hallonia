package dev.hallonia.spike.core;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Executor;

/**
 * Work for another thread, done one piece at a time in the order asked, so that many askers cost no more at once than
 * one. Used from one thread only, home; no thread waits for its turn.
 */
public final class OneAtATime {
    private final Executor away;
    private final Executor home;
    private final Queue<Runnable> inLine = new ArrayDeque<>();
    private boolean underWay;

    /**
     * @param away runs a piece of work off the home thread
     * @param home runs the step to the next piece on the home thread
     */
    public OneAtATime(Executor away, Executor home) {
        this.away = away;
        this.home = home;
    }

    /** Begun now, or once all asked for before it is over, whether or not that threw. */
    public void run(Runnable work) {
        inLine.add(work);
        beginNext();
    }

    private void beginNext() {
        if (underWay || inLine.isEmpty()) {
            return;
        }
        underWay = true;
        Runnable work = inLine.remove();
        away.execute(() -> {
            try {
                work.run();
            } finally {
                home.execute(() -> {
                    underWay = false;
                    beginNext();
                });
            }
        });
    }
}
