package dev.hallonia.spike.paper.fight;

import dev.hallonia.spike.core.Foe;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.Owner;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.Tameable;

/**
 * One of the game's mobs near a companion's body, as the core's fight sees it.
 *
 * @platform.paper defend-pets: Mob#getTarget, and Tameable#isTamed and getOwnerUniqueId for "tamed by its owner",
 *     a sitting pet too (the game's own tamed state and owner, not the sitting pose); IronGolem, Snowman, a golem
 *     of copper by its type's name, and AbstractVillager. Tested with proxies, and by the defend_pets_ checks on the
 *     server (GitHub run 53082608062).
 * @platform.neoforge defend-pets: TamableAnimal#isTame and the id in getOwnerReference, and Mob#getTarget, in the mod's
 *     LevelFoe. Tested headless on the mod (GitHub run 53082608062).
 */
record MobFoe(Mob mob, Mannequin body, Owner owner) implements Foe {
    @Override
    public String kind() {
        return mob.getType().toString();
    }

    @Override
    public boolean isDead() {
        return mob.isDead();
    }

    @Override
    public boolean isAfterTheCompanion() {
        return body.equals(mob.getTarget());
    }

    @Override
    public boolean isAfterTheOwner() {
        return owner.isTargetOf(mob);
    }

    /** A pet counts as one to defend only while it is valid and in the companion's world; no further distance limit. */
    @Override
    public boolean isAfterAPetOfTheOwner() {
        Entity target = mob.getTarget();
        return isOwnersPet(target) && target.isValid() && target.getWorld().equals(body.getWorld());
    }

    /** What the game says: a tameable that is tamed, by this owner. Sitting or not does not matter. */
    private boolean isOwnersPet(Entity entity) {
        return entity instanceof Tameable pet && pet.isTamed() && owner.hasId(pet.getOwnerUniqueId());
    }

    @Override
    public boolean isTamed() {
        return mob instanceof Tameable pet && pet.isTamed();
    }

    @Override
    public boolean isGolemSomebodyMade() {
        return mob instanceof IronGolem || mob instanceof Snowman || mob.getType().name().equals("COPPER_GOLEM");
    }

    @Override
    public boolean isVillagerOrTrader() {
        return mob instanceof AbstractVillager;
    }

    @Override
    public Position at() {
        return Locations.position(mob.getLocation());
    }

    @Override
    public double distance() {
        return mob.getLocation().distance(body.getLocation());
    }

    @Override
    public boolean isWithinReach(double blocks) {
        return body.getBoundingBox().expand(blocks).overlaps(mob.getBoundingBox());
    }

    @Override
    public double health() {
        return mob.getHealth();
    }

    /**
     * @platform.both strike: The game's attack call deals nothing from a mannequin on either platform, so the
     *     damage goes through a mob-attack damage source that names the body. Tested on both.
     * @platform.paper strike: target.damage(amount, DamageSource) built with the body as cause. Tested.
     */
    @Override
    public void takeHit(double damage) {
        // The vanilla attack call deals nothing from a mannequin, so damage goes through a damage source.
        mob.damage(damage, DamageSource.builder(DamageType.MOB_ATTACK)
                .withCausingEntity(body)
                .withDirectEntity(body)
                .build());
    }
}
