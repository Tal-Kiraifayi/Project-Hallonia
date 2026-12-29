package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Gait;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

/** Checks that prove how a mannequin walks, climbs and takes knockback when it is moved by added velocity. */
final class MovementChecks {
    /** The game's own numbers (26.3), written here: what the rules of a push and of a slide are worked out from. */
    private static final float STONE_FRICTION = 0.6F;
    private static final float ICE_FRICTION = 0.98F;
    /** The share of its speed a body in the air keeps each tick ({@code LivingEntity.travelInAir}). */
    private static final float AIR_DRAG = 0.91F;
    private static final float VERTICAL_DRAG = 0.98F;
    private static final double GRAVITY = 0.08;
    /** Less than this across in a tick is no motion: the game sets it to 0 ({@code LivingEntity.aiStep}). */
    private static final double NO_PROGRESS = 0.003;

    private MovementChecks() {
    }

    static List<Check> all() {
        return List.of(
                new Walk("walk_stone", Material.STONE, false, 16.64),
                new Walk("walk_ice", Material.ICE, false, 14.68),
                new Walk("walk_water", Material.STONE, true, 7.35),
                new Obstacle("step_up_slab", Material.STONE_SLAB, false),
                new Obstacle("jump_full_block", Material.STONE, true),
                new Knockback(),
                new PushFromOneHit(),
                new SlideAfterWalking(),
                new WalkOncePerTick());
    }

    /** Full forward input along +X, through the same walking rule the demo companion uses. */
    private static void pushForward(Mannequin mannequin, Walker walker) {
        pushForward(mannequin, walker, Gait.WALKING);
    }

    private static void pushForward(Mannequin mannequin, Walker walker, Gait gait) {
        mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
        walker.step(Arena.FACING_PLUS_X, gait);
    }

    private static final class Walk implements Check {
        private final String id;
        private final Material floor;
        private final boolean flooded;
        private final double neoForgeBlocks;
        private Mannequin mannequin;
        private Walker walker;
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
            walker = new Walker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            pushForward(mannequin, walker);
            if (tick == 60) {
                xAt60 = mannequin.getLocation().getX();
            }
            if (tick < 80) {
                return null;
            }
            double x = mannequin.getLocation().getX();
            double blocks = x - arena.x(-10);
            double drift = Math.abs(mannequin.getLocation().getZ() - arena.z(0));
            String detail = Checks.fmt("%.2f blocks in 80 ticks (NeoForge %.2f), final speed %.4f blocks/tick, drift %.3f, in water %b",
                    blocks, neoForgeBlocks, (x - xAt60) / 20.0, drift, mannequin.isInWater());
            return Math.abs(blocks - neoForgeBlocks) < 0.5 && drift < 0.5 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private static final class Obstacle implements Check {
        private final String id;
        private final Material obstacle;
        private final boolean jump;
        private Mannequin mannequin;
        private Walker walker;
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
            walker = new Walker(mannequin);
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
            pushForward(mannequin, walker);
            if (x > arena.x(0)) {
                return Outcome.pass("crossed at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("stuck %.2f blocks before the obstacle", arena.x(-3) - mannequin.getLocation().getX()));
        }
    }

    private static final class Knockback implements Check {
        private Mannequin mannequin;
        private Walker walker;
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
            walker = new Walker(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            pushForward(mannequin, walker);
            if (tick == 20) {
                mannequin.knockback(1.0, 0.0, -1.0);
            }
            maxSideways = Math.max(maxSideways, Math.abs(mannequin.getLocation().getZ() - arena.z(0)));
            if (tick < 50) {
                return null;
            }
            String detail = Checks.fmt("pushed %.2f blocks sideways (NeoForge 5.17)", maxSideways);
            return maxSideways > 0.5 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * How far, in blocks along the push, a push of {@code strength} carries a body that stood still on stone: the
     * game's rule, from 26.3's {@code LivingEntity}. {@code knockback} sets its horizontal speed to {@code strength}
     * away from the hit (half of what it had, 0 here, less the push) and its vertical speed to
     * {@code min(0.4, y / 2 + strength)}, where a body at rest on the ground has {@code y = (0 - 0.08) * 0.98}. Then
     * each tick, in {@code travelInAir}: it moves by its speed, and keeps {@code friction * 0.91} of the horizontal
     * part, the friction being that of the floor under it at the start of the tick (stone 0.6; in the air 1.0, so
     * 0.91); the vertical speed becomes {@code (y - 0.08) * 0.98}; a speed under 0.003 across is set to 0 at the
     * start of a tick ({@code aiStep}).
     */
    private static double pushDistance(double strength) {
        double along = strength;
        double up = Math.min(0.4, -GRAVITY * VERTICAL_DRAG / 2.0 + strength);
        double height = 0.0;
        double distance = 0.0;
        boolean onGround = true;
        for (int tick = 0; tick < 200; tick++) {
            along = Math.abs(along) < NO_PROGRESS ? 0.0 : along;
            up = Math.abs(up) < NO_PROGRESS ? 0.0 : up;
            float kept = (onGround ? STONE_FRICTION : 1.0F) * AIR_DRAG;
            distance += along;
            height += up;
            onGround = height <= 0.0 && up <= 0.0;
            if (onGround) {
                height = 0.0;
                up = 0.0;
            }
            along *= kept;
            up = (up - GRAVITY) * VERTICAL_DRAG;
        }
        return distance;
    }

    /**
     * The speed, in blocks a tick, that a body walked at a walking player's pace keeps once a tick's friction has been
     * taken off, on a floor of this friction: what it still has to slide on. A tick's walking moves it by
     * {@code step} ({@link FollowProofChecks#walkingPlayerStep}), and it keeps {@code friction * 0.91} of its speed:
     * the speed left after the friction is {@code step * friction * 0.91}.
     */
    private static double speedLeftAfterWalking(float friction) {
        return FollowProofChecks.walkingPlayerStep(friction) * (friction * AIR_DRAG);
    }

    /**
     * How far a body slides from a speed, on a floor of this friction, with no more push: it moves by its speed each
     * tick and keeps {@code friction * 0.91} of it, until the speed is under 0.003 and the game sets it to 0. Without
     * that cut the sum is {@code speed / (1 - friction * 0.91)}.
     */
    private static double slideFrom(double speed, float friction) {
        float kept = friction * AIR_DRAG;
        double slide = 0.0;
        for (double now = speed; Math.abs(now) >= NO_PROGRESS; now *= kept) {
            slide += now;
        }
        return slide;
    }

    private static double attribute(LivingEntity entity, Attribute attribute) {
        AttributeInstance instance = entity.getAttribute(attribute);
        return instance == null ? 0.0 : instance.getValue();
    }

    /**
     * CMB-05 against the game's rule at 0.4 (TD-23, the push of a hit): one zombie lands one plain hit on a body that
     * stands still on stone, and how far the body comes to rest from where it stood is compared with
     * {@link #pushDistance} at 0.4, a hit's strength ({@code LivingEntity.dealDefaultKnockback}). The body is a bare
     * mannequin with the companion's mark, as {@code knockback_while_walking} uses: no steering to push back. Its
     * distance is 1.989 blocks at 0.4, 5.169 at the 1.0 that {@code knockback_while_walking} pushes with.
     *
     * <p>Chance is held out. One hit: the zombie's AI is off and the check calls its attack once; exactly one damage
     * event, of the cause ENTITY_ATTACK, is asked. No critical: a mob's attack ({@code Mob.doHurtTarget}) has none. No
     * extra push: the zombie holds nothing and its attack knockback is 0, both asked. Known direction: the zombie stands
     * one block from the body along +X on the same line, so the push is along -X. Nothing resists it: the body's armour
     * and knockback resistance are asked to be 0.
     *
     * <p>The tolerance, 0.10 blocks: the figure is worked out with the body's vertical speed at rest, -0.0784, as the
     * hit finds it; had the hit found 0 the distance would be 2.064, 0.075 more. 0.10 holds both and is a twentieth
     * of the figure. A push at 0.5 (2.580) is outside it, as is one at 0.2 (0.802: a knockback resistance of a half).
     *
     * @platform.paper hit-push-rule: Zombie#attack calls the game's Mob.doHurtTarget (as
     *     {@code fight_one_plain_hit_pushes_and_is_logged} uses it); the push is read as the mannequin's location.
     *     Tested.
     * @platform.neoforge hit-push-rule: Mob.doHurtTarget(ServerLevel, Entity) would be called directly. Not built.
     */
    private static final class PushFromOneHit implements Check, Listener {
        private static final int HIT_AT = 20;
        private static final int WATCH_FOR = 60;
        /** At rest for the last this many ticks of the watch, at least. */
        private static final int STILL_FOR = 20;
        /** {@code LivingEntity.dealDefaultKnockback}, written here. */
        private static final double HIT_STRENGTH = 0.4;
        private static final double TOLERANCE = 0.10;
        private static final double MOST_SIDEWAYS = 0.05;
        private final List<String> damages = new ArrayList<>();
        private Mannequin mannequin;
        private Zombie zombie;
        private double healthBefore = Double.NaN;
        private double startX;
        private double startZ;
        private Location last;
        /** The farthest it moved across in one tick of the last {@link #STILL_FOR}. */
        private double mostMoveWhileStill;

        @Override
        public String id() {
            return "knockback_from_one_hit_matches_the_rule";
        }

        @Override
        public String claim() {
            return "One plain hit from a zombie, once, on a bare mannequin standing still on stone, pushes it away"
                    + " along the line from the zombie as far as the game's rule at 0.4 works out (within 0.10 blocks)";
        }

        @Override
        public int timeoutTicks() {
            return HIT_AT + WATCH_FOR + 20;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(-10, 0);
            zombie = arena.mob(Zombie.class, -9, 0);
            zombie.setAI(false);
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (event.getEntity().equals(mannequin)) {
                damages.add(event.getCause().name());
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == HIT_AT) {
                Location at = mannequin.getLocation();
                startX = at.getX();
                startZ = at.getZ();
                healthBefore = mannequin.getHealth();
                zombie.attack(mannequin);
            }
            Location now = mannequin.getLocation();
            if (tick > HIT_AT + WATCH_FOR - STILL_FOR) {
                mostMoveWhileStill = Math.max(mostMoveWhileStill, FollowSteering.horizontalDistance(last, now));
            }
            last = now;
            if (tick < HIT_AT + WATCH_FOR) {
                return null;
            }
            return finish(verdictNow());
        }

        private Outcome verdictNow() {
            Location rest = mannequin.getLocation();
            double pushed = startX - rest.getX();
            double expected = pushDistance(HIT_STRENGTH);
            double sideways = Math.abs(rest.getZ() - startZ);
            boolean right = Math.abs(pushed - expected) <= TOLERANCE;
            boolean straight = sideways <= MOST_SIDEWAYS;
            boolean still = mostMoveWhileStill < NO_PROGRESS;
            boolean once = damages.equals(List.of("ENTITY_ATTACK")) && mannequin.getHealth() < healthBefore;
            boolean sceneHeld = attribute(mannequin, Attribute.ARMOR) == 0.0
                    && attribute(mannequin, Attribute.KNOCKBACK_RESISTANCE) == 0.0
                    && attribute(zombie, Attribute.ATTACK_KNOCKBACK) == 0.0
                    && zombie.getEquipment().getItemInMainHand().getType() == Material.AIR;
            String detail = Checks.fmt("pushed %.3f blocks along -X, the rule at %.1f gives %.3f (within %.2f asked):"
                            + " %b; sideways %.3f (at most %.2f): %b; moved at most %.4f in a tick of the"
                            + " last %d (under %.3f asked): %b;"
                            + " damage events %s, health %.1f to %.1f, exactly one ENTITY_ATTACK that took health: %b;"
                            + " armour %.1f, knockback resistance %.1f, zombie's attack knockback %.1f, zombie holding %s (all 0 and"
                            + " AIR asked): %b; the rule at 1.0 gives %.3f",
                    pushed, HIT_STRENGTH, expected, TOLERANCE, right, sideways, MOST_SIDEWAYS, straight,
                    mostMoveWhileStill, STILL_FOR, NO_PROGRESS, still, damages, healthBefore,
                    mannequin.getHealth(), once, attribute(mannequin, Attribute.ARMOR),
                    attribute(mannequin, Attribute.KNOCKBACK_RESISTANCE),
                    attribute(zombie, Attribute.ATTACK_KNOCKBACK),
                    zombie.getEquipment().getItemInMainHand().getType(), sceneHeld, pushDistance(1.0));
            return right && straight && still && once && sceneHeld ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private Outcome finish(Outcome outcome) {
            HandlerList.unregisterAll(this);
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; damage events " + damages));
        }

        @Override
        public void onThrow(Arena arena) {
            HandlerList.unregisterAll(this);
        }
    }

    /**
     * MOV-19 against the game's rule (TD-23, the slide): two mannequins walked by the plugin's own {@link Walker} for
     * 80 ticks, one on ice (a strip at dz -6 to -1, friction 0.98) and one on stone (friction 0.6), then not pushed any
     * more. Each slides on by the game's own friction; how far it slides from where the push stopped is compared with
     * {@link #slideFrom} the speed it had, and the speed it had with {@link #speedLeftAfterWalking}.
     *
     * <p>Worked out: a tick's push is {@code 0.1 * 0.98 * 0.216 / f^3} (stone: 0.098; ice: 0.02249) and the speed
     * settles at {@code push / (1 - 0.91 f)} a tick, 0.2159 on stone and 0.2079 on ice; what is left after the tick's
     * friction is that times {@code 0.91 f}: 0.1179 on stone, 0.1854 on ice. It keeps {@code 0.91 f} a tick: 0.546 and
     * 0.8918. The sum of the slide is the speed over {@code 1 - 0.91 f}: 0.2596 on stone and 1.713 on ice, less what
     * the game's cut of any speed under 0.003 takes off: 0.256 and 1.688. So TD-23's "about 1.7 blocks" is right.
     *
     * <p>Tolerances. The speed at the stop, 0.005: 80 ticks of walking leave it short of settled by a share of
     * {@code 0.8918^80}, 0.0001, and a push missed at the start fades the same way. The slide, 0.05: the cut is in
     * the figure already; 0.05 is a fifth of the stone slide and a thirtieth of the ice slide, and a push that went
     * on one tick more would add 0.2 on ice. Ice slides at least four times as far as stone (6.6 worked out), the
     * comparison the case asks for.
     *
     * @platform.paper slide-after-walking: The speed at the stop is read with Entity#getVelocity, the game's delta
     *     movement. Tested.
     * @platform.neoforge slide-after-walking: Entity.getDeltaMovement. Not built.
     */
    private static final class SlideAfterWalking implements Check {
        private static final int WALK_TICKS = 80;
        /** A check's ticks start at 1, so the pushes are on ticks 1 to 80 and the last one's move is seen on the next. */
        private static final int STOPPED_AT = WALK_TICKS + 1;
        private static final int WATCH_AFTER_STOP = 100;
        private static final double SPEED_TOLERANCE = 0.005;
        private static final double SLIDE_TOLERANCE = 0.05;
        private static final double ICE_TIMES_STONE = 4.0;
        private Lane ice;
        private Lane stone;

        @Override
        public String id() {
            return "slide_after_walking_matches_the_rule";
        }

        @Override
        public String claim() {
            return "Walked 80 ticks and then not pushed, a mannequin slides on as far as the game's friction works out,"
                    + " about 1.7 blocks on ice and 0.26 on stone, and ice at least four times as far as stone";
        }

        @Override
        public int timeoutTicks() {
            return STOPPED_AT + WATCH_AFTER_STOP + 20;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = -15; dx <= 15; dx++) {
                for (int dz = -6; dz <= -1; dz++) {
                    arena.block(dx, 0, dz, Material.ICE);
                }
            }
            ice = new Lane(arena.mannequin(-10, -3), ICE_FRICTION);
            stone = new Lane(arena.mannequin(-10, 3), STONE_FRICTION);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            ice.tick(tick);
            stone.tick(tick);
            if (tick < STOPPED_AT + WATCH_AFTER_STOP) {
                return null;
            }
            boolean sceneHeld = ice.floor().equals(Material.ICE.name()) && stone.floor().equals(Material.STONE.name());
            boolean far = ice.slide() >= ICE_TIMES_STONE * stone.slide();
            String detail = Checks.fmt("ice: %s; stone: %s; ice slid %.1f times as far (at least %.0f asked): %b;"
                            + " floors held: %b",
                    ice.describe(), stone.describe(), ice.slide() / stone.slide(), ICE_TIMES_STONE, far, sceneHeld);
            return sceneHeld && far && ice.right() && stone.right() ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        /** One mannequin on one floor: walked until the stop, then watched. */
        private static final class Lane {
            private final Mannequin mannequin;
            private final Walker walker;
            private final float friction;
            private double stoppedAtX = Double.NaN;
            private double speedAtStop = Double.NaN;
            private double lastX = Double.NaN;
            private double lastMove = Double.NaN;

            Lane(Mannequin mannequin, float friction) {
                this.mannequin = mannequin;
                this.walker = new Walker(mannequin);
                this.friction = friction;
            }

            void tick(int tick) {
                double x = mannequin.getLocation().getX();
                lastMove = x - lastX;
                lastX = x;
                if (tick <= WALK_TICKS) {
                    pushForward(mannequin, walker);
                } else if (tick == STOPPED_AT) {
                    stoppedAtX = x;
                    speedAtStop = mannequin.getVelocity().getX();
                }
            }

            double slide() {
                return lastX - stoppedAtX;
            }

            String floor() {
                return mannequin.getLocation().subtract(0.0, 0.5, 0.0).getBlock().getType().name();
            }

            boolean right() {
                double expectedSpeed = speedLeftAfterWalking(friction);
                return Math.abs(speedAtStop - expectedSpeed) <= SPEED_TOLERANCE
                        && Math.abs(slide() - slideFrom(expectedSpeed, friction)) <= SLIDE_TOLERANCE
                        && Math.abs(lastMove) < NO_PROGRESS;
            }

            String describe() {
                double expectedSpeed = speedLeftAfterWalking(friction);
                return Checks.fmt("speed at the stop %.4f (rule %.4f, within %.3f asked), slid %.3f blocks (rule %.3f,"
                                + " within %.2f asked), moved %.4f in the last tick (under %.3f asked), at rest on %s:"
                                + " %b",
                        speedAtStop, expectedSpeed, SPEED_TOLERANCE, slide(), slideFrom(expectedSpeed, friction),
                        SLIDE_TOLERANCE, lastMove, NO_PROGRESS, floor(), right());
            }
        }
    }

    /**
     * A body the server does not tick is stood in for by asking the steering many times in one tick: the body's age
     * does not move between the calls, as it does not while the server holds the body. Only this scene is touched.
     */
    private static final class WalkOncePerTick implements Check {
        private static final int CALLS = 10;
        private static final double OWNER_AWAY = 6.0;
        /** One walking push at most: speed 0.1 times the input damping 0.98, on stone. */
        private static final double ONE_WALK_PUSH = Walker.WALK_SPEED * 0.98;
        /** The push in the air or water: 0.02 times the input damping 0.98. */
        private static final double AIR_PUSH = 0.02 * 0.98;
        private Mannequin mannequin;
        private FollowSteering steering;
        private int firstAge;
        private boolean firstSeen;

        @Override
        public String id() {
            return "walk_pushes_a_body_once_however_often_called";
        }

        @Override
        public String claim() {
            return "Asked to follow ten times in one tick, with its age not moving, the body's velocity grows by exactly one"
                    + " ordinary walking push (0.098 on stone, 0.0196 in the air);"
                    + " once the age has moved, the next calls push again, by one";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(-10, 0);
            steering = new FollowSteering(mannequin);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            int ageBefore = mannequin.getTicksLived();
            if (firstSeen) {
                return nextAge(ageBefore);
            }
            double expected = expectedPush();
            boolean[] right = new boolean[1];
            boolean onGround = mannequin.isOnGround();
            String seen = askTenTimes(expected, right);
            boolean sameAge = mannequin.getTicksLived() == ageBefore;
            boolean exact = right[0];
            String detail = Checks.fmt("%d calls at age %d (age unchanged: %b), on the ground %b; %s", CALLS, ageBefore,
                    sameAge, onGround, seen);
            if (!(sameAge && exact)) {
                return Outcome.fail(detail);
            }
            firstSeen = true;
            firstAge = ageBefore;
            return null;
        }

        /** What one walking push is now: the ground's on stone, the air's off the ground. */
        private double expectedPush() {
            return mannequin.isOnGround() ? ONE_WALK_PUSH : AIR_PUSH;
        }

        /** Speed before the first call, then after each call: the first adds the push, the others add nothing. */
        private String askTenTimes(double expected, boolean[] right) {
            Vector start = mannequin.getVelocity();
            Vector first = null;
            double firstAdded = 0.0;
            double laterMost = 0.0;
            for (int call = 0; call < CALLS; call++) {
                steering.tick(mannequin.getLocation().add(OWNER_AWAY, 0.0, 0.0));
                Vector now = mannequin.getVelocity();
                if (first == null) {
                    first = now;
                    firstAdded = change(start, now);
                } else {
                    laterMost = Math.max(laterMost, change(first, now));
                }
            }
            right[0] = Math.abs(firstAdded - expected) <= expected * 0.01 && laterMost < 1e-9;
            return Checks.fmt("speed before %.4f; first call added %.4f (expected %.4f); the other %d calls changed it by"
                    + " at most %.4f (none expected)", Math.hypot(start.getX(), start.getZ()), firstAdded, expected,
                    CALLS - 1, laterMost);
        }

        private static double change(Vector from, Vector to) {
            return Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
        }

        /** Once the body has been ticked, the steering pushes it again, by one push at most. */
        private Outcome nextAge(int age) {
            if (age == firstAge) {
                return null;
            }
            double expected = expectedPush();
            boolean[] right = new boolean[1];
            String seen = askTenTimes(expected, right);
            boolean again = right[0];
            String detail = Checks.fmt("age moved %d to %d; %s", firstAge, age, seen);
            return again ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
