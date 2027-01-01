package dev.hallonia.spike.paper.fight;

import dev.hallonia.spike.core.CubeTouch;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.Entity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mannequin;

/**
 * Gives a companion the touch damage of slimes and magma cubes ({@link CubeTouch}): a cube
 * that deals damage, overlaps the body and can see it makes its own melee attack. The body's ordinary
 * moment of invulnerability after a hit sets the pace, as it does for a player.
 *
 * <p>Only a cube with an attack damage is asked to attack: the sulfur cube has none, as it has no melee touch,
 * and its attack throws for want of it (HAL-DEF-40). One that holds a hot block hurts whatever it pushes, by a rule of
 * the game's own that is not ours to give. Asked by the attribute and not by the kind, as that is what
 * the attack reads, so a harmless cube that a later version adds is left alone too.
 *
 * @platform.both slime-touch: Needed on both platforms. The game's touch damage names only players and iron
 *     golems. Tested on Paper for a slime; magma cube unchecked.
 * @platform.paper slime-touch: The cube attacks through LivingEntity#attack(Entity), which throws for a cube with no
 *     ATTACK_DAMAGE. Tested for a slime and for the sulfur cube, left alone (sulfur_cube_touch_is_harmless, GitHub run
 *     53082608062).
 * @platform.neoforge slime-touch: The cube's own doHurtTarget, in the mod's CubeMobTouch. Tested headless on the mod
 * (GitHub run 53082608062).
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
        return !cube.isDead() && cube.getAttribute(Attribute.ATTACK_DAMAGE) != null
                && CubeTouch.hurts(cube instanceof MagmaCube, cube.getSize());
    }

    private static boolean touches(AbstractCubeMob cube, Mannequin body) {
        return cube.getBoundingBox().expand(CubeTouch.MARGIN).overlaps(body.getBoundingBox());
    }
}
