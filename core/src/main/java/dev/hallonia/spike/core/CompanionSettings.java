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
 * @param keptPlaceMinutes whole minutes from 0 to 1440; 0: a kept place is never used. Refused outside that range
 *     when made, not only when read.
 */
public record CompanionSettings(int keptPlaceMinutes) {
    /** The section of the settings file, and the key under it (the key's name Proposed, decision 38). */
    public static final String SECTION = "companion";
    static final String KEPT_PLACE_MINUTES = "kept-place-minutes";
    /** Hallonia's own, Proposed with decision 38: a day. */
    static final int MOST_MINUTES = 1440;
    /** The owner, 2026-12-08, of the default put to them as 30 minutes: "For number 1, I'm okay with 30 minutes." */
    public static final CompanionSettings DEFAULTS = new CompanionSettings(30);
    private static final String LINE = "SPIKE|demo|setting|" + SECTION;
    private static final String ACCEPTED = "a whole number from 0 to " + MOST_MINUTES + "; 0 never uses a kept place";

    public CompanionSettings {
        if (keptPlaceMinutes < 0 || keptPlaceMinutes > MOST_MINUTES) {
            throw new IllegalArgumentException("kept-place-minutes must be from 0 to " + MOST_MINUTES + ", not "
                    + keptPlaceMinutes);
        }
    }

    /**
     * Reads the settings from whatever the settings file holds under {@code companion}. Decision 38, as ruled for its
     * build on 2026-12-08: a missing value gives the default and says nothing (no section, the key not in it, or the
     * key given no value); a section set to something that is no mapping gives every default and one line; a value
     * present but not a whole number in range gives the default and one line; each unknown key is ignored with one
     * line, the way the loop's reader does. As the loop's settings are read, a number with a fraction, a text or a list
     * is not a whole number, even if it reads as one ({@link WholeNumbers}). A text is named as a text, never shown,
     * and a key's name is cleaned as the loop cleans text from the file ({@link LogText}), so nothing in the file can
     * write into the log.
     */
    public static CompanionSettings readSection(Object section, Consumer<String> log) {
        if (section == null) {
            return DEFAULTS;
        }
        if (!(section instanceof Map<?, ?> mapping)) {
            log.accept(LINE + "|" + shown(section) + " is not accepted (a mapping of settings); using every default");
            return DEFAULTS;
        }
        mapping.keySet().stream()
                .map(String::valueOf)
                .filter(key -> !KEPT_PLACE_MINUTES.equals(key))
                .forEach(key -> log.accept(LINE + "." + LogText.safe(key, LogText.LONGEST_FROM_A_FILE)
                        + "|unknown key, ignored"));
        Object given = mapping.get(KEPT_PLACE_MINUTES);
        if (given == null) {
            return DEFAULTS;
        }
        if (WholeNumbers.isInRange(given, 0, MOST_MINUTES)) {
            return new CompanionSettings(((Number) given).intValue());
        }
        log.accept(LINE + "." + KEPT_PLACE_MINUTES + "|" + shown(given) + " is not accepted (" + ACCEPTED + "); using "
                + DEFAULTS.keptPlaceMinutes);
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
