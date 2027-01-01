package dev.hallonia.spike.core;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * A fake body for the tests ({@link BodyLife}, {@link SteeredBody}, {@link BodyPose}): in the world, alive, standing
 * and at 20 health when made, as a mannequin is, the most it can have. What is done to it is written into the list it
 * is given, in order, beside what the rest of the test writes there; a pose set is not written, as the pose rule logs
 * it.
 * It is on the ground. Walking does not move it: what walks it is kept apart ({@link #walks}), until it is stopped, and
 * so is which way it was turned. Its age stands still unless the test lets it live a tick ({@link #lives}).
 */
final class FakeBody implements BodyLife, BodyPose, SteeredBody {
    /** A mannequin's own greatest health. */
    static final double GREATEST_HEALTH = 20.0;

    private final String called;
    private final List<String> done;
    private Standing standing;
    private boolean inTheWorld = true;
    private boolean dead;
    private double health = GREATEST_HEALTH;
    private Pose pose = Pose.STANDING;
    /** While true it throws when its health is set. */
    boolean refusesHealth;
    /** While true it throws when its greatest health is asked. */
    boolean refusesGreatest;
    /** While true it throws when it is taken out of the world, and is not taken out. */
    boolean refusesTakeOut;
    /** While true it is taken out of the world and then throws. */
    boolean throwsOnceTakenOut;
    /** While true nothing happens when it is taken out of the world: it stays. */
    boolean ignoresTakeOut;
    /** The gait it walks at; empty while nothing walks it. */
    Optional<Gait> walks = Optional.empty();
    boolean jumps;
    private int age;

    FakeBody(String called, Standing standing, List<String> done) {
        this.called = called;
        this.standing = standing;
        this.done = done;
    }

    /** Put somewhere else, as a move by the game would. */
    void moveTo(Standing place) {
        standing = place;
    }

    /** The server ticks it once. */
    void lives() {
        age++;
    }

    /** Its chunk dropped below full: no longer ticked, its health as it was. */
    void goneWithItsChunk() {
        inTheWorld = false;
    }

    /** Killed, as the game kills a body: dead, at 0 health, still in the world this tick. */
    void killed() {
        dead = true;
        health = 0.0;
    }

    /** Hurt to this health, as a hit would. */
    void hurtTo(double newHealth) {
        health = newHealth;
    }

    @Override
    public boolean isInTheWorld() {
        return inTheWorld;
    }

    @Override
    public boolean isDead() {
        return dead;
    }

    @Override
    public double health() {
        return health;
    }

    @Override
    public double greatestHealth() {
        if (refusesGreatest) {
            throw new IllegalStateException("staged: no greatest health");
        }
        return GREATEST_HEALTH;
    }

    @Override
    public void setHealth(double newHealth) {
        if (refusesHealth) {
            throw new IllegalStateException("staged: no health can be set");
        }
        health = newHealth;
        done.add(String.format(Locale.ROOT, "%s health set to %.1f", called, newHealth));
    }

    @Override
    public void takeOutOfTheWorld() {
        if (refusesTakeOut) {
            throw new IllegalStateException("staged: no body can be taken out");
        }
        if (ignoresTakeOut) {
            return;
        }
        inTheWorld = false;
        done.add(called + " taken out");
        if (throwsOnceTakenOut) {
            throw new IllegalStateException("staged: thrown once taken out");
        }
    }

    @Override
    public Standing standing() {
        return standing;
    }

    @Override
    public boolean isOnTheGround() {
        return true;
    }

    @Override
    public boolean isInWater() {
        return false;
    }

    @Override
    public int ageInTicks() {
        return age;
    }

    @Override
    public long gameTime() {
        return age;
    }

    @Override
    public int simulationDistanceInChunks() {
        return 10;
    }

    @Override
    public void face(Facing facing) {
    }

    @Override
    public void jump(boolean nowJumps) {
        jumps = nowJumps;
    }

    @Override
    public void walk(float yaw, Gait gait) {
        walks = Optional.of(gait);
    }

    @Override
    public void stopWalking() {
        walks = Optional.empty();
    }

    @Override
    public Pose pose() {
        return pose;
    }

    @Override
    public void setPose(Pose newPose) {
        pose = newPose;
    }

    @Override
    public String toString() {
        return called;
    }
}
