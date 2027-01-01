package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.body.HuntCompanionGoal;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Breeze;
import org.bukkit.entity.Creaking;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Drowned;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Endermite;
import org.bukkit.entity.Evoker;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.entity.Pillager;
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
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.ItemStack;

/** Checks that prove how a mob picks a mannequin as its target: no help, a goal, setTarget, memory and anger. */
final class TargetingChecks {
    private TargetingChecks() {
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
                new HuntGoal("phantom_hunt_goal", Phantom.class, 5, null),
                new SetTargetOnly("zombie_set_target_only", Zombie.class),
                new SetTargetOnly("enderman_set_target_only", Enderman.class),
                new SetTargetOnly("hoglin_set_target_only", Hoglin.class),
                new SetTargetOnly("breeze_set_target_only", Breeze.class),
                new SetTargetOnly("creaking_set_target_only", Creaking.class),
                new PiglinAngryAt("piglin_angry_at_memory", Piglin.class, "piglin"),
                new PiglinAngryAt("piglin_brute_angry_at_memory", PiglinBrute.class, "piglin brute"),
                new WardenAnger());
    }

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
            if (zombie.getTarget() != null || Checks.isHurt(mannequin)) {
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
     * A mob with the hunt goal attacks the mannequin. For a mob that hits in melee the attack is the damage. A mob that
     * shoots or throws attacks when it launches its projectile at its target, and a vex when it charges at its target;
     * whether that lands is the game's aim, so the attack itself passes, as does damage, whichever comes first. After an
     * attack the check watches for damage until tick 400 or 100 ticks after that attack, whichever is later (no later than
     * its limit), and says whether and when damage came.
     *
     * @platform.paper attack-seen: ProjectileLaunchEvent with the mob as shooter, for an arrow from a bow or a crossbow,
     *     a small fireball and a thrown potion; Vex#isCharging for a vex's charge. Tested.
     * @platform.neoforge attack-seen: EntityJoinLevelEvent for a projectile whose owner is the mob; the game's
     *     Vex#isCharging. Built in the NeoForge spike's TargetGoal check; tested on 26.3.
     */
    private static final class HuntGoal implements Check, Listener {
        /** The mobs whose attack is a projectile, launched at their target. */
        private static final Set<Class<? extends Mob>> SHOOTERS = Set.of(Skeleton.class, Pillager.class, Blaze.class, Witch.class);
        /**
         * The limit for every mob but the vex and the phantom, and the tick before which a run that has seen an
         * attack is not ended.
         */
        private static final int LIMIT = 400;
        /**
         * The vex's limit for its first attack. A vex starts a charge only on a roll of 1 in 4, made every other tick
         * (VexChargeAttackGoal.canUse, reducedTickDelay(7), in the game's 26.1.2 source), and only while its move control
         * is idle and it is more than 2 blocks from its target; its first charge came as late as tick 311 in 25 runs
         * in the open room, before the closed one. From those, an estimate and no more: no charge in 2,000 ticks
         * about once in 3 x 10^11 runs.
         */
        private static final int VEX_LIMIT = 2000;
        /**
         * The phantom's limit for its first hit. In 400 scenes like the check's its first hit came by tick 117,
         * and in 800 scenes the second hit came 224 to 388 ticks after the first. So a first swoop that missed
         * would be made good by about tick 117 + 388 = 505, inside this limit, and a false failure needs two
         * misses in a row: about 1.3 in 10^6 runs at the bound the trials allow (none missed in 2,600 swoops, so
         * under about 1 in 870 each), if misses are independent. A swoop that never closes in was not seen, and
         * is not shown to be rarer than that.
         */
        private static final int PHANTOM_LIMIT = 600;
        /**
         * How far above the floor the phantom starts: above where an arena's roof would be, so the scene stands only
         * under open sky, and inside the hunt goal's reach (a phantom's follow range is 16, from
         * {@code Monster.createMonsterAttributes} in {@code DefaultAttributes}). Hallonia's own choice of scene. Its
         * limit, and what it rests on: {@link #PHANTOM_LIMIT}.
         */
        private static final int PHANTOM_START_UP = 13;
        /** The vex's reach round its origin: nextInt(15) - 7 in x and z, nextInt(11) - 5 in y (VexRandomMoveGoal). */
        private static final int VEX_PICK_XZ = 7;
        private static final int VEX_PICK_Y = 5;
        /** The mannequin stands in the block over the floor, the vex's origin. */
        private static final int MANNEQUIN_DY = 1;
        /** Ticks to keep watching for damage after the first attack, when that runs past tick 400. */
        private static final int WATCH_AFTER_ATTACK = 100;
        private final String id;
        private final Class<? extends Mob> type;
        private final int distance;
        private final Material weapon;
        private Mannequin mannequin;
        private Mob mob;
        private int acquiredAt = -1;
        private int tick;
        private int firstAttackAt = -1;
        private String firstAttack;
        private boolean listening;
        /** From before the first block round the room is laid until the last is air again. */
        private boolean roomClosed;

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
            if (type == Vex.class) {
                return VEX_LIMIT;
            }
            return type == Phantom.class ? PHANTOM_LIMIT : LIMIT;
        }

        @Override
        public void start(Arena arena) {
            if (type == Drowned.class) {
                // Vanilla rule: by day a drowned only attacks targets that are in water, players included.
                arena.flood();
            }
            mannequin = arena.mannequin(0, 0);
            mob = arena.mob(type, distance, 0);
            if (mob instanceof Phantom phantom) {
                arena.openToTheSky();
                startInTheSky(phantom);
            }
            if (weapon != null) {
                mob.getEquipment().setItemInMainHand(new ItemStack(weapon));
            }
            if (mob instanceof Vex vex) {
                roomClosed = true;
                fillRoundTheRoom(arena, Material.STONE);
                vex.setBound(mannequin.getLocation());
            }
            HuntCompanionGoal.attachTo(mob);
            if (SHOOTERS.contains(type)) {
                Checks.listen(this);
                listening = true;
            }
        }

        /**
         * The phantom starts {@link #PHANTOM_START_UP} blocks up, wearing something on its head. By day a phantom
         * burns, and being hurt ends its swoop; vanilla's own rule is that anything worn in the head slot shields a
         * mob that burns in daylight (26.3 source: {@code Mob#burnUndead}, {@code sunProtectionSlot} is HEAD). So the
         * world's time of day is left alone and the scene is the same by day and by night. Its first hit came between
         * tick 81 and 117 in 400 scenes like this one, by day and by night, and no phantom went further than 5.3 blocks
         * across from the mannequin before it (see the README).
         *
         * @platform.paper phantom-scene: Entity#teleport and EntityEquipment#setHelmet. Tested.
         * @platform.neoforge phantom-scene: The same id, in an arena open to the sky; it starts 8 blocks up, not 13.
         */
        private static void startInTheSky(Phantom phantom) {
            phantom.teleport(phantom.getLocation().add(0, PHANTOM_START_UP, 0));
            phantom.getEquipment().setHelmet(new ItemStack(Material.CARVED_PUMPKIN));
        }

        /**
         * The vex's scene, as in the NeoForge check: bound to the mannequin's block, as an evoker binds its vex, in a
         * room closed round the mannequin. A vex flies through blocks and picks any empty point up to 7 blocks from its
         * origin in x and z and 5 in y (from its own block with no origin), so every block in that reach outside the
         * arena is made solid. In the NeoForge check's open room the vex left in 6 runs of 12. Air again as the check
         * ends: the world is kept, and a later check in this place may need the air under its floor.
         *
         * @platform.paper vex-bound-origin: Vex#setBound(Location). Used by vex_hunt_goal, Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
         */
        private static void fillRoundTheRoom(Arena arena, Material material) {
            for (int dx = -VEX_PICK_XZ; dx <= VEX_PICK_XZ; dx++) {
                for (int dz = -VEX_PICK_XZ; dz <= VEX_PICK_XZ; dz++) {
                    for (int dy = MANNEQUIN_DY - VEX_PICK_Y; dy <= MANNEQUIN_DY + VEX_PICK_Y; dy++) {
                        if (!Arena.isItsOwn(dx, dy, dz)) {
                            arena.block(dx, dy, dz, material);
                        }
                    }
                }
            }
        }

        /** The game fires this as the projectile enters the world, in the middle of a server tick. */
        @EventHandler
        public void onLaunch(ProjectileLaunchEvent event) {
            if (firstAttackAt < 0 && mob.equals(event.getEntity().getShooter()) && mannequin.equals(mob.getTarget())) {
                attacked(event.getEntity().getType().getKey().getKey() + " launched at it");
            }
        }

        private void attacked(String how) {
            firstAttackAt = tick;
            firstAttack = how;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            this.tick = tick;
            Outcome outcome = watch();
            if (outcome != null) {
                putBack(arena);
            }
            return outcome;
        }

        /** Also when the scene threw as it was built, with the stone half laid. */
        @Override
        public void onThrow(Arena arena) {
            putBack(arena);
        }

        private Outcome watch() {
            if (acquiredAt < 0 && mannequin.equals(mob.getTarget())) {
                acquiredAt = tick;
            }
            if (firstAttackAt < 0 && mob instanceof Vex vex && vex.isCharging() && mannequin.equals(vex.getTarget())) {
                attacked("charged at it");
            }
            if (Checks.isHurt(mannequin)) {
                if (firstAttackAt < 0) {
                    return Outcome.pass(Checks.fmt("targeted at tick %d, first damage at tick %d, mannequin health %.1f",
                            acquiredAt, tick, mannequin.getHealth()));
                }
                return Outcome.pass(Checks.fmt("targeted at tick %d, first attack at tick %d (%s), first damage at tick %d, "
                        + "mannequin health %.1f", acquiredAt, firstAttackAt, firstAttack, tick, mannequin.getHealth()));
            }
            if (firstAttackAt >= 0 && tick >= Math.max(LIMIT, firstAttackAt + WATCH_AFTER_ATTACK)) {
                return missed();
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            putBack(arena);
            if (firstAttackAt >= 0) {
                return missed();
            }
            return Outcome.fail(acquiredAt < 0 ? "never targeted" : "targeted at tick " + acquiredAt + " but no damage");
        }

        private Outcome missed() {
            return Outcome.pass(Checks.fmt("targeted at tick %d, first attack at tick %d (%s), no damage by tick %d: "
                    + "every attack missed", acquiredAt, firstAttackAt, firstAttack, tick));
        }

        private void putBack(Arena arena) {
            if (listening) {
                HandlerList.unregisterAll(this);
                listening = false;
            }
            if (roomClosed) {
                fillRoundTheRoom(arena, Material.AIR);
                roomClosed = false;
            }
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
            if (Checks.isHurt(mannequin)) {
                return Outcome.pass("first damage at tick " + tick + ", target still set: " + mannequin.equals(mob.getTarget()));
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no damage; target is now " + (mob.getTarget() == null ? "cleared" : "still set"));
        }
    }

    /**
     * A piglin or a piglin brute attacks the mannequin when its anger memory names it. Both take the mob they are angry
     * at as their target before any other (26.3 source: {@code PiglinAi#findNearestValidAttackTarget} and
     * {@code PiglinBruteAi#findNearestValidAttackTarget} both read {@code MemoryModuleType.ANGRY_AT} first).
     *
     * @platform.paper piglin-anger: The public anger memory, LivingEntity#setMemory with MemoryKey.ANGRY_AT. Piglin and
     *     piglin brute Tested on 26.3.
     * @platform.neoforge piglin-anger: The anger memory set directly on the brain. Piglin and piglin brute Tested on
     *     26.3 in the NeoForge spike's PiglinAngryAt.
     */
    private static final class PiglinAngryAt implements Check {
        private final String id;
        private final Class<? extends PiglinAbstract> type;
        private final String name;
        private Mannequin mannequin;

        PiglinAngryAt(String id, Class<? extends PiglinAbstract> type, String name) {
            this.id = id;
            this.type = type;
            this.name = name;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "A " + name + " attacks the mannequin when its public anger memory names it";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            PiglinAbstract piglin = arena.mob(type, 5, 0);
            piglin.setImmuneToZombification(true);
            piglin.setMemory(MemoryKey.ANGRY_AT, mannequin.getUniqueId());
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return Checks.isHurt(mannequin) ? Outcome.pass("first damage at tick " + tick) : null;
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
            return Checks.isHurt(mannequin) ? Outcome.pass("first damage at tick " + tick) : null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no damage; warden alive: " + !warden.isDead() + ", anger at mannequin: " + warden.getAnger(mannequin));
        }
    }
}
