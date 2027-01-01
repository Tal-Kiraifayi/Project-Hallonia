package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.Home;
import org.bukkit.Location;

/**
 * An owner's own respawn point: where they come back after dying, and so where their companion does.
 *
 * @param at where a player would stand up there
 * @param called how the owner is told of it: "your bed", "your respawn anchor" or "your respawn point"
 */
public record RespawnPoint(Location at, String called) {
    public static final String BED = Home.BED;
    public static final String ANCHOR = Home.ANCHOR;
    public static final String OTHER = Home.OTHER;
}
