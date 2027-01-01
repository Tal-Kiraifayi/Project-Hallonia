package dev.hallonia.spike.core;

/**
 * One mob near a companion's body, as the fight's rules see it ({@link Fight}): each platform's adapter answers for the
 * game's own mob. Two of them are equal when they are the same mob seen from the same body.
 */
public interface Foe {
    /** The game's name for its kind, as the log has it on both platforms: {@code ZOMBIE}. */
    String kind();

    boolean isDead();

    /** True if the companion's body is its target. */
    boolean isAfterTheCompanion();

    /** True if the companion's owner is its target. */
    boolean isAfterTheOwner();

    /**
     * True if its target is a pet of the companion's owner: an animal the game has as tamed by them, sitting or not,
     * that is still alive in the world the body is in, however far.
     */
    boolean isAfterAPetOfTheOwner();

    /** True if somebody has tamed it, whoever that is. */
    boolean isTamed();

    /** True for a golem that a village or a player made: of iron, of snow or of copper. */
    boolean isGolemSomebodyMade();

    /** True for a villager or a wandering trader. */
    boolean isVillagerOrTrader();

    Position at();

    /** The straight-line distance from the body to it, height counted, in blocks. */
    double distance();

    /** True if its box overlaps the body's box grown by this many blocks on every side. */
    boolean isWithinReach(double blocks);

    double health();

    /** One hit by the companion for this much damage, as the game deals a mob's hit: armour and all count. */
    void takeHit(double damage);
}
