package dev.hallonia.spike;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The claims from docs/v1-companion-proposal.md, one check each. */
final class Checks {
    private static final float WALK_SPEED = 0.1F;

    private Checks() {
    }

    static List<Check> all() {
        return List.of(
                new BaselineIgnored(),
                new TargetGoal("zombie_hunt_goal", EntityTypes.ZOMBIE, 5, null),
                new TargetGoal("skeleton_hunt_goal", EntityTypes.SKELETON, 8, Items.BOW),
                new TargetGoal("creeper_hunt_goal", EntityTypes.CREEPER, 5, null),
                new TargetGoal("spider_hunt_goal", EntityTypes.SPIDER, 5, null),
                new TargetGoal("witch_hunt_goal", EntityTypes.WITCH, 8, null),
                new TargetGoal("pillager_hunt_goal", EntityTypes.PILLAGER, 8, Items.CROSSBOW),
                new TargetGoal("vindicator_hunt_goal", EntityTypes.VINDICATOR, 5, null),
                new TargetGoal("evoker_hunt_goal", EntityTypes.EVOKER, 8, null),
                new TargetGoal("ravager_hunt_goal", EntityTypes.RAVAGER, 6, null),
                new TargetGoal("drowned_hunt_goal", EntityTypes.DROWNED, 5, null),
                new TargetGoal("blaze_hunt_goal", EntityTypes.BLAZE, 8, null),
                new TargetGoal("vex_hunt_goal", EntityTypes.VEX, 5, null),
                new TargetGoal("endermite_hunt_goal", EntityTypes.ENDERMITE, 4, null),
                new TargetGoal("silverfish_hunt_goal", EntityTypes.SILVERFISH, 4, null),
                new SetTargetOnly("zombie_set_target_only", EntityTypes.ZOMBIE),
                new SetTargetOnly("enderman_set_target_only", EntityTypes.ENDERMAN),
                new Walk("walk_by_input", Drive.INPUT),
                new Walk("walk_by_velocity", Drive.VELOCITY),
                new WalkParity("walk_parity_ice", Surface.ICE),
                new WalkParity("walk_parity_water", Surface.WATER),
                new StepSlab(),
                new JumpBlock(),
                new Knockback("knockback_input", Drive.INPUT),
                new Knockback("knockback_velocity", Drive.VELOCITY),
                new DamageAndRetaliation(),
                new AttackAttribute(),
                new ArmorReduces(),
                new BrainAttach(),
                new PiglinAngryAt(),
                new BrainTarget("hoglin_attack_target_memory", EntityTypes.HOGLIN),
                new BrainTarget("breeze_attack_target_memory", EntityTypes.BREEZE),
                new BrainTarget("creaking_attack_target_memory", EntityTypes.CREAKING),
                new BrainTarget("warden_attack_target", EntityTypes.WARDEN),
                new SwingAndPose());
    }

    /** The two ways of making a mannequin walk toward +X. */
    enum Drive {
        /**
         * NeoForge adapter: feed the vanilla movement input, as a mob's move control does.
         *
         * @platform.neoforge walk: Write the game's movement input (zza, xxa) and setSpeed; the game's own travel()
         *     does the rest. Tested on 26.1.2.
         */
        INPUT {
            @Override
            void push(Mannequin mannequin) {
                mannequin.zza = 1.0F;
                mannequin.setSpeed(WALK_SPEED);
            }
        },
        /** Paper adapter: the only public route is to add to velocity each tick. */
        VELOCITY {
            @Override
            void push(Mannequin mannequin) {
                double acceleration = vanillaAcceleration(mannequin) * 0.98;
                Vec3 velocity = mannequin.getDeltaMovement();
                mannequin.setDeltaMovement(velocity.x + acceleration, velocity.y, velocity.z);
                mannequin.needsSync = true;
            }
        };

        abstract void push(Mannequin mannequin);

        /** What vanilla's travel() would add for a full forward input: water, ground friction or air. */
        private static double vanillaAcceleration(Mannequin mannequin) {
            if (mannequin.isInWater() || !mannequin.onGround()) {
                return 0.02;
            }
            float friction = mannequin.level()
                    .getBlockState(mannequin.getBlockPosBelowThatAffectsMyMovement())
                    .getBlock()
                    .getFriction();
            return WALK_SPEED * (0.21600002F / (friction * friction * friction));
        }
    }

    enum Surface {
        ICE,
        WATER
    }

    private static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    /** One block of water over the whole floor, walled in so it does not flow off the platform. */
    private static void flood(Arena arena) {
        for (int dx = -15; dx <= 15; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                boolean edge = Math.abs(dx) == 15 || Math.abs(dz) == 6;
                arena.block(dx, 1, dz, (edge ? Blocks.STONE : Blocks.WATER).defaultBlockState());
            }
        }
    }

    private static boolean isHurt(LivingEntity entity) {
        return !entity.isAlive() || entity.getHealth() < entity.getMaxHealth();
    }

    // ---- mob targeting ----

    private static final class BaselineIgnored implements Check {
        private Mannequin mannequin;
        private Mob zombie;

        @Override
        public String id() {
            return "baseline_zombie_ignores";
        }

        @Override
        public String claim() {
            return "Without help, a zombie ignores a mannequin 5 blocks away";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            zombie = arena.mob(EntityTypes.ZOMBIE, 5, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (zombie.getTarget() != null || isHurt(mannequin)) {
                return Outcome.fail("zombie reacted at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.pass("no target and no damage for " + timeoutTicks() + " ticks");
        }
    }

    /**
     * @platform.neoforge mob-targeting: Add the game's own NearestAttackableTargetGoal for Mannequin to the mob's
     *     public targetSelector; no goal of our own is needed. Tested on 26.1.2 for 14 mob types.
     */
    private static final class TargetGoal implements Check {
        private final String id;
        private final EntityType<? extends Mob> type;
        private final int distance;
        private final net.minecraft.world.item.Item weapon;
        private Mannequin mannequin;
        private Mob mob;
        private int acquiredAt = -1;

        TargetGoal(String id, EntityType<? extends Mob> type, int distance, net.minecraft.world.item.Item weapon) {
            this.id = id;
            this.type = type;
            this.distance = distance;
            this.weapon = weapon;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "With vanilla's own target goal added, this mob attacks an untouched mannequin";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            if (type == EntityTypes.DROWNED) {
                // Vanilla rule: by day a drowned only attacks targets that are in water, players included.
                flood(arena);
            }
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            mob = arena.mob(type, distance, 0);
            if (weapon != null) {
                mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
            }
            mob.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(mob, Mannequin.class, true));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (acquiredAt < 0 && mob.getTarget() == mannequin) {
                acquiredAt = tick;
            }
            if (isHurt(mannequin)) {
                return Outcome.pass(fmt("targeted at tick %d, first damage at tick %d, mannequin health %.1f",
                        acquiredAt, tick, mannequin.getHealth()));
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(acquiredAt < 0 ? "never targeted" : "targeted at tick " + acquiredAt + " but no damage");
        }
    }

    private static final class SetTargetOnly implements Check {
        private final String id;
        private final EntityType<? extends Mob> type;
        private Mannequin mannequin;
        private Mob mob;

        SetTargetOnly(String id, EntityType<? extends Mob> type) {
            this.id = id;
            this.type = type;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Setting this mob's target once, with no added goal, is enough for it to attack (the Paper route)";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            mob = arena.mob(type, 5, 0);
            mob.setTarget(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (isHurt(mannequin)) {
                return Outcome.pass("first damage at tick " + tick + ", target still set: " + (mob.getTarget() == mannequin));
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no damage; target is now " + (mob.getTarget() == null ? "cleared" : "still set"));
        }
    }

    // ---- movement ----

    private static void face(Mannequin mannequin, float yaw) {
        mannequin.setYRot(yaw);
        mannequin.setYHeadRot(yaw);
        mannequin.setYBodyRot(yaw);
    }

    private static final class Walk implements Check {
        private final String id;
        private final Drive drive;
        private Mannequin mannequin;
        private double startX;
        private double xAt60;

        Walk(String id, Drive drive) {
            this.id = id;
            this.drive = drive;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "The mannequin walks in a straight line at player walking speed (about 0.21 blocks a tick)";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(-10, 0, Arena.FACING_PLUS_X);
            startX = mannequin.getX();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            face(mannequin, Arena.FACING_PLUS_X);
            drive.push(mannequin);
            if (tick == 60) {
                xAt60 = mannequin.getX();
            }
            if (tick < 80) {
                return null;
            }
            double speed = (mannequin.getX() - xAt60) / 20.0;
            double drift = Math.abs(mannequin.getZ() - arena.z(0));
            String detail = fmt("speed %.4f blocks/tick, %.2f blocks in 80 ticks, sideways drift %.3f, on ground %b",
                    speed, mannequin.getX() - startX, drift, mannequin.onGround());
            boolean ok = speed > 0.19 && speed < 0.24 && drift < 0.5;
            return ok ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private static final class WalkParity implements Check {
        private final String id;
        private final Surface surface;
        private Mannequin byInput;
        private Mannequin byVelocity;

        WalkParity(String id, Surface surface) {
            this.id = id;
            this.surface = surface;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "On this surface the velocity route (Paper) ends within 0.3 blocks of the input route (NeoForge)";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        public void start(Arena arena) {
            if (surface == Surface.WATER) {
                flood(arena);
            } else {
                for (int dx = -15; dx <= 15; dx++) {
                    for (int dz = -6; dz <= 6; dz++) {
                        arena.block(dx, 0, dz, Blocks.ICE.defaultBlockState());
                    }
                }
            }
            byInput = arena.mannequin(-10, -3, Arena.FACING_PLUS_X);
            byVelocity = arena.mannequin(-10, 3, Arena.FACING_PLUS_X);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            face(byInput, Arena.FACING_PLUS_X);
            face(byVelocity, Arena.FACING_PLUS_X);
            Drive.INPUT.push(byInput);
            Drive.VELOCITY.push(byVelocity);
            if (tick < 80) {
                return null;
            }
            double input = byInput.getX() - arena.x(-10);
            double velocity = byVelocity.getX() - arena.x(-10);
            String detail = fmt("after 80 ticks: input route %.2f blocks, velocity route %.2f blocks, in water %b",
                    input, velocity, byInput.isInWater());
            return input > 1.0 && Math.abs(input - velocity) < 0.3 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private abstract static class Obstacle implements Check {
        protected Mannequin mannequin;

        @Override
        public int timeoutTicks() {
            return 140;
        }

        @Override
        public void start(Arena arena) {
            for (int dz = -1; dz <= 1; dz++) {
                placeObstacle(arena, dz);
            }
            mannequin = arena.mannequin(-8, 0, Arena.FACING_PLUS_X);
        }

        protected abstract void placeObstacle(Arena arena, int dz);

        protected void steer() {
            face(mannequin, Arena.FACING_PLUS_X);
            Drive.INPUT.push(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            steer();
            if (mannequin.getX() > arena.x(0)) {
                return Outcome.pass("crossed at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(fmt("stuck %.2f blocks before the obstacle", arena.x(-3) - mannequin.getX()));
        }
    }

    private static final class StepSlab extends Obstacle {
        @Override
        public String id() {
            return "step_up_slab";
        }

        @Override
        public String claim() {
            return "The mannequin steps up a half block while walking, with no jump";
        }

        @Override
        protected void placeObstacle(Arena arena, int dz) {
            arena.block(-3, 1, dz, Blocks.STONE_SLAB.defaultBlockState());
        }
    }

    private static final class JumpBlock extends Obstacle {
        @Override
        public String id() {
            return "jump_full_block";
        }

        @Override
        public String claim() {
            return "The mannequin gets over a full block when told to jump on collision";
        }

        @Override
        protected void placeObstacle(Arena arena, int dz) {
            arena.block(-3, 1, dz, Blocks.STONE.defaultBlockState());
        }

        /**
         * @platform.neoforge jump-when-blocked: Read the entity's public horizontalCollision field. Tested on 26.1.2.
         */
        @Override
        protected void steer() {
            super.steer();
            mannequin.setJumping(mannequin.horizontalCollision);
        }
    }

    private static final class Knockback implements Check {
        private final String id;
        private final Drive drive;
        private Mannequin mannequin;
        private double maxSideways;

        Knockback(String id, Drive drive) {
            this.id = id;
            this.drive = drive;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "A knockback while walking still moves the mannequin sideways (steering does not cancel it)";
        }

        @Override
        public int timeoutTicks() {
            return 80;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(-10, 0, Arena.FACING_PLUS_X);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            face(mannequin, Arena.FACING_PLUS_X);
            drive.push(mannequin);
            if (tick == 20) {
                mannequin.knockback(1.0, 0.0, -1.0, mannequin.damageSources().generic(), 0.0F);
            }
            maxSideways = Math.max(maxSideways, Math.abs(mannequin.getZ() - arena.z(0)));
            if (tick < 50) {
                return null;
            }
            String detail = fmt("pushed %.2f blocks sideways", maxSideways);
            return maxSideways > 0.5 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    // ---- combat ----

    /**
     * @platform.neoforge strike: target.hurtServer(level, body.damageSources().mobAttack(body), amount).
     *     Tested on 26.1.2.
     */
    private static final class DamageAndRetaliation implements Check {
        private Mannequin mannequin;
        private Mob zombie;
        private String strike = "";

        @Override
        public String id() {
            return "damage_and_retaliation";
        }

        @Override
        public String claim() {
            return "The vanilla attack call does nothing on a mannequin; a damage source naming it hurts the mob, and the mob fights back";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            zombie = arena.mob(EntityTypes.ZOMBIE, 4, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 5) {
                float before = zombie.getHealth();
                boolean vanillaAttackHit = mannequin.doHurtTarget(arena.level, zombie);
                float afterVanilla = zombie.getHealth();
                zombie.hurtServer(arena.level, mannequin.damageSources().mobAttack(mannequin), 4.0F);
                strike = fmt("vanilla attack returned %b and dealt %.1f; damage source dealt %.1f",
                        vanillaAttackHit, before - afterVanilla, afterVanilla - zombie.getHealth());
                if (vanillaAttackHit || afterVanilla != before || zombie.getHealth() >= afterVanilla) {
                    return Outcome.fail(strike);
                }
            }
            if (tick > 5 && zombie.getTarget() == mannequin && isHurt(mannequin)) {
                return Outcome.pass(strike + "; zombie hit back at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(strike + "; zombie never hit back, target set: " + (zombie.getTarget() == mannequin));
        }
    }

    private static final class AttackAttribute implements Check {
        private Mannequin mannequin;
        private double bareHanded;

        @Override
        public String id() {
            return "attack_damage_attribute";
        }

        @Override
        public String claim() {
            return "An attack-damage attribute can be added to the mannequin, and a held sword raises it";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (!mannequin.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
                return Outcome.fail("the mannequin has no attack-damage attribute");
            }
            if (tick == 1) {
                bareHanded = mannequin.getAttributeValue(Attributes.ATTACK_DAMAGE);
                mannequin.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                return null;
            }
            if (tick < 6) {
                return null;
            }
            double withSword = mannequin.getAttributeValue(Attributes.ATTACK_DAMAGE);
            String detail = fmt("bare-handed %.1f, with iron sword %.1f", bareHanded, withSword);
            return withSword > bareHanded ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private static final class ArmorReduces implements Check {
        private Mannequin bare;
        private Mannequin armoured;
        private Mannequin attacker;

        @Override
        public String id() {
            return "armour_reduces_damage";
        }

        @Override
        public String claim() {
            return "Worn armour reduces the damage a mannequin takes";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            bare = arena.mannequin(0, -3, Arena.FACING_PLUS_X);
            armoured = arena.mannequin(0, 3, Arena.FACING_PLUS_X);
            attacker = arena.mannequin(6, 0, Arena.FACING_PLUS_X);
            armoured.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            armoured.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            armoured.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            armoured.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 6) {
                return null;
            }
            float bareLoss = hit(arena, bare);
            float armouredLoss = hit(arena, armoured);
            String detail = fmt("10 damage: bare lost %.1f, in iron armour lost %.1f (armour value %.0f)",
                    bareLoss, armouredLoss, armoured.getAttributeValue(Attributes.ARMOR));
            return bareLoss > 0 && armouredLoss < bareLoss ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private float hit(Arena arena, Mannequin target) {
            float before = target.getHealth();
            target.hurtServer(arena.level, attacker.damageSources().mobAttack(attacker), 10.0F);
            return before - target.getHealth();
        }
    }

    // ---- villager-style brain ----

    /**
     * @platform.neoforge villager-brain: A real game Brain works on a mannequin only if it replaces the entity's
     *     own protected brain field, which needs an access transformer. Tested on 26.1.2 with reflection standing in.
     * @platform.paper villager-brain: The same replacement needs server internals, against the public-API rule.
     *     Not attempted.
     */
    private static final class BrainAttach implements Check {
        private Mannequin mannequin;
        private Mob zombie;
        private Brain<Mannequin> brain;

        @Override
        public String id() {
            return "vanilla_brain_on_mannequin";
        }

        @Override
        public String claim() {
            return "A real vanilla Brain runs on a mannequin once it replaces the entity's own (protected) brain field";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            zombie = arena.mob(EntityTypes.ZOMBIE, 3, 0);
            zombie.setNoAi(true);
            // Sensors do not register the memories they write, so the memory list has to be given.
            brain = Brain.<Mannequin>provider(
                            List.of(
                                    MemoryModuleType.NEAREST_LIVING_ENTITIES,
                                    MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
                                    MemoryModuleType.HURT_BY,
                                    MemoryModuleType.HURT_BY_ENTITY),
                            List.of(SensorType.NEAREST_LIVING_ENTITIES, SensorType.HURT_BY),
                            body -> List.of())
                    .makeBrain(mannequin, Brain.Packed.EMPTY);
            // Vanilla sensors write to body.getBrain(), not to the brain that ticks them, so a brain held
            // beside the entity stays empty. The field is protected: a real mod would need an access
            // transformer (NeoForge) or internals (Paper). Reflection stands in for that here.
            try {
                java.lang.reflect.Field own = LivingEntity.class.getDeclaredField("brain");
                own.setAccessible(true);
                own.set(mannequin, brain);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("could not replace the mannequin's own brain: " + e, e);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 20) {
                mannequin.hurtServer(arena.level, zombie.damageSources().mobAttack(zombie), 1.0F);
            }
            brain.tick(arena.level, mannequin);
            if (tick < 45) {
                return null;
            }
            Optional<List<LivingEntity>> nearby = brain.getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES);
            boolean seesZombie = nearby.map(list -> list.contains(zombie)).orElse(false);
            boolean remembersAttacker = brain.getMemory(MemoryModuleType.HURT_BY_ENTITY).map(zombie::equals).orElse(false);
            String detail = "nearest-entities sensor sees the zombie: " + seesZombie
                    + "; hurt-by sensor remembers the attacker: " + remembersAttacker;
            return seesZombie ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private static final class PiglinAngryAt implements Check {
        private Mannequin mannequin;
        private Piglin piglin;

        @Override
        public String id() {
            return "piglin_angry_at_memory";
        }

        @Override
        public String claim() {
            return "A brain-based mob (piglin) attacks the mannequin when its anger memory names it";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            piglin = arena.mob(EntityTypes.PIGLIN, 5, 0);
            piglin.setImmuneToZombification(true);
            piglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, mannequin.getUUID(), 600L);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return isHurt(mannequin) ? Outcome.pass("first damage at tick " + tick) : null;
        }
    }

    /**
     * @platform.neoforge brain-mobs: Set the mob's ATTACK_TARGET or ANGRY_AT memory directly; the warden through
     *     increaseAngerAt and setAttackTarget. Piglin, hoglin and warden Tested on 26.1.2.
     */
    private static final class BrainTarget implements Check {
        private final String id;
        private final EntityType<? extends Mob> type;
        private Mannequin mannequin;
        private Mob mob;

        BrainTarget(String id, EntityType<? extends Mob> type) {
            this.id = id;
            this.type = type;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "This brain-based mob attacks the mannequin when its attack target is set directly";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            mob = arena.mob(type, 5, 0);
            if (mob instanceof Hoglin hoglin) {
                hoglin.setImmuneToZombification(true);
            }
            if (mob instanceof Warden warden) {
                // A normally spawned warden gets this memory; without it the warden digs away at once.
                warden.getBrain().setMemoryWithExpiry(MemoryModuleType.DIG_COOLDOWN, net.minecraft.util.Unit.INSTANCE, 1200L);
                // The warden drops any target it is not angry at; vanilla raises anger the same way when it is hit.
                warden.increaseAngerAt(mannequin, 150, false);
                warden.setAttackTarget(mannequin);
            } else {
                mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, mannequin);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return isHurt(mannequin) ? Outcome.pass("first damage at tick " + tick) : null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            boolean stillSet = mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).isPresent();
            return Outcome.fail("no damage; attack-target memory still set: " + stillSet);
        }
    }

    // ---- animation state (server side only; a person must confirm it is visible) ----

    private static final class SwingAndPose implements Check {
        private Mannequin mannequin;
        private boolean swingStarted;

        @Override
        public String id() {
            return "swing_and_sleep_pose";
        }

        @Override
        public String claim() {
            return "The server accepts an arm swing and a sleeping pose on a mannequin";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 1) {
                mannequin.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                swingStarted = mannequin.isSwinging();
                mannequin.setPose(Pose.SLEEPING);
                return null;
            }
            if (tick < 5) {
                return null;
            }
            boolean sleeping = mannequin.getPose() == Pose.SLEEPING;
            String detail = "swing started: " + swingStarted + "; pose still sleeping after 4 ticks: " + sleeping;
            return swingStarted && sleeping ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
