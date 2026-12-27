package dev.hallonia.spike.core.loop;

import java.util.concurrent.locks.ReentrantLock;

/**
 * A lock that runs one action each time its holder lets it go for good (the hold count reaches zero), after it is
 * released: the loop writes the decision-log lines gathered under it there (TD-17). Waiting on a condition of it lets
 * go of it inside the condition, not through here.
 */
@SuppressWarnings("serial")
final class LetGoLock extends ReentrantLock {
    private final transient Runnable afterLetGo;

    LetGoLock(Runnable afterLetGo) {
        this.afterLetGo = afterLetGo;
    }

    @Override
    public void unlock() {
        super.unlock();
        if (!isHeldByCurrentThread()) {
            afterLetGo.run();
        }
    }
}
