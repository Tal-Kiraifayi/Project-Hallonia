package dev.hallonia.spike.core;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The companions, by key, whose owner left for a second login and has not come back or lost them yet (#270): what the
 * session's listener is told ({@link SessionListener#waits}, {@link SessionListener#isBack}) and the AI loop's thread
 * reads. Safe to call from any thread. A companion's end clears its wait.
 */
public final class WaitingCompanions {
    private final Set<String> waiting = ConcurrentHashMap.newKeySet();

    public void waits(String key) {
        waiting.add(key);
    }

    public void isBack(String key) {
        waiting.remove(key);
    }

    /** The companion has ended: nothing of it is remembered. */
    public void ended(String key) {
        waiting.remove(key);
    }

    public boolean isWaiting(String key) {
        return waiting.contains(key);
    }
}
