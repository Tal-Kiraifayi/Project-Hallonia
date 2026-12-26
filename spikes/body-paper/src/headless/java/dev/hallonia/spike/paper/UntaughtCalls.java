package dev.hallonia.spike.paper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Bukkit;

/**
 * Writes down each call that a {@link StandInPlayer} was not taught: in which check, which method, and how often. The
 * run lists them at its end, and {@link SpikeRun} gives each check that made one an error. The stand-in itself does not
 * throw, as the plugin catches what its handlers throw and the throw could go unseen. Any thread may call it.
 */
final class UntaughtCalls {
    private static final String PREFIX = "SPIKE-UNTAUGHT|";
    /** For a call from another thread, or on the main thread while the runner starts or ticks no check. */
    static final String OUTSIDE = "outside a check's tick";

    private static final Map<String, AtomicLong> COUNTS = new ConcurrentHashMap<>();
    private static volatile String runningCheck = OUTSIDE;

    private UntaughtCalls() {
    }

    /** The runner is about to start or tick this check. */
    static void enter(String checkId) {
        runningCheck = checkId;
    }

    /** The runner is done with that check for this tick. */
    static void leave() {
        runningCheck = OUTSIDE;
    }

    static void record(Method method) {
        String check = Bukkit.isPrimaryThread() ? runningCheck : OUTSIDE;
        String call = method.getDeclaringClass().getSimpleName() + "." + method.getName();
        COUNTS.computeIfAbsent(check + "|" + call, key -> new AtomicLong()).incrementAndGet();
    }

    /** The distinct calls recorded for this check, or {@link #OUTSIDE} one, sorted. */
    static List<String> of(String checkId) {
        String start = checkId + "|";
        return COUNTS.keySet().stream().filter(key -> key.startsWith(start)).map(key -> key.substring(start.length()))
                .sorted().toList();
    }

    /** One line for each distinct call, sorted, then the number of them, also when it is 0. */
    static List<String> report() {
        List<String> lines = new ArrayList<>();
        new TreeMap<>(COUNTS).forEach((call, count) -> lines.add(PREFIX + call + "|" + count));
        lines.add(PREFIX + "total|" + lines.size());
        return lines;
    }
}
