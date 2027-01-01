package dev.hallonia.spike;

import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.Owner;
import java.util.Optional;

/**
 * What the mod's companion asks of its owner over what the core's rules ask ({@link Owner}): what only the return after
 * a death needs. The play start wraps a real player ({@link PlayerOwner}); the checks use a stand-in they can script.
 */
interface ModOwner extends Owner {
    /** True while they are dead, on the respawn screen too. */
    boolean isDead();

    /** Their bed or respawn anchor, where they would come back after dying; empty with none. May load its chunk. */
    Optional<Home> respawnPoint();
}
