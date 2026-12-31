package dev.hallonia.spike.paper.player;

import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.owner.RespawnPoint;
import dev.hallonia.spike.paper.pack.PackStore;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A real player as a companion's owner.
 *
 * @platform.paper owner: Player#getLocation, isSleeping, isSneaking, isDead and sendMessage, and a mob's
 *     getTarget compared with the player. Following and the death message seen in a client; sleeping and
 *     sneaking untested with a real player.
 */
public record PlayerOwner(Player player) implements Owner {
    /** The slots of a player's inventory that {@code addItem} fills, the hotbar first: no armour and no off hand. */
    private static final int STORAGE_SLOTS = 36;

    @Override
    public Location location() {
        return player.getLocation();
    }

    @Override
    public boolean isSleeping() {
        return player.isSleeping();
    }

    @Override
    public boolean isSneaking() {
        return player.isSneaking();
    }

    @Override
    public boolean isDead() {
        return player.isDead();
    }

    /**
     * @platform.paper respawn-point: Player#getRespawnLocation (checked, where the player would stand up) and
     *     getPotentialRespawnLocation (the bed or anchor block) for what it is called. The checked call reads the block
     *     there (CraftPlayer#getRespawnLocation(true) through ServerPlayer.findRespawnAndUseSpawnBlock, read in Paper's
     *     source) and so loads its chunk. Tested with a stand-in only.
     * @platform.neoforge respawn-point: ServerPlayer.getRespawnConfig() and its position, and
     *     ServerPlayer.findRespawnAndUseSpawnBlock for where they would stand. Not built.
     */
    @Override
    public Optional<RespawnPoint> respawnPoint() {
        Location at = player.getRespawnLocation();
        if (at == null) {
            return Optional.empty();
        }
        Location block = player.getPotentialRespawnLocation();
        // The checked call above has already read this block, and so loaded its chunk: this read loads nothing more.
        Material type = block == null ? Material.AIR : block.getBlock().getType();
        String called = Tag.BEDS.isTagged(type) ? RespawnPoint.BED
                : type == Material.RESPAWN_ANCHOR ? RespawnPoint.ANCHOR : RespawnPoint.OTHER;
        return Optional.of(new RespawnPoint(at, called));
    }

    @Override
    public boolean hasId(UUID entityId) {
        return player.getUniqueId().equals(entityId);
    }

    /**
     * @platform.paper owner-inventory: Player#getInventory().addItem, which answers with what found no room. Not tested
     *     with a real player; headless with a stand-in's inventory.
     * @platform.neoforge owner-inventory: ServerPlayer's Inventory#add, which leaves in the stack what found no room.
     *     Not built.
     */
    @Override
    public Collection<ItemStack> takeIn(ItemStack item) {
        return isDead() ? List.of(item) : PackStore.addWhole(player.getInventory(), STORAGE_SLOTS, item);
    }

    @Override
    public boolean isTargetOf(Mob mob) {
        return player.equals(mob.getTarget());
    }

    @Override
    public ProtectedPlaces protectedPlaces() {
        return new AskedPlaces(player);
    }

    @Override
    public void tell(String message) {
        player.sendMessage(Component.text(message));
    }

    @Override
    public void tell(Component line) {
        player.sendMessage(line);
    }
}
