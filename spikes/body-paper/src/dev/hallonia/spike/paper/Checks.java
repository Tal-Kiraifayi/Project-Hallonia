package dev.hallonia.spike.paper;

import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Breeze;
import org.bukkit.entity.Creaking;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Drowned;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Endermite;
import org.bukkit.entity.Evoker;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Pillager;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Vex;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Witch;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** The claims from docs/v1-companion-proposal.md, one check each, through the public Paper API only. */
final class Checks {
    private static final float WALK_SPEED = 0.1F;

    private Checks() {
    }

    static List<Check> all() {
        return List.of(
                new BaselineIgnored(),
                new HuntGoal("zombie_hunt_goal", Zombie.class, 5, null),
                new HuntGoal("skeleton_hunt_goal", Skeleton.class, 8, Material.BOW),
                new HuntGoal("creeper_hunt_goal", Creeper.class, 5, null),
                new HuntGoal("spider_hunt_goal", Spider.class, 5, null),
                new HuntGoal("witch_hunt_goal", Witch.class, 8, null),
                new HuntGoal("pillager_hunt_goal", Pillager.class, 8, Material.CROSSBOW),
                new HuntGoal("vindicator_hunt_goal", Vindicator.class, 5, null),
                new HuntGoal("evoker_hunt_goal", Evoker.class, 8, null),
                new HuntGoal("ravager_hunt_goal", Ravager.class, 6, null),
                new HuntGoal("drowned_hunt_goal", Drowned.class, 5, null),
                new HuntGoal("blaze_hunt_goal", Blaze.class, 8, null),
                new HuntGoal("vex_hunt_goal", Vex.class, 5, null),
                new HuntGoal("endermite_hunt_goal", Endermite.class, 4, null),
                new HuntGoal("silverfish_hunt_goal", Silverfish.class, 4, null),
                new SetTargetOnly("zombie_set_target_only", Zombie.class),
                new SetTargetOnly("enderman_set_target_only", Enderman.class),
                new SetTargetOnly("hoglin_set_target_only", Hoglin.class),
                new SetTargetOnly("breeze_set_target_only", Breeze.class),
                new SetTargetOnly("creaking_set_target_only", Creaking.class),
                new PiglinAngryAt(),
                new WardenAnger(),
                new Walk("walk_stone", Material.STONE, false, 16.64),
                new Walk("walk_ice", Material.ICE, false, 14.68),
                new Walk("walk_water", Material.STONE, true, 7.35),
                new Obstacle("step_up_slab", Material.STONE_SLAB, false),
                new Obstacle("jump_full_block", Material.STONE, true),
                new Knockback(),
                new DamageAndRetaliation(),
                new AttackAttribute(),
                new ArmorReduces(),
                new SwingPoseAndScreens());
    }

    private static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    private static boolean isHurt(LivingEntity entity) {
        AttributeInstance max = entity.getAttribute(Attribute.MAX_HEALTH);
        return entity.isDead() || (max != null && entity.getHealth() < max.getValue());
    }

    private static DamageSource attackBy(LivingEntity attacker) {
        return DamageSource.builder(DamageType.MOB_ATTACK)
                .withCausingEntity(attacker)
                .withDirectEntity(attacker)
                .build();
    }

    /**
     * The only public way to walk a mannequin on Paper: turn it, then add to its velocity each tick by what
     * vanilla's travel() would add for a full forward input (water, ground friction or air).
     */
    private static void pushForward(Mannequin mannequin) {
        mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
        mannequin.setBodyYaw(Arena.FACING_PLUS_X);
        double acceleration = vanillaAcceleration(mannequin) * 0.98;
        mannequin.setVelocity(mannequin.getVelocity().add(new Vector(acceleration, 0.0, 0.0)));
    }

    private static double vanillaAcceleration(Mannequin mannequin) {
        if (mannequin.isInWater() || !mannequin.isOnGround()) {
            return 0.02;
        }
        Block below = mannequin.getLocation().subtract(0.0, 0.500001, 0.0).getBlock();
        float friction = below.getType().getSlipperiness();
        return WALK_SPEED * (0.21600002F / (friction * friction * friction));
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
            mannequin = arena.mannequin(0, 0);
            zombie = arena.mob(Zombie.class, 5, 0);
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

    private static final class HuntGoal implements Check {
        private final String id;
        private final Class<? extends Mob> type;
        private final int distance;
        private final Material weapon;
        private Mannequin mannequin;
        private Mob mob;
        private int acquiredAt = -1;

        HuntGoal(String id, Class<? extends Mob> type, int distance, Material weapon) {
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
            return "With a target goal added through the public goals API, this mob attacks an untouched mannequin";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            if (type == Drowned.class) {
                // Vanilla rule: by day a drowned only attacks targets that are in water, players included.
                arena.flood();
            }
            mannequin = arena.mannequin(0, 0);
            mob = arena.mob(type, distance, 0);
            if (weapon != null) {
                mob.getEquipment().setItemInMainHand(new ItemStack(weapon));
            }
            Bukkit.getMobGoals().addGoal(mob, 2, new HuntCompanionGoal(mob));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (acquiredAt < 0 && mannequin.equals(mob.getTarget())) {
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
        private final Class<? extends Mob> type;
        private Mannequin mannequin;
        private Mob mob;

        SetTargetOnly(String id, Class<? extends Mob> type) {
            this.id = id;
            this.type = type;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Calling setTarget once, with no added goal, is enough for this mob to attack";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            mob = arena.mob(type, 5, 0);
            if (mob instanceof Hoglin hoglin) {
                hoglin.setImmuneToZombification(true);
            }
            mob.setTarget(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (isHurt(mannequin)) {
                return Outcome.pass("first damage at tick " + tick + ", target still set: " + mannequin.equals(mob.getTarget()));
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no damage; target is now " + (mob.getTarget() == null ? "cleared" : "still set"));
        }
    }

    private static final class PiglinAngryAt implements Check {
        private Mannequin mannequin;

        @Override
        public String id() {
            return "piglin_angry_at_memory";
        }

        @Override
        public String claim() {
            return "A piglin attacks the mannequin when its public anger memory names it";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            Piglin piglin = arena.mob(Piglin.class, 5, 0);
            piglin.setImmuneToZombification(true);
            piglin.setMemory(MemoryKey.ANGRY_AT, mannequin.getUniqueId());
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return isHurt(mannequin) ? Outcome.pass("first damage at tick " + tick) : null;
        }
    }

    private static final class WardenAnger implements Check {
        private Mannequin mannequin;
        private Warden warden;

        @Override
        public String id() {
            return "warden_anger";
        }

        @Override
        public String claim() {
            return "A warden attacks the mannequin when its anger at it is raised through the public API";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            // Spawn extras are on: a normally spawned warden gets a dig cooldown, without which it digs away.
            warden = arena.mob(Warden.class, 5, 0, true);
            warden.setAnger(mannequin, 150);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return isHurt(mannequin) ? Outcome.pass("first damage at tick " + tick) : null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no damage; warden alive: " + !warden.isDead() + ", anger at mannequin: " + warden.getAnger(mannequin));
        }
    }

    // ---- movement ----

    private static final class Walk implements Check {
        private final String id;
        private final Material floor;
        private final boolean flooded;
        private final double neoForgeBlocks;
        private Mannequin mannequin;
        private double xAt60;

        Walk(String id, Material floor, boolean flooded, double neoForgeBlocks) {
            this.id = id;
            this.floor = floor;
            this.flooded = flooded;
            this.neoForgeBlocks = neoForgeBlocks;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Walking by added velocity covers the same distance in 80 ticks as the NeoForge input route (within 0.5 blocks)";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        public void start(Arena arena) {
            arena.floor(floor);
            if (flooded) {
                arena.flood();
            }
            mannequin = arena.mannequin(-10, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            pushForward(mannequin);
            if (tick == 60) {
                xAt60 = mannequin.getLocation().getX();
            }
            if (tick < 80) {
                return null;
            }
            double x = mannequin.getLocation().getX();
            double blocks = x - arena.x(-10);
            double drift = Math.abs(mannequin.getLocation().getZ() - arena.z(0));
            String detail = fmt("%.2f blocks in 80 ticks (NeoForge %.2f), final speed %.4f blocks/tick, drift %.3f, in water %b",
                    blocks, neoForgeBlocks, (x - xAt60) / 20.0, drift, mannequin.isInWater());
            return Math.abs(blocks - neoForgeBlocks) < 0.5 && drift < 0.5 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private static final class Obstacle implements Check {
        private final String id;
        private final Material obstacle;
        private final boolean jump;
        private Mannequin mannequin;
        private double lastX;

        Obstacle(String id, Material obstacle, boolean jump) {
            this.id = id;
            this.obstacle = obstacle;
            this.jump = jump;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return jump
                    ? "The mannequin gets over a full block when told to jump while blocked"
                    : "The mannequin steps up a half block while walking, with no jump";
        }

        @Override
        public int timeoutTicks() {
            return 140;
        }

        @Override
        public void start(Arena arena) {
            for (int dz = -1; dz <= 1; dz++) {
                arena.block(-3, 1, dz, obstacle);
            }
            mannequin = arena.mannequin(-8, 0);
            lastX = mannequin.getLocation().getX();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            double x = mannequin.getLocation().getX();
            if (jump) {
                // The API has no "blocked" flag, so no forward progress stands in for it.
                mannequin.setJumping(tick > 5 && x - lastX < 0.003);
            }
            lastX = x;
            pushForward(mannequin);
            if (x > arena.x(0)) {
                return Outcome.pass("crossed at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(fmt("stuck %.2f blocks before the obstacle", arena.x(-3) - mannequin.getLocation().getX()));
        }
    }

    private static final class Knockback implements Check {
        private Mannequin mannequin;
        private double maxSideways;

        @Override
        public String id() {
            return "knockback_while_walking";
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
            mannequin = arena.mannequin(-10, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            pushForward(mannequin);
            if (tick == 20) {
                mannequin.knockback(1.0, 0.0, -1.0);
            }
            maxSideways = Math.max(maxSideways, Math.abs(mannequin.getLocation().getZ() - arena.z(0)));
            if (tick < 50) {
                return null;
            }
            String detail = fmt("pushed %.2f blocks sideways (NeoForge 5.17)", maxSideways);
            return maxSideways > 0.5 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    // ---- combat ----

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
            return "attack() does nothing on a mannequin; a damage source naming it hurts the mob, and the mob fights back";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            zombie = arena.mob(Zombie.class, 4, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 5) {
                double before = zombie.getHealth();
                mannequin.attack(zombie);
                double afterAttack = zombie.getHealth();
                zombie.damage(4.0, attackBy(mannequin));
                strike = fmt("attack() dealt %.1f; damage source dealt %.1f", before - afterAttack, afterAttack - zombie.getHealth());
                if (afterAttack != before || zombie.getHealth() >= afterAttack) {
                    return Outcome.fail(strike);
                }
            }
            if (tick > 5 && mannequin.equals(zombie.getTarget()) && isHurt(mannequin)) {
                return Outcome.pass(strike + "; zombie hit back at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(strike + "; zombie never hit back, target set: " + mannequin.equals(zombie.getTarget()));
        }
    }

    private static final class AttackAttribute implements Check {
        private Mannequin mannequin;
        private boolean presentByDefault;
        private double bareHanded;

        @Override
        public String id() {
            return "attack_damage_attribute";
        }

        @Override
        public String claim() {
            return "An attack-damage attribute can be registered on the mannequin, and a held sword raises it";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            presentByDefault = mannequin.getAttribute(Attribute.ATTACK_DAMAGE) != null;
            if (!presentByDefault) {
                mannequin.registerAttribute(Attribute.ATTACK_DAMAGE);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            AttributeInstance attack = mannequin.getAttribute(Attribute.ATTACK_DAMAGE);
            if (attack == null) {
                return Outcome.fail("registerAttribute did not add the attribute");
            }
            if (tick == 1) {
                bareHanded = attack.getValue();
                mannequin.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
                return null;
            }
            if (tick < 6) {
                return null;
            }
            String detail = fmt("present by default: %b; bare-handed %.1f, with iron sword %.1f",
                    presentByDefault, bareHanded, attack.getValue());
            return attack.getValue() > bareHanded ? Outcome.pass(detail) : Outcome.fail(detail);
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
            bare = arena.mannequin(0, -3);
            armoured = arena.mannequin(0, 3);
            attacker = arena.mannequin(6, 0);
            armoured.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
            armoured.getEquipment().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
            armoured.getEquipment().setLeggings(new ItemStack(Material.IRON_LEGGINGS));
            armoured.getEquipment().setBoots(new ItemStack(Material.IRON_BOOTS));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 6) {
                return null;
            }
            double bareLoss = hit(bare);
            double armouredLoss = hit(armoured);
            String detail = fmt("10 damage: bare lost %.1f, in iron armour lost %.1f", bareLoss, armouredLoss);
            return bareLoss > 0 && armouredLoss < bareLoss ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private double hit(Mannequin target) {
            double before = target.getHealth();
            target.damage(10.0, attackBy(attacker));
            return before - target.getHealth();
        }
    }

    // ---- server-side state only; a person must confirm what a client shows ----

    private static final class SwingPoseAndScreens implements Check {
        private Mannequin mannequin;

        @Override
        public String id() {
            return "swing_pose_and_screens";
        }

        @Override
        public String claim() {
            return "The server accepts an arm swing, a sleeping pose, a name, a hidden label, and can create an inventory and a trade screen";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 1) {
                mannequin.swingMainHand();
                mannequin.setPose(Pose.SLEEPING);
                mannequin.customName(Component.text("Ranger"));
                mannequin.setDescription(null);
                Bukkit.createInventory(null, 45, Component.text("Ranger's pack"));
                Bukkit.createMerchant(Component.text("Ranger"));
                return null;
            }
            if (tick < 5) {
                return null;
            }
            boolean sleeping = mannequin.getPose() == Pose.SLEEPING;
            String detail = "no call threw; pose still sleeping after 4 ticks: " + sleeping
                    + "; label hidden: " + (mannequin.getDescription() == null);
            return sleeping ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
