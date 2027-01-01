package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A fake {@link ReturnWorld} for the tests: what it answers is set by the test, and every ask but where the owner is
 * and whether they are dead is written down in order.
 */
final class FakeReturnWorld implements ReturnWorld {
    private final Owner owner;
    private final List<String> asked = new ArrayList<>();
    private boolean ownerDead;
    private boolean ownerInNetherOrEnd;
    private boolean ownerWithoutAWorld;
    private Home respawnPoint;
    private Standing worldSpawn;
    private Position monster;
    private boolean throwingWhenAskedForTheRespawnPoint;

    FakeReturnWorld(Owner owner) {
        this.owner = owner;
    }

    FakeReturnWorld sleptIn(Standing bed) {
        respawnPoint = new Home(Optional.of(bed), "your bed");
        return this;
    }

    /** Their bed's world is not loaded. */
    FakeReturnWorld sleptInAWorldNotLoaded() {
        respawnPoint = new Home(Optional.empty(), "your bed");
        return this;
    }

    FakeReturnWorld lostTheirBed() {
        respawnPoint = null;
        return this;
    }

    FakeReturnWorld spawnAt(Standing spawn) {
        worldSpawn = spawn;
        return this;
    }

    FakeReturnWorld ownerDead(boolean dead) {
        ownerDead = dead;
        return this;
    }

    FakeReturnWorld ownerInNetherOrEnd() {
        ownerInNetherOrEnd = true;
        return this;
    }

    FakeReturnWorld ownerWithoutAWorld() {
        ownerWithoutAWorld = true;
        return this;
    }

    /** One monster, here; near a place within 10 blocks of it on each axis, as the clearance is. */
    FakeReturnWorld monsterAt(Position at) {
        monster = at;
        return this;
    }

    FakeReturnWorld monsterGone() {
        monster = null;
        return this;
    }

    FakeReturnWorld throwWhenAskedForTheRespawnPoint(boolean throwing) {
        throwingWhenAskedForTheRespawnPoint = throwing;
        return this;
    }

    /** "respawn point", "world spawn", or "monster near x y z", in the order they were asked. */
    List<String> asked() {
        return asked;
    }

    @Override
    public boolean isOwnerDead() {
        return ownerDead;
    }

    @Override
    public boolean isOwnerInNetherOrEnd() {
        return ownerInNetherOrEnd;
    }

    @Override
    public Optional<Position> ownerAt() {
        return ownerWithoutAWorld ? Optional.empty() : Optional.of(owner.position());
    }

    @Override
    public Optional<Home> respawnPoint() {
        asked.add("respawn point");
        if (throwingWhenAskedForTheRespawnPoint) {
            throw new IllegalStateException("staged: the respawn point cannot be read");
        }
        return Optional.ofNullable(respawnPoint);
    }

    @Override
    public Optional<Standing> worldSpawn() {
        asked.add("world spawn");
        return Optional.ofNullable(worldSpawn);
    }

    @Override
    public boolean isMonsterNear(Position at) {
        asked.add("monster near " + at.x() + " " + at.y() + " " + at.z());
        return monster != null && monster.world().equals(at.world()) && Math.abs(monster.x() - at.x()) <= 10.0
                && Math.abs(monster.y() - at.y()) <= 10.0 && Math.abs(monster.z() - at.z()) <= 10.0;
    }
}
