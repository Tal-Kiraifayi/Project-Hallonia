package dev.hallonia.spike.paper.home;

import dev.hallonia.spike.core.StandingPlace;
import dev.hallonia.spike.paper.owner.Owner;
import org.bukkit.Location;

/**
 * Where a companion comes back after dying, unless its owner is away from home and it comes back beside them
 * ({@link ReturnPlace}): their owner's respawn point (the owner's bed or respawn anchor) if the
 * owner has one, else the world's spawn, as for a player who dies (owner, 2026-12-05, for play: the body is placed
 * beside its owner "Only on /companion come"). Not where a companion appears when their owner joins: that is within 1
 * chunk of the owner, by the Epic 0 design's decision 38 ({@link dev.hallonia.spike.core.JoinRule}).
 *
 * @param at the spot; the body is put on the nearest standing place to it ({@link StandingPlace#nearest})
 * @param called how the owner is told of it: "your bed", "your respawn anchor", "the world's spawn"
 */
public record Home(Location at, String called) {
    static final String WORLD_SPAWN = "the world's spawn";

    /**
     * @platform.paper world-spawn: Bukkit.getWorlds().getFirst().getSpawnLocation(), the world a player without a
     *     respawn point comes back in. Tested headless.
     * @platform.neoforge world-spawn: MinecraftServer.overworld().getSharedSpawnPos(). Not built.
     */
    static Home of(Owner owner) {
        return owner.respawnPoint()
                .map(point -> new Home(point.at(), point.called()))
                .orElseGet(() -> new Home(owner.fallBackSpawn(), WORLD_SPAWN));
    }
}
