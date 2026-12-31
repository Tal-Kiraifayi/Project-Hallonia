package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.owner.RespawnPoint;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.player.AskedPlaces;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * An owner with no player behind it. A check changes its fields to script what a player would do. It is no entity and
 * holds no chunk ticket, so it keeps no area loaded.
 */
final class StandInOwner implements Owner {
    private final List<String> told = new ArrayList<>();
    private final UUID id = UUID.randomUUID();
    private Location at;
    private boolean sleeping;
    private boolean sneaking;
    private boolean dead;
    private RespawnPoint respawnPoint;
    private Location spawn;
    private int respawnPointReads;
    private Inventory carried;
    private ProtectedPlaces places = ScriptedPlaces.OPEN;

    StandInOwner(Location at) {
        this.at = at;
    }

    /** As a player who slept in a bed there: where they, and their companion, come back after dying. */
    void sleptIn(Location bedSide) {
        respawnPoint = new RespawnPoint(bedSide, RespawnPoint.BED);
    }

    @Override
    public Optional<RespawnPoint> respawnPoint() {
        respawnPointReads++;
        return Optional.ofNullable(respawnPoint);
    }

    /** A fall-back spawn of this scene's own, if the check gave one; else the world's. */
    @Override
    public Location fallBackSpawn() {
        return spawn != null ? spawn.clone() : Owner.super.fallBackSpawn();
    }

    /** The place this owner's companion comes back at while they have no respawn point. */
    void withFallBackSpawn(Location place) {
        spawn = place;
    }

    /** How often the respawn point has been read: each read is a question about the home. */
    int respawnPointReads() {
        return respawnPointReads;
    }

    void sneak(boolean nowSneaking) {
        sneaking = nowSneaking;
    }

    void die() {
        dead = true;
    }

    /** The id an item this owner threw would carry. */
    UUID id() {
        return id;
    }

    /** Every chat line the companion has sent its owner. */
    List<String> told() {
        return told;
    }

    void moveTo(Location where) {
        at = where;
        sleeping = false;
    }

    /** Where the game puts a sleeping player: in the bed's head block. */
    void lieIn(Block bedHead) {
        at = bedHead.getLocation().add(0.5, 0.6875, 0.5);
        sleeping = true;
    }

    @Override
    public Location location() {
        return at.clone();
    }

    @Override
    public boolean isSleeping() {
        return sleeping;
    }

    @Override
    public boolean isSneaking() {
        return sneaking;
    }

    @Override
    public boolean isDead() {
        return dead;
    }

    @Override
    public boolean hasId(UUID entityId) {
        return id.equals(entityId);
    }

    /**
     * Yes: no protection plugin is asked of an owner that is no player, unless a check gives it one ({@link #asksAs}).
     */
    @Override
    public ProtectedPlaces protectedPlaces() {
        return places;
    }

    /** From now on what this owner may do is asked of the server in this player's name, as in play. */
    void asksAs(Player player) {
        places = new AskedPlaces(player);
    }

    /** No mob can be after an owner that has no body. The mobs in these checks go for the companion. */
    @Override
    public boolean isTargetOf(Mob mob) {
        return false;
    }

    @Override
    public void tell(String message) {
        told.add(message);
    }

    /** Gives this owner an inventory: what they are handed goes in as far as it fits, as a player's does. */
    void carries(Inventory inventory) {
        carried = inventory;
    }

    @Override
    public Collection<ItemStack> takeIn(ItemStack item) {
        return carried == null ? Owner.super.takeIn(item) : PackStore.addWhole(carried, carried.getSize(), item);
    }
}
