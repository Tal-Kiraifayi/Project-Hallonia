package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.GameTime;
import dev.hallonia.spike.core.loop.DecisionLogFile;
import dev.hallonia.spike.core.loop.EndpointStart;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopClock;
import dev.hallonia.spike.core.loop.LoopLines;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.McpEndpoint;
import dev.hallonia.spike.core.loop.McpProtocol;
import dev.hallonia.spike.core.loop.Tool;
import dev.hallonia.spike.core.loop.ToolEntries;
import dev.hallonia.spike.paper.settings.LoopSettingsFile;
import dev.hallonia.spike.paper.transport.GsonJson;
import dev.hallonia.spike.paper.transport.LoopListener;
import java.io.IOException;
import java.nio.file.Path;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import org.bukkit.configuration.Configuration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * The AI loop as the plugin runs it: settings, the core, the Paper side of its interface, and the listener. Started when
 * the plugin is enabled, in demo and check mode alike, and stopped when it is disabled. With {@code ai-loop.enabled}
 * false, or a port that cannot be opened, or no tool list, there is no endpoint: one line says why, and the game runs on.
 *
 * <p>The decision log is on in every start ({@link Started}), whether or not the endpoint opens (the Book of Life's
 * design, section 3; it replaces the Epic 0 design's S0.2.5, criterion 7). Its day files older than
 * {@code ai-loop.log-days} days are deleted at every start; 0, the default, keeps every file (decision record 16).
 *
 * @platform.paper ai-loop-start: Opened in JavaPlugin#onEnable on the main server thread and closed in onDisable, after
 *     the demo's companions have ended. Tested headless (loop_off_opens_no_port, loop_port_taken_server_runs_on), also
 *     with the decision log opened apart from the endpoint, in server run 199 at a0906d39.
 * @platform.paper ai-loop-decision-log: The decision log's day files go in the plugin's data folder
 *     (JavaPlugin#getDataFolder), in the server folder the repository ignores; the core's DecisionLogFile writes them
 *     with java.nio only. Tested headless (decision_log_request_answered_by_an_order), and that it is on
 *     with the endpoint off or its port taken (decision_log_is_on_without_the_endpoint), in server run 199 at a0906d39.
 * @platform.paper ai-loop-clock: Whether the AI has gone (contract, section 4), whether the companion it drove is to leave (N15), then E-06 row
 *     13's question, are asked
 *     once a second by a BukkitScheduler#runTaskTimer task, every 20 ticks (vanilla SharedConstants.TICKS_PER_SECOND,
 *     the core's GameTime), on the main server thread. It is started only after the listener has opened, so never with
 *     the loop off or its port taken, and cancelled with the loop. Tested headless (loop_off_opens_no_port: no task
 *     with the loop off; loop_attached_ai_gone_tells_the_owner_once: the gone line by the clock) before the same
 *     change; not run since.
 */
final class AiLoop {
    private final LoopSettings settings;
    private final Loop loop;
    private final PaperLoopGame game;
    private final LoopListener listener;
    private final BukkitTask clock;
    private final DecisionLogFile logFile;

    private AiLoop(LoopSettings settings, Logged logged, LoopListener listener, BukkitTask clock) {
        this.settings = settings;
        this.loop = logged.loop();
        this.game = logged.game();
        this.listener = listener;
        this.clock = clock;
        this.logFile = logged.logFile();
    }

    /** What every start has: the loop's core, told of each companion by the game, and the log its lines go to. */
    private record Logged(Loop loop, PaperLoopGame game, DecisionLogFile logFile) {
    }

    /**
     * What a start of the loop left: the loop with its endpoint, or none, and what is there in every start, the game's
     * notices and the decision log. With no endpoint no AI can attach, so the notices only write the log.
     */
    static final class Started {
        private final Optional<AiLoop> running;
        private final Optional<Logged> logged;

        private Started(Optional<AiLoop> running, Optional<Logged> logged) {
            this.running = running;
            this.logged = logged;
        }

        /** Before the plugin's start-up has come to the loop. */
        static Started notYet() {
            return new Started(Optional.empty(), Optional.empty());
        }

        Optional<AiLoop> running() {
            return running;
        }

        LoopCompanions companions() {
            return logged.<LoopCompanions>map(Logged::game).orElse(LoopCompanions.NONE);
        }

        /** Call once the companions have ended, whose last lines are in the log then. */
        void stop() {
            running.ifPresent(AiLoop::stop);
            logged.ifPresent(kept -> kept.logFile().close());
        }
    }

    /**
     * The one start of the loop, which the plugin's start-up calls and the checks call too (Epic 0 design, S0.2.1,
     * criteria 10 and 11): reads the loop's settings, once, from the configuration the plugin hands in, and starts the
     * decision log; with the loop off, logs the off line; else reads the tool list and opens the listener. Nothing is
     * thrown: when that cannot start, one line says why and the game runs on without it, with its log.
     */
    static Started start(JavaPlugin plugin, Configuration settingsFile) {
        return start(plugin, settingsFile, plugin.getDataFolder().toPath());
    }

    /**
     * As {@link #start(JavaPlugin, Configuration)}, with the decision log's folder in {@code dataFolder}: the plugin's
     * own data folder in play; a folder of a check's own, so the check can see what the start made there and nothing
     * else.
     */
    static Started start(JavaPlugin plugin, Configuration settingsFile, Path dataFolder) {
        return start(plugin, settingsFile, dataFolder, InstantSource.system());
    }

    /**
     * As above, with the clock the loop reads the game's time by: the system's in play; a check's own, which it moves
     * forward, to see what the loop does at a time that would take minutes to wait for.
     */
    static Started start(JavaPlugin plugin, Configuration settingsFile, Path dataFolder, InstantSource clock) {
        return start(plugin, settingsFile, dataFolder, clock, LoopClock.system());
    }

    /**
     * As above, with the clock every duration the loop counts runs on, its waits and the count of leaving
     * ({@link LoopClock}), so that a jump of the wall clock cannot make a companion leave early; a check gives its own.
     */
    static Started start(JavaPlugin plugin, Configuration settingsFile, Path dataFolder, InstantSource clock,
                         LoopClock monotonic) {
        return start(plugin, settingsFile, LoopSettings.DEFAULTS, dataFolder, clock, monotonic);
    }

    /**
     * As {@link #start(JavaPlugin, Configuration)}, from the defaults of the start the plugin is in: the demo's and the
     * checks' have the loop on, the normal start's ({@link LoopSettings#NORMAL_START}) off until the settings file
     * switches it on. Only the plugin's own start-up gives the normal start's.
     */
    static Started start(JavaPlugin plugin, Configuration settingsFile, LoopSettings defaults) {
        return start(plugin, settingsFile, defaults, plugin.getDataFolder().toPath(), InstantSource.system(),
                LoopClock.system());
    }

    /** As above, with the decision log's folder of a check's own, so the check sees what the start made there. */
    static Started start(JavaPlugin plugin, Configuration settingsFile, LoopSettings defaults, Path dataFolder) {
        return start(plugin, settingsFile, defaults, dataFolder, InstantSource.system(), LoopClock.system());
    }

    private static Started start(JavaPlugin plugin, Configuration settingsFile, LoopSettings defaults,
                                 Path dataFolder, InstantSource clock, LoopClock monotonic) {
        Logger log = plugin.getLogger();
        LoopSettings settings = LoopSettingsFile.read(settingsFile, log, defaults);
        GsonJson json = new GsonJson();
        Logged logged = startLogging(plugin, settings, DecisionLogFile.in(dataFolder, json, log::warning), clock,
                monotonic);
        EndpointStart start = EndpointStart.of(settings);
        if (!start.opens()) {
            start.offLine().ifPresent(log::info);
            return new Started(Optional.empty(), Optional.of(logged));
        }
        try {
            return new Started(Optional.of(open(plugin, settings, log, logged, json)), Optional.of(logged));
        } catch (IOException | RuntimeException cannotStart) {
            log.warning(LoopLines.notStarted(settings.port(), String.valueOf(cannotStart.getMessage())));
            return new Started(Optional.empty(), Optional.of(logged));
        }
    }

    /** In every start: the core, the game's notices to it, and the log's files with the old ones deleted. */
    private static Logged startLogging(JavaPlugin plugin, LoopSettings settings, DecisionLogFile logFile,
                                       InstantSource clock, LoopClock monotonic) {
        PaperLoopGame game = new PaperLoopGame(plugin, settings, logFile, clock);
        Loop loop = Loop.of(game, settings, monotonic);
        game.tell(loop);
        keep(logFile, game, settings, plugin.getLogger());
        return new Logged(loop, game, logFile);
    }

    private static AiLoop open(JavaPlugin plugin, LoopSettings settings, Logger log, Logged logged, GsonJson json)
            throws IOException {
        Loop loop = logged.loop();
        List<Tool> tools = Tool.of(loop);
        List<Map<String, Object>> entries = ToolEntries.served(ToolListResource.read(plugin), tools);
        McpProtocol protocol = new McpProtocol(tools, entries, plugin.getPluginMeta().getVersion(), json, log::warning,
                loop::clientConnected, loop::heardFrom, loop::heardAStop);
        LoopListener listener = LoopListener.open(new McpEndpoint(settings.port(), protocol));
        log.info(LoopLines.listening(settings.port()));
        return new AiLoop(settings, logged, listener, startClock(plugin, logged.game(), listener));
    }

    /**
     * Loop contract, section 5: files older than {@code ai-loop.log-days} days are deleted at the start, 0
     * keeping every file; only the log's own day files are touched, and no folder is made for it.
     */
    private static void keep(DecisionLogFile logFile, PaperLoopGame game, LoopSettings settings, Logger log) {
        List<String> deleted =
                logFile.deleteOlderThan(game.now().atZone(ZoneOffset.UTC).toLocalDate(), settings.logDays());
        if (!deleted.isEmpty()) {
            log.info(LoopLines.decisionLogFilesDeleted(deleted.size(), settings.logDays()));
        }
    }

    /**
     * After the listener has opened, so never with the loop off or its port taken (the Epic 0 design, S0.2.3, criterion
     * 6); if the task cannot be started, the listener is closed again and nothing runs. The one task asks its two
     * questions in their order: whether the AI has gone, then row 13's.
     */
    private static BukkitTask startClock(JavaPlugin plugin, PaperLoopGame game, LoopListener listener) {
        Runnable everySecond = () -> {
            game.askWhetherTheAiHasGone();
            game.askWhetherTimeHasPassed();
        };
        try {
            return plugin.getServer().getScheduler().runTaskTimer(plugin, everySecond,
                    GameTime.TICKS_PER_SECOND, GameTime.TICKS_PER_SECOND);
        } catch (RuntimeException cannotSchedule) {
            listener.close();
            throw cannotSchedule;
        }
    }

    /** The settings it started with. Checks read its port here, never from a constant. */
    LoopSettings settings() {
        return settings;
    }

    Loop loop() {
        return loop;
    }

    /** Where the game tells it of companions made and ended. */
    LoopCompanions companions() {
        return game;
    }

    void stop() {
        clock.cancel();
        listener.close();
        logFile.close();
    }

    /** Where the decision log's day files are. Checks read the folder here. */
    DecisionLogFile logFile() {
        return logFile;
    }
}
