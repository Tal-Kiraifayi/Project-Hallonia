package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Runs one tick each for a number of things, so that one that throws does not stop the others. Trouble is
 * reported when it starts and not again on every tick it lasts; a thing that ticks cleanly again and then
 * throws once more is reported once more.
 *
 * <p>No game types, so it can move into the core as it is.
 *
 * @param <K> what tells the ticked things apart
 */
public final class TickGuard<K> {
    private final Set<K> inTrouble = new HashSet<>();
    private final BiConsumer<K, RuntimeException> report;

    public TickGuard(BiConsumer<K, RuntimeException> report) {
        this.report = report;
    }

    public void tick(K key, Runnable tick) {
        try {
            tick.run();
            inTrouble.remove(key);
        } catch (RuntimeException trouble) {
            if (inTrouble.add(key)) {
                report.accept(key, trouble);
            }
        }
    }

    /** Call when a thing is gone for good, so that its key is not remembered. */
    public void forget(K key) {
        inTrouble.remove(key);
    }
}
