package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.paper.body.CompanionBody;
import dev.hallonia.spike.paper.body.HuntCompanionGoal;
import dev.hallonia.spike.paper.body.Skins;
import dev.hallonia.spike.paper.fight.CubeMobTouch;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.Meal;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Slime;
import org.bukkit.entity.SulfurCube;
import org.bukkit.inventory.ItemStack;

/** Checks that prove the plugin's own rules on the demo companion and a mannequin: a meal, sleep and a cube's touch. */
final class PluginRuleChecks {
    private PluginRuleChecks() {
    }

    static List<Check> all() {
        return List.of(
                new DemoMeal(),
                new SleepSpot(true),
                new SleepSpot(false),
                new SlimeTouch(),
                new SulfurCubeTouch());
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
            body = arena.track(CompanionBody.spawn(arena.held, "Ranger", arena.at(0, 0, Arena.FACING_PLUS_X),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            pack = new CompanionPack("Ranger");
            pack.giveIronKit(new StandInOwner(arena.at(0, 0, Arena.FACING_PLUS_X)), line -> { });
            pack.giveRations();
            pack.dress(body);
            hunger.set(FOOD_AT_START, 0.0F);
            meal = new Meal(pack, hunger, said::add, "Ranger", said::add);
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
            String detail = Checks.fmt("food %d of 20, saturation %.1f, health %.1f, bread left %d, holding %s; log: %s",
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
            return emptyBedNearby ? "sleep_in_empty_bed" : "sleep_stands_guard_with_no_bed";
        }

        @Override
        public String claim() {
            return emptyBedNearby
                    ? "With its owner in bed and an empty bed 3 blocks away, the demo companion lies on that bed's head block, marks the bed occupied, and frees it on waking"
                    : "With its owner in bed and no empty bed, the demo companion stands guard "
                            + "at a post two blocks from its owner's bed, awake, and does not lie down";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = Checks.placeBed(arena, OWNER_BED_DZ, true);
            if (emptyBedNearby) {
                emptyBed = Checks.placeBed(arena, EMPTY_BED_DZ, false);
            }
            body = arena.mannequin(-5, 1);
            steering = new FollowSteering(body);
            sleep = SleepScene.whereEveryBedIsAllowed(arena.beds, said::add);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            sleep.tick(body, steering, ownerBed);
            if (!emptyBedNearby) {
                return guardOutcome(tick);
            }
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
            String where = Checks.fmt("asleep at tick %d, lying %.2f blocks along and %.2f across from its owner's pillow, %.4f above the floor, turned %.0f; log: %s",
                    asleepAtTick, x, z, y, yaw, String.join(" / ", said));
            boolean turnedAlongBed = Math.abs(Math.abs(yaw) - 180.0F) < 1.0F;
            boolean onBed = Math.abs(x) < 0.05 && Math.abs(z - EMPTY_BED_DZ) < 0.05 && Math.abs(y - 0.6875) < 0.05;
            boolean claimed = ((Bed) emptyBed.getBlockData()).isOccupied();
            sleep.wake(body);
            boolean freed = !((Bed) emptyBed.getBlockData()).isOccupied();
            String detail = where + Checks.fmt("; bed occupied while asleep: %b, freed on waking: %b", claimed, freed);
            return onBed && turnedAlongBed && claimed && freed ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        /** On guard for 20 ticks at a post by the owner's bed (the core's ring), awake, with its gravity. */
        private Outcome guardOutcome(int tick) {
            if (asleepAtTick < 0 && said.contains("on guard")) {
                asleepAtTick = tick;
            }
            if (asleepAtTick < 0 || tick < asleepAtTick + 20) {
                return null;
            }
            boolean atAPost = SleepScene.standsAtAPostOf(body.getLocation(), ownerBed);
            String detail = Checks.fmt("on guard at tick %d; at a post by its owner's bed: %b; asleep: %b; gravity: "
                    + "%b; log: %s", asleepAtTick, atAPost, sleep.isAsleep(), body.hasGravity(),
                    String.join(" / ", said));
            return atAPost && !sleep.isAsleep() && body.hasGravity() ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down or went on guard; log: " + String.join(" / ", said));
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
                return Checks.isHurt(mannequin) ? Outcome.fail("hurt at tick " + tick + " with no touch rule: the game does this by itself after all") : null;
            }
            if (touchingTicks == 0) {
                return Outcome.fail("the slime never touched the mannequin in " + TICKS_WITHOUT_RULE + " ticks");
            }
            CubeMobTouch.tick(mannequin);
            return Checks.isHurt(mannequin)
                    ? Outcome.pass(Checks.fmt("no damage in %d ticks, %d of them with the slime touching; with the touch rule, first damage at tick %d, health %.1f",
                            TICKS_WITHOUT_RULE, touchingTicks, tick, mannequin.getHealth()))
                    : null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no damage even with the touch rule; slime touched for " + touchingTicks + " ticks before it");
        }
    }

    /**
     * Known issue HAL-DEF-40: the sulfur cube is a cube too, and has no attack damage. It is put back half inside the
     * body on every tick, as bodies that overlap push each other apart, so that it touches.
     */
    private static final class SulfurCubeTouch implements Check {
        private static final int WATCH = 20;
        /** As large as the game makes them; the rule takes a cube of size 1 for harmless whatever its kind. */
        private static final int LARGEST = 2;
        private Mannequin mannequin;
        private SulfurCube cube;
        private int watched;
        private int touchingTicks;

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
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            cube = arena.mob(SulfurCube.class, 0.5, 0);
            cube.setSize(LARGEST);
            cube.setAI(false);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            watched++;
            cube.teleport(mannequin.getLocation().add(0.5, 0, 0));
            boolean touches = cube.getBoundingBox().expand(0.1).overlaps(mannequin.getBoundingBox())
                    && cube.hasLineOfSight(mannequin);
            touchingTicks += touches ? 1 : 0;
            try {
                CubeMobTouch.tick(mannequin);
            } catch (RuntimeException thrown) {
                return Outcome.fail("the touch threw at tick " + tick + ": " + thrown);
            }
            if (Checks.isHurt(mannequin)) {
                return Outcome.fail("hurt at tick " + tick);
            }
            if (watched < WATCH) {
                return null;
            }
            String detail = Checks.fmt("size %d, attack damage %s; touched in %d of %d ticks: nothing thrown, no harm",
                    cube.getSize(), cube.getAttribute(Attribute.ATTACK_DAMAGE) == null ? "none" : "some", touchingTicks,
                    WATCH);
            return touchingTicks == WATCH && cube.getSize() == LARGEST ? Outcome.pass(detail)
                    : Outcome.fail("cannot stage: " + detail);
        }
    }
}
