package dev.hallonia.spike.paper.fight;

import dev.hallonia.spike.core.FightingBody;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.Owner;
import java.util.List;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;

/** A companion's mannequin, as the core's fight sees it. */
record FightingMannequin(Mannequin body, Owner owner) implements FightingBody<MobFoe> {
    @Override
    public List<MobFoe> mobsWithin(double blocks) {
        return body.getNearbyEntities(blocks, blocks, blocks).stream()
                .filter(Mob.class::isInstance)
                .map(mob -> new MobFoe((Mob) mob, body, owner))
                .toList();
    }

    @Override
    public Position at() {
        return Locations.position(body.getLocation());
    }

    @Override
    public void face(float yaw) {
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
    }

    @Override
    public void raiseShield() {
        ShieldArm.raise(body);
    }

    @Override
    public void lowerShield() {
        ShieldArm.lower(body);
    }

    @Override
    public void swing() {
        body.swingMainHand();
    }

    @Override
    public double attackDamage() {
        return body.getAttribute(Attribute.ATTACK_DAMAGE).getValue();
    }
}
