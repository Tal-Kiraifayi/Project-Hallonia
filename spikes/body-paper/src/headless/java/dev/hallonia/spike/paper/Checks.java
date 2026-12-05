package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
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
import org.bukkit.entity.Slime;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Vex;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Witch;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** The claims from docs/v1-companion-proposal.md, one check each, through the public Paper API only. */
final class Checks {
    private Checks() {
    }

    static List<Check> all() {
        List<Check> checks = new ArrayList<>(List.of(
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
                new SwingPoseAndScreens(),
                new FollowOverWall(),
                new DemoBody(),
                new PackWornRow(),
                new ShieldBlocks(false),
                new ShieldBlocks(true),
                new ShieldAgainstZombie(),
                new EatBread(),
                new DemoMeal(),
                new SleepSpot(true),
                new SleepSpot(false),
                new SlimeTouch()));
        checks.addAll(DemoChecks.all());
        checks.addAll(HungerChecks.all());
        checks.addAll(CraftChecks.all());
        checks.addAll(GatherChecks.all());
        return checks;
    }

    static String fmt(String pattern, Object... args) {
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

    static void listen(Listener listener) {
        Bukkit.getPluginManager().registerEvents(listener, JavaPlugin.getPlugin(SpikePlugin.class));
    }

    /** A bed with its foot at dx 0 and its head at dx 1. Returns the head block. */
    static Block placeBed(Arena arena, int dz, boolean occupied) {
        Block head = null;
        for (Bed.Part part : Bed.Part.values()) {
            Block block = arena.at(part == Bed.Part.HEAD ? 1 : 0, dz, 0.0F).getBlock();
            Bed bed = (Bed) Material.RED_BED.createBlockData();
            bed.setFacing(BlockFace.EAST);
            bed.setPart(part);
            bed.setOccupied(occupied);
            block.setBlockData(bed, false);
            head = part == Bed.Part.HEAD ? block : head;
        }
        return head;
    }

    /** Full forward input along +X, through the same walking rule the demo companion uses. */
    private static void pushForward(Mannequin mannequin) {
        mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
        Walker.step(mannequin, Arena.FACING_PLUS_X, Walker.WALK_SPEED);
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
            HuntCompanionGoal.attachTo(mob);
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
            return "The server accepts an arm swing, a sleeping pose, a name, a hidden label and a built-in skin, and can create an inventory and a trade screen";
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
                mannequin.setProfile(Skins.builtIn(Skins.DEFAULT_BUILT_IN));
                new CompanionPack("Ranger").dress(mannequin);
                Bukkit.createInventory(null, 45, Component.text("Ranger's pack"));
                Bukkit.createMerchant(Component.text("Ranger"));
                return null;
            }
            if (tick < 5) {
                return null;
            }
            boolean sleeping = mannequin.getPose() == Pose.SLEEPING;
            boolean skinned = mannequin.getProfile().skinPatch().body() != null;
            String detail = "no call threw; pose still sleeping after 4 ticks: " + sleeping
                    + "; label hidden: " + (mannequin.getDescription() == null)
                    + "; built-in skin kept: " + skinned;
            return sleeping && skinned ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    // ---- demo steering ----

    /** The steering the visual demo uses, proven without a client: follow a leader over a wall and stop short of it. */
    private static final class FollowOverWall implements Check {
        private static final int WALL_DX = -3;
        private FollowSteering steering;
        private Mannequin follower;
        private Mannequin leader;
        private int arrivedAtTick = -1;

        @Override
        public String id() {
            return "follow_over_wall";
        }

        @Override
        public String claim() {
            return "The demo steering follows a leader 18 blocks away over a full-block wall and stops about 3 blocks short";
        }

        @Override
        public int timeoutTicks() {
            return 240;
        }

        @Override
        public void start(Arena arena) {
            for (int dz = -6; dz <= 6; dz++) {
                arena.block(WALL_DX, 1, dz, Material.STONE);
            }
            follower = arena.mannequin(-10, 0);
            leader = arena.mannequin(8, 0);
            steering = new FollowSteering(follower);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            steering.tick(leader.getLocation());
            double distance = FollowSteering.horizontalDistance(follower.getLocation(), leader.getLocation());
            if (arrivedAtTick < 0 && distance <= FollowSteering.STOP_DISTANCE) {
                arrivedAtTick = tick;
            }
            if (arrivedAtTick < 0 || tick < arrivedAtTick + 40) {
                return null;
            }
            boolean overWall = follower.getLocation().getX() > arena.x(WALL_DX) + 1.0;
            boolean stoppedShort = distance > 1.5 && distance <= FollowSteering.STOP_DISTANCE;
            String detail = fmt("arrived at tick %d, standing %.2f blocks from the leader 40 ticks later, over the wall: %b",
                    arrivedAtTick, distance, overWall);
            return overWall && stoppedShort ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(fmt("never arrived; %.2f blocks from the leader",
                    FollowSteering.horizontalDistance(follower.getLocation(), leader.getLocation())));
        }
    }

    /** The body the visual demo spawns on join, proven without a client so a join does not fail on first use. */
    private static final class DemoBody implements Check {
        private Mannequin body;

        @Override
        public String id() {
            return "demo_body";
        }

        @Override
        public String claim() {
            return "The demo's body spawns named, skinned and unsaved, and its pack's iron kit shows on the body and in its attack damage";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            body = arena.track(DemoCompanion.spawnBody(arena.at(0, 0, Arena.FACING_PLUS_X), Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            CompanionPack pack = new CompanionPack(DemoCompanion.NAME);
            pack.giveIronKit();
            pack.dress(body);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 3) {
                return null;
            }
            double attack = body.getAttribute(Attribute.ATTACK_DAMAGE).getValue();
            Material helmet = body.getEquipment().getHelmet().getType();
            Material held = body.getEquipment().getItemInMainHand().getType();
            boolean ok = !body.isPersistent() && body.isCustomNameVisible() && attack == 7.0
                    && helmet == Material.IRON_HELMET && held == Material.IRON_SWORD;
            String detail = fmt("saved with world: %b, name shown: %b, helmet %s, holding %s, attack damage %.1f",
                    body.isPersistent(), body.isCustomNameVisible(), helmet, held, attack);
            return ok ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /** The pack screen's worn row, without a client: gear put in the wrong slot ends up worn in the right one. */
    private static final class PackWornRow implements Check {
        private static final int HELMET_SLOT = 36;
        private static final int CHESTPLATE_SLOT = 37;
        private static final int BOOTS_SLOT = 39;
        private Mannequin body;
        private CompanionPack pack;
        private boolean refusedWrongSlot;
        private boolean shieldWentOn;
        private int homeless;

        @Override
        public String id() {
            return "pack_worn_row";
        }

        @Override
        public String claim() {
            return "A helmet put in the boots slot is worn as a helmet, a block put in the helmet slot goes to the pack, and slot markers are never worn";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            body = arena.track(DemoCompanion.spawnBody(arena.at(0, 0, Arena.FACING_PLUS_X), Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            pack = new CompanionPack(DemoCompanion.NAME);
            pack.getInventory().setItem(BOOTS_SLOT, new ItemStack(Material.IRON_HELMET));
            pack.getInventory().setItem(HELMET_SLOT, new ItemStack(Material.DIRT));
            homeless = pack.tidy().size();
            refusedWrongSlot = !pack.wear(CHESTPLATE_SLOT, new ItemStack(Material.IRON_BOOTS));
            shieldWentOn = pack.wearIfFree(new ItemStack(Material.SHIELD));
            pack.dress(body);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 3) {
                return null;
            }
            Material helmet = typeOf(body.getEquipment().getHelmet());
            Material chestplate = typeOf(body.getEquipment().getChestplate());
            Material boots = typeOf(body.getEquipment().getBoots());
            Material offHand = typeOf(body.getEquipment().getItemInOffHand());
            boolean dirtInPack = pack.getInventory().first(Material.DIRT) >= 0 && pack.getInventory().first(Material.DIRT) < HELMET_SLOT;
            boolean ok = helmet == Material.IRON_HELMET && chestplate == Material.AIR && boots == Material.AIR
                    && offHand == Material.SHIELD && dirtInPack && refusedWrongSlot && shieldWentOn && homeless == 0;
            String detail = fmt("wearing helmet %s, chestplate %s, boots %s, off hand %s; dirt moved to pack: %b, boots refused in chestplate slot: %b, left over: %d",
                    helmet, chestplate, boots, offHand, dirtInPack, refusedWrongSlot, homeless);
            return ok ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private static Material typeOf(ItemStack item) {
            return item == null ? Material.AIR : item.getType();
        }
    }

    // ---- item use ----

    /**
     * A raised shield, through the same item-use call a player's client triggers. With the plugin's shield
     * rule it must block; without it, the check records what Paper alone does for a mannequin.
     */
    private static final class ShieldBlocks implements Check {
        private static final double HIT = 6.0;
        private static final int HIT_AT_TICK = 12;
        private final boolean withRule;
        private Mannequin facing;
        private Mannequin turnedAway;
        private Mannequin lowered;
        private Mannequin attacker;

        ShieldBlocks(boolean withRule) {
            this.withRule = withRule;
        }

        @Override
        public String id() {
            return withRule ? "shield_rule_blocks" : "shield_alone_blocks";
        }

        @Override
        public String claim() {
            return (withRule ? "With the plugin's shield rule, a" : "With no help from the plugin, a")
                    + " mannequin that raises a shield takes nothing from a hit in front of it, and full damage from behind or with the shield down";
        }

        @Override
        public int timeoutTicks() {
            return 30;
        }

        @Override
        public void start(Arena arena) {
            attacker = arena.mannequin(3, 0);
            facing = withShield(arena.mannequin(0, 0));
            turnedAway = withShield(arena.mannequin(6, 0));
            lowered = withShield(arena.mannequin(0, 3));
        }

        private Mannequin withShield(Mannequin mannequin) {
            if (!withRule) {
                // The shield rule only acts on tagged companions.
                Companions.unmark(mannequin);
            }
            mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
            mannequin.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            return mannequin;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 1) {
                facing.startUsingItem(EquipmentSlot.OFF_HAND);
                turnedAway.startUsingItem(EquipmentSlot.OFF_HAND);
            }
            if (tick < HIT_AT_TICK) {
                return null;
            }
            boolean raised = facing.isHandRaised();
            double fromFront = hit(facing);
            double fromBehind = hit(turnedAway);
            double shieldDown = hit(lowered);
            int wear = facing.getEquipment().getItemInOffHand().getDataOrDefault(DataComponentTypes.DAMAGE, 0);
            String detail = fmt("shield up after %d ticks: %b; %.0f damage from the front lost %.1f, from behind %.1f, shield down %.1f; shield wear %d",
                    HIT_AT_TICK - 1, raised, HIT, fromFront, fromBehind, shieldDown, wear);
            return raised && fromFront == 0.0 && fromBehind > 0.0 && shieldDown > 0.0 ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private double hit(Mannequin target) {
            double before = target.getHealth();
            target.damage(HIT, attackBy(attacker));
            return before - target.getHealth();
        }
    }

    /** The same shield, with the rule, against a real mob's own attack: held up and turned towards it every tick. */
    private static final class ShieldAgainstZombie implements Check, Listener {
        private Mannequin mannequin;
        private Mob zombie;
        private int blockedHits;

        @Override
        public String id() {
            return "shield_against_zombie";
        }

        @Override
        public String claim() {
            return "With the plugin's shield rule, a zombie's hits do nothing to a mannequin that keeps a raised shield turned towards it";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            mannequin.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            zombie = arena.mob(Zombie.class, 4, 0);
            HuntCompanionGoal.attachTo(zombie);
            listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (event.getEntity().equals(mannequin) && event.getFinalDamage() == 0.0) {
                blockedHits++;
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            float yaw = FollowSteering.yawTowards(mannequin.getLocation(), zombie.getLocation());
            mannequin.setRotation(yaw, 0.0F);
            if (!mannequin.hasActiveItem()) {
                mannequin.startUsingItem(EquipmentSlot.OFF_HAND);
            }
            if (isHurt(mannequin)) {
                HandlerList.unregisterAll(this);
                return Outcome.fail(fmt("hurt at tick %d after %d blocked hits, health %.1f", tick, blockedHits, mannequin.getHealth()));
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            String detail = fmt("%d hits blocked and no health lost in %d ticks", blockedHits, timeoutTicks());
            return blockedHits > 0 ? Outcome.pass(detail) : Outcome.fail(detail + "; the zombie never landed a hit to block");
        }
    }

    /** Eating, through the same item-use call. What the game does for a non-player is the finding. */
    private static final class EatBread implements Check {
        private static final int PIECES = 2;
        private static final int START_AT_TICK = 2;
        private Mannequin mannequin;
        private double healthBefore;

        @Override
        public String id() {
            return "eat_bread";
        }

        @Override
        public String claim() {
            return "A hurt mannequin told to use bread eats it: the game runs the 32-tick meal and uses up one piece";
        }

        @Override
        public int timeoutTicks() {
            return 80;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            mannequin.getEquipment().setItemInMainHand(new ItemStack(Material.BREAD, PIECES));
            mannequin.damage(8.0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < START_AT_TICK) {
                return null;
            }
            if (tick == START_AT_TICK) {
                healthBefore = mannequin.getHealth();
                mannequin.startUsingItem(EquipmentSlot.HAND);
                return mannequin.hasActiveItem() ? null : Outcome.fail("startUsingItem did not start a meal");
            }
            if (mannequin.hasActiveItem()) {
                return null;
            }
            int mealTicks = tick - START_AT_TICK;
            int left = mannequin.getEquipment().getItemInMainHand().getAmount();
            String detail = fmt("meal ended by itself after %d ticks, %d of %d pieces left, health %.1f before and %.1f after (the game feeds only players)",
                    mealTicks, left, PIECES, healthBefore, mannequin.getHealth());
            return left == PIECES - 1 && Math.abs(mealTicks - 32) <= 2 ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("still eating after " + timeoutTicks() + " ticks");
        }
    }

    /**
     * The demo's own eating rule, without a client. Rewritten for V2: a meal gives food level and saturation
     * to the companion's hunger, and no health. Healing is hunger's job now (see HungerChecks).
     */
    private static final class DemoMeal implements Check {
        private static final double HEALTH_AT_START = 9.0;
        private static final int FOOD_AT_START = 12;
        private final List<String> said = new ArrayList<>();
        private final Hunger hunger = new Hunger();
        private Mannequin body;
        private CompanionPack pack;
        private Meal meal;

        @Override
        public String id() {
            return "demo_meal";
        }

        @Override
        public String claim() {
            return "The demo companion, hurt and at 12 of 20 food, eats two of its 8 bread: its food level goes to 20 and its saturation to 12, "
                    + "the meals themselves give no health, and it stops and holds its sword again";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        @Override
        public void start(Arena arena) {
            body = arena.track(DemoCompanion.spawnBody(arena.at(0, 0, Arena.FACING_PLUS_X), Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            pack = new CompanionPack(DemoCompanion.NAME);
            pack.giveIronKit();
            pack.giveRations();
            pack.dress(body);
            hunger.set(FOOD_AT_START, 0.0F);
            meal = new Meal(pack, hunger, said::add);
            body.setHealth(HEALTH_AT_START);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            meal.tick(body);
            if (tick < 100) {
                return null;
            }
            int breadLeft = pack.getInventory().all(Material.BREAD).values().stream().mapToInt(ItemStack::getAmount).sum();
            Material held = body.getEquipment().getItemInMainHand().getType();
            String detail = fmt("food %d of 20, saturation %.1f, health %.1f, bread left %d, holding %s; log: %s",
                    hunger.foodLevel(), hunger.saturation(), body.getHealth(), breadLeft, held, String.join(" / ", said));
            boolean fed = hunger.foodLevel() == 20 && hunger.saturation() == 12.0F;
            return fed && body.getHealth() == HEALTH_AT_START && breadLeft == 6 && held == Material.IRON_SWORD
                    ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /** The demo's sleep rule, without a client or a sleeping player: where the body ends up, and that the bed is given back. */
    private static final class SleepSpot implements Check {
        private static final int OWNER_BED_DZ = 0;
        private static final int EMPTY_BED_DZ = 3;
        private final boolean emptyBedNearby;
        private final List<String> said = new ArrayList<>();
        private Mannequin body;
        private FollowSteering steering;
        private Sleep sleep;
        private Block ownerBed;
        private Block emptyBed;
        private int asleepAtTick = -1;

        SleepSpot(boolean emptyBedNearby) {
            this.emptyBedNearby = emptyBedNearby;
        }

        @Override
        public String id() {
            return emptyBedNearby ? "sleep_in_empty_bed" : "sleep_on_floor";
        }

        @Override
        public String claim() {
            return emptyBedNearby
                    ? "With its owner in bed and an empty bed 3 blocks away, the demo companion lies on that bed's head block, marks the bed occupied, and frees it on waking"
                    : "With its owner in bed and no empty bed, the demo companion lies on the floor beside its owner's bed, parallel to it";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = placeBed(arena, OWNER_BED_DZ, true);
            if (emptyBedNearby) {
                emptyBed = placeBed(arena, EMPTY_BED_DZ, false);
            }
            body = arena.mannequin(-5, 1);
            steering = new FollowSteering(body);
            sleep = new Sleep(said::add);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            sleep.tick(body, steering, ownerBed);
            if (asleepAtTick < 0 && sleep.isAsleep()) {
                asleepAtTick = tick;
            }
            if (asleepAtTick < 0 || tick < asleepAtTick + 20) {
                return null;
            }
            double x = body.getLocation().getX() - arena.x(1);
            double y = body.getLocation().getY() - (Arena.FLOOR_Y + 1);
            double z = body.getLocation().getZ() - arena.z(0);
            float yaw = body.getLocation().getYaw();
            String where = fmt("asleep at tick %d, lying %.2f blocks along and %.2f across from its owner's pillow, %.4f above the floor, turned %.0f; log: %s",
                    asleepAtTick, x, z, y, yaw, String.join(" / ", said));
            boolean turnedAlongBed = Math.abs(Math.abs(yaw) - 180.0F) < 1.0F;
            if (!emptyBedNearby) {
                boolean besideBed = Math.abs(x) < 0.05 && Math.abs(Math.abs(z) - 1.0) < 0.05 && Math.abs(y) < 0.05;
                return besideBed && turnedAlongBed ? Outcome.pass(where) : Outcome.fail(where);
            }
            boolean onBed = Math.abs(x) < 0.05 && Math.abs(z - EMPTY_BED_DZ) < 0.05 && Math.abs(y - 0.6875) < 0.05;
            boolean claimed = ((Bed) emptyBed.getBlockData()).isOccupied();
            sleep.wake(body);
            boolean freed = !((Bed) emptyBed.getBlockData()).isOccupied();
            String detail = where + fmt("; bed occupied while asleep: %b, freed on waking: %b", claimed, freed);
            return onBed && turnedAlongBed && claimed && freed ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; log: " + String.join(" / ", said));
        }
    }

    /** A slime's touch: first what the game alone does to a mannequin, then with the plugin's touch rule. */
    private static final class SlimeTouch implements Check {
        private static final int TICKS_WITHOUT_RULE = 200;
        private Mannequin mannequin;
        private Slime slime;
        private int touchingTicks;

        @Override
        public String id() {
            return "slime_touch_damage";
        }

        @Override
        public String claim() {
            return "A slime that reaches a mannequin does it no harm by itself; with the plugin's touch rule its touch deals damage";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            slime = arena.mob(Slime.class, 3, 0);
            slime.setSize(2);
            HuntCompanionGoal.attachTo(slime);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean touching = slime.getBoundingBox().expand(0.1).overlaps(mannequin.getBoundingBox());
            if (tick <= TICKS_WITHOUT_RULE) {
                touchingTicks += touching ? 1 : 0;
                return isHurt(mannequin) ? Outcome.fail("hurt at tick " + tick + " with no touch rule: the game does this by itself after all") : null;
            }
            if (touchingTicks == 0) {
                return Outcome.fail("the slime never touched the mannequin in " + TICKS_WITHOUT_RULE + " ticks");
            }
            CubeMobTouch.tick(mannequin);
            return isHurt(mannequin)
                    ? Outcome.pass(fmt("no damage in %d ticks, %d of them with the slime touching; with the touch rule, first damage at tick %d, health %.1f",
                            TICKS_WITHOUT_RULE, touchingTicks, tick, mannequin.getHealth()))
                    : null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no damage even with the touch rule; slime touched for " + touchingTicks + " ticks before it");
        }
    }
}
