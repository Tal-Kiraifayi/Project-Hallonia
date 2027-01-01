package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.ServerTimeRules;
import dev.hallonia.spike.paper.body.HuntCompanionGoal;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * One scene of the server-time measurement, step 2 (design, section 3): how 25 companions are put to work, built anew for
 * each block. A scene only sets up and observes; the run times {@code companion.tick()} and writes the file, and
 * {@code spikes/server_time_scenes.py} judges whether the scene was what it claims. Every number here that the design
 * does not give is an own number and a Hypothesis until the scene has run.
 *
 * <p>Each tick, on both sides, the run calls {@link #before} (outside the clock: the script of what comes from outside),
 * then ticks the companions on the side "with", then {@link #after} (outside the clock: observing, putting health back).
 *
 * @platform.paper scene-mobs: Cows are made still with LivingEntity#setAI(false); a zombie is sent after its companion
 *     with Mob#setTarget. Hypothesis: nothing of this has run.
 * @platform.neoforge scene-mobs: Step 3's 200 zombies are built (ServerTimeMobsScene, see its note); the step 2
 *     scenes (cows that stand still, zombies sent after a companion with Mob#setNoAi(true) and Mob#setTarget) are
 *     not built.
 * @platform.paper blow-count: EntityDamageByEntityEvent at MONITOR; a blow taken is one not cancelled (a blow the shield
 *     stops is not cancelled and counts), a cancelled one is an attempt only; the damager is taken to be the
 *     direct entity of the damage source, the body or the zombie. Hypothesis: nothing of this has run.
 * @platform.neoforge blow-count: LivingDamageEvent.Post, whose source names the attacker. Not built.
 */
abstract class ServerTimeScene {
    static final int GROUP = 25;
    /** The measured ticks of a block (design, section 3). */
    static final int MEASURED = 1200;
    static final String[] NAMES = {"crowd", "following", "fighting", "noway"};
    /** The columns after the common ones: companions with all cows near, zombies alive, companions with no way, cells. */
    static final int EXTRAS = 4;
    static final float FACING = Arena.FACING_PLUS_X;
    /** The floor of "No way": 48 by 48 blocks, the nine forced chunks of arena 0, as offsets from the arena's middle. */
    private static final int WIDE_FROM = -24;
    private static final int WIDE_TO = 23;
    private static final int WIDE_HEIGHT = 8;
    private static final Pattern CELLS = Pattern.compile("looking at (\\d+) cells");

    protected Arena arena;
    protected StandInOwner owner;
    protected List<DemoCompanion> companions = List.of();
    protected final double[] walked = new double[GROUP];
    protected final int[] catchUps = new int[GROUP];
    protected final int[] landed = new int[GROUP];
    protected final int[] taken = new int[GROUP];
    /** Every blow aimed at a companion, cancelled or not: shown beside the blows taken, never judged. */
    protected final int[] attempts = new int[GROUP];
    /** A hash of the owner's moves, tick by tick: the same on both sides, or the owner's route was not the same. */
    protected long route;
    private double ownerDx;
    private double ownerDz;
    protected double ownerWalked;
    private final List<String> faults = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();

    static ServerTimeScene named(String name) {
        return switch (name) {
            case "crowd" -> new Crowd();
            case "following" -> new Following();
            case "fighting" -> new Fighting();
            case "noway" -> new NoWay();
            case "rest" -> new Rest();
            default -> throw new IllegalArgumentException("no scene " + name);
        };
    }

    /**
     * The scene of step 3 (issue #177, S0.5.4): 200 zombies near one companion, with the hunting rule or without it. A
     * block of {@code measured} ticks.
     */
    static ServerTimeScene mobs(boolean rule, int measured) {
        return new Mobs(rule, measured);
    }

    abstract String name();

    /** How many companions the scene has: 25 in steps 1 and 2. */
    int groupSize() {
        return GROUP;
    }

    /** The measured ticks of a block: 1,200 in step 2. */
    int measuredTicks() {
        return MEASURED;
    }

    /** Ticks to settle before the first measured one. */
    int settleTicks() {
        return 100;
    }

    /** True if the scene builds beyond the arena's own blocks (the wide floor, walls), which the next scene clears. */
    boolean wide() {
        return false;
    }

    /** Builds the blocks anew; {@code wasWide} says the floor before was the wide one. */
    void build(Arena toBuild, boolean wasWide) {
        if (wasWide) {
            clearWide(toBuild);
        }
        toBuild.build();
    }

    /** The owner's first place, which also fixes {@link #cell}. */
    double[] ownerStart() {
        return new double[] {0, 0};
    }

    /** Where companion {@code cell} (0 to 24) stands at the start, as offsets from the arena's middle. */
    double[] cell(int cell) {
        double[] owner = ownerStart();
        return new double[] {owner[0] + cell % 5 - 2, owner[1] + cell / 5 - 2};
    }

    final StandInOwner makeOwner(Arena inArena) {
        arena = inArena;
        double[] start = ownerStart();
        ownerDx = start[0];
        ownerDz = start[1];
        owner = new StandInOwner(inArena.at(start[0], start[1], FACING));
        return owner;
    }

    /** After the companions exist: what else belongs to the scene (mobs, counters). */
    void populate(List<DemoCompanion> made) {
        companions = made;
    }

    void before(int age) {
    }

    void after(int age) {
        watchBodies(age);
    }

    /** The scene's own floor, as block offsets from the arena's middle: least dx, most dx, least dz, most dz. */
    double[] floor() {
        return new double[] {-15, 15, -6, 6};
    }

    /** The measured ticks begin: counters start from here. */
    void measuring(int age) {
        ownerWalked = 0;
        route = 0;
    }

    /** Companions with all cows near, zombies alive, companions with no way, cells looked at, for this tick. */
    int[] extras() {
        return new int[EXTRAS];
    }

    /** Whether the notes of a block name the 25 companions one by one. */
    boolean perCompanion() {
        return false;
    }

    /** The blow counts are by the server's tick number, so the scene is told where its measured range begins and ends. */
    void measuredFrom(int serverTick) {
    }

    void measuredTo(int serverTick) {
    }

    void onDamage(EntityDamageByEntityEvent event, int serverTick) {
    }

    /** Faults found in setting the scene up; the run adds them to the block's. */
    final List<String> faults() {
        return faults;
    }

    protected final void fault(String text) {
        faults.add(text);
    }

    /**
     * The first body that is gone (no body, dead, not valid, or below the floor) is written down: which one, when, its
     * health, place and last damage, so that a block that loses a body says why (the rehearsal T2a lost bodies by falls).
     */
    protected final void watchBodies(int age) {
        if (!problems.isEmpty()) {
            return;
        }
        for (int i = 0; i < companions.size(); i++) {
            Mannequin body = companions.get(i).body();
            boolean gone = body == null || body.isDead() || !body.isValid() || !onTheFloor(body.getLocation());
            if (gone) {
                String where = "no body";
                if (body != null) {
                    Location at = body.getLocation();
                    EntityDamageEvent last = body.getLastDamageCause();
                    where = String.format(Locale.ROOT, "dead %b, valid %b, health %.1f, at %.1f %.1f %.1f, last damage %s",
                            body.isDead(), body.isValid(), body.getHealth(), at.getX(), at.getY(), at.getZ(),
                            last == null ? "none" : last.getCause().name());
                }
                problems.add(String.format(Locale.ROOT, "companion %d at tick %d: %s", i + 1, age, where));
                return;
            }
        }
    }

    /** Within the scene's own floor (half a block over each edge) and not below it. */
    private boolean onTheFloor(Location at) {
        double[] floor = floor();
        double dx = at.getX() - arena.x(0);
        double dz = at.getZ() - arena.z(0);
        return at.getY() >= Arena.FLOOR_Y - 1 && dx >= floor[0] - 0.5 && dx <= floor[1] + 0.5
                && dz >= floor[2] - 0.5 && dz <= floor[3] + 0.5;
    }

    /** The lines of a block's notes, without the leading marker: the judge reads them. */
    List<String> notes(int block) {
        List<String> lines = new ArrayList<>();
        for (String problem : problems) {
            lines.add("# fault\tscene " + name() + " " + block + "\t" + problem);
        }
        if (perCompanion()) {
            for (int i = 0; i < GROUP; i++) {
                lines.add(String.format(Locale.ROOT, "# member\t%s\t%d\t%d\t%.3f\t%d\t%d\t%d\t%d", name(), block,
                        i + 1, walked[i], catchUps[i], landed[i], taken[i], attempts[i]));
            }
        }
        return lines;
    }

    protected final void moveOwner(double dx, double dz) {
        ownerWalked += Math.hypot(dx - ownerDx, dz - ownerDz);
        route = route * 31 + Double.hashCode(dx) * 17L + Double.hashCode(dz);
        ownerDx = dx;
        ownerDz = dz;
        owner.moveTo(arena.at(dx, dz, FACING));
    }

    protected static void restore(LivingEntity entity) {
        AttributeInstance max = entity.getAttribute(Attribute.MAX_HEALTH);
        if (!entity.isDead() && max != null && entity.getHealth() < max.getValue()) {
            entity.setHealth(max.getValue());
        }
    }

    /** A stone wall 5 high just outside the floor (dx +-16, dz +-7), up to the roof: nobody leaves the floor. */
    protected static void wallRoundFloor(Arena toBuild) {
        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -7; dz <= 7; dz++) {
                if (Math.abs(dx) == 16 || Math.abs(dz) == 7) {
                    for (int dy = 1; dy <= 5; dy++) {
                        toBuild.block(dx, dy, dz, Material.STONE);
                    }
                }
            }
        }
    }

    private static void clearWide(Arena toClear) {
        for (int dx = WIDE_FROM; dx <= WIDE_TO; dx++) {
            for (int dz = WIDE_FROM; dz <= WIDE_TO; dz++) {
                for (int dy = 0; dy <= WIDE_HEIGHT; dy++) {
                    toClear.block(dx, dy, dz, Material.AIR);
                }
            }
        }
    }

    // ---- at rest: also the scene of the clock test ----

    /** They stand by their owner; nothing else. */
    static class Rest extends ServerTimeScene {
        @Override
        String name() {
            return "rest";
        }
    }

    // ---- crowd ----

    /**
     * At rest, 20 cows with their AI off, all within 10 blocks of every companion: the companions are within 2.83 blocks
     * of the owner and the cows on a circle of 4.5 blocks round it, so no companion is further than 7.33 from a cow.
     */
    static final class Crowd extends Rest {
        static final int COWS = 20;
        static final double RADIUS = 4.5;
        static final double NEAR = 10.0;
        private final List<Cow> cows = new ArrayList<>();

        @Override
        String name() {
            return "crowd";
        }

        @Override
        void populate(List<DemoCompanion> made) {
            super.populate(made);
            for (int i = 0; i < COWS; i++) {
                double angle = 2 * Math.PI * i / COWS;
                Cow cow = arena.mob(Cow.class, RADIUS * Math.cos(angle), RADIUS * Math.sin(angle));
                cow.setAI(false);
                cows.add(cow);
            }
        }

        @Override
        int[] extras() {
            List<Location> where = new ArrayList<>();
            boolean allThere = true;
            for (Cow cow : cows) {
                allThere &= cow.isValid();
                where.add(cow.getLocation());
            }
            int near = 0;
            for (DemoCompanion companion : companions) {
                Mannequin body = companion.body();
                if (body == null || !allThere) {
                    continue;
                }
                Location here = body.getLocation();
                boolean all = where.size() == COWS;
                for (Location cow : where) {
                    all &= cow.distanceSquared(here) <= NEAR * NEAR;
                }
                if (all) {
                    near++;
                }
            }
            return new int[] {near, 0, 0, 0};
        }
    }

    // ---- following ----

    /**
     * Their owner walks a loop round a wall: a stone wall 9 long and 3 high between two sides of the loop, which is 16 by
     * 6 blocks. The owner walks a player's pace and stands 60 ticks at each corner, so a companion can catch up.
     */
    static final class Following extends Rest {
        static final double[][] CORNERS = {{-8, -3}, {8, -3}, {8, 3}, {-8, 3}};
        static final int PAUSE = 60;
        /** Own numbers, from the design's 4 blocks at which following starts and 3 at which it stops. */
        static final double FAR = 4.0;
        static final double NEAR = 3.0;
        private final OwnerLoop loop = new OwnerLoop(CORNERS,
                FollowProofChecks.walkingPlayerStep(Material.STONE.getSlipperiness()), PAUSE);
        private final boolean[] far = new boolean[GROUP];
        private final Location[] last = new Location[GROUP];

        @Override
        String name() {
            return "following";
        }

        @Override
        void build(Arena toBuild, boolean wasWide) {
            super.build(toBuild, wasWide);
            for (int dx = -4; dx <= 4; dx++) {
                for (int dy = 1; dy <= 3; dy++) {
                    toBuild.block(dx, dy, 0, Material.STONE);
                }
            }
        }

        @Override
        double[] ownerStart() {
            return CORNERS[0].clone();
        }

        @Override
        boolean perCompanion() {
            return true;
        }

        @Override
        void before(int age) {
            int tick = age - settleTicks();
            if (tick >= 1) {
                double[] at = loop.at(tick);
                moveOwner(at[0], at[1]);
            }
        }

        @Override
        void measuring(int age) {
            super.measuring(age);
            for (int i = 0; i < GROUP; i++) {
                walked[i] = 0;
                catchUps[i] = 0;
                far[i] = false;
                last[i] = null;
            }
        }

        @Override
        void after(int age) {
            watchBodies(age);
            Location ownerAt = owner.location();
            for (int i = 0; i < companions.size(); i++) {
                Mannequin body = companions.get(i).body();
                if (body == null) {
                    continue;
                }
                Location here = body.getLocation();
                FollowSteering steering = companions.get(i).steering();
                if (last[i] != null && steering != null && steering.isWalking()) {
                    walked[i] += FollowSteering.horizontalDistance(last[i], here);
                }
                last[i] = here;
                double gap = FollowSteering.horizontalDistance(here, ownerAt);
                if (gap > FAR) {
                    far[i] = true;
                } else if (far[i] && gap <= NEAR) {
                    far[i] = false;
                    catchUps[i]++;
                }
            }
        }

        @Override
        List<String> notes(int block) {
            List<String> lines = super.notes(block);
            lines.add(String.format(Locale.ROOT, "# owner\t%s\t%d\t%.3f", name(), block, ownerWalked));
            lines.add(String.format(Locale.ROOT, "# route\t%s\t%d\t%d", name(), block, route));
            return lines;
        }
    }

    // ---- fighting ----

    /**
     * One zombie for each companion, in a block of cells 6 blocks to the owner's +X side, each sent after its own companion
     * with Mob#setTarget (the plugin's hunting goal would send them all after the nearest). All health is put back after
     * every tick, on both sides, outside the clock. The arena is roofed, so no zombie burns.
     */
    static final class Fighting extends Rest {
        static final int SIDE = 6;
        private final List<Zombie> zombies = new ArrayList<>();
        private final BlowTally tally = new BlowTally(GROUP);

        @Override
        String name() {
            return "fighting";
        }

        @Override
        boolean perCompanion() {
            return true;
        }

        @Override
        void populate(List<DemoCompanion> made) {
            super.populate(made);
            for (int i = 0; i < GROUP; i++) {
                double[] at = cell(i);
                Zombie zombie = arena.mob(Zombie.class, at[0] + SIDE, at[1]);
                // A fixture of the scene: the companions' strikes every 12 ticks knocked the zombies out of reach (the
                // rehearsal T2b: 17 of 25 took no blow, the other side 49 to 60), so they are not moved by a blow.
                AttributeInstance resistance = zombie.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (resistance != null) {
                    resistance.setBaseValue(1.0);
                }
                zombies.add(zombie);
            }
            send();
        }

        private void send() {
            for (int i = 0; i < zombies.size(); i++) {
                Mannequin body = companions.get(i).body();
                Zombie zombie = zombies.get(i);
                if (body != null && zombie.isValid() && !body.equals(zombie.getTarget())) {
                    zombie.setTarget(body);
                }
            }
        }

        @Override
        void measuredFrom(int serverTick) {
            tally.measuredFrom(serverTick);
        }

        @Override
        void measuredTo(int serverTick) {
            tally.measuredTo(serverTick);
        }

        @Override
        List<String> notes(int block) {
            for (int i = 0; i < GROUP; i++) {
                landed[i] = tally.landed(i);
                taken[i] = tally.taken(i);
                attempts[i] = tally.attempts(i);
            }
            return super.notes(block);
        }

        @Override
        boolean wide() {
            return true;
        }

        /**
         * A wall 5 high round the floor, outside it (dx +-16, dz +-7), up to the roof: in the rehearsal T2a blows knocked
         * 22 bodies over the edge, and they fell 160 blocks. What the companions do is unchanged.
         */
        @Override
        void build(Arena toBuild, boolean wasWide) {
            super.build(toBuild, wasWide);
            wallRoundFloor(toBuild);
        }

        @Override
        void after(int age) {
            watchBodies(age);
            for (DemoCompanion companion : companions) {
                Mannequin body = companion.body();
                if (body != null) {
                    restore(body);
                }
            }
            for (Zombie zombie : zombies) {
                if (zombie.isValid()) {
                    restore(zombie);
                }
            }
            send();
        }

        @Override
        int[] extras() {
            int alive = 0;
            for (Zombie zombie : zombies) {
                if (zombie.isValid() && !zombie.isDead()) {
                    alive++;
                }
            }
            return new int[] {0, alive, 0, 0};
        }

        @Override
        void onDamage(EntityDamageByEntityEvent event, int serverTick) {
            Entity hit = event.getEntity();
            Entity by = event.getDamager();
            for (int i = 0; i < companions.size(); i++) {
                Mannequin body = companions.get(i).body();
                if (body == null) {
                    continue;
                }
                if (by.getUniqueId().equals(body.getUniqueId()) && hit instanceof Zombie) {
                    tally.landed(i, serverTick, event.isCancelled());
                } else if (hit.getUniqueId().equals(body.getUniqueId()) && by instanceof Zombie) {
                    tally.aimed(i, serverTick, event.isCancelled());
                }
            }
        }
    }

    // ---- no way ----

    /**
     * Their owner is walled in: a 48 by 48 level floor, a closed box 13 by 11 outside with walls 3 high in the middle,
     * and the owner on one of two places in it, 3 blocks apart (design, section 3: own numbers). The 25 stand 5 by 5 before
     * the short side at +X, at most 14 blocks from both places. At settle tick 100 the owner goes to the second place;
     * from measured tick 1 and every 100 ticks after, to the other.
     */
    static final class NoWay extends Rest {
        static final double[] PLACE_A = {-1.5, 0};
        static final double[] PLACE_B = {1.5, 0};
        static final double[] GROUP_AT = {10, 0};
        static final int SETTLE = 300;
        static final int MOVE_AT = 100;
        static final int EVERY = 100;
        private final int[] searchesSeen = new int[GROUP];
        private final int[] lastSearchAge = new int[GROUP];
        private int lastAge;
        private int cells;
        private int searching;
        private int stuck;
        private String pre = "";

        @Override
        String name() {
            return "noway";
        }

        @Override
        int settleTicks() {
            return SETTLE;
        }

        @Override
        boolean wide() {
            return true;
        }

        @Override
        void build(Arena toBuild, boolean wasWide) {
            for (int dx = WIDE_FROM; dx <= WIDE_TO; dx++) {
                for (int dz = WIDE_FROM; dz <= WIDE_TO; dz++) {
                    toBuild.block(dx, 0, dz, Material.STONE);
                    for (int dy = 1; dy <= WIDE_HEIGHT; dy++) {
                        toBuild.block(dx, dy, dz, Material.AIR);
                    }
                }
            }
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    boolean wall = Math.abs(dx) == 6 || Math.abs(dz) == 5;
                    if (wall) {
                        for (int dy = 1; dy <= 3; dy++) {
                            toBuild.block(dx, dy, dz, Material.STONE);
                        }
                    }
                }
            }
        }

        @Override
        double[] ownerStart() {
            return PLACE_A.clone();
        }

        @Override
        double[] cell(int cell) {
            return new double[] {GROUP_AT[0] + cell % 5 - 2, GROUP_AT[1] + cell / 5 - 2};
        }

        @Override
        void populate(List<DemoCompanion> made) {
            super.populate(made);
            for (int i = 0; i < GROUP; i++) {
                FollowSteering steering = made.get(i).steering();
                searchesSeen[i] = steering == null ? 0 : steering.searches();
                lastSearchAge[i] = 0;
            }
        }

        @Override
        void before(int age) {
            if (age == MOVE_AT) {
                moveOwner(PLACE_B[0], PLACE_B[1]);
            }
            int tick = age - SETTLE;
            if (tick >= 1 && (tick - 1) % EVERY == 0) {
                double[] to = ((tick - 1) / EVERY) % 2 == 0 ? PLACE_A : PLACE_B;
                moveOwner(to[0], to[1]);
            }
        }

        @Override
        double[] floor() {
            return new double[] {WIDE_FROM, WIDE_TO, WIDE_FROM, WIDE_TO};
        }

        @Override
        void after(int age) {
            watchBodies(age);
            lastAge = age;
            cells = 0;
            searching = 0;
            stuck = 0;
            for (int i = 0; i < companions.size(); i++) {
                FollowSteering steering = companions.get(i).steering();
                if (steering == null) {
                    continue;
                }
                if (steering.hasNoWay() || steering.isLeftBehind()) {
                    stuck++;
                }
                int searches = steering.searches();
                if (searches > searchesSeen[i]) {
                    searching++;
                    lastSearchAge[i] = age;
                    Matcher looked = CELLS.matcher(steering.reason());
                    if (looked.find()) {
                        cells += Integer.parseInt(looked.group(1));
                    }
                }
                searchesSeen[i] = searches;
            }
        }

        /** Before measured tick 1: all say no way or none nearer, and the last search is this many ticks old at least. */
        @Override
        void measuring(int age) {
            super.measuring(age);
            int oldest = Integer.MAX_VALUE;
            for (int i = 0; i < GROUP; i++) {
                oldest = Math.min(oldest, age - lastSearchAge[i]);
            }
            pre = stuck + "\t" + oldest;
        }

        @Override
        int[] extras() {
            return new int[] {0, 0, stuck, cells};
        }

        @Override
        List<String> notes(int block) {
            List<String> lines = super.notes(block);
            lines.add(String.format(Locale.ROOT, "# owner\t%s\t%d\t%.3f", name(), block, ownerWalked));
            lines.add(String.format(Locale.ROOT, "# route\t%s\t%d\t%d", name(), block, route));
            lines.add("# pre\t" + name() + "\t" + block + "\t" + pre);
            return lines;
        }
    }

    // ---- 200 mobs, with the hunting rule or without it (step 3) ----

    /**
     * 200 zombies on the arena's floor, 20 to a row in 10 rows a block apart and 1.5 apart along the row, round one
     * companion in the middle: the farthest is 15.3 blocks from it, and the floor is walled and roofed (no zombie
     * leaves it or burns). On the side "rule" each zombie gets {@link HuntCompanionGoal} (the plugin's own rule, the
     * one its MobHunting would add); on the other it gets nothing, so the difference between the two blocks is that
     * goal and no other thing. The zombies cannot be hurt (a fixture: the companion strikes back, and a dead zombie
     * is a mob less), and the companion's health is put back every tick, on both sides, as in "Fighting". The
     * companion ticks on both sides: it is the same server with the same companion, with the rule or without it. Each
     * tick the scene counts, the same way on both sides, the zombies alive and within reach, the zombies that carry
     * the rule, the zombies that have the companion's body as target, and whether the companion is there.
     *
     * @platform.paper mobs-with-rule: HuntCompanionGoal.attachTo (the plugin's goal on the public MobGoals API); the
     *     goal is told apart by its key's name in MobGoals#getAllGoals, as the check of the mob entering the world
     *     does. Hypothesis: rehearsed in short blocks, not measured.
     * @platform.neoforge mobs-with-rule: Built as ServerTimeMobsScene (see its note): the mod's own HuntCompanionGoal,
     *     a Goal in Mob#targetSelector. Hypothesis: rehearsed in short blocks, not measured.
     */
    static final class Mobs extends Rest {
        static final int COUNT = 200;
        /**
         * Own number: inside the zombie's follow range (35 in the game's code, written to the file) and beyond the
         * floor's diagonal (33.6), so that a zombie on the floor is in reach wherever the companion stands on it.
         */
        static final double REACH = 34.0;
        static final int PER_ROW = 20;
        static final double STEP = 1.5;
        static final double FIRST_DX = -14.0;
        static final double FIRST_DZ = -5.0;
        private final boolean rule;
        private final int measured;
        private final List<Zombie> mobs = new ArrayList<>();
        private double followRange;
        private int near;
        private int carrying;
        private int targeting;
        private boolean companionThere;

        Mobs(boolean rule, int measured) {
            this.rule = rule;
            this.measured = measured;
        }

        @Override
        String name() {
            return "mobs200";
        }

        @Override
        int groupSize() {
            return 1;
        }

        @Override
        int measuredTicks() {
            return measured;
        }

        /** The one companion stands in the owner's own cell, in the middle of the floor. */
        @Override
        double[] cell(int cell) {
            return new double[] {0, 0};
        }

        @Override
        boolean wide() {
            return true;
        }

        @Override
        void build(Arena toBuild, boolean wasWide) {
            super.build(toBuild, wasWide);
            wallRoundFloor(toBuild);
            // Floor cells that lie past the fight's leash from the owner are stone: the companion has no opponent
            // there and walks back (ServerTimeRules#beyondTheLeash, the same rule on both platforms).
            for (int dx = -15; dx <= 15; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    if (ServerTimeRules.beyondTheLeash(dx, dz)) {
                        for (int dy = 1; dy <= 5; dy++) {
                            toBuild.block(dx, dy, dz, Material.STONE);
                        }
                    }
                }
            }
        }

        @Override
        void populate(List<DemoCompanion> made) {
            super.populate(made);
            for (int i = 0; i < COUNT; i++) {
                Zombie zombie = arena.mob(Zombie.class, FIRST_DX + STEP * (i % PER_ROW), FIRST_DZ + i / PER_ROW);
                zombie.setInvulnerable(true);
                if (rule) {
                    HuntCompanionGoal.attachTo(zombie);
                }
                mobs.add(zombie);
            }
            AttributeInstance range = mobs.get(0).getAttribute(Attribute.FOLLOW_RANGE);
            followRange = range == null ? 0.0 : range.getValue();
        }

        /** The same on both sides, every tick: who is alive and near, who carries the rule, who targets the body. */
        @Override
        void after(int age) {
            watchBodies(age);
            Mannequin body = companions.isEmpty() ? null : companions.get(0).body();
            companionThere = body != null && body.isValid() && !body.isDead();
            near = 0;
            carrying = 0;
            targeting = 0;
            Location at = null;
            if (companionThere) {
                at = body.getLocation();
                restore(body);
            }
            for (Zombie zombie : mobs) {
                if (!zombie.isValid() || zombie.isDead()) {
                    continue;
                }
                if (at != null && zombie.getLocation().distanceSquared(at) <= REACH * REACH) {
                    near++;
                }
                if (carriesTheRule(zombie)) {
                    carrying++;
                }
                if (companionThere && body.equals(zombie.getTarget())) {
                    targeting++;
                }
            }
        }

        private static boolean carriesTheRule(Zombie zombie) {
            return Bukkit.getMobGoals().getAllGoals(zombie).stream()
                    .anyMatch(goal -> goal.getKey().getNamespacedKey().getKey().equals("hunt_companion"));
        }

        /** Zombies alive and within reach, that carry the rule, that target the body; the companion there. */
        @Override
        int[] extras() {
            return new int[] {near, carrying, targeting, companionThere ? 1 : 0};
        }

        @Override
        List<String> notes(int block) {
            List<String> lines = super.notes(block);
            lines.add(String.format(Locale.ROOT, "# mobs\t%s\t%d\t%s\t%d\t%.1f", name(), block,
                    rule ? "rule" : "norule", mobs.size(), followRange));
            return lines;
        }
    }
}
