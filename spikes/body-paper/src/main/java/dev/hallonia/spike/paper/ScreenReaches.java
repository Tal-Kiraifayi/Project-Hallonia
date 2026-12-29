package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.ScreenReach;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/**
 * Whether an owner is near enough to their companion for the request screen: the core's {@link ScreenReach} rule,
 * asked with the owner's eyes and the body's box. No body (put away, in an area that is not loaded) is too far. A
 * dead companion's corpse in reach counts as near for opening (main opened it; the one dead line there is, Respawn's,
 * answers {@code come} only), but not for staying open: {@link #keepsOpen}.
 *
 * @platform.paper screen-reach: Player#getEyeLocation and Mannequin#getBoundingBox, read when asked. Not tested on a
 *     server: Hypothesis.
 * @platform.neoforge screen-reach: no request screen is built there, so nothing asks. Not built.
 */
final class ScreenReaches {
    private ScreenReaches() {
    }

    static boolean covers(Player owner, DemoCompanion companion) {
        Mannequin body = companion.body();
        if (companion.presence() == Presence.AWAY || body == null) {
            return false;
        }
        BoundingBox box = body.getBoundingBox();
        return ScreenReach.covers(positionOf(owner.getEyeLocation()), positionOf(body.getLocation()),
                box.getWidthX(), box.getHeight());
    }

    /** Whether an open request screen may stay open: the companion is alive and in reach. */
    static boolean keepsOpen(Player owner, DemoCompanion companion) {
        return companion.presence() != Presence.DEAD && covers(owner, companion);
    }

    private static Position positionOf(Location where) {
        return new Position(where.getWorld().getName(), where.getX(), where.getY(), where.getZ());
    }
}
