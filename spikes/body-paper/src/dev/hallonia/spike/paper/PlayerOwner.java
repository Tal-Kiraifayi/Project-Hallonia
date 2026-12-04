package dev.hallonia.spike.paper;

import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/**
 * A real player as a companion's owner.
 *
 * @platform.paper owner: Player#getLocation, isSleeping, isSneaking, isDead and sendMessage, and a mob's
 *     getTarget compared with the player. Following and the death message seen in a client; sleeping and
 *     sneaking untested with a real player.
 * @platform.neoforge owner: The server player's position, isSleeping, isShiftKeyDown, isDeadOrDying and
 *     sendSystemMessage, and a mob's getTarget. Untested.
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
