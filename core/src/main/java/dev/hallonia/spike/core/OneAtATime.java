package dev.hallonia.spike.core;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/**
 * Work for another thread, done one piece at a time in the order asked, so that many askers cost no more at once than
 * one. What nobody wants any more when its turn comes is dropped, and {@link #MOST_IN_LINE} wait at most. Used from one
 * thread only, home; no thread waits for its turn.
 */
public final class OneAtATime {
    /** So many wait at most behind the one under way (Proposed, LIM-37), so that nobody's turn is far off. */
    public static final int MOST_IN_LINE = 8;

    private final Executor away;
    private final Executor home;
    private final Queue<Piece> inLine = new ArrayDeque<>();
    private boolean underWay;

    private record Piece(BooleanSupplier isWanted, Runnable work, Runnable dropped) {
    }

    /**
     * @param away runs a piece of work off the home thread
     * @param home runs the step to the next piece on the home thread
     */
    public OneAtATime(Executor away, Executor home) {
        this.away = away;
        this.home = home;
    }

    /**
     * Begun now, or once all asked for before it is over, whether or not that threw. False, and nothing of it kept, if
     * {@link #MOST_IN_LINE} wait already.
     *
     * @param isWanted asked on the home thread when its turn comes; if it is not, {@code dropped} runs there instead
     */
    public boolean run(BooleanSupplier isWanted, Runnable work, Runnable dropped) {
        if (inLine.size() >= MOST_IN_LINE) {
            return false;
        }
        inLine.add(new Piece(isWanted, work, dropped));
        beginNext();
        return true;
    }

    private void beginNext() {
        while (!underWay && !inLine.isEmpty()) {
            Piece next = inLine.remove();
            if (next.isWanted().getAsBoolean()) {
                begin(next.work());
            } else {
                next.dropped().run();
            }
        }
    }

    private void begin(Runnable work) {
        underWay = true;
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
