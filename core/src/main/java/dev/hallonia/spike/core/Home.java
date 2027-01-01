package dev.hallonia.spike.core;

import java.util.Objects;
import java.util.Optional;

/**
 * Where a companion comes back after dying, unless its owner is away from home and it comes back beside them
 * ({@link ReturnPlace}): their owner's respawn point (the owner's bed or respawn anchor) if the
 * owner has one, else the world's spawn, as for a player who dies (owner, 2026-12-05, for play: the body is placed
 * beside its owner "Only on /companion come"). Not where a companion appears when their owner joins: that is within 1
 * chunk of the owner, by the Epic 0 design's decision 38 ({@link JoinRule}).
 *
 * @param at the spot; the body is put on the nearest standing place to it ({@link StandingPlace#nearest}). Empty if its
 *     world is not loaded: then there is nothing to measure, no monster to ask about and no ground
 * @param called how the owner is told of it: "your bed", "your respawn anchor", "the world's spawn"
 */
public record Home(Optional<Standing> at, String called) {
    public static final String BED = "your bed";
    public static final String ANCHOR = "your respawn anchor";
    public static final String OTHER = "your respawn point";
    public static final String WORLD_SPAWN = "the world's spawn";

    public Home {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(called, "called");
    }

    /** The owner's own respawn point if they have one, else the world's spawn. */
    static Home of(ReturnWorld world) {
        return world.respawnPoint().orElseGet(() -> new Home(world.worldSpawn(), WORLD_SPAWN));
    }

    /** Where it is, for measuring; empty if its world is not loaded. */
    Optional<Position> position() {
        return at.map(Standing::at);
    }
}
