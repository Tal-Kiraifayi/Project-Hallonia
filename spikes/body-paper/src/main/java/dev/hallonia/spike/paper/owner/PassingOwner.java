package dev.hallonia.spike.paper.owner;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.ItemStack;

/** An owner that passes every ask on to another one, asked for each time. */
public abstract class PassingOwner implements Owner {
    /** Who answers now. */
    public abstract Owner owner();

    @Override
    public void tell(String message) {
        owner().tell(message);
    }

    @Override
    public void tell(net.kyori.adventure.text.Component line) {
        owner().tell(line);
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
    public org.bukkit.Location fallBackSpawn() {
        return owner().fallBackSpawn();
    }

    @Override
    public boolean hasId(UUID entityId) {
        return owner().hasId(entityId);
    }

    @Override
    public Collection<ItemStack> takeIn(ItemStack item) {
        return owner().takeIn(item);
    }

    @Override
    public boolean isTargetOf(Mob mob) {
        return owner().isTargetOf(mob);
    }

    @Override
    public ProtectedPlaces protectedPlaces() {
        return owner().protectedPlaces();
    }
}
