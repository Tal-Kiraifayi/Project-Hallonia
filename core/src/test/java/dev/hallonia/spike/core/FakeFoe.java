package dev.hallonia.spike.core;

/** A fake {@link Foe} for the tests: a mob that is after nobody, in no one's service, with what the test sets. */
final class FakeFoe implements Foe {
    private final String kind;
    private final Position body;
    Position at;
    boolean dead;
    boolean afterTheCompanion;
    boolean afterTheOwner;
    boolean afterAPet;
    boolean tamed;
    boolean golem;
    boolean villager;
    double health = 20.0;
    /** While true a hit takes nothing from it. */
    boolean unhurt;

    /** Stands this many blocks along x from a body that stands here. */
    FakeFoe(String kind, Position body, double blocks) {
        this.kind = kind;
        this.body = body;
        this.at = body.offset(blocks, 0.0, 0.0);
    }

    FakeFoe afterTheCompanion() {
        afterTheCompanion = true;
        return this;
    }

    FakeFoe afterAPet() {
        afterAPet = true;
        return this;
    }

    @Override
    public String kind() {
        return kind;
    }

    @Override
    public boolean isDead() {
        return dead;
    }

    @Override
    public boolean isAfterTheCompanion() {
        return afterTheCompanion;
    }

    @Override
    public boolean isAfterTheOwner() {
        return afterTheOwner;
    }

    @Override
    public boolean isAfterAPetOfTheOwner() {
        return afterAPet;
    }

    @Override
    public boolean isTamed() {
        return tamed;
    }

    @Override
    public boolean isGolemSomebodyMade() {
        return golem;
    }

    @Override
    public boolean isVillagerOrTrader() {
        return villager;
    }

    @Override
    public Position at() {
        return at;
    }

    @Override
    public double distance() {
        return Math.sqrt(at.squaredDistanceTo(body));
    }

    /** Two bodies with no width. */
    @Override
    public boolean isWithinReach(double blocks) {
        return distance() < blocks;
    }

    @Override
    public double health() {
        return health;
    }

    @Override
    public void takeHit(double damage) {
        health -= unhurt ? 0.0 : damage;
    }
}
