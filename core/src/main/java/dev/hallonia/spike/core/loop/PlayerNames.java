package dev.hallonia.spike.core.loop;

/** What the game accepts as a player's name, and how it matches one name against another. */
public final class PlayerNames {
    public static final int LONGEST = 16;
    private static final char LOWEST_CODE = 33;
    private static final char HIGHEST_CODE = 126;

    private PlayerNames() {
    }

    /**
     * 1 to 16 characters, each a printable ASCII character other than a space (codes 33 to 126). The game's own rule is
     * {@code StringUtil.isValidPlayerName} (26.3 jar, read with javap 2026-12-06): at most 16 characters, none at or below
     * 32 nor at or above 127. It lets an empty name through; here empty means "no owner named" (Epic 0 design, S0.2.1, settings table).
     */
    public static boolean isValid(String name) {
        if (name.isEmpty() || name.length() > LONGEST) {
            return false;
        }
        return name.chars().allMatch(code -> code >= LOWEST_CODE && code <= HIGHEST_CODE);
    }

    /** Case is ignored, as the game's {@code PlayerList.getPlayerByName} ignores it (Epic 0 design, S0.2.1, settings table). */
    public static boolean same(String one, String other) {
        return one.equalsIgnoreCase(other);
    }
}
