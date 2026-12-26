package dev.hallonia.spike.paper;

import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/**
 * A real player as a companion's owner.
 *
 * @platform.paper owner: Player#getLocation, isSleeping, isSneaking, isDead and sendMessage, and a mob's
 *     getTarget compared with the player. Following and the death message seen in a client; sleeping and
 *     sneaking untested with a real player.
 */
record PlayerOwner(Player player) implements Owner {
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

    /**
     * @platform.paper respawn-point-place: Player#getPotentialRespawnLocation, the bed or anchor block as the player's
     *     respawn config holds it, unchecked. Not read through the block, so the distance question loads no chunk.
     *     Hypothesis: Paper's source was not read for this; the server checks do not show it with a real player.
     * @platform.neoforge respawn-point-place: ServerPlayer.getRespawnConfig() position. Not built.
     */
    @Override
    public Optional<Location> respawnPointPlace() {
        return Optional.ofNullable(player.getPotentialRespawnLocation());
    }

    @Override
    public boolean hasId(UUID entityId) {
        return player.getUniqueId().equals(entityId);
    }

    @Override
    public boolean isTargetOf(Mob mob) {
        return player.equals(mob.getTarget());
    }

    @Override
    public void tell(String message) {
        player.sendMessage(Component.text(message));
    }
}
