package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Destination;
import dev.hallonia.spike.core.Route;
import dev.hallonia.spike.core.Terrain;
import dev.hallonia.spike.core.WayFinder;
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
 * The measurement of issue #458 (docs/search-cost-design.md, section 4): what one search for a way costs on Paper's
 * real blocks, with the memory of {@link dev.hallonia.spike.core.RememberedTerrain} and without it. One job is one
 * start of the server ({@code -PsearchCost=<job>}); it writes {@code search-cost.tsv} and {@code spikes/search_cost.py}
 * judges the files. A slow time never fails the run. No body, no companion, no AI loop: only
 * {@link WayFinder#find} and {@link WayFinder#findWithoutMemory} over {@link BlockTerrain}, on the main thread.
 *
 * <p>Time and count are separate runs ({@code -PsearchCostCount}): the counter sits between the memory and the world,
 * so it sees questions and slows every one of them, and it stays out of the timed run.
 *
 * <p>In the time run each tick does one task: one search with and one without (in an order that alternates), or a
 * batch of 25 of each in a row. Each search makes its own memory and drops it; nothing is kept over a batch. The route
 * of each search is used (summed into {@link #sink}), so that nothing is optimised away. Nothing is written to a file
 * inside the timed work.
 */
final class SearchCostRun {
    static final String JOB_PROPERTY = "hallonia.spike.searchCost";
    static final String COUNT_PROPERTY = "hallonia.spike.searchCostCount";
    private static final Path RESULTS = Path.of("search-cost.tsv");
    private static final int FLOOR_Y = 100;
    private static final int BODY_Y = FLOOR_Y + 1;
    private static final int WARM_UP_TICKS = 300;
    private static final int SINGLE_SAMPLES = 200;
    private static final int BATCH_SAMPLES = 40;
    private static final int BATCH = 25;
    private static final int COUNT_REPEATS = 3;
    private static final int ORIGIN_X = 2000;
    private static final int ORIGIN_Z = 2000;
    private static final int SPACING = 100;

    /** A place to search in: where from, and where to. */
    private record Place(String name, Cell start, Destination goal) {
    }

    /** One tick's work in the time run: a place, how many searches in a row, which sample of that. */
    private record Task(int place, int batch, int sample) {
    }

    private final Logger logger;
    private final World world;
    private final String version;
    private final int job;
    private final boolean counting;
    private final BlockTerrain terrain;
    private final List<Place> places = new ArrayList<>();
    private final List<Task> tasks = new ArrayList<>();
    private final StringBuilder rows = new StringBuilder();
    private int ticks;
    private boolean finished;
    /** What the routes added up to: the use that keeps a search from being thrown away. Written in the header. */
    private long sink;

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
        int built = ticks;
        if (built < 4) {
            build(built);
            return;
        }
        if (built == 4) {
            planTasks();
        }
        int after = ticks - 4;
        if (counting) {
            countStep(after);
            return;
        }
        if (after < WARM_UP_TICKS) {
            Place place = places.get(after % places.size());
            searchPair(place, 1, after, false);
            return;
        }
        int index = after - WARM_UP_TICKS;
        if (index >= tasks.size()) {
            finish(true);
            return;
        }
        Task task = tasks.get(index);
        searchPair(places.get(task.place()), task.batch(), task.sample(), true);
    }

    private void planTasks() {
        for (int sample = 0; sample < SINGLE_SAMPLES; sample++) {
            for (int place = 0; place < places.size(); place++) {
                tasks.add(new Task(place, 1, sample));
            }
        }
        for (int sample = 0; sample < BATCH_SAMPLES; sample++) {
            for (int place = 0; place < places.size(); place++) {
                tasks.add(new Task(place, BATCH, sample));
            }
        }
    }

    /** One search with the memory and one without, in an order that alternates with the sample and the job. */
    private void searchPair(Place place, int batch, int sample, boolean record) {
        boolean withFirst = ((sample + job) & 1) == 0;
        Route with = null;
        Route without = null;
        long withNanos;
        long withoutNanos;
        if (withFirst) {
            long t0 = System.nanoTime();
            with = searchWith(place, batch);
            withNanos = System.nanoTime() - t0;
            t0 = System.nanoTime();
            without = searchWithout(place, batch);
            withoutNanos = System.nanoTime() - t0;
        } else {
            long t0 = System.nanoTime();
            without = searchWithout(place, batch);
            withoutNanos = System.nanoTime() - t0;
            t0 = System.nanoTime();
            with = searchWith(place, batch);
            withNanos = System.nanoTime() - t0;
        }
        if (record) {
            String row = "%s\t%d\t%d\t%s\t%d\t%d\t%d\t%d\t%s\t%d\n";
            rows.append(String.format(Locale.ROOT, row, place.name(), batch, sample,
                    withFirst ? "with-first" : "without-first", withNanos, withoutNanos, with.equals(without) ? 1 : 0,
                    with.expanded(), with.outcome(), with.steps().size()));
        }
    }

    /** The memory is made inside {@link WayFinder#find}, so its making and dropping are in the time. */
    private Route searchWith(Place place, int batch) {
        Route last = null;
        for (int i = 0; i < batch; i++) {
            last = WayFinder.find(terrain, place.start(), place.goal(), Set.of());
            use(last);
        }
        return last;
    }

    private Route searchWithout(Place place, int batch) {
        Route last = null;
        for (int i = 0; i < batch; i++) {
            last = WayFinder.findWithoutMemory(terrain, place.start(), place.goal(), Set.of());
            use(last);
        }
        return last;
    }

    private void use(Route route) {
        sink += route.steps().size() + 31L * route.expanded() + route.outcome().ordinal();
    }

    /** The count run: each place, a few times, with and without the memory, the counter between it and the world. */
    private void countStep(int after) {
        if (after >= places.size() * COUNT_REPEATS) {
            finish(true);
            return;
        }
        Place place = places.get(after % places.size());
        for (boolean withMemory : new boolean[] {true, false}) {
            Counting counter = new Counting(terrain);
            Route route = withMemory ? WayFinder.find(counter, place.start(), place.goal(), Set.of())
                    : WayFinder.findWithoutMemory(counter, place.start(), place.goal(), Set.of());
            use(route);
            rows.append(String.format(Locale.ROOT, "%s\t%s\t%d\t%d\t%d\t%d\t%s\n", place.name(),
                    withMemory ? "with" : "without", counter.standing, counter.room, counter.across, route.expanded(),
                    route.outcome()));
        }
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
            case 0 -> buildNoWay(ox);
            case 1 -> buildLongWay(ox);
            case 2 -> buildUneven(ox);
            default -> buildSmallPen(ox);
        }
    }

    /** A level floor of width by depth, clear above it, and kept loaded. */
    private void level(int ox, int width, int depth) {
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

    private static Destination goalAt(int x, int y, int z) {
        return Destination.near(x + 0.5, y, z + 0.5, 2.5, 1);
    }

    /** The floor of the server-time "No way" scene: 48 by 48, a closed box 13 by 11 with walls 3 high, owner inside. */
    private void buildNoWay(int ox) {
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
        places.add(new Place("no_way", new Cell(ox + 5, BODY_Y, ORIGIN_Z + 23),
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

    /** A small pen of fences, 7 by 7, with the start in it and the goal outside: a short failed search. */
    private void buildSmallPen(int ox) {
        level(ox, 40, 40);
        for (int x = 8; x <= 14; x++) {
            for (int z = 8; z <= 14; z++) {
                if (x == 8 || x == 14 || z == 8 || z == 14) {
                    set(ox + x, BODY_Y, ORIGIN_Z + z, Material.OAK_FENCE);
                }
            }
        }
        places.add(new Place("small_pen", new Cell(ox + 11, BODY_Y, ORIGIN_Z + 11),
                goalAt(ox + 30, BODY_Y, ORIGIN_Z + 11)));
    }

    // ---- the file ---------------------------------------------------------------------------------------------

    private void finish(boolean complete) {
        if (finished) {
            return;
        }
        finished = true;
        StringBuilder text = new StringBuilder();
        text.append("# mode\t").append(counting ? "count" : "time").append('\n');
        text.append("# job\t").append(job).append('\n');
        text.append("# commit\t").append(version).append('\n');
        text.append("# java\t").append(System.getProperty("java.version")).append('\n');
        text.append("# processor\t").append(Runtime.getRuntime().availableProcessors()).append(" cores\n");
        text.append("# sink\t").append(sink).append('\n');
        text.append(rows);
        text.append("# done\t").append(complete).append('\n');
        try {
            Files.writeString(RESULTS, text.toString());
        } catch (IOException e) {
            logger.log(Level.SEVERE, "could not write " + RESULTS, e);
        }
        logger.info("SPIKE|search cost|job " + job + (complete ? " done" : " stopped"));
        Bukkit.shutdown();
    }
}
