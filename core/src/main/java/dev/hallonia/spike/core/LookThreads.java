package dev.hallonia.spike.core;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The threads that read players' files beside the server's thread ({@link MarkLook}): one pool for all players and all
 * their logins, so that files nobody can read hold no more than {@link #THREADS} threads and {@link #WAITING} tasks,
 * however often their players log in. A task runs once, or is refused with a throw and never runs: a look that is
 * refused is a try without its mark, and the next one comes after its wait.
 */
public final class LookThreads implements Executor {
    /** Estimate: one login's file that hangs leaves a thread for the others. */
    static final int THREADS = 2;
    /** Estimate: more players than freeze at once. */
    static final int WAITING = 64;
    private static final int IDLE_SECONDS = 10;

    private final ThreadPoolExecutor pool;

    /** No thread is started before the first task. */
    public LookThreads() {
        pool = new ThreadPoolExecutor(THREADS, THREADS, IDLE_SECONDS, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(WAITING), LookThreads::thread, new ThreadPoolExecutor.AbortPolicy());
        pool.allowCoreThreadTimeOut(true);
    }

    /** A daemon: one that hangs in a read does not keep the server's process from ending. */
    private static Thread thread(Runnable work) {
        Thread thread = new Thread(work, "hallonia-mark-look");
        thread.setDaemon(true);
        return thread;
    }

    /** @throws java.util.concurrent.RejectedExecutionException if all is taken, or after {@link #end} */
    @Override
    public void execute(Runnable task) {
        pool.execute(task);
    }

    /**
     * Takes no more tasks, and waits for none; each login's looks are stopped before. No thread is interrupted: the
     * interrupt would close the file it reads from the caller's thread, and that waits for the read to end (read in the
     * JDK's FileChannelImpl#implCloseChannel, 25.0.5).
     */
    public void end() {
        pool.shutdown();
    }
}
