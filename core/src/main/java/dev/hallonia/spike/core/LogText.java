package dev.hallonia.spike.core;

/**
 * Text that comes from outside (a settings file, an exception's message) made safe for the server's log, in one place
 * for the AI loop's lines and the companion's: control characters, a new line among them, become spaces, and the text
 * is cut to a limit, so that no line can be forged or flooded.
 */
public final class LogText {
    /** Hallonia's own limit for a key or a value from a settings file, in characters. */
    public static final int LONGEST_FROM_A_FILE = 64;

    private LogText() {
    }

    /** Control characters become spaces, and the text is cut to {@code longest} characters. */
    public static String safe(String text, int longest) {
        StringBuilder kept = new StringBuilder(Math.min(text.length(), longest));
        text.codePoints().limit(longest).forEach(point ->
                kept.appendCodePoint(Character.isISOControl(point) ? ' ' : point));
        return kept.toString();
    }
}
