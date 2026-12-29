package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import org.bukkit.Bukkit;
import org.bukkit.Location;

/**
 * The game's {@link Location} as the core's values, and back: the one place the Paper side turns one into the other. A
 * world is named in the core by its name, and found again by it.
 *
 * @platform.paper join-world: World#getName, unique among a server's loaded worlds, names a world in a position;
 *     Bukkit#getWorld(String) finds it again, null if no world of that name is loaded. Tested headless in one world;
 *     a position in another world only by the core's unit tests.
 */
public final class Locations {
    private Locations() {
    }

    /** Where this place is: its world's name and its coordinates. */
    public static Position position(Location at) {
        return new Position(at.getWorld().getName(), at.getX(), at.getY(), at.getZ());
    }

    /** Which way this place faces: its yaw and pitch, as the game holds them. */
    public static Facing facing(Location at) {
        return new Facing(at.getYaw(), at.getPitch());
    }

    /** Where this place is and which way it faces. */
    public static Standing standing(Location at) {
        return new Standing(position(at), facing(at));
    }

    /** The game's place for a position, in the loaded world of its name; its world is null if none is loaded. */
    public static Location location(Position at) {
        return new Location(Bukkit.getWorld(at.world()), at.x(), at.y(), at.z());
    }

    /** The game's place for a standing place, in the loaded world of its name; its world is null if none is loaded. */
    public static Location location(Standing place) {
        Position at = place.at();
        return new Location(Bukkit.getWorld(at.world()), at.x(), at.y(), at.z(), place.facing().yaw(),
                place.facing().pitch());
    }
}
