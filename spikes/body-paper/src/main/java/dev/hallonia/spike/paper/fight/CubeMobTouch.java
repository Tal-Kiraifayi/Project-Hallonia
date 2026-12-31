package dev.hallonia.spike.paper.fight;

import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.Entity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mannequin;

/**
 * Slimes and magma cubes hurt by touch, and the game's touch rule names only players and iron golems, so
 * they chase a companion and can never damage it. This gives a companion the same touch damage: a cube
 * that deals damage, overlaps the body and can see it makes its own melee attack. The body's ordinary
 * moment of invulnerability after a hit sets the pace, as it does for a player.
 *
 * @platform.both slime-touch: Needed on both platforms. The game's touch damage names only players and iron
 *     golems. Tested on Paper for a slime; magma cube unchecked.
 * @platform.paper slime-touch: The cube attacks through LivingEntity#attack(Entity). Tested.
 * @platform.neoforge slime-touch: Call the cube's own doHurtTarget, or hurt the body with the cube's
 *     mob-attack damage source. Untested.
 */
public final class CubeMobTouch {
    private static final double SEARCH = 3.0;
    private static final double TOUCH_MARGIN = 0.1;

    private CubeMobTouch() {
    }

    /** Call every tick for a living companion body. */
    public static void tick(Mannequin body) {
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
