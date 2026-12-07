package dev.hallonia.spike.core.loop;

/**
 * Every server-log line of the AI loop, each built in one place from its values (NeoForge postponed features, rule 4,
 * applied to the log as well as to the owner's lines). Tools and checks read these lines, so their form is fixed here.
 *
 * <p>Text that comes from outside (a settings file, an exception's message) is made safe here: control characters,
 * a new line among them, become spaces, and it is cut to a limit, so that no line can be forged or flooded (review F7).
 */
public final class LoopLines {
    private static final String PREFIX = "SPIKE|ai-loop|";
    /** Hallonia's own limits: a key or value from the settings file, and a failure's cause. */
    static final int LONGEST_FROM_THE_FILE = 64;
    static final int LONGEST_CAUSE = 200;

    private LoopLines() {
    }

    /** A setting with a wrong type or out of its range: its default is used instead (S0.2.1, criterion 7). */
    public static String settingNotAccepted(String key, String given, String accepted, String usedInstead) {
        return PREFIX + "setting|" + safe(key, LONGEST_FROM_THE_FILE) + "|" + safe(given, LONGEST_FROM_THE_FILE)
                + " is not accepted (" + accepted + "); using " + usedInstead;
    }

    /** A key under {@code ai-loop} that no setting has. TPM ruling, 2026-12-06: ignored, and named once at start-up. */
    public static String unknownSetting(String key) {
        return PREFIX + "setting|" + safe(key, LONGEST_FROM_THE_FILE) + "|unknown key, ignored";
    }

    /** {@code ai-loop} is set, but not to a mapping of settings (review F6): every default is used. */
    public static String sectionNotAMapping(String section, String given) {
        return settingNotAccepted(section, given, "a mapping of settings", "every default");
    }

    /** {@code ai-loop.enabled} is false: nothing of the loop runs. Owner, 2026-12-06 ("EP yes"). */
    public static String off(int port) {
        return PREFIX + "off|ai-loop.enabled is false; port " + port + " not opened";
    }

    public static String listening(int port) {
        return PREFIX + "listening|" + LoopAddress.HOST + ":" + port;
    }

    /** The endpoint could not start; the game runs on without the loop. Owner's ruling, 2026-12-06. */
    public static String notStarted(int port, String reason) {
        return PREFIX + "not started|port " + port + ": " + safe(reason, LONGEST_CAUSE);
    }

    /** A call the endpoint could not answer: the AI was answered with an internal error (review F4). */
    public static String callFailed(String what, String cause) {
        return PREFIX + "call failed|" + safe(what, LONGEST_FROM_THE_FILE) + ": " + safe(cause, LONGEST_CAUSE);
    }

    /** Control characters become spaces, and the text is cut to {@code longest} characters. */
    static String safe(String text, int longest) {
        StringBuilder kept = new StringBuilder(Math.min(text.length(), longest));
        text.codePoints().limit(longest).forEach(point ->
                kept.appendCodePoint(Character.isISOControl(point) ? ' ' : point));
        return kept.toString();
    }
}
