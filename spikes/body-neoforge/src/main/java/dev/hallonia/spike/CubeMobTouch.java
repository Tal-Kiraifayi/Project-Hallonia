package dev.hallonia.spike;

import dev.hallonia.spike.core.CubeTouch;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.phys.AABB;

/**
 * Gives a companion the touch damage of slimes and magma cubes ({@link CubeTouch}): one that deals damage, overlaps the
 * body and can see it makes its own melee attack. The body's ordinary moment of invulnerability after a hit sets the
 * pace, as it does for a player.
 *
 * <p>Only a cube with an attack damage is asked to attack: the sulfur cube has none, as it has no melee touch,
 * and its attack would throw for want of it (HAL-DEF-40). One that holds a hot block hurts whatever it pushes, by a
 * rule of the game's own that is not ours to give. Asked by the attribute and not by the kind, as that is
 * what the attack reads, so a harmless cube that another mod or a later version adds is left alone too.
 *
 * @platform.neoforge slime-touch: The cube attacks through its own Mob#doHurtTarget(ServerLevel, Entity), what Paper's
 *     LivingEntity#attack calls; it reads ATTACK_DAMAGE. Tested headless (GitHub run 53082608062): slime_touch_damage,
 *     fight_a_magma_cubes_touch_hurts_it, and sulfur_cube_touch_is_harmless (a cube with no attack damage is left
 *     alone).
 */
final class CubeMobTouch {
    private CubeMobTouch() {
    }

    /** Call every tick for a living companion body. */
    static void tick(Mannequin body, Contained contained) {
        if (body.level() instanceof ServerLevel level) {
            AABB near = body.getBoundingBox().inflate(CubeTouch.SEARCH);
            level.getEntitiesOfClass(AbstractCubeMob.class, near, cube -> hurtsByTouch(cube, body))
                    .forEach(cube -> contained.hit("a cube's touch", cube, () -> cube.doHurtTarget(level, body)));
        }
    }

    private static boolean hurtsByTouch(AbstractCubeMob cube, Mannequin body) {
        return cube.isAlive() && dealsDamage(cube)
                && cube.getBoundingBox().inflate(CubeTouch.MARGIN).intersects(body.getBoundingBox())
                && cube.hasLineOfSight(body);
    }

    private static boolean dealsDamage(AbstractCubeMob cube) {
        return cube.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
                && CubeTouch.hurts(cube instanceof MagmaCube, cube.getSize());
    }
}
