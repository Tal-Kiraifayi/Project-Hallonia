package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.WholeNumbers;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Turns the {@code ai-loop} section's values into {@link LoopSettings}, one key at a time, by the rules of S0.2.1. */
final class LoopSettingsReader {
    static final String ENABLED = "enabled";
    static final String PORT = "port";
    static final String WAIT_SECONDS = "wait-seconds";
    static final String NUDGE_MINUTES = "nudge-minutes";
    static final String GONE_AFTER_SECONDS = "gone-after-seconds";
    static final String LEAVE_AFTER_SECONDS = "leave-after-seconds";
    static final String CALLS_PER_LOOP = "calls-per-loop";
    static final String QUEUE_LENGTH = "queue-length";
    static final String LOG_DAYS = "log-days";
    static final String OWNER = "owner";
    private static final Set<String> KEYS =
            Set.of(ENABLED, PORT, WAIT_SECONDS, NUDGE_MINUTES, GONE_AFTER_SECONDS, LEAVE_AFTER_SECONDS,
                    CALLS_PER_LOOP, QUEUE_LENGTH, LOG_DAYS, OWNER);
    private static final String OWNER_ACCEPTED = "empty, or 1 to 16 printable ASCII characters with no space";
    private static final String EMPTY_SHOWN = "\"\"";

    private final Map<String, ?> section;
    private final Consumer<String> log;
    private final LoopSettings defaults;

    LoopSettingsReader(Map<String, ?> section, Consumer<String> log, LoopSettings defaults) {
        this.section = section;
        this.log = log;
        this.defaults = defaults;
    }

    LoopSettings read() {
        LoopSettings settings = new LoopSettings(
                yesOrNo(ENABLED, defaults.enabled()),
                wholeNumber(PORT, defaults.port(), 1024, 65535, ""),
                wholeNumber(WAIT_SECONDS, defaults.waitSeconds(), 5, 45, ""),
                wholeNumber(NUDGE_MINUTES, defaults.nudgeMinutes(), 1, 60, ""),
                wholeNumber(GONE_AFTER_SECONDS, defaults.goneAfterSeconds(), 60, 600, ""),
                wholeNumber(LEAVE_AFTER_SECONDS, defaults.leaveAfterSeconds(), 60, 600, ""),
                wholeNumber(CALLS_PER_LOOP, defaults.callsPerLoop(), 50, 10_000, ""),
                wholeNumber(QUEUE_LENGTH, defaults.queueLength(), 1, 256, ""),
                wholeNumber(LOG_DAYS, defaults.logDays(), 0, 365, "; 0 keeps every file"),
                ownerName(defaults.owner()));
        section.keySet().stream().filter(key -> !KEYS.contains(key)).forEach(key -> log.accept(LoopLines.unknownSetting(key)));
        return settings;
    }

    private boolean yesOrNo(String key, boolean byDefault) {
        Object given = section.get(key);
        if (given == null) {
            return byDefault;
        }
        if (given instanceof Boolean value) {
            return value;
        }
        refuse(key, shown(given), "true or false", String.valueOf(byDefault));
        return byDefault;
    }

    /**
     * A whole number in range, by the core's one rule ({@link WholeNumbers}). A number with a fraction, a text or a
     * list is of the wrong type, even if it reads as one.
     */
    private int wholeNumber(String key, int byDefault, int lowest, int highest, String note) {
        Object given = section.get(key);
        if (given == null) {
            return byDefault;
        }
        if (WholeNumbers.isInRange(given, lowest, highest)) {
            return ((Number) given).intValue();
        }
        refuse(key, shown(given), "a whole number from " + lowest + " to " + highest + note, String.valueOf(byDefault));
        return byDefault;
    }

    /** Epic 0 design, S0.2.1, settings table: the line shows no more than the first 16 characters of a refused name. */
    private String ownerName(String byDefault) {
        Object given = section.get(OWNER);
        if (given == null) {
            return byDefault;
        }
        if (given instanceof String name && (name.isEmpty() || PlayerNames.isValid(name))) {
            return name;
        }
        String shown = shown(given);
        refuse(OWNER, shown.substring(0, Math.min(shown.length(), PlayerNames.LONGEST)), OWNER_ACCEPTED, EMPTY_SHOWN);
        return byDefault;
    }

    /** A value as a line shows it: a nested mapping or list by what it is, not by its own text. */
    static String shown(Object given) {
        if (given instanceof Map<?, ?>) {
            return "a mapping";
        }
        if (given instanceof List<?>) {
            return "a list";
        }
        return String.valueOf(given);
    }

    private void refuse(String key, String given, String accepted, String usedInstead) {
        log.accept(LoopLines.settingNotAccepted(key, given, accepted, usedInstead.isEmpty() ? EMPTY_SHOWN : usedInstead));
    }
}
