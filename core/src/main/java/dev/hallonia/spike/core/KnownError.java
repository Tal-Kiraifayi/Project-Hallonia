package dev.hallonia.spike.core;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The one table of the known errors that keep a companion from starting, joining or coming back, and of a saved pack
 * that can't be read as it joins. From a row come the operator's log line ({@link #line}), what the AI app is told
 * ({@link #code} and {@link #action}; loop contract, section 1, "Why there is no companion") and the owner's sentence
 * ({@link #ownerLine}), so that a known error is understood with no stack trace. What no row names is {@link #UNKNOWN},
 * with its fingerprint and, once, its stack trace.
 *
 * <p>A code is a word that is never used again for another error, also after its row is gone. Not in the table: a
 * companion that waits by a rule of the game and comes by itself, as with no ground to stand on, a monster near or an
 * area that is not loaded.
 */
public enum KnownError {
    EARLIER_BUILD("earlier-build", "starting the plugin",
            "an earlier test build is installed beside this plugin and would handle the same players",
            "remove the file named in the line before this one and start the server again", "", null),
    START_MODE("start-mode", "starting the plugin",
            "the start flag has a value that names no way to start",
            "set the flag as the line before this one says and start the server again", "", null),
    BODY_REFUSED("body-refused", "making the body",
            "a plugin or a mod refused it",
            "allow mannequins there; the companion then comes by itself", "HAL-DEF-34", JoinLines::bodyRefused),
    EARLIER_BODY("earlier-body", "joining",
            "the body of this owner's earlier companion is not out of the world yet",
            "wait, it is tried again each second; if it lasts, restart the server", "HAL-DEF-23", JoinLines::onItsWay),
    NEWER_FORMAT(Reading.Cause.NEWER_FORMAT.code(), "reading the saved pack",
            "a newer version of the server saved it, so the companion came with an empty pack",
            "do not go back to an older version; the old pack is not brought back", "LIM-18",
            name -> JoinLines.cannotReadWhatTheyCarry(name, Reading.Cause.NEWER_FORMAT)),
    NOT_OUR_SHAPE(Reading.Cause.NOT_OUR_SHAPE.code(), "reading the saved pack",
            "it is not in a form this version knows, so the companion came with an empty pack",
            "report it with the line before this one; the old pack is not brought back", "LIM-18",
            name -> JoinLines.cannotReadWhatTheyCarry(name, Reading.Cause.NOT_OUR_SHAPE)),
    /** Any other throw. Its log line names where and what ({@link #unknownLine}). */
    UNKNOWN("unknown", "anywhere",
            "no row of the table names it",
            "the owner leaves and joins again; if it comes back, start the server again and report it with its"
                    + " stack trace", "", JoinLines::couldNotJoin);

    private static final String LINE_START = "HALLONIA|error|";

    private final String code;
    private final String where;
    private final String cause;
    private final String action;
    private final String knownIssue;
    private final UnaryOperator<String> ownerLine;

    /**
     * @param knownIssue the id of its row in docs/known-issues.md; empty if it has none
     * @param ownerLine the owner's sentence, from the companion's name; null if no player can be told
     */
    KnownError(String code, String where, String cause, String action, String knownIssue,
               UnaryOperator<String> ownerLine) {
        this.code = code;
        this.where = where;
        this.cause = cause;
        this.action = action;
        this.knownIssue = knownIssue;
        this.ownerLine = ownerLine;
    }

    /** The row of a saved pack that can't be read, by its cause. */
    public static KnownError of(Reading.Cause cause) {
        return switch (cause) {
            case NEWER_FORMAT -> NEWER_FORMAT;
            case NOT_OUR_SHAPE -> NOT_OUR_SHAPE;
        };
    }

    public String code() {
        return code;
    }

    /** What to do about it, for the operator and the AI app alike. */
    public String action() {
        return action;
    }

    public Optional<String> knownIssue() {
        return knownIssue.isEmpty() ? Optional.empty() : Optional.of(knownIssue);
    }

    /** What the owner of the companion of this name is told; empty if nobody can be told, as no companion starts. */
    public Optional<String> ownerLine(String name) {
        return Optional.ofNullable(ownerLine).map(line -> line.apply(name));
    }

    /** The operator's log line, whole: "HALLONIA|error|code|where|cause|do: action". No stack trace goes with it. */
    public String line() {
        return line(where, cause);
    }

    /**
     * The line of a throw no row names, its cause being its fingerprint ({@link ThrownCauses#fingerprint}): never its
     * message, which may name a player. Whoever logs this logs the stack trace once.
     */
    public static String unknownLine(String where, Throwable threw) {
        return UNKNOWN.line(where, ThrownCauses.fingerprint(threw));
    }

    /** The line of a throw at this place: its row's if it has one, else an unknown error's. */
    static String lineOf(String where, RuntimeException threw) {
        return threw instanceof EarlierBodyStands
                ? EARLIER_BODY.line(where, EARLIER_BODY.cause)
                : unknownLine(where, threw);
    }

    private String line(String arose, String why) {
        return LINE_START + code + "|" + arose + "|" + why + "|do: " + action;
    }

    /** This log line with its prefix before it, unless it is an error's: that is whole, and the same wherever it arose. */
    public static String withPrefix(String prefix, String line) {
        return isLine(line) ? line : prefix + line;
    }

    /** The error whose log line this is; empty for any other line. */
    public static Optional<KnownError> ofLine(String line) {
        return Arrays.stream(values()).filter(error -> line.startsWith(LINE_START + error.code + "|")).findFirst();
    }

    /** True for an error's line. A log that has levels gives it a warning's ({@link LevelledLog}). */
    public static boolean isLine(String line) {
        return line.startsWith(LINE_START);
    }
}
