package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;

/** A fake {@link FightingBody} for the tests: the mobs the test puts round it, and what it was told, in order. */
final class FakeFightingBody implements FightingBody<Foe> {
    final List<FakeFoe> near = new ArrayList<>();
    /** What it did with its hands: "raise", "lower" and "swing". */
    final List<String> did = new ArrayList<>();
    boolean shieldUp;
    float faces;
    /** While true it throws when the mobs round it are asked for. */
    boolean refusesToLook;
    /** While true it throws as it swings. */
    boolean refusesToSwing;
    private final Position at;

    FakeFightingBody(Position at) {
        this.at = at;
    }

    FakeFoe sees(FakeFoe mob) {
        near.add(mob);
        return mob;
    }

    @Override
    public List<Foe> mobsWithin(double blocks) {
        if (refusesToLook) {
            throw new IllegalStateException("staged: it cannot look round");
        }
        return near.stream().filter(mob -> mob.isWithinReach(blocks)).map(Foe.class::cast).toList();
    }

    @Override
    public Position at() {
        return at;
    }

    @Override
    public void face(float yaw) {
        faces = yaw;
    }

    @Override
    public void raiseShield() {
        shieldUp = true;
        did.add("raise");
    }

    @Override
    public void lowerShield() {
        shieldUp = false;
        did.add("lower");
    }

    @Override
    public void swing() {
        if (refusesToSwing) {
            throw new IllegalStateException("staged: it cannot swing");
        }
        did.add("swing");
    }

    /** With an iron sword. */
    @Override
    public double attackDamage() {
        return 7.0;
    }
}
