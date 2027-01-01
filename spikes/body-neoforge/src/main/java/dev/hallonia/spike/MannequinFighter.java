package dev.hallonia.spike;

import dev.hallonia.spike.core.FightingBody;
import dev.hallonia.spike.core.Foe;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Position;
import java.util.List;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * A companion's mannequin, as the core's fight sees it ({@link FightingBody}).
 *
 * @param seat the companion's owner
 * @param contained what a hit goes through: it posts events to the other mods
 */
record MannequinFighter(Mannequin body, OwnerSeat<ModOwner> seat, Contained contained) implements FightingBody<Foe> {
    @Override
    public List<Foe> mobsWithin(double blocks) {
        return body.level().getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(blocks), mob -> true).stream()
                .<Foe>map(mob -> new LevelFoe(mob, body, seat, contained)).toList();
    }

    @Override
    public Position at() {
        return Levels.positionOf(body);
    }

    @Override
    public void face(float yaw) {
        body.setYRot(yaw);
        body.setXRot(0.0F);
        body.setYHeadRot(yaw);
        body.setYBodyRot(yaw);
    }

    /** Not built on the mod yet: the companion fights with its shield down (docs/neoforge-body-design.md, slice 4). */
    @Override
    public void raiseShield() {
    }

    /** Nothing to lower: it is never up yet. */
    @Override
    public void lowerShield() {
    }

    @Override
    public void swing() {
        body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
    }

    /**
     * @platform.neoforge attack-attribute: LivingEntity#getAttributeValue(ATTACK_DAMAGE), with what is in the main hand
     *     counted in by the game; it throws for a mannequin that was not given the attribute (SpikeMod). Read (26.3
     *     source); by a companion not run yet: Hypothesis (demo_fight).
     */
    @Override
    public double attackDamage() {
        return body.getAttributeValue(Attributes.ATTACK_DAMAGE);
    }
}
