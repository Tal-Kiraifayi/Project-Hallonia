package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.LogText;

/**
 * Every server-log line of the AI loop, each built in one place from its values (NeoForge postponed features, rule 4,
 * applied to the log as well as to the owner's lines). Tools and checks read these lines, so their form is fixed here.
 *
 * <p>Text that comes from outside (a settings file, an exception's message) is made safe here, by the core's one
 * cleaning ({@link LogText}): control characters, a new line among them, become spaces, and it is cut to a limit, so
 * that no line can be forged or flooded.
 */
public final class LoopLines {
    private static final String PREFIX = "HALLONIA|ai-loop|";
    /** Hallonia's own limits: a key or value from the settings file, and a failure's cause. */
    static final int LONGEST_FROM_THE_FILE = LogText.LONGEST_FROM_A_FILE;
    static final int LONGEST_CAUSE = 200;

    private LoopLines() {
    }

    /** A setting with a wrong type or out of its range: its default is used instead (S0.2.1, criterion 7). */
    public static String settingNotAccepted(String key, String given, String accepted, String usedInstead) {
        return PREFIX + "setting|" + safe(key, LONGEST_FROM_THE_FILE) + "|" + safe(given, LONGEST_FROM_THE_FILE)
                + " is not accepted (" + accepted + "); using " + usedInstead;
    }

    /** A key under {@code ai-loop} that no setting has. Epic 0 design, S0.2.1, criterion 7: ignored, and named once at start-up. */
    public static String unknownSetting(String key) {
        return PREFIX + "setting|" + safe(key, LONGEST_FROM_THE_FILE) + "|unknown key, ignored";
    }

    /** {@code ai-loop} is set, but not to a mapping of settings: every default is used. */
    public static String sectionNotAMapping(String section, String given) {
        return settingNotAccepted(section, given, "a mapping of settings", "every default");
    }

    /**
     * {@code ai-loop.enabled} is false: nothing of the loop runs. Owner, 2026-12-06 ("EP yes"). Since the owner
     * decision of 2026-12-29 (relayed) a normal start says it too when the setting is missing, and how to switch the
     * port on.
     */
    public static String off(int port) {
        return PREFIX + "off|ai-loop.enabled is false; port " + port + " not opened."
                + " To switch it on, put \"enabled: true\" under \"ai-loop:\" in the plugin's config.yml";
    }

    public static String listening(int port) {
        return PREFIX + "listening|" + LoopAddress.HOST + ":" + port;
    }

    /** The endpoint could not start; the game runs on without the loop. Owner's ruling, 2026-12-06. */
    public static String notStarted(int port, String reason) {
        return PREFIX + "not started|port " + port + ": " + safe(reason, LONGEST_CAUSE);
    }

    /** A call the endpoint could not answer: the AI was answered with an internal error. */
    public static String callFailed(String what, String cause) {
        return PREFIX + "call failed|" + safe(what, LONGEST_FROM_THE_FILE) + ": " + safe(cause, LONGEST_CAUSE);
    }

    /**
     * A decision-log line that could not be written whole: it is not in the file (loop contract, section 5; the Epic 0
     * design, S0.2.5: a line is whole in the file or absent), and this says so, once for each such line.
     */
    public static String decisionLogLineNotWritten(String kind, String file, String cause) {
        return PREFIX + "decision log|" + safe(kind, LONGEST_FROM_THE_FILE) + " line not written to " + file + ": "
                + safe(cause, LONGEST_CAUSE);
    }

    /**
     * A day file, or the folder, that the keeping of the decision log could not read or delete: it is left as it is.
     */
    public static String decisionLogNotKept(String what, String cause) {
        return PREFIX + "decision log|" + safe(what, LONGEST_FROM_THE_FILE) + " left as it is: "
                + safe(cause, LONGEST_CAUSE);
    }

    /**
     * Day files of the decision log older than {@code ai-loop.log-days} days, deleted as the loop started (section 5).
     */
    public static String decisionLogFilesDeleted(int count, int logDays) {
        return PREFIX + "decision log|" + count + " day file(s) older than " + logDays + " days deleted";
    }

    /** Control characters become spaces, and the text is cut to {@code longest} characters. */
    static String safe(String text, int longest) {
        return LogText.safe(text, longest);
    }
}
