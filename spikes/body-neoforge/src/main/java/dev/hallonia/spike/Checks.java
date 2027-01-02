package dev.hallonia.spike;

import dev.hallonia.spike.core.HeldBodies;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.Projectile;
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

    static List<Check> all(HeldBodies held) {
        List<Check> checks = new ArrayList<>(List.of(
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
                new TargetGoal("drowned_hunt_goal", EntityTypes.DROWNED, 5, null, HuntScene.FLOODED),
                new TargetGoal("blaze_hunt_goal", EntityTypes.BLAZE, 8, null),
                new TargetGoal("vex_hunt_goal", EntityTypes.VEX, 5, null, HuntScene.CLOSED_ROOM_ROUND_MANNEQUIN),
                new TargetGoal("endermite_hunt_goal", EntityTypes.ENDERMITE, 4, null),
                new TargetGoal("silverfish_hunt_goal", EntityTypes.SILVERFISH, 4, null, HuntScene.SMOOTH_STONE_FLOOR),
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
                new PiglinAngryAt("piglin_angry_at_memory", EntityTypes.PIGLIN, "piglin"),
                new PiglinAngryAt("piglin_brute_angry_at_memory", EntityTypes.PIGLIN_BRUTE, "piglin brute"),
                new BrainTarget("hoglin_attack_target_memory", EntityTypes.HOGLIN),
                new BrainTarget("breeze_attack_target_memory", EntityTypes.BREEZE),
                new BrainTarget("creaking_attack_target_memory", EntityTypes.CREAKING),
                new BrainTarget("warden_attack_target", EntityTypes.WARDEN),
                new SwingAndPose(),
                new CoreRouteCheck(),
                new UnloadedChunkCheck(),
                new RoomBesideUnloadedChunkCheck()));
        // Last, so that no arena before them moves: the terrain checks carried from Paper, then its terrain rule checks.
        checks.addAll(WayTerrainChecks.all());
        checks.addAll(WayTerrainRuleChecks.all());
        // Last of all, for the same reason: the mod-only check of a chunk still loading (issue #241).
        checks.add(new StillLoadingChunkCheck());
        // Then the mod's adapters, asked directly (#209), also last for the same reason.
        checks.addAll(GroundChecks.all());
        checks.add(new PlayerOwnerCheck());
        checks.addAll(MannequinChecks.all(held));
        // The core's presence with the mod's adapters, in a far chunk of its own, last for the same reason.
        checks.add(new BodyMadeAsItsChunkBecomesFullCheck(held));
        // Decision 10: the presence slows remaking a body read as gone, in a far chunk of its own, last likewise.
        checks.add(new PresenceSlowsRemakingCheck(held));
        // The entry rule for a companion's body, in far chunks of its own, last for the same reason.
        checks.add(new BodyEntryCheck(held));
        // The join and the leave with the mod's session, each in its own arena, last for the same reason.
        checks.addAll(SessionChecks.all(held));
        // Where a companion appears when their owner joins again, with the mod's session, last for the same reason.
        checks.addAll(KeptPlaceChecks.all(held));
        // The summon refused before it runs, in its own arena, last for the same reason.
        checks.add(new SummonRefusalCheck());
        // A leave for a second login keeps the companion until the limit, in its own arena, last for the same reason.
        checks.add(new SessionChecks.SecondLoginKeeps(held));
        // A companion whose tick keeps failing gets a new body, in its own arena, last so that no arena before moves.
        checks.add(new BodyResetCheck(held));
        // Last of all: it walks a mannequin in an arena of its own (#471).
        checks.add(new RoomOverAWallInTheRowBelowCheck());
        // After even that one, in a far chunk of its own: a body another mod refuses (HAL-DEF-34).
        checks.add(new PresenceWaitsWhileRefusedCheck(held));
        // Following and holding, each in its own arena, after all of these so that no arena before them moves.
        checks.addAll(FollowChecks.all(held));
        // Sprinting, water, ice and an owner too far off, each in its own arena, last for the same reason.
        checks.addAll(SprintChecks.all());
        checks.addAll(FollowWaterAndIceChecks.all(held));
        checks.addAll(FollowFarChecks.all(held));
        // The doors and gates on the way, each in its own arena, last for the same reason.
        checks.add(new WayTerrainRuleChecks.OpenedWoodenDoorIsAWay());
        checks.addAll(DoorChecks.all(held));
        // Killed and back again, each in its own arena, last for the same reason.
        checks.addAll(ReturnChecks.all(held));
        checks.addAll(FightChecks.all(held));
        checks.addAll(BareBodyFightChecks.all(held));
        // The pack a companion carries, with the mod's session, last for the same reason.
        checks.addAll(PackChecks.all(held));
        checks.addAll(HungerChecks.all(held));
        // The two commands, each in its own arena, last so that no arena before them moves.
        checks.addAll(CommandChecks.all(held));
        // Armour from a dispenser, each in its own arena, last for the same reason (HAL-DEF-42).
        checks.addAll(DispenserChecks.all(held));
        // The phantom, in an arena open to the sky, last so that no arena before it moves (#204).
        checks.add(new TargetGoal("phantom_hunt_goal", EntityTypes.PHANTOM, 5, null,
                HuntScene.OPEN_SKY_PHANTOM_IN_A_PUMPKIN));
        // The push of a hit in a running fight, last so that no arena before it moves (CMB-05).
        checks.addAll(FightChecks.pushes(held));
        // A companion tramples no field, each in its own arena, last for the same reason (HAL-DEF-45).
        checks.addAll(FarmlandChecks.all());
        return List.copyOf(checks);
    }

    /** The two ways of making a mannequin walk toward +X. */
    enum Drive {
        /**
         * NeoForge adapter: feed the vanilla movement input, as a mob's move control does.
         *
         * @platform.neoforge walk: Write the game's movement input (zza, xxa) and setSpeed; the game's own travel()
         *     does the rest. Tested on 26.1.2. At the walking pace only: a sprint is InputWalker's.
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
    static void flood(Arena arena) {
        for (int dx = -Arena.HALF_LENGTH; dx <= Arena.HALF_LENGTH; dx++) {
            for (int dz = -Arena.HALF_WIDTH; dz <= Arena.HALF_WIDTH; dz++) {
                boolean edge = Math.abs(dx) == Arena.HALF_LENGTH || Math.abs(dz) == Arena.HALF_WIDTH;
                arena.block(dx, 1, dz, (edge ? Blocks.STONE : Blocks.WATER).defaultBlockState());
            }
        }
    }

    private static boolean isHurt(LivingEntity entity) {
        return !entity.isAlive() || entity.getHealth() < entity.getMaxHealth();
    }

    // ---- mob targeting ----

    /**
     * What a hunt check sets round the arena as built, given to the check when it is made. Each scene is for one mob, for
     * the game's rule written beside it; the claim and the judge are the same for every hunt check.
     */
    enum HuntScene {
        /** The arena as built. */
        AS_BUILT,
        /** Vanilla rule: by day a drowned only attacks targets that are in water, players included. */
        FLOODED {
            @Override
            void beforeSpawn(Arena arena) {
                flood(arena);
            }
        },
        /**
         * The silverfish's scene: a floor of smooth stone. With no target, the game's
         * Silverfish.SilverfishMergeWithStoneGoal may turn a neighbouring host block into its infested form and remove
         * the silverfish. The host blocks are the keys of InfestedBlock's map, which the InfestedBlock constructor fills
         * as Blocks builds the infested blocks: stone, cobblestone, stone bricks, mossy, cracked and chiseled stone
         * bricks, and deepslate. Smooth stone is not one of them. On the arena's stone floor the silverfish went into the
         * floor before the added goal gave it a target in 3 runs of 34 ("never targeted"). The floor is the only host
         * block it can reach: the roof is 4 blocks up and the arena has no walls. Still left to chance: those open
         * sides, 6 blocks from the silverfish, over which a silverfish that strolled off before it had its target would
         * fall; in 35 full runs it had its target by tick 40 and stayed on the floor.
         */
        SMOOTH_STONE_FLOOR {
            @Override
            void beforeSpawn(Arena arena) {
                arena.floor(Blocks.SMOOTH_STONE.defaultBlockState());
            }
        },
        /**
         * The vex's scene: bound to the mannequin's block, as an evoker binds each vex it summons
         * (Evoker.EvokerSummonSpellGoal calls Vex.setBoundOrigin), in a room closed round the mannequin. From the game's
         * Vex class:
         * <ul>
         *   <li>Vex.VexRandomMoveGoal picks a point up to 7 blocks from the bound origin in x and z and up to 5 in y. With
         *       no bound origin it uses the vex's own block, so each pick can carry it further away; bound, every pick
         *       is round the mannequin.
         *   <li>It takes any pick where Level#isEmptyBlock is true: under the floor, over the roof and past the open
         *       sides as readily as in the room. So every block in that reach that is not the room is made solid, and
         *       every pick it takes is in the room.
         *   <li>Vex#tick sets noPhysics, so the vex flies through blocks: solid blocks stop a pick, not a flight. The
         *       room is a box, so a straight flight from one point in it to another stays in it.
         *   <li>Vex.VexChargeAttackGoal starts only with the move control free (!hasWanted()), and the added target goal
         *       takes and keeps the mannequin only while in sight. In the closed room the vex is always in sight.
         * </ul>
         * In 12 runs in the open room the vex left through the floor or the roof in 6 and never charged.
         *
         * @platform.neoforge vex-bound-origin: Vex#setBoundOrigin(BlockPos), as Evoker.EvokerSummonSpellGoal calls it.
         *     Tested.
         */
        CLOSED_ROOM_ROUND_MANNEQUIN {
            @Override
            void afterSpawn(Arena arena, Mannequin mannequin, Mob mob) {
                if (!(mob instanceof Vex vex)) {
                    throw new IllegalStateException("a closed room round the mannequin binds a vex, not " + mob.getType());
                }
                for (int dx = -VEX_PICK_XZ; dx <= VEX_PICK_XZ; dx++) {
                    for (int dz = -VEX_PICK_XZ; dz <= VEX_PICK_XZ; dz++) {
                        for (int dy = MANNEQUIN_DY - VEX_PICK_Y; dy <= MANNEQUIN_DY + VEX_PICK_Y; dy++) {
                            if (!Arena.isInRoom(dx, dy, dz)) {
                                arena.block(dx, dy, dz, Blocks.STONE.defaultBlockState());
                            }
                        }
                    }
                }
                vex.setBoundOrigin(mannequin.blockPosition());
            }
        },
        /**
         * The phantom's scene, as on Paper: no roof, the air cleared 48 blocks up ({@link Arena#openToTheSky}), and the
         * phantom wearing a carved pumpkin. From the game's 26.3 source:
         * <ul>
         *   <li>A phantom with a target circles round a point 20 to 39 blocks above it
         *       (Phantom.PhantomAttackStrategyGoal#setAnchorAboveTarget), so a roof would stand in its way; and the
         *       game's TargetingConditions ask for a line of sight, so a phantom outside a roofed room never has a
         *       target.
         *   <li>By day it burns, and being hurt ends its swoop (PhantomSweepAttackGoal: wasHurtRecently). Anything in
         *       the head slot shields a mob that burns in daylight (Mob#burnUndead, sunProtectionSlot is HEAD). So the
         *       world's time of day is left alone, and the scene is the same by day and by night.
         *   <li>The added target goal is the game's NearestAttackableTargetGoal, which gives the target up once the
         *       mob is over its follow range (16) away (TargetGoal#canContinueToUse). So the phantom starts 8 blocks
         *       up and 5 across, 9.4 blocks from the mannequin: above the roof's height, and with 6 blocks to spare
         *       for the few ticks before its first swoop (Paper's 13 up leaves 2). Hallonia's own choice of scene.
         *   <li>Made with EntitySpawnReason.COMMAND, a phantom has no anchor point: Phantom#finalizeSpawn sets it
         *       (blockPosition().above(5)), and PhantomAttackStrategyGoal#setAnchorAboveTarget does nothing while it
         *       is null. Its circle goal would set it to the phantom's own block (selectNext), but its first move
         *       target is Vec3.ZERO until then. So finalizeSpawn is called, after the phantom is lifted, as a spawn
         *       by the game does.
         * </ul>
         *
         * @platform.neoforge phantom-scene: Arena#openToTheSky (blocks set without updates, put back by
         *     Arena#cleanup) and EquipmentSlot.HEAD. Tested: GitHub run 53109939145, 5 of 5.
         */
        OPEN_SKY_PHANTOM_IN_A_PUMPKIN {
            @Override
            void beforeSpawn(Arena arena) {
                arena.openToTheSky();
            }

            @Override
            void afterSpawn(Arena arena, Mannequin mannequin, Mob mob) {
                mob.snapTo(mob.getX(), mob.getY() + PHANTOM_START_UP, mob.getZ(), mob.getYRot(), 0.0F);
                mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
                mob.finalizeSpawn(arena.level, arena.level.getCurrentDifficultyAt(mob.blockPosition()),
                        net.minecraft.world.entity.EntitySpawnReason.COMMAND, null);
            }
        };

        /** Vex.VexRandomMoveGoal's reach round its origin: nextInt(15) - 7 in x and z, nextInt(11) - 5 in y. */
        private static final int VEX_PICK_XZ = 7;
        private static final int VEX_PICK_Y = 5;
        /** The mannequin stands in the block over the floor, the vex's bound origin. */
        private static final int MANNEQUIN_DY = 1;
        /** How far above the floor the phantom starts (see {@link #OPEN_SKY_PHANTOM_IN_A_PUMPKIN}). */
        private static final int PHANTOM_START_UP = 8;

        /** Sets what goes in before the mannequin and the mob are placed. */
        void beforeSpawn(Arena arena) {
        }

        /** Sets what needs the mannequin and the mob in place. */
        void afterSpawn(Arena arena, Mannequin mannequin, Mob mob) {
        }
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
     * A mob with the added target goal attacks the mannequin. For a mob that hits in melee the attack is the damage. A
     * mob that shoots or throws attacks when it launches its projectile at its target, and a vex when it charges at its
     * target; whether that lands is the game's aim, so the attack itself passes, as does damage, whichever comes first.
     * After an attack the check watches for damage until tick 400 or 100 ticks after that attack, whichever is later (no
     * later than its limit), and says whether and when damage came. This is the judge of the Paper spike's
     * TargetingChecks.HuntGoal, with its limits.
     *
     * <p>Still left to chance in every hunt check: the added target goal takes its target on a roll of 1 in 5
     * (NearestAttackableTargetGoal.canUse, reducedTickDelay(10)), made about every other tick while the mannequin is in
     * sight. From the roll alone, no target in 400 ticks takes about 200 misses in a row, 0.8^200, about 4 in 10^20.
     * The runs show a longer tail than the roll alone: in 35 full runs the latest first target was tick 88, which the
     * roll alone gives about once in 20,000 for one check. Why is not known; no hunt check went untargeted in them.
     *
     * @platform.neoforge mob-targeting: Add the game's own NearestAttackableTargetGoal for Mannequin to the mob's
     *     public targetSelector; no goal of our own is needed. Tested on 26.1.2 for 14 mob types.
     * @platform.neoforge attack-seen: EntityJoinLevelEvent, which Level#addFreshEntity fires, for a projectile whose
     *     owner is the mob, while the mob's target is the mannequin; the game's Vex#isCharging for a vex's charge.
     *     Tested on 26.3.
     */
    private static final class TargetGoal implements Check {
        /** The mobs whose attack is a projectile, launched at their target, as in the Paper spike. */
        private static final Set<EntityType<?>> SHOOTERS =
                Set.of(EntityTypes.SKELETON, EntityTypes.PILLAGER, EntityTypes.BLAZE, EntityTypes.WITCH);
        /** The limit for every mob but the vex, and the tick before which a run that has seen an attack is not ended. */
        private static final int LIMIT = 400;
        /**
         * The vex's limit for its first attack, the Paper spike's number. In the closed room a vex starts a charge only
         * on a roll of 1 in 4, made every other tick (Vex.VexChargeAttackGoal.canUse, reducedTickDelay(7)), and only
         * while its move control is free and it is more than 2 blocks from its target; each random move takes it tens
         * of ticks to fly. A simulation of the game's rules (estimates/vex-first-charge/ in this spike) puts no charge by
         * tick 400 at 0.0034 of runs, in a tail that halves about every 50 ticks. It reads light against the first 35
         * full runs of this scene: their median first charge was tick 86 against its 61, and 4 came after tick 200
         * against its 2. So no charge by tick 2,000 is put at about one run in 10^8 to one in 10^12: an estimate, not a
         * proof. The latest first charge in those runs was tick 280.
         */
        private static final int VEX_LIMIT = 2000;
        /**
         * The phantom's limit for its first hit, Paper's number, taken as it is: there a first swoop that missed was
         * made good by about tick 505 (docs/epic-0-server-cost-and-mobs-results.md). Tested on the mod in five runs
         * (GitHub run 53109939145): the first hit came at tick 66 to 104, so no late one has been seen here.
         */
        private static final int PHANTOM_LIMIT = 600;
        /** Ticks to keep watching for damage after the first attack, when that runs past tick 400. */
        private static final int WATCH_AFTER_ATTACK = 100;
        private final String id;
        private final EntityType<? extends Mob> type;
        private final int distance;
        private final net.minecraft.world.item.Item weapon;
        private final HuntScene scene;
        private Mannequin mannequin;
        private Mob mob;
        private int acquiredAt = -1;
        /** What the mob's first projectile launched at the mannequin was, seen as it joined the level, not yet judged. */
        private Optional<String> launchDescription = Optional.empty();
        private int firstAttackAt = -1;
        private String firstAttack;

        TargetGoal(String id, EntityType<? extends Mob> type, int distance, net.minecraft.world.item.Item weapon) {
            this(id, type, distance, weapon, HuntScene.AS_BUILT);
        }

        TargetGoal(String id, EntityType<? extends Mob> type, int distance, net.minecraft.world.item.Item weapon,
                HuntScene scene) {
            this.id = id;
            this.type = type;
            this.distance = distance;
            this.weapon = weapon;
            this.scene = scene;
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
            if (type == EntityTypes.VEX) {
                return VEX_LIMIT;
            }
            return type == EntityTypes.PHANTOM ? PHANTOM_LIMIT : LIMIT;
        }

        @Override
        public void start(Arena arena) {
            scene.beforeSpawn(arena);
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            mob = arena.mob(type, distance, 0);
            if (weapon != null) {
                mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
            }
            scene.afterSpawn(arena, mannequin, mob);
            mob.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(mob, Mannequin.class, true));
        }

        /** Called as each entity joins the level, before this tick's {@link #tick}. */
        @Override
        public void entityJoined(Entity entity) {
            if (launchDescription.isEmpty() && SHOOTERS.contains(type) && entity instanceof Projectile projectile
                    && projectile.getOwner() == mob && mob.getTarget() == mannequin) {
                launchDescription = Optional.of(EntityType.getKey(entity.getType()).getPath() + " launched at it");
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (acquiredAt < 0 && mob.getTarget() == mannequin) {
                acquiredAt = tick;
            }
            if (firstAttackAt < 0) {
                attackSeen().ifPresent(how -> {
                    firstAttackAt = tick;
                    firstAttack = how;
                });
            }
            if (isHurt(mannequin)) {
                if (firstAttackAt < 0) {
                    return Outcome.pass(fmt("targeted at tick %d, first damage at tick %d, mannequin health %.1f",
                            acquiredAt, tick, mannequin.getHealth()));
                }
                return Outcome.pass(fmt("targeted at tick %d, first attack at tick %d (%s), first damage at tick %d, "
                        + "mannequin health %.1f", acquiredAt, firstAttackAt, firstAttack, tick, mannequin.getHealth()));
            }
            if (firstAttackAt >= 0 && tick >= Math.max(LIMIT, firstAttackAt + WATCH_AFTER_ATTACK)) {
                return missed(tick);
            }
            return null;
        }

        /**
         * The attack, if the mob has made one at the mannequin: a projectile launched since the last tick, or a vex's
         * charge. Vex.VexChargeAttackGoal sets the charging flag as it starts and clears it when it hits or stops, both
         * in a later tick, since a charge starts only more than 2 blocks away; so a charge is seen at the end of the
         * tick it starts in.
         */
        private Optional<String> attackSeen() {
            if (launchDescription.isPresent()) {
                return launchDescription;
            }
            if (mob instanceof Vex vex && vex.isCharging() && vex.getTarget() == mannequin) {
                return Optional.of("charged at it");
            }
            return Optional.empty();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            if (firstAttackAt >= 0) {
                return missed(timeoutTicks());
            }
            return Outcome.fail(acquiredAt < 0 ? "never targeted" : "targeted at tick " + acquiredAt + " but no damage");
        }

        private Outcome missed(int tick) {
            return Outcome.pass(fmt("targeted at tick %d, first attack at tick %d (%s), no damage by tick %d: "
                    + "every attack missed", acquiredAt, firstAttackAt, firstAttack, tick));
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
                arena.floor(Blocks.ICE.defaultBlockState());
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

    /**
     * A piglin or a piglin brute attacks the mannequin when its anger memory names it. Both take the mob they are angry
     * at as their target before any other (26.3 source: {@code PiglinAi#findNearestValidAttackTarget} and
     * {@code PiglinBruteAi#findNearestValidAttackTarget} both read {@code MemoryModuleType.ANGRY_AT} first).
     *
     * @platform.neoforge piglin-anger: The anger memory set directly, Brain#setMemoryWithExpiry with
     *     MemoryModuleType.ANGRY_AT. Piglin and piglin brute Tested on 26.3.
     * @platform.paper piglin-anger: The public anger memory, LivingEntity#setMemory with MemoryKey.ANGRY_AT. Tested in
     *     the Paper spike's PiglinAngryAt.
     */
    private static final class PiglinAngryAt implements Check {
        private final String id;
        private final EntityType<? extends AbstractPiglin> type;
        private final String name;
        private Mannequin mannequin;

        PiglinAngryAt(String id, EntityType<? extends AbstractPiglin> type, String name) {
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
            return "A brain-based mob (" + name + ") attacks the mannequin when its anger memory names it";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            AbstractPiglin piglin = arena.mob(type, 5, 0);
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
