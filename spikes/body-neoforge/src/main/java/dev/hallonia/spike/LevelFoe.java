package dev.hallonia.spike;

import dev.hallonia.spike.core.Foe;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Position;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.npc.villager.AbstractVillager;

/**
 * One of the game's mobs near a companion's body, as the core's fight sees it ({@link Foe}).
 *
 * @param seat the companion's owner: the login that holds it now is asked
 * @platform.neoforge defend-pets: Mob#getTarget; TamableAnimal#isTame or AbstractHorse#isTamed, and the id in
 *     OwnableEntity#getOwnerReference, for "tamed by its owner", a sitting pet too; IronGolem, SnowGolem, CopperGolem
 *     and AbstractVillager. Tested headless for a tamed wolf, sitting or not, the owner's and another player's
 *     (the defend_pets_ checks, GitHub run 53082608062); the golems and villagers are not run: Hypothesis.
 */
record LevelFoe(Mob mob, Mannequin body, OwnerSeat<ModOwner> seat, Contained contained) implements Foe {
    @Override
    public String kind() {
        return EntityType.getKey(mob.getType()).getPath().toUpperCase(Locale.ROOT);
    }

    @Override
    public boolean isDead() {
        return !mob.isAlive();
    }

    @Override
    public boolean isAfterTheCompanion() {
        return mob.getTarget() == body;
    }

    /** By their id: the game makes a new player object at every respawn. */
    @Override
    public boolean isAfterTheOwner() {
        LivingEntity target = mob.getTarget();
        return target != null && seat.login().hasId(target.getUUID());
    }

    @Override
    public boolean isAfterAPetOfTheOwner() {
        LivingEntity target = mob.getTarget();
        return target instanceof OwnableEntity pet && isTamed(target) && isOwnedByTheOwner(pet) && target.isAlive()
                && target.level() == body.level();
    }

    private boolean isOwnedByTheOwner(OwnableEntity pet) {
        EntityReference<LivingEntity> tamer = pet.getOwnerReference();
        UUID id = tamer == null ? null : tamer.getUUID();
        return id != null && seat.login().hasId(id);
    }

    @Override
    public boolean isTamed() {
        return isTamed(mob);
    }

    private static boolean isTamed(Entity entity) {
        return entity instanceof TamableAnimal animal && animal.isTame()
                || entity instanceof AbstractHorse horse && horse.isTamed();
    }

    @Override
    public boolean isGolemSomebodyMade() {
        return mob instanceof IronGolem || mob instanceof SnowGolem || mob instanceof CopperGolem;
    }

    @Override
    public boolean isVillagerOrTrader() {
        return mob instanceof AbstractVillager;
    }

    @Override
    public Position at() {
        return Levels.positionOf(mob);
    }

    @Override
    public double distance() {
        return mob.position().distanceTo(body.position());
    }

    @Override
    public boolean isWithinReach(double blocks) {
        return body.getBoundingBox().inflate(blocks).intersects(mob.getBoundingBox());
    }

    @Override
    public double health() {
        return mob.getHealth();
    }

    /**
     * @platform.neoforge strike: LivingEntity#hurtServer with damageSources().mobAttack(body), for the
     *     mannequin's ATTACK_DAMAGE attribute. Tested headless with a fixed damage (damage_and_retaliation); by a
     *     companion Tested too (demo_fight, GitHub run 53082608062: three strikes of 7.0).
     */
    @Override
    public void takeHit(double damage) {
        contained.hit("a companion's hit", mob, () -> mob.hurtServer((ServerLevel) mob.level(),
                body.damageSources().mobAttack(body), (float) damage));
    }
}
