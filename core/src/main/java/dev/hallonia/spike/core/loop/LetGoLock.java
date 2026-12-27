package dev.hallonia.spike.core.loop;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

/**
 * A lock that runs two actions as its holder lets it go for good (the hold count reaches one): first, still holding it,
 * the {@code beforeRelease} action, which returns whether the holder made something to write; then, after the release,
 * the {@code afterRelease} action only if it did. The loop publishes the decision-log lines made under it and then
 * writes them there (TD-17): so only a call that made lines ever writes, and the lines are published in the order the
 * lock gave them. Waiting on a condition of it lets go of it inside the condition, not through here.
 */
@SuppressWarnings("serial")
final class LetGoLock extends ReentrantLock {
    private final transient BooleanSupplier beforeRelease;
    private final transient Runnable afterRelease;

    LetGoLock(BooleanSupplier beforeRelease, Runnable afterRelease) {
        this.beforeRelease = beforeRelease;
        this.afterRelease = afterRelease;
    }

    @Override
    public void unlock() {
        boolean made = getHoldCount() == 1 && beforeRelease.getAsBoolean();
        super.unlock();
        if (made) {
            afterRelease.run();
        }
    }
}
