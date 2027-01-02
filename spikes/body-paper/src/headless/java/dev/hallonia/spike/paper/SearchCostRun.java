package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Destination;
import dev.hallonia.spike.core.Route;
import dev.hallonia.spike.core.Terrain;
import dev.hallonia.spike.core.WayFinder;
import dev.hallonia.spike.paper.world.BlockTerrain;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;

/**
 * TRIAL (branch trial/shut-in-cost, never merged): the time measurement of pull request #582, docs/search-cost-design.md
 * section 9. What one search for a way costs on Paper's real blocks, with the early give-up of
 * {@link WayFinder#findUnlessShutIn} ("early") and without it, {@link WayFinder#find} ("full"). It is the run of slice 1
 * with other scenes and other sides. One job is one start of the server ({@code -PsearchCost=<job>}); it writes
 * {@code search-cost.tsv} and {@code spikes/shut_in_cost.py} judges the files. A slow time never fails the run. No body,
 * no companion, no AI loop: only the two searches over {@link BlockTerrain}, on the main thread.
 *
 * <p>Time and count are separate runs ({@code -PsearchCostCount}): the counter sits between the memory and the world,
 * so it sees questions and slows every one of them, and it stays out of the timed run.
 *
 * <p>In the time run each tick does one pair: one search of each side, in an order that alternates. Each search makes its
 * own memory and drops it. The route of each search is kept in a field and compared afterwards; reading it is what
 * keeps the JIT from dropping a search. Nothing is written to a file inside the timed work.
 */
final class SearchCostRun {
    static final String JOB_PROPERTY = "hallonia.spike.searchCost";
    static final String COUNT_PROPERTY = "hallonia.spike.searchCostCount";
    private static final Path RESULTS = Path.of("search-cost.tsv");
    private static final int FLOOR_Y = 100;
    private static final int BODY_Y = FLOOR_Y + 1;
    private static final int PLACES = 8;
    /** 75 pairs in each place, as in the run of slice 1. */
    private static final int WARM_UP_TICKS = 75 * PLACES;
    private static final int SAMPLES = 200;
    private static final int COUNT_REPEATS = 3;
    private static final int ORIGIN_X = 2000;
    private static final int ORIGIN_Z = 2000;
    private static final int SPACING = 100;

    /** A place to search in: where from, and where to. */
    private record Place(String name, Cell start, Destination goal) {
    }

    /** What both sides give in a place, found once before the first sample and not timed. */
    private record Reference(Route full, Route early) {
        /** The same steps, or no way from either. "Out of budget" may become "no route": section 9 of the design. */
        boolean isSameWay() {
            return full.isFound() == early.isFound() && full.steps().equals(early.steps());
        }
    }

    private final Logger logger;
    private final World world;
    private final String version;
    private final int job;
    private final boolean counting;
    private final BlockTerrain terrain;
    private final List<Place> places = new ArrayList<>();
    /** One for each place; every later search must equal its side's. */
    private final List<Reference> references = new ArrayList<>();
    /** The routes of the pair in hand, compared after the timing, not during it. */
    private Route fullRoute;
    private Route earlyRoute;
    /** The floor of each place (west edge, width, depth): nothing may be standable just outside it. */
    private final List<int[]> floors = new ArrayList<>();
    private final StringBuilder rows = new StringBuilder();
    private int ticks;
    private boolean finished;

    SearchCostRun(Logger logger, World world, String version, int job, boolean counting) {
        this.logger = logger;
        this.world = world;
        this.version = version;
        this.job = job;
        this.counting = counting;
        this.terrain = new BlockTerrain(world);
    }

    void tick() {
        if (finished) {
            return;
        }
        try {
            step();
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "search cost run", e);
            rows.append("# fault\trun\t").append(e).append('\n');
            finish(false);
        }
        ticks++;
    }

    private void step() {
        if (ticks < PLACES) {
            build(ticks);
            return;
        }
        if (ticks == PLACES) {
            checkTheRims();
            for (Place place : places) {
                references.add(new Reference(searchFull(terrain, place), searchEarly(terrain, place)));
            }
        }
        int after = ticks - PLACES;
        if (counting) {
            countStep(after);
            return;
        }
        if (after < WARM_UP_TICKS) {
            searchPair(after % PLACES, after / PLACES, false);
            return;
        }
        int index = after - WARM_UP_TICKS;
        if (index >= SAMPLES * PLACES) {
            finish(true);
            return;
        }
        searchPair(index % PLACES, index / PLACES, true);
    }

    /**
     * A search must not see anything beyond the floor built for it: a fixed clear margin, shown here and not assumed.
     * A cell a body could stand in, within 3 blocks of the floor's height just outside its edge, is a fault of the
     * scene, which the judge refuses.
     */
    private void checkTheRims() {
        for (int[] floor : floors) {
            for (int x = floor[0] - 1; x <= floor[0] + floor[1]; x++) {
                for (int z = ORIGIN_Z - 1; z <= ORIGIN_Z + floor[2]; z++) {
                    boolean outside = x < floor[0] || x >= floor[0] + floor[1] || z < ORIGIN_Z
                            || z >= ORIGIN_Z + floor[2];
                    for (int y = BODY_Y - 3; outside && y <= BODY_Y; y++) {
                        if (terrain.standingHeight(x, y, z).isPresent()) {
                            rows.append("# fault\tscene\tstandable ground outside the floor at ").append(x).append(' ')
                                    .append(y).append(' ').append(z).append('\n');
                            return;
                        }
                    }
                }
            }
        }
    }

    /** One search of each side, in an order that alternates with the sample and the job. */
    private void searchPair(int index, int sample, boolean record) {
        Place place = places.get(index);
        boolean earlyFirst = ((sample + job) & 1) == 0;
        long earlyNanos;
        long fullNanos;
        if (earlyFirst) {
            long t0 = System.nanoTime();
            earlyRoute = searchEarly(terrain, place);
            earlyNanos = System.nanoTime() - t0;
            t0 = System.nanoTime();
            fullRoute = searchFull(terrain, place);
            fullNanos = System.nanoTime() - t0;
        } else {
            long t0 = System.nanoTime();
            fullRoute = searchFull(terrain, place);
            fullNanos = System.nanoTime() - t0;
            t0 = System.nanoTime();
            earlyRoute = searchEarly(terrain, place);
            earlyNanos = System.nanoTime() - t0;
        }
        if (record) {
            String row = "%s\t%d\t%s\t%d\t%d\t%s\n";
            rows.append(String.format(Locale.ROOT, row, place.name(), sample, earlyFirst ? "early-first" : "full-first",
                    earlyNanos, fullNanos, whatCameOut(index, fullRoute, earlyRoute)));
        }
    }

    /** Whether the way is the same and the same as ever, then outcome, steps and cells looked at of full and early. */
    private String whatCameOut(int index, Route full, Route early) {
        Reference reference = references.get(index);
        boolean same = reference.isSameWay() && full.equals(reference.full()) && early.equals(reference.early());
        return String.format(Locale.ROOT, "%d\t%s\t%d\t%d\t%s\t%d\t%d", same ? 1 : 0, full.outcome(),
                full.steps().size(), full.expanded(), early.outcome(), early.steps().size(), early.expanded());
    }

    private static Route searchEarly(Terrain world, Place place) {
        return WayFinder.findUnlessShutIn(world, place.start(), place.goal(), Set.of());
    }

    private static Route searchFull(Terrain world, Place place) {
        return WayFinder.find(world, place.start(), place.goal(), Set.of());
    }

    /** The count run: each place, a few times, both sides, the counter between the search's memory and the world. */
    private void countStep(int after) {
        if (after >= PLACES * COUNT_REPEATS) {
            finish(true);
            return;
        }
        int index = after % PLACES;
        Place place = places.get(index);
        Counting full = new Counting(terrain);
        Counting early = new Counting(terrain);
        Route fullFound = searchFull(full, place);
        Route earlyFound = searchEarly(early, place);
        String row = "%s\t%d\t%d\t%d\t%d\t%d\t%d\t%s\n";
        rows.append(String.format(Locale.ROOT, row, place.name(), full.standing, full.room, full.across,
                early.standing, early.room, early.across, whatCameOut(index, fullFound, earlyFound)));
    }

    /** Passes every question on and counts the three the memory keeps. */
    private static final class Counting implements Terrain {
        private final Terrain world;
        int standing;
        int room;
        int across;

        Counting(Terrain world) {
            this.world = world;
        }

        @Override
        public OptionalDouble standingHeight(int x, int y, int z) {
            standing++;
            return world.standingHeight(x, y, z);
        }

        @Override
        public boolean hasRoom(int x, int y, int z) {
            room++;
            return world.hasRoom(x, y, z);
        }

        @Override
        public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
            across++;
            return world.hasRoomAcross(x, z, dx, dz, feet);
        }

        @Override
        public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
            return world.hasRoomFrom(x, z, to, feet);
        }

        @Override
        public int lowestHeight() {
            return world.lowestHeight();
        }

        @Override
        public boolean isWater(int x, int y, int z) {
            return world.isWater(x, y, z);
        }

        @Override
        public boolean isHarmful(int x, int y, int z) {
            return world.isHarmful(x, y, z);
        }

        @Override
        public boolean isInTheWay(int x, int y, int z) {
            return world.isInTheWay(x, y, z);
        }

        @Override
        public boolean hasRoomAt(int x, int z, double feet) {
            return world.hasRoomAt(x, z, feet);
        }
    }

    // ---- the places -------------------------------------------------------------------------------------------

    private void build(int index) {
        int ox = ORIGIN_X + index * SPACING;
        switch (index) {
            case 0 -> buildClosedBox(ox);
            case 1 -> buildWalledCell(ox);
            case 2 -> buildGoalInTheAir(ox);
            case 3 -> buildFencePen(ox);
            case 4 -> buildLargeShutIn(ox);
            case 5 -> buildLongWay(ox);
            case 6 -> buildUneven(ox);
            default -> buildOpenWay(ox);
        }
    }

    /** A level floor of width by depth, clear above it, and kept loaded. */
    private void level(int ox, int width, int depth) {
        floors.add(new int[] {ox, width, depth});
        for (int cx = ox >> 4; cx <= (ox + width) >> 4; cx++) {
            for (int cz = ORIGIN_Z >> 4; cz <= (ORIGIN_Z + depth) >> 4; cz++) {
                world.setChunkForceLoaded(cx, cz, true);
            }
        }
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                set(ox + x, FLOOR_Y - 2, ORIGIN_Z + z, Material.STONE);
                set(ox + x, FLOOR_Y - 1, ORIGIN_Z + z, Material.STONE);
                set(ox + x, FLOOR_Y, ORIGIN_Z + z, Material.STONE);
                for (int y = BODY_Y; y <= BODY_Y + 6; y++) {
                    set(ox + x, y, ORIGIN_Z + z, Material.AIR);
                }
            }
        }
    }

    private void set(int x, int y, int z, Material material) {
        world.getBlockAt(x, y, z).setType(material, false);
    }

    /** As following searches for a leader in this cell. */
    private static Destination goalAt(int x, int y, int z) {
        return Destination.near(x + 0.5, y, z + 0.5, 2.5, 1);
    }

    /** The floor of the server-time "No way" scene: 48 by 48, a closed box 13 by 11 with walls 3 high, owner inside. */
    private void buildClosedBox(int ox) {
        level(ox, 48, 48);
        for (int x = 17; x <= 29; x++) {
            for (int z = 18; z <= 28; z++) {
                if (x == 17 || x == 29 || z == 18 || z == 28) {
                    for (int y = BODY_Y; y < BODY_Y + 3; y++) {
                        set(ox + x, y, ORIGIN_Z + z, Material.STONE);
                    }
                }
            }
        }
        places.add(new Place("closed_box", new Cell(ox + 5, BODY_Y, ORIGIN_Z + 23),
                goalAt(ox + 23, BODY_Y, ORIGIN_Z + 23)));
    }

    /** A wall across the floor with a gap at its far end: a way that is found, 40-odd steps long. */
    private void buildLongWay(int ox) {
        level(ox, 40, 30);
        for (int z = 0; z <= 24; z++) {
            set(ox + 15, BODY_Y, ORIGIN_Z + z, Material.STONE);
            set(ox + 15, BODY_Y + 1, ORIGIN_Z + z, Material.STONE);
        }
        places.add(new Place("long_way", new Cell(ox + 2, BODY_Y, ORIGIN_Z + 2),
                goalAt(ox + 30, BODY_Y, ORIGIN_Z + 2)));
    }

    /** Fences, slabs, stairs, rises and drops in a fixed pattern; the start and goal stand on level ground. */
    private void buildUneven(int ox) {
        level(ox, 40, 30);
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 30; z++) {
                boolean nearEnd = Math.abs(z - 2) <= 1 && (Math.abs(x - 2) <= 1 || Math.abs(x - 30) <= 1);
                if (nearEnd) {
                    continue;
                }
                int wx = ox + x;
                int wz = ORIGIN_Z + z;
                switch ((x * 7 + z * 13) % 17) {
                    case 0 -> set(wx, BODY_Y, wz, Material.OAK_FENCE);
                    case 1 -> set(wx, BODY_Y, wz, Material.STONE_SLAB);
                    case 2 -> set(wx, BODY_Y, wz, Material.OAK_STAIRS);
                    case 3 -> set(wx, BODY_Y, wz, Material.STONE);
                    case 4 -> set(wx, FLOOR_Y, wz, Material.AIR);
                    default -> { }
                }
            }
        }
        places.add(new Place("uneven", new Cell(ox + 2, BODY_Y, ORIGIN_Z + 2), goalAt(ox + 30, BODY_Y, ORIGIN_Z + 2)));
    }

    /** The field of ShutInGoalTest: 61 by 61, its start in the middle, so more cells within reach than the budget. */
    private Cell field(int ox) {
        level(ox, 61, 61);
        return new Cell(ox + 30, BODY_Y, ORIGIN_Z + 30);
    }

    /** One cell with a wall two high round it, and only that cell is the goal. */
    private void buildWalledCell(int ox) {
        Cell start = field(ox);
        for (int x = 7; x <= 9; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 8 || z != 0) {
                    set(start.x() + x, BODY_Y, start.z() + z, Material.STONE);
                    set(start.x() + x, BODY_Y + 1, start.z() + z, Material.STONE);
                }
            }
        }
        places.add(new Place("walled_cell", start,
                Destination.near(start.x() + 8.5, BODY_Y, start.z() + 0.5, 0.0, 0)));
    }

    /** A leader five blocks over the field: no cell of the goal can be stood in. */
    private void buildGoalInTheAir(int ox) {
        Cell start = field(ox);
        places.add(new Place("goal_in_air", start, goalAt(start.x() + 8, BODY_Y + 5, start.z())));
    }

    /** A shut pen of fences, 7 by 7, the goal inside and the start outside. */
    private void buildFencePen(int ox) {
        Cell start = field(ox);
        for (int x = 8; x <= 14; x++) {
            for (int z = -3; z <= 3; z++) {
                if (x == 8 || x == 14 || z == -3 || z == 3) {
                    set(start.x() + x, BODY_Y, start.z() + z, Material.OAK_FENCE);
                }
            }
        }
        places.add(new Place("fence_pen", start,
                Destination.near(start.x() + 11.5, BODY_Y, start.z() + 0.5, 1.0, 1)));
    }

    /** A leader on a ledge of 21 by 21 cells, two blocks up: shut in, and too large for the look to see it. */
    private void buildLargeShutIn(int ox) {
        Cell start = field(ox);
        for (int x = 6; x <= 26; x++) {
            for (int z = -10; z <= 10; z++) {
                set(start.x() + x, BODY_Y, start.z() + z, Material.STONE);
                set(start.x() + x, BODY_Y + 1, start.z() + z, Material.STONE);
            }
        }
        places.add(new Place("large_shut_in", start, goalAt(start.x() + 16, BODY_Y + 2, start.z())));
    }

    /** Open ground, the leader 20 blocks off: found before the look from the goal's side begins. */
    private void buildOpenWay(int ox) {
        level(ox, 41, 21);
        places.add(new Place("open_way", new Cell(ox + 10, BODY_Y, ORIGIN_Z + 10),
                goalAt(ox + 30, BODY_Y, ORIGIN_Z + 10)));
    }

    // ---- the file ---------------------------------------------------------------------------------------------

    private void finish(boolean complete) {
        if (finished) {
            return;
        }
        finished = true;
        StringBuilder text = new StringBuilder();
        text.append("# mode\t").append(counting ? "shut-in count" : "shut-in time").append('\n');
        text.append("# job\t").append(job).append('\n');
        text.append("# version\t").append(version).append('\n');
        text.append("# java\t").append(System.getProperty("java.version")).append('\n');
        text.append("# processor\t").append(Runtime.getRuntime().availableProcessors()).append(" cores\n");
        text.append("# build\t").append(System.getenv().getOrDefault("GITHUB_SHA", "")).append('\n');
        text.append("# machine\t").append(System.getenv().getOrDefault("RUNNER_NAME", "local")).append('\n');
        text.append("# measured\t").append(System.getenv().getOrDefault("MEASURED", "")).append('\n');
        text.append("# run\t").append(System.getenv().getOrDefault("GITHUB_RUN_ID", "")).append('\n');
        text.append("# attempt\t").append(System.getenv().getOrDefault("GITHUB_RUN_ATTEMPT", "")).append('\n');
        text.append(rows);
        text.append("# done\t").append(complete).append('\n');
        try {
            Files.writeString(RESULTS, text.toString());
        } catch (IOException e) {
            logger.log(Level.SEVERE, "could not write " + RESULTS, e);
        }
        logger.info("HALLONIA|search cost|job " + job + (complete ? " done" : " stopped"));
        Bukkit.shutdown();
    }
}
