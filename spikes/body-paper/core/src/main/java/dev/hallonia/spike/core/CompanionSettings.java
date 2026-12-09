package dev.hallonia.spike.core;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The companion's settings, read once when the plugin starts from the {@code companion} section of its settings file,
 * the way the AI loop's are read from theirs. One so far, from the Epic 0 design's decision 38: how long after their
 * owner leaves the place a companion stood is still used when the owner joins again ({@link JoinRule}).
 *
 * @param keptPlaceMinutes whole minutes from 0 to 1440; 0: a kept place is never used
 */
public record CompanionSettings(int keptPlaceMinutes) {
    /** The section of the settings file, and the key under it (the key's name Proposed, decision 38). */
    public static final String SECTION = "companion";
    static final String KEPT_PLACE_MINUTES = "kept-place-minutes";
    /** The owner, 2026-12-08, of the default put to them as 30 minutes: "For number 1, I'm okay with 30 minutes." */
    public static final CompanionSettings DEFAULTS = new CompanionSettings(30);
    /** Hallonia's own, Proposed with decision 38: a day. */
    static final int MOST_MINUTES = 1440;
    private static final String LINE = "SPIKE|demo|setting|" + SECTION + "." + KEPT_PLACE_MINUTES + "|";
    private static final String ACCEPTED = "a whole number from 0 to " + MOST_MINUTES + "; 0 never uses a kept place";

    /**
     * Reads the settings from whatever the settings file holds under {@code companion}. A value that is missing, not a
     * whole number or out of range gives the default and one line to {@code log} (decision 38): nothing there, a
     * section that is no mapping, the key not in it or given no value are each missing. As the loop's settings are
     * read, a number with a fraction, a text or a list is not a whole number, even if it reads as one; a text is named
     * as a text, never shown, so nothing in the file can write into the log.
     */
    public static CompanionSettings readSection(Object section, Consumer<String> log) {
        if (!(section instanceof Map<?, ?> mapping)) {
            log.accept(LINE + "missing" + (section == null ? "" : " (" + SECTION + " is not a mapping)") + "; using "
                    + DEFAULTS.keptPlaceMinutes);
            return DEFAULTS;
        }
        Object given = mapping.get(KEPT_PLACE_MINUTES);
        if (given == null) {
            log.accept(LINE + "missing; using " + DEFAULTS.keptPlaceMinutes);
            return DEFAULTS;
        }
        boolean whole = given instanceof Integer || given instanceof Long || given instanceof Short
                || given instanceof Byte;
        if (whole && ((Number) given).longValue() >= 0 && ((Number) given).longValue() <= MOST_MINUTES) {
            return new CompanionSettings(((Number) given).intValue());
        }
        log.accept(LINE + shown(given) + " is not accepted (" + ACCEPTED + "); using " + DEFAULTS.keptPlaceMinutes);
        return DEFAULTS;
    }

    /** A value as the line shows it: a whole number or true or false as it is, anything else by what it is. */
    private static String shown(Object given) {
        if (given instanceof Number number) {
            return given instanceof Double || given instanceof Float ? "a number with a fraction"
                    : String.valueOf(number);
        }
        if (given instanceof Boolean yesOrNo) {
            return String.valueOf(yesOrNo);
        }
        if (given instanceof List<?>) {
            return "a list";
        }
        if (given instanceof Map<?, ?>) {
            return "a mapping";
        }
        return "a text";
    }

    /** How long after their owner leaves a kept place stops being used. */
    public Duration keptPlaceExpiry() {
        return Duration.ofMinutes(keptPlaceMinutes);
    }
}
