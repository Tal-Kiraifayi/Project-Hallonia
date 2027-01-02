package dev.hallonia.spike.core;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The companion's settings, read once when the plugin starts from the {@code companion} section of its settings file,
 * the way the AI loop's are read from theirs. Three: from the Epic 0 design's decision 38, how long after their
 * owner leaves the place a companion stood is still used when the owner joins again ({@link JoinRule}); and how long a
 * companion waits, with what it carries, for its owner's second login to take over ({@link CompanionSession});
 * and what their Book of Life shows.
 *
 * @param keptPlaceMinutes whole minutes from 0 to 1440; 0: a kept place is never used. Refused outside that range
 *     when made, not only when read.
 * @param secondLoginWaitSeconds whole seconds from 0 to 600; 0: the rule is off, a leave for a second login is an
 *     ordinary leave. Refused outside that range when made, not only when read.
 * @param bookShowsPlacesAndWords false: the book shows no place and nothing its owner typed; the log keeps both (the
 *     owner, 2027-01-01: "A settings switch turns places and words off.")
 */
public record CompanionSettings(int keptPlaceMinutes, int secondLoginWaitSeconds, boolean bookShowsPlacesAndWords) {
    /** The section of the settings file, and the key under it (the key's name Proposed, decision 38). */
    public static final String SECTION = "companion";
    static final String KEPT_PLACE_MINUTES = "kept-place-minutes";
    static final String SECOND_LOGIN_WAIT_SECONDS = "second-login-wait-seconds";
    static final String BOOK_SHOWS_PLACES_AND_WORDS = "book-shows-places-and-words";
    private static final Set<String> KEYS =
            Set.of(KEPT_PLACE_MINUTES, SECOND_LOGIN_WAIT_SECONDS, BOOK_SHOWS_PLACES_AND_WORDS);
    /** Hallonia's own, Proposed with decision 38: a day. */
    static final int MOST_MINUTES = 1440;
    /** Hallonia's own: ten minutes. */
    static final int MOST_SECONDS = 600;
    /** The owner, 2026-12-17, at the wait's choice on the card of that day: "120 seconds". */
    private static final int DEFAULT_WAIT_SECONDS = 120;
    /** The owner, 2026-12-08, of the default put to them as 30 minutes: "For number 1, I'm okay with 30 minutes." */
    public static final CompanionSettings DEFAULTS = new CompanionSettings(30, DEFAULT_WAIT_SECONDS);
    private static final String LINE = "HALLONIA|demo|setting|" + SECTION;
    private static final String ACCEPTED = "a whole number from 0 to " + MOST_MINUTES + "; 0 never uses a kept place";
    private static final String WAIT_ACCEPTED = "a whole number from 0 to " + MOST_SECONDS + "; 0 turns the rule off";

    /** The kept-place minutes given, the second login's wait at its default. */
    public CompanionSettings(int keptPlaceMinutes) {
        this(keptPlaceMinutes, DEFAULT_WAIT_SECONDS);
    }

    /** As above, with the second login's wait given too. */
    public CompanionSettings(int keptPlaceMinutes, int secondLoginWaitSeconds) {
        this(keptPlaceMinutes, secondLoginWaitSeconds, true);
    }

    public CompanionSettings {
        if (keptPlaceMinutes < 0 || keptPlaceMinutes > MOST_MINUTES) {
            throw new IllegalArgumentException("kept-place-minutes must be from 0 to " + MOST_MINUTES + ", not "
                    + keptPlaceMinutes);
        }
        if (secondLoginWaitSeconds < 0 || secondLoginWaitSeconds > MOST_SECONDS) {
            throw new IllegalArgumentException("second-login-wait-seconds must be from 0 to " + MOST_SECONDS + ", not "
                    + secondLoginWaitSeconds);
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
                .filter(key -> !KEYS.contains(key))
                .forEach(key -> log.accept(LINE + "." + LogText.safe(key, LogText.LONGEST_FROM_A_FILE)
                        + "|unknown key, ignored"));
        return new CompanionSettings(
                wholeNumber(mapping, KEPT_PLACE_MINUTES, MOST_MINUTES, ACCEPTED, DEFAULTS.keptPlaceMinutes, log),
                wholeNumber(mapping, SECOND_LOGIN_WAIT_SECONDS, MOST_SECONDS, WAIT_ACCEPTED,
                        DEFAULTS.secondLoginWaitSeconds, log),
                trueOrFalse(mapping, BOOK_SHOWS_PLACES_AND_WORDS, DEFAULTS.bookShowsPlacesAndWords, log));
    }

    private static boolean trueOrFalse(Map<?, ?> mapping, String key, boolean byDefault, Consumer<String> log) {
        Object given = mapping.get(key);
        if (given != null && !(given instanceof Boolean)) {
            log.accept(LINE + "." + key + "|" + shown(given) + " is not accepted (true or false); using " + byDefault);
        }
        return given instanceof Boolean yesOrNo ? yesOrNo : byDefault;
    }

    /** One key's value: the default, with one line, if it is present and not accepted; each key on its own. */
    private static int wholeNumber(Map<?, ?> mapping, String key, int most, String accepted, int byDefault,
                                   Consumer<String> log) {
        Object given = mapping.get(key);
        if (given == null) {
            return byDefault;
        }
        if (WholeNumbers.isInRange(given, 0, most)) {
            return ((Number) given).intValue();
        }
        log.accept(LINE + "." + key + "|" + shown(given) + " is not accepted (" + accepted + "); using " + byDefault);
        return byDefault;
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

    /** How long a companion waits for its owner's second login: zero is the rule off. */
    public Duration secondLoginWait() {
        return Duration.ofSeconds(secondLoginWaitSeconds);
    }
}
