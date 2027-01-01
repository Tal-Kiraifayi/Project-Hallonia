package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.Aim;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.HorizontalDistance;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

/**
 * What the game and the mod's adapters do to a companion's body in a fight, on a mannequin with no companion behind it:
 * the shield, the touch of cubes, and a monster that hunts it. The names, scenes and bounds are the Paper plugin's but
 * for {@code shield_stays_up_against_an_axe} and {@code fight_a_listener_that_throws_at_a_touch_is_told_once}, which
 * are the mod's own.
 *
 * @platform.neoforge mob-spawn-route: EntityType#spawn with EntitySpawnReason.NATURAL runs Mob#finalizeSpawn and adds
 *     the mob with its passengers; MobHunting hears each in EntityJoinLevelEvent. Tested headless by
 *     fight_spawned_zombie_goes_for_it_and_hits (GitHub run 53082608062): the goal was on the zombie as it entered the
 *     level.
 */
final class BareBodyFightChecks {
    private static final float HIT = 6.0F;
    /** The shield is raised on tick 1 and blocks from 5 ticks later on; the first hit is well past that. */
    private static final int HIT_AT = 12;

    private BareBodyFightChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new ShieldAlone(held), new ShieldAgainstAnAxe(held), new ShieldAgainstZombie(held),
                new SlimeTouch(held), new SulfurCubeTouch(held), new ListenerThrowsAtATouch(held),
                new SpawnedZombieGoesForIt(held));
    }

    /** A mannequin of the check's own, tagged once it is in the level: the entry rule refuses a tagged one. */
    private static Mannequin body(Arena arena, double dx, double dz) {
        Mannequin body = arena.mannequin(dx, dz, Arena.FACING_PLUS_X);
        face(body, Arena.FACING_PLUS_X);
        Companions.mark(body);
        return body;
    }

    private static Mannequin bodyWithShield(Arena arena, double dx, double dz) {
        Mannequin body = body(arena, dx, dz);
        body.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        return body;
    }

    /** The game blocks by where the head looks. */
    private static void face(Mannequin body, float yaw) {
        body.setYRot(yaw);
        body.setYHeadRot(yaw);
    }

    private static boolean isHurt(Mannequin body) {
        return !body.isAlive() || body.getHealth() < body.getMaxHealth();
    }

    private static double across(Entity one, Entity other) {
        return HorizontalDistance.between(one.getX(), one.getZ(), other.getX(), other.getZ());
    }

    /** The event comes for a hit from behind too, with nothing blocked. */
    private static boolean isStopped(LivingShieldBlockEvent event, Mannequin body) {
        return event.getEntity() == body && event.getBlocked() && event.getBlockedDamage() > 0.0F;
    }

    private static boolean touches(AbstractCubeMob cube, Mannequin body) {
        return cube.getBoundingBox().inflate(0.1).intersects(body.getBoundingBox());
    }

    /** Half a block to one side of the body, where it overlaps it; bodies that overlap push each other apart. */
    private static void putAgainst(AbstractCubeMob cube, Mannequin body, double side) {
        cube.setPos(body.getX() + side, body.getY(), body.getZ());
    }

    /** The game's own block, with no rule of the mod's. On Paper this is a known gap, which a rule of ours fills. */
    private static final class ShieldAlone extends SessionCheck {
        private Mannequin attacker;
        private Mannequin facing;
        private Mannequin turnedAway;
        private Mannequin lowered;

        ShieldAlone(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "shield_alone_blocks";
        }

        @Override
        public String claim() {
            return "With no rule of the mod's, a mannequin that raises a shield takes nothing from a hit in front"
                    + " of it, and damage from behind or with the shield down";
        }

        @Override
        public int timeoutTicks() {
            return 30;
        }

        @Override
        public void start(Arena arena) {
            attacker = arena.mannequin(3, 0, Arena.FACING_PLUS_X);
            facing = bodyWithShield(arena, 0, 0);
            turnedAway = bodyWithShield(arena, 6, 0);
            lowered = bodyWithShield(arena, 0, 3);
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                ShieldArm.raise(facing, new Contained(lines::add));
                ShieldArm.raise(turnedAway, new Contained(lines::add));
            }
            if (tick < HIT_AT) {
                return null;
            }
            boolean raised = ShieldArm.isRaised(facing) && ShieldArm.isRaised(turnedAway);
            answers.record(fmt("shields up after %d ticks %s", HIT_AT - 1, yesNo(raised)), raised);
            double fromFront = lostTo(arena, facing);
            answers.record(fmt("%.0f damage from the front lost %.1f (0.0)", HIT, fromFront), fromFront == 0.0);
            double fromBehind = lostTo(arena, turnedAway);
            answers.record(fmt("from behind %.1f (more than 0)", fromBehind), fromBehind > 0.0);
            double shieldDown = lostTo(arena, lowered);
            answers.record(fmt("shield down %.1f (more than 0)", shieldDown), shieldDown > 0.0);
            return finish(arena.level);
        }

        private double lostTo(Arena arena, Mannequin target) {
            double before = target.getHealth();
            target.hurtServer(arena.level, attacker.damageSources().mobAttack(attacker), HIT);
            return before - target.getHealth();
        }
    }

    /** The mod's own. To a player an axe lowers the shield; to any other living entity the game does not. */
    private static final class ShieldAgainstAnAxe extends SessionCheck {
        /** Past the moment of invulnerability after the first hit. */
        private static final int SECOND_HIT_AT = HIT_AT + 20;
        private Mannequin body;
        private Zombie zombie;
        private int blocked;

        ShieldAgainstAnAxe(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "shield_stays_up_against_an_axe";
        }

        @Override
        public String claim() {
            return "A zombie's hit with an iron axe, which would lower a player's shield, leaves a mannequin's shield"
                    + " up: a second hit 20 ticks later is blocked too, and no health is lost";
        }

        @Override
        public int timeoutTicks() {
            return SECOND_HIT_AT + 10;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                put(arena);
            }
            if (tick == HIT_AT || tick == SECOND_HIT_AT) {
                zombie.doHurtTarget(arena.level, body);
            }
            if (tick <= SECOND_HIT_AT) {
                return null;
            }
            answers.record(fmt("hits blocked %d (2), shield up after them %s, health %.1f (20.0)", blocked,
                    yesNo(ShieldArm.isRaised(body)), body.getHealth()),
                    blocked == 2 && ShieldArm.isRaised(body) && !isHurt(body));
            return finish(arena.level);
        }

        private void put(Arena arena) {
            body = bodyWithShield(arena, 0, 0);
            zombie = arena.mob(EntityTypes.ZOMBIE, 2, 0);
            zombie.setNoAi(true);
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
            if (zombie.getSecondsToDisableBlocking() <= 0.0F) {
                answers.cannotStage("the zombie's axe lowers nobody's shield");
            }
            hears(EventPriority.LOWEST, LivingShieldBlockEvent.class, event -> {
                if (isStopped(event, body)) {
                    blocked++;
                }
            });
            ShieldArm.raise(body, new Contained(lines::add));
        }
    }

    /** A real mob's own attacks on a shield that is held up and turned towards it every tick. */
    private static final class ShieldAgainstZombie extends SessionCheck {
        private static final int WATCH = 300;
        private Mannequin body;
        private Zombie zombie;
        private int blocked;

        ShieldAgainstZombie(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "shield_against_zombie";
        }

        @Override
        public String claim() {
            return "For 300 ticks a zombie's hits do nothing to a mannequin that keeps a raised shield turned towards"
                    + " it";
        }

        @Override
        public int timeoutTicks() {
            return WATCH + 10;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                body = bodyWithShield(arena, 0, 0);
                zombie = arena.mob(EntityTypes.ZOMBIE, 4, 0);
                HuntCompanionGoal.attachTo(zombie, lines::add);
                hears(EventPriority.LOWEST, LivingShieldBlockEvent.class, event -> {
                    if (isStopped(event, body)) {
                        blocked++;
                    }
                });
            }
            face(body, Aim.yaw(body.getX(), body.getZ(), zombie.getX(), zombie.getZ()));
            ShieldArm.raise(body, new Contained(lines::add));
            if (tick < WATCH && !isHurt(body)) {
                return null;
            }
            answers.record(fmt("%d hits blocked (at least 1) by tick %d, health %.1f (20.0)", blocked, tick,
                    body.getHealth()), blocked > 0 && !isHurt(body));
            return finish(arena.level);
        }
    }

    /**
     * A slime's touch: first what the game alone does to a mannequin, then with the touch rule. The slime is put
     * against the body for both, so that it touches; its AI is on, as the game has a slime with its AI off hurt nobody.
     */
    private static final class SlimeTouch extends SessionCheck {
        private static final int TICKS_WITHOUT_RULE = 200;
        private Mannequin body;
        private AbstractCubeMob slime;
        private int touchingTicks;

        SlimeTouch(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "slime_touch_damage";
        }

        @Override
        public String claim() {
            return "A slime that touches a mannequin does it no harm by itself in 200 ticks; with the mod's touch rule"
                    + " its touch deals damage";
        }

        @Override
        public int timeoutTicks() {
            return TICKS_WITHOUT_RULE + 20;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                body = body(arena, 0, 0);
                slime = arena.mob(EntityTypes.SLIME, 0.5, 0);
                slime.setSize(2, true);
                putAgainst(slime, body, 0.5);
                HuntCompanionGoal.attachTo(slime, lines::add);
            }
            if (tick <= TICKS_WITHOUT_RULE) {
                touchingTicks += touches(slime, body) ? 1 : 0;
                return isHurt(body) ? judged(arena, tick) : null;
            }
            putAgainst(slime, body, 0.5);
            CubeMobTouch.tick(body, new Contained(lines::add));
            return isHurt(body) ? judged(arena, tick) : null;
        }

        private Outcome judged(Arena arena, int tick) {
            answers.record(fmt("touched in %d of %d ticks without the rule (at least 1)", touchingTicks,
                    TICKS_WITHOUT_RULE), touchingTicks > 0);
            answers.record(fmt("first hurt at tick %d (after %d), health %.1f", tick, TICKS_WITHOUT_RULE,
                    body.getHealth()), isHurt(body) && tick > TICKS_WITHOUT_RULE);
            return finish(arena.level);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return judged(arena, timeoutTicks());
        }
    }

    /** Known issue HAL-DEF-40: the cube is put back half inside the body on every tick, so that it touches. */
    private static final class SulfurCubeTouch extends SessionCheck {
        private static final int WATCH = 20;
        /** As large as the game makes them; the rule takes a cube of size 1 for harmless whatever its kind. */
        private static final int LARGEST = 2;
        private Mannequin body;
        private AbstractCubeMob cube;
        private int touchingTicks;

        SulfurCubeTouch(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "sulfur_cube_touch_is_harmless";
        }

        @Override
        public String claim() {
            return "With the touch rule, a sulfur cube that touches a companion's body for 20 ticks throws nothing and"
                    + " does it no harm";
        }

        @Override
        public int timeoutTicks() {
            return WATCH + 10;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                body = body(arena, 0, 0);
                cube = arena.mob(EntityTypes.SULFUR_CUBE, 0.5, 0);
                cube.setSize(LARGEST, true);
                cube.setNoAi(true);
            }
            putAgainst(cube, body, 0.5);
            touchingTicks += touches(cube, body) && cube.hasLineOfSight(body) ? 1 : 0;
            CubeMobTouch.tick(body, new Contained(lines::add));
            if (tick < WATCH) {
                return null;
            }
            if (touchingTicks != WATCH || cube.getSize() != LARGEST) {
                answers.cannotStage(fmt("a cube of size %d touched in %d of %d ticks", cube.getSize(), touchingTicks,
                        WATCH));
            }
            answers.note(fmt("has an attack damage %s",
                    yesNo(cube.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE))));
            answers.record(fmt("thrown, by the log: %s (nothing)", lines), lines.isEmpty());
            answers.record(fmt("health %.1f (20.0)", body.getHealth()), !isHurt(body));
            return finish(arena.level);
        }
    }

    /**
     * The mod's own, on two bodies. Two magma cubes touch the first, and a listener throws at every hit of one of them
     * while the other's land. One cube touches the second, and a listener throws at the knockback of its hits: by
     * then the game has begun the moment of invulnerability, so it refuses the cube's touches until the next one
     * that throws.
     */
    private static final class ListenerThrowsAtATouch extends SessionCheck {
        private static final String THREW = "something threw at a cube's touch";
        private static final int WATCH = 30;
        private final List<String> firstLog = new ArrayList<>();
        private final List<String> secondLog = new ArrayList<>();
        private Mannequin first;
        private Mannequin second;
        private AbstractCubeMob thrownAt;
        private AbstractCubeMob other;
        private AbstractCubeMob alone;
        private Contained atFirst;
        private Contained atSecond;
        private int threwAtFirst;
        private int landed;
        private int threwAtSecond;

        ListenerThrowsAtATouch(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "fight_a_listener_that_throws_at_a_touch_is_told_once";
        }

        @Override
        public String claim() {
            return "A listener that goes on throwing at a magma cube's touches has one line in the log in 30 ticks,"
                    + " while another cube's touches land, and while the game refuses the cube's own between two"
                    + " throws";
        }

        @Override
        public int timeoutTicks() {
            return WATCH + 10;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                put(arena);
                listen();
            }
            putAgainst(thrownAt, first, 0.5);
            putAgainst(other, first, -0.5);
            putAgainst(alone, second, 0.5);
            CubeMobTouch.tick(first, atFirst);
            CubeMobTouch.tick(second, atSecond);
            if (tick < WATCH) {
                return null;
            }
            if (threwAtFirst < 2 || landed < 2 || threwAtSecond < 2) {
                answers.cannotStage(fmt("threw %d times beside %d touches that landed, and %d times at the cube alone"
                        + " (2 of each)", threwAtFirst, landed, threwAtSecond));
            }
            answers.record(fmt("beside another cube: threw %d times, lines of it in the log %d (1)", threwAtFirst,
                    told(firstLog)), told(firstLog) == 1);
            answers.record(fmt("refused between its hits: threw %d times, lines of it in the log %d (1)", threwAtSecond,
                    told(secondLog)), told(secondLog) == 1);
            return finish(arena.level);
        }

        private static long told(List<String> log) {
            return log.stream().filter(line -> line.contains(THREW)).count();
        }

        private void put(Arena arena) {
            first = body(arena, 0, 0);
            second = body(arena, 0, 3);
            thrownAt = magmaCube(arena, 0.5, 0);
            other = magmaCube(arena, -0.5, 0);
            alone = magmaCube(arena, 0.5, 3);
            atFirst = new Contained(firstLog::add);
            atSecond = new Contained(secondLog::add);
        }

        private void listen() {
            hears(EventPriority.NORMAL, LivingIncomingDamageEvent.class, event -> {
                if (event.getEntity() == first && event.getSource().getEntity() == thrownAt) {
                    threwAtFirst++;
                    throw new IllegalStateException("staged by the check");
                }
            });
            hears(EventPriority.NORMAL, LivingDamageEvent.Post.class, event -> {
                if (event.getEntity() == first && event.getSource().getEntity() == other) {
                    landed++;
                }
            });
            hears(EventPriority.NORMAL, LivingKnockBackEvent.class, event -> {
                if (event.getEntity() == second) {
                    threwAtSecond++;
                    throw new IllegalStateException("staged by the check");
                }
            });
        }

        private AbstractCubeMob magmaCube(Arena arena, double dx, double dz) {
            AbstractCubeMob cube = arena.mob(EntityTypes.MAGMA_CUBE, dx, dz);
            cube.setSize(2, true);
            cube.setNoAi(true);
            return cube;
        }
    }

    /**
     * The mod's hunting listener hears this one spawn and nothing else, as the checks run side by side: with it, the
     * mobs of the others would hunt too. Nearer to the zombie than the companion's body stands a mannequin that is no
     * companion, which Paper's scene does not have: the zombie is to leave it alone.
     */
    private static final class SpawnedZombieGoesForIt extends SessionCheck {
        private static final int SPAWN_DX = 5;
        private static final int LIMIT = 400;
        private static final double LEAST_CLOSING = 2.0;
        private Mannequin body;
        private Mannequin noCompanion;
        private Zombie zombie;
        private boolean goalOnEntering;
        private double spawnDistance;
        private int targetedAt = -1;
        private double hitDistance = -1;
        private float hit;

        SpawnedZombieGoesForIt(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "fight_spawned_zombie_goes_for_it_and_hits";
        }

        @Override
        public String claim() {
            return "A zombie spawned as the world spawns one, with the mod's hunting listener on the bus and nothing"
                    + " attached by the check, takes a companion's body as its target and not a nearer mannequin that"
                    + " is no companion, walks at least 2.0 blocks nearer it and hits it";
        }

        @Override
        public int timeoutTicks() {
            return LIMIT;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                spawn(arena);
                return null;
            }
            if (targetedAt < 0 && zombie.getTarget() == body) {
                targetedAt = tick;
            }
            return hitDistance < 0 ? null : judged(arena, tick);
        }

        private void spawn(Arena arena) {
            body = body(arena, 0, 0);
            noCompanion = arena.mannequin(SPAWN_DX, 3, Arena.FACING_PLUS_X);
            hears(EventPriority.NORMAL, EntityJoinLevelEvent.class, new MobHunting(lines::add)::onEntityJoinLevel);
            zombie = EntityTypes.ZOMBIE.spawn(arena.level, arena.pos(SPAWN_DX, 1, 0), EntitySpawnReason.NATURAL);
            stopHearing();
            if (zombie == null) {
                throw new IllegalStateException("the game spawned no zombie");
            }
            arena.track(zombie);
            if (zombie.getVehicle() != null) {
                arena.track(zombie.getVehicle());
            }
            zombie.setPersistenceRequired();
            goalOnEntering = HuntCompanionGoal.isAttachedTo(zombie);
            spawnDistance = across(zombie, body);
            hears(EventPriority.NORMAL, LivingDamageEvent.Post.class, event -> {
                if (hitDistance < 0 && event.getEntity() == body && event.getSource().getEntity() == zombie) {
                    hitDistance = across(zombie, body);
                    hit = event.getHealthDamage();
                }
            });
        }

        private Outcome judged(Arena arena, int tick) {
            answers.record(fmt("hunting goal on it as it entered the level %s", yesNo(goalOnEntering)), goalOnEntering);
            answers.record(fmt("targeted the body at tick %d (not never, -1)", targetedAt), targetedAt >= 0);
            answers.record(fmt("by tick %d hit for %.2f (more than 0), %.2f blocks off when spawned and %.2f when it"
                    + " hit (at least %.1f nearer)", tick, hit, spawnDistance, hitDistance, LEAST_CLOSING),
                    hit > 0.0F && spawnDistance - hitDistance >= LEAST_CLOSING);
            answers.record(fmt("the other mannequin hurt %s (no)", yesNo(isHurt(noCompanion))), !isHurt(noCompanion));
            answers.note(fmt("baby %s, riding %s", yesNo(zombie.isBaby()), zombie.getVehicle()));
            return finish(arena.level);
        }

        /** No hit in time: the distance of the hit stays -1, so what follows from it is no answer. */
        @Override
        public Outcome onTimeout(Arena arena) {
            answers.record(fmt("no hit in %d ticks, hunting goal on it %s, targeted the body at tick %d, after the"
                    + " other mannequin now %s", LIMIT, yesNo(goalOnEntering), targetedAt,
                    yesNo(zombie.getTarget() == noCompanion)), false);
            return finish(arena.level);
        }
    }
}
