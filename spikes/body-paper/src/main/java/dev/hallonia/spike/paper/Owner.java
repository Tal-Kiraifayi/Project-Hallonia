package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Position;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;

/**
 * What a companion needs to know about the player it belongs to, and nothing else. The demo wraps a real
 * player in {@link PlayerOwner}. The headless checks use a stand-in they can script, so the follow, fight,
 * sleep and return rules run with nobody online. What the core's rules ask of an owner is the core's own port; this
 * adds what only the Paper side asks, and answers the port's place and facing from {@link #location()}.
 */
interface Owner extends dev.hallonia.spike.core.Owner {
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

    boolean isSleeping();

    boolean isDead();

    /** Their bed or respawn anchor, where they would come back after dying; empty if they have none. */
    Optional<RespawnPoint> respawnPoint();

    /**
     * Where their respawn point is, read so that nothing is loaded to say; empty if they have none. The question of how
     * far home is asks this, not {@link #respawnPoint}, which may load the chunk it names. By default the place
     * of {@link #respawnPoint}, for an owner that loads nothing to answer it.
     */
    default Optional<Location> respawnPointPlace() {
        return respawnPoint().map(RespawnPoint::at);
    }

    /**
     * True if this is the id the game knows the owner by. A companion uses it to tell what its owner threw
     * on the ground from what somebody else threw.
     */
    boolean hasId(UUID entityId);

    /** True if this mob is after the owner. */
    boolean isTargetOf(Mob mob);
}
