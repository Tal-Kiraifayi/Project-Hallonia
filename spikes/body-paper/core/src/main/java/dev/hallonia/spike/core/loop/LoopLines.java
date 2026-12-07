package dev.hallonia.spike.core.loop;

/**
 * Every server-log line of the AI loop, each built in one place from its values (NeoForge postponed features, rule 4,
 * applied to the log as well as to the owner's lines). Tools and checks read these lines, so their form is fixed here.
 */
public final class LoopLines {
    private static final String PREFIX = "SPIKE|ai-loop|";

    private LoopLines() {
    }

    /** A setting with a wrong type or out of its range: its default is used instead (S0.2.1, criterion 7). */
    public static String settingNotAccepted(String key, String given, String accepted, String usedInstead) {
        return PREFIX + "setting|" + key + "|" + given + " is not accepted (" + accepted + "); using " + usedInstead;
    }

    /** A key under {@code ai-loop} that no setting has. TPM ruling, 2026-12-06: ignored, and named once at start-up. */
    public static String unknownSetting(String key) {
        return PREFIX + "setting|" + key + "|unknown key, ignored";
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
        return PREFIX + "not started|port " + port + ": " + reason;
    }
}
