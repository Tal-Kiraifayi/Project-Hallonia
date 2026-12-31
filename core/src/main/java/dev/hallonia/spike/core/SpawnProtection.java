package dev.hallonia.spike.core;

/**
 * The game's own protection of the ground round the world's spawn: a square of block columns, its edge included and
 * the height not asked. The rule is the game's {@code DedicatedServer#isUnderSpawnProtection}, read in 26.3; the game
 * asks it before it raises any event, so no listener hears of a refusal. A radius of 0 or less protects nothing.
 *
 * @param spawnX the spawn's block column
 * @param spawnZ the spawn's block column
 * @param radius how many columns from the spawn's own are protected, in each of the four directions
 */
public record SpawnProtection(int spawnX, int spawnZ, int radius) {
    /** Whether this column lies in the protected square. Whom it is protected from is {@link #refuses}. */
    public boolean covers(int x, int z) {
        return radius > 0 && Math.max(Math.abs(x - spawnX), Math.abs(z - spawnZ)) <= radius;
    }

    /**
     * Whether the game refuses this column to a player: it is protected, the server has an operator, and the player is
     * none. On a server without operators nobody is refused.
     */
    public boolean refuses(int x, int z, boolean serverHasOperators, boolean playerIsOperator) {
        return covers(x, z) && serverHasOperators && !playerIsOperator;
    }
}
