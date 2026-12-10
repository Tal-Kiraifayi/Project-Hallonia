package dev.hallonia.spike.paper;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.sun.management.OperatingSystemMXBean;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * One reading of the server's tick time: one kind of scene, in one server, written down and not judged here.
 * {@code tick_time.py} starts it with three properties, reads what it wrote, and decides. It is a measurement and no
 * check: no headless run starts it.
 *
 * <p>All it does, the counting and the writing too, it does after the tick's own time has been taken, so none of it is
 * in the numbers. It adds its lines to the file it is given, and stops the server when its phases are over.
 *
 * @platform.paper tick-time: ServerTickEndEvent#getTickDuration, one value for each tick in milliseconds, with the
 *     tick's number, taken before the event is called. Seen working in the measurement.
 * @platform.neoforge tick-time: ServerTickEvent.Post brings no duration; the game keeps its last 100 in
 *     MinecraftServer#getTickTimesNanos. Read from code. Not built.
 */
final class TickTimeRun implements Listener {
    /** The five kinds of scene, by the names the script knows them by. */
    enum Kind {
        SEEN_WITH(true, false, false),
        SEEN_WITHOUT(false, false, false),
        SEEN_BY_HAND(false, true, false),
        BOXED_WITH(true, false, true),
        BOXED_WITHOUT(false, false, true);

        private final boolean hasTheRule;
        private final boolean targetGivenByHand;
        private final boolean companionIsBoxedIn;

        Kind(boolean hasTheRule, boolean targetGivenByHand, boolean companionIsBoxedIn) {
            this.hasTheRule = hasTheRule;
            this.targetGivenByHand = targetGivenByHand;
            this.companionIsBoxedIn = companionIsBoxedIn;
        }
    }

    /** What ticks are for. The script says which phases, in what order and how long. */
    enum Phase {
        EMPTY_WARM_UP(false),
        BASELINE_BEFORE(false),
        WARM_UP(true),
        MEASURED(true),
        EMPTY_SETTLE(false),
        BASELINE_AFTER(false);

        private final boolean hasTheCrowd;

        Phase(boolean hasTheCrowd) {
            this.hasTheCrowd = hasTheCrowd;
        }
    }

    private record Stretch(Phase phase, int ticks) {
        /** From the script's own form: {@code WARM_UP:2400,MEASURED:6000}. */
        static List<Stretch> read(String plan) {
            List<Stretch> stretches = new ArrayList<>();
            for (String part : plan.split(",")) {
                String[] phaseAndTicks = part.split(":");
                stretches.add(new Stretch(Phase.valueOf(phaseAndTicks[0]), Integer.parseInt(phaseAndTicks[1])));
            }
            return stretches;
        }
    }

    private static final String KIND_PROPERTY = "hallonia.measure.kind";
    private static final String PHASES_PROPERTY = "hallonia.measure.phases";
    private static final String FILE_PROPERTY = "hallonia.measure.file";
    private static final int TICKS_A_SECOND = 20;
    /** For the arena's chunks to be awake before the first phase, as the checks' runner waits. */
    private static final int SETTLE_TICKS = 60;

    private final Plugin plugin;
    private final Kind kind;
    private final List<Stretch> stretches;
    private final Writer file;
    private final OperatingSystemMXBean machine =
            (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    private CrowdScene scene;
    private int ticksToSettle = SETTLE_TICKS;
    private int stretchIndex;
    private int ticksOfStretch;
    private boolean crowdIsIn;
    private boolean over;
    /** What this class itself took since it last wrote a second: in the server's own average, and not in the event's. */
    private long ownNanos;

    private TickTimeRun(Plugin plugin, Kind kind, List<Stretch> stretches, Writer file) {
        this.plugin = plugin;
        this.kind = kind;
        this.stretches = stretches;
        this.file = file;
    }

    /**
     * Throws, and so fails the plugin's start, when a property is missing or is not one the script would give. The AI
     * loop is not started in this mode, so its port is never opened, whatever the plugin's settings say.
     *
     * @platform.paper empty-server-pause: Server#allowPausing: the server does not pause when empty while the
     *     measurement runs. Seen working in the measurement.
     * @platform.neoforge empty-server-pause: The game's own setting, pause-when-empty-seconds, has to be 0. Read from
     *     code. Not built.
     */
    static void start(Plugin plugin) {
        Kind kind = Kind.valueOf(required(KIND_PROPERTY));
        List<Stretch> stretches = Stretch.read(required(PHASES_PROPERTY));
        Writer file = openToAdd(Path.of(required(FILE_PROPERTY)));
        Bukkit.getServer().allowPausing(plugin, false);
        if (kind.hasTheRule) {
            Bukkit.getPluginManager().registerEvents(new MobHunting(), plugin);
        }
        Bukkit.getPluginManager().registerEvents(new TickTimeRun(plugin, kind, stretches, file), plugin);
    }

    private static String required(String property) {
        String value = System.getProperty(property);
        if (value == null) {
            throw new IllegalArgumentException("-D" + property + " is missing: tick_time.py gives it");
        }
        return value;
    }

    /** The file has to be there: the script makes it, and begins it with what the block is. */
    private static Writer openToAdd(Path path) {
        try {
            return Files.newBufferedWriter(path, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @EventHandler
    public void onTickEnd(ServerTickEndEvent event) {
        if (over) {
            return;
        }
        long began = System.nanoTime();
        try {
            afterTick(event.getTickNumber(), event.getTickDuration());
            ownNanos += System.nanoTime() - began;
        } catch (RuntimeException | IOException | Error e) {
            // An Error too: the server would swallow it and call this again. The file is left without its end line.
            over = true;
            plugin.getLogger().log(Level.SEVERE, "SPIKE|measure|broken off", e);
            Bukkit.shutdown();
        }
    }

    private void afterTick(int number, double milliseconds) throws IOException {
        if (scene == null) {
            scene = new CrowdScene(Bukkit.getWorlds().getFirst(), kind.companionIsBoxedIn);
            writeWhatThisIs();
        } else if (ticksToSettle > 0) {
            ticksToSettle--;
            if (ticksToSettle == 0) {
                beginStretch();
            }
        } else {
            recordTick(stretches.get(stretchIndex), number, milliseconds);
        }
    }

    private void recordTick(Stretch now, int number, double milliseconds) throws IOException {
        ticksOfStretch++;
        write("tick", now.phase, number, decimal("%.4f", milliseconds));
        if (ticksOfStretch % TICKS_A_SECOND == 0) {
            writeTheSecond(now.phase, number);
        }
        scene.healTheCompanion();
        if (ticksOfStretch == now.ticks) {
            stretchIndex++;
            beginStretch();
        } else if (kind.targetGivenByHand) {
            scene.pointTheCrowdAtTheCompanion();
        }
    }

    /** The next stretch, or the end. The crowd comes and goes here, between two ticks, so in neither one's time. */
    private void beginStretch() throws IOException {
        if (stretchIndex == stretches.size()) {
            finish();
            return;
        }
        ticksOfStretch = 0;
        Phase next = stretches.get(stretchIndex).phase;
        plugin.getLogger().info("SPIKE|measure|" + kind + "|" + next);
        if (next.hasTheCrowd && !crowdIsIn) {
            scene.putTheCrowdIn();
        } else if (!next.hasTheCrowd && crowdIsIn) {
            scene.takeTheCrowdOut();
        }
        crowdIsIn = next.hasTheCrowd;
        if (kind.targetGivenByHand) {
            scene.pointTheCrowdAtTheCompanion();
        }
    }

    private void finish() throws IOException {
        over = true;
        write("end", kind);
        file.close();
        Bukkit.shutdown();
    }

    private void writeWhatThisIs() throws IOException {
        Runtime java = Runtime.getRuntime();
        write("server", kind, Bukkit.getVersion(), plugin.getPluginMeta().getVersion(), "Java " + Runtime.version(),
                java.availableProcessors() + " logical processors", java.maxMemory() / (1024 * 1024) + " MB");
        // The bean answers for the time since it was last asked, so its first answer is thrown away.
        machine.getCpuLoad();
        machine.getProcessCpuLoad();
    }

    /** The counts of this moment, and the processor loads of the second that ends here, in percent of the machine. */
    private void writeTheSecond(Phase phase, int number) throws IOException {
        write("second", phase, number, scene.living(), scene.afterTheCompanion(), scene.hurt(),
                decimal("%.1f", 100 * machine.getCpuLoad()), decimal("%.1f", 100 * machine.getProcessCpuLoad()),
                decimal("%.2f", scene.companionMoved()), decimal("%.4f", Bukkit.getAverageTickTime()),
                decimal("%.4f", ownNanos / 1e6 / TICKS_A_SECOND));
        ownNanos = 0;
        file.flush();
    }

    /** With a point, whatever the machine's language. */
    private static String decimal(String format, double value) {
        return String.format(Locale.ROOT, format, value);
    }

    private void write(Object... cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            file.write((i == 0 ? "" : "\t") + cells[i]);
        }
        file.write("\n");
    }
}
