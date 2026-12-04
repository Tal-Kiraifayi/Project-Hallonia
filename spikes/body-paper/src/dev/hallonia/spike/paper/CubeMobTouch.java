package dev.hallonia.spike.paper;

import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.Entity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mannequin;

/**
 * Slimes and magma cubes hurt by touch, and the game's touch rule names only players and iron golems, so
 * they chase a companion and can never damage it. This gives a companion the same touch damage: a cube
 * that deals damage, overlaps the body and can see it makes its own melee attack. The body's ordinary
 * moment of invulnerability after a hit sets the pace, as it does for a player.
 */
final class CubeMobTouch {
    private static final double SEARCH = 3.0;
    private static final double TOUCH_MARGIN = 0.1;

    private CubeMobTouch() {
    }

    /** Call every tick for a living companion body. */
    static void tick(Mannequin body) {
        for (Entity near : body.getNearbyEntities(SEARCH, SEARCH, SEARCH)) {
            if (near instanceof AbstractCubeMob cube && dealsDamage(cube) && touches(cube, body) && cube.hasLineOfSight(body)) {
                cube.attack(body);
            }
        }
    }

    /** As in the game: the smallest slime is harmless, and a magma cube of any size burns. */
    private static boolean dealsDamage(AbstractCubeMob cube) {
        return !cube.isDead() && (cube instanceof MagmaCube || cube.getSize() > 1);
    }

    private static boolean touches(AbstractCubeMob cube, Mannequin body) {
        return cube.getBoundingBox().expand(TOUCH_MARGIN).overlaps(body.getBoundingBox());
    }
}
