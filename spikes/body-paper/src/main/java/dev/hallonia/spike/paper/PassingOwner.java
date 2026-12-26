package dev.hallonia.spike.paper;

import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;

/** An owner that passes every ask on to another one, asked for each time. */
abstract class PassingOwner implements Owner {
    /** Who answers now. */
    abstract Owner owner();

    @Override
    public void tell(String message) {
        owner().tell(message);
    }

    @Override
    public Location location() {
        return owner().location();
    }

    @Override
    public boolean isSleeping() {
        return owner().isSleeping();
    }

    @Override
    public boolean isSneaking() {
        return owner().isSneaking();
    }

    @Override
    public boolean isDead() {
        return owner().isDead();
    }

    @Override
    public Optional<RespawnPoint> respawnPoint() {
        return owner().respawnPoint();
    }

    @Override
    public Optional<org.bukkit.Location> respawnPointPlace() {
        return owner().respawnPointPlace();
    }

    @Override
    public boolean hasId(UUID entityId) {
        return owner().hasId(entityId);
    }

    @Override
    public boolean isTargetOf(Mob mob) {
        return owner().isTargetOf(mob);
    }
}
