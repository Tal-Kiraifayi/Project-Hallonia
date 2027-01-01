package dev.hallonia.spike.paper.fight;

import dev.hallonia.spike.core.CubeTouch;
import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.Entity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mannequin;

/**
 * Gives a companion the touch damage of slimes and magma cubes ({@link CubeTouch}): a cube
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
    private CubeMobTouch() {
    }

    /** Call every tick for a living companion body. */
    public static void tick(Mannequin body) {
        for (Entity near : body.getNearbyEntities(CubeTouch.SEARCH, CubeTouch.SEARCH, CubeTouch.SEARCH)) {
            if (near instanceof AbstractCubeMob cube && dealsDamage(cube) && touches(cube, body)
                    && cube.hasLineOfSight(body)) {
                cube.attack(body);
            }
        }
    }

    private static boolean dealsDamage(AbstractCubeMob cube) {
        return !cube.isDead() && CubeTouch.hurts(cube instanceof MagmaCube, cube.getSize());
    }

    private static boolean touches(AbstractCubeMob cube, Mannequin body) {
        return cube.getBoundingBox().expand(CubeTouch.MARGIN).overlaps(body.getBoundingBox());
    }
}
