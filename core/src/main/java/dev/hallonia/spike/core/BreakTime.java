package dev.hallonia.spike.core;

/**
 * How long a block takes to break: the game's rule for a player, as plain arithmetic with no game classes,
 * so it can move into the core as it is.
 *
 * <p>Read from the 26.1.2 source. Every tick of hitting adds {@code speed / hardness / 30} to the block's
 * damage, or {@code / 100} when the block drops nothing without its tool and the hand holds the wrong one
 * ({@code BlockBehaviour.getDestroyProgress}). {@code speed} is the held item's speed against that block,
 * a fifth of it with the head under water and a fifth again off the ground ({@code Player.getDestroySpeed}).
 * The block breaks on the tick the damage reaches 1, and the hand then rests 5 ticks before it starts on
 * the next block ({@code MultiPlayerGameMode.continueDestroyBlock} and its {@code destroyDelay}). A block
 * whose first tick of damage is 1 or more breaks at once, with no rest. The 26.3 game jar has the same
 * numbers (30, 100 and the 5-tick rest, checked with javap).
 *
 * <p>The damage is summed in single precision, as the game sums it. That is why a log by hand takes 61
 * ticks and not 60: sixty additions of 1/60 stop just short of 1.
 *
 * <p>Left out: the Haste and Mining Fatigue effects and the block-break-speed attribute, which a companion
 * does not have yet.
 */
public final class BreakTime {
    /** Ticks a hand rests after breaking a block that was not instant. */
    public static final int REST_AFTER_BLOCK = 5;
    private static final int RIGHT_TOOL_DIVISOR = 30;
    private static final int WRONG_TOOL_DIVISOR = 100;
    private static final float UNDER_WATER_FACTOR = 0.2F;
    private static final float OFF_GROUND_DIVISOR = 5.0F;

    private BreakTime() {
    }

    /**
     * The damage one tick of hitting does; the block breaks at 1.
     *
     * @param hardness the block's hardness; below 0 means it cannot be broken
     * @param toolSpeed the held item's speed against this block; 1 for a bare hand or the wrong tool
     * @param toolDropsIt false only when the block needs a tool to drop anything and this is not it
     */
    public static float damagePerTick(float hardness, float toolSpeed, boolean toolDropsIt, boolean headUnderWater, boolean onGround) {
        if (hardness < 0.0F) {
            return 0.0F;
        }
        float speed = toolSpeed;
        if (headUnderWater) {
            speed *= UNDER_WATER_FACTOR;
        }
        if (!onGround) {
            speed /= OFF_GROUND_DIVISOR;
        }
        return speed / hardness / (toolDropsIt ? RIGHT_TOOL_DIVISOR : WRONG_TOOL_DIVISOR);
    }

    /**
     * The least damage a tick that still breaks a block: a millionth, which is more than thirteen hours of
     * hitting. Below it the block counts as unbreakable. The sum is kept in single precision, and an
     * addition smaller than about 3 hundred-millionths no longer changes a sum near 1, so far smaller
     * damage would never add up at all.
     */
    private static final float LEAST_DAMAGE = 1.0E-6F;

    /** True if hitting does this block no damage to speak of, so that no number of ticks would break it. */
    public static boolean cannotBreak(float damagePerTick) {
        return !(damagePerTick >= LEAST_DAMAGE);
    }

    /** True if the block breaks on the tick the hand starts on it. */
    public static boolean isInstant(float damagePerTick) {
        return damagePerTick >= 1.0F;
    }

    /** Ticks of hitting after the tick the hand starts on the block. 0 for an instant break. */
    public static int ticks(float damagePerTick) {
        if (isInstant(damagePerTick)) {
            return 0;
        }
        if (cannotBreak(damagePerTick)) {
            throw new IllegalArgumentException("this block cannot be broken");
        }
        float damage = 0.0F;
        int ticks = 0;
        while (damage < 1.0F) {
            damage += damagePerTick;
            ticks++;
        }
        return ticks;
    }
}
