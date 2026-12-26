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
 * Writes down each call that a {@link StandInPlayer} was not taught, for the run to list at its end: in which check,
 * which method, and how often. It only records; what the stand-in answers does not change. Any thread may call it.
 */
final class UntaughtCalls {
    private static final String PREFIX = "SPIKE-UNTAUGHT|";
    /** For a call from another thread, or on the main thread while the runner starts or ticks no check. */
    private static final String OUTSIDE = "outside a check's tick";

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

    /** One line for each distinct call, sorted, then the number of them, also when it is 0. */
    static List<String> report() {
        List<String> lines = new ArrayList<>();
        new TreeMap<>(COUNTS).forEach((call, count) -> lines.add(PREFIX + call + "|" + count));
        lines.add(PREFIX + "total|" + lines.size());
        return lines;
    }
}
