package dev.hallonia.spike.core.loop;

/**
 * The longest length of each text field an event or a snapshot carries, and how a longer text is cut (loop contract,
 * section 2). Lengths are counted in Java characters, as the game's chat codec counts them.
 */
public final class TextCut {
    /** The game's chat line limit: {@code ServerboundChatPacket} takes 256 characters (26.3 jar; contract, section 2). */
    public static final int WORDS = 256;
    /** Game texts: {@code job.doing}, {@code job.progress}, {@code reason}, {@code tally}. */
    public static final int GAME_TEXT = 200;
    /** Names and codes: {@code errand}, {@code name}, item ids, entity types, {@code what}, a world's name. */
    public static final int NAME = 64;
    private static final String ELLIPSIS = "...";

    private TextCut() {
    }

    /** A person's text, cut at the limit; the caller marks it {@code cut}. */
    public static String person(String text, int limit) {
        return text.length() <= limit ? text : withoutSplitPair(text, limit);
    }

    /** A game text: longer than the limit, it ends in {@code ...} inside the limit. */
    public static String game(String text, int limit) {
        return text.length() <= limit ? text : withoutSplitPair(text, limit - ELLIPSIS.length()) + ELLIPSIS;
    }

    /**
     * The first {@code length} characters, one fewer if the last would be the first half of a character written as two
     * (a surrogate pair). Hallonia's own rule: half a character cannot be written as JSON text.
     */
    private static String withoutSplitPair(String text, int length) {
        int end = Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length;
        return text.substring(0, end);
    }
}
