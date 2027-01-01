package dev.hallonia.spike;

import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.OwnersHands;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.item.ItemStack;

/**
 * What the mod's companion asks of its owner over what the core's rules ask ({@link Owner}): what only the return after
 * a death, the fight, the pack and a meal at a leave need. The play start wraps a real player ({@link PlayerOwner});
 * the checks use a stand-in they can script.
 */
interface ModOwner extends Owner, OwnersHands<ItemStack> {
    /** True while they are dead, on the respawn screen too. */
    boolean isDead();

    /** Their bed or respawn anchor, where they would come back after dying; empty with none. May load its chunk. */
    Optional<Home> respawnPoint();

    /** True if this is the id the game knows them by: whom a mob is after, and who tamed an animal. */
    boolean hasId(UUID entityId);

    /** What their companion carries, the live one: a new companion's with its kit if they never had one. */
    CompanionPack pack();
}
