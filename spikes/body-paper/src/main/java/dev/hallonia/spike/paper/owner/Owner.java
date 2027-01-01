package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Position;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.ItemStack;

/**
 * What a companion needs to know about the player it belongs to, and nothing else. The demo wraps a real
 * player in {@code PlayerOwner}. The headless checks use a stand-in they can script, so the follow, fight,
 * sleep and return rules run with nobody online. What the core's rules ask of an owner is the core's own port; this
 * adds what only the Paper side asks, and answers the port's place and facing from {@link #location()}.
 */
public interface Owner extends dev.hallonia.spike.core.Owner {
    /** Where the owner is and which way they look. A sleeping owner is in the head block of their bed. */
    Location location();

    @Override
    default Position position() {
        return Locations.position(location());
    }

    @Override
    default Facing facing() {
        return Locations.facing(location());
    }

    /**
     * A chat line only the owner sees, with items in it as translatable components, so that each player reads them by
     * the game's own names in their own language. By default the flat text ({@link OwnerLines#flat}), for an owner that
     * only keeps what it is told.
     */
    default void tell(Component line) {
        tell(OwnerLines.flat(line));
    }

    boolean isSleeping();

    boolean isDead();

    /** Their bed or respawn anchor, where they would come back after dying; empty if they have none. */
    Optional<RespawnPoint> respawnPoint();

    /**
     * Where a companion comes back when its owner has no respawn point: the world's spawn. An owner of a scene may give
     * its own, so that no check moves the world's.
     */
    default Location fallBackSpawn() {
        return org.bukkit.Bukkit.getWorlds().getFirst().getSpawnLocation();
    }

    /**
     * True if this is the id the game knows the owner by. A companion uses it to tell what its owner threw
     * on the ground from what somebody else threw.
     */
    boolean hasId(UUID entityId);

    /**
     * Puts an item in the owner's inventory and answers with what found no room there. By default everything: an owner
     * with no inventory, as in a check. A dead player takes nothing: it would be lost when they respawn. If it throws,
     * nothing went in.
     */
    default Collection<ItemStack> takeIn(ItemStack item) {
        return List.of(item);
    }

    /** True if this mob is after the owner. */
    boolean isTargetOf(Mob mob);

    /**
     * What the owner may do where a companion works, as the other plugins on the server answer it. No default: an owner
     * that cannot be asked must say so, as a no ({@link ProtectedPlaces}), and none can forget it.
     */
    ProtectedPlaces protectedPlaces();
}
