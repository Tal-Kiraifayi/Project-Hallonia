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
 * false, or a port that cannot be opened, or no tool list, there is no loop: one line says why, and the game runs on.
 * With the loop off nothing of the decision log is made or deleted (the Epic 0 design, S0.2.5, criterion 7); with it
 * started, the log's day files older than {@code ai-loop.log-days} days are deleted (loop contract, section 5).
 *
 * @platform.paper ai-loop-start: Opened in JavaPlugin#onEnable on the main server thread and closed in onDisable, after
 *     the demo's companions have ended. Tested headless (loop_off_opens_no_port, loop_port_taken_server_runs_on).
 * @platform.paper ai-loop-decision-log: The decision log's day files go in the plugin's data folder
 *     (JavaPlugin#getDataFolder), in the server folder the repository ignores; the core's DecisionLogFile writes them
 *     with java.nio only. Tested headless (decision_log_request_answered_by_an_order,
 *     decision_log_loop_off_makes_no_folder).
 * @platform.paper ai-loop-clock: Whether the AI has gone (contract, section 4), whether the companion it drove is to leave (N15), then E-06 row
 *     13's question, are asked
 *     once a second by a BukkitScheduler#runTaskTimer task, every 20 ticks (vanilla SharedConstants.TICKS_PER_SECOND,
 *     the core's GameTime), on the main server thread. It is started only after the listener has opened, so never with
 *     the loop off or its port taken, and cancelled with the loop. Tested headless (loop_off_opens_no_port: no task
 *     with the loop off; loop_attached_ai_gone_tells_the_owner_once: the gone line by the clock).
 */
final class AiLoop {
    private final LoopSettings settings;
    private final Loop loop;
    private final PaperLoopGame game;
    private final LoopListener listener;
    private final BukkitTask clock;
    private final DecisionLogFile logFile;

    private AiLoop(LoopSettings settings, Loop loop, PaperLoopGame game, LoopListener listener, BukkitTask clock,
                   DecisionLogFile logFile) {
        this.settings = settings;
        this.loop = loop;
        this.game = game;
        this.listener = listener;
        this.clock = clock;
        this.logFile = logFile;
    }

    /**
     * What a start of the loop left: the running loop, or none, and where the game tells it of companions (nowhere, with
     * none).
     */
    record Started(Optional<AiLoop> running) {
        LoopCompanions companions() {
            return running.map(AiLoop::companions).orElse(LoopCompanions.NONE);
        }
    }

    /**
     * The one start of the loop, which the plugin's start-up calls and the checks call too (Epic 0 design, S0.2.1,
     * criteria 10 and 11): reads the loop's settings, once, from the configuration the plugin hands in; with the loop
     * off, logs the off line; else reads the tool list and opens the listener. Nothing is thrown: when it cannot start,
     * one line says why and the game runs on without it.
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
        EndpointStart start = EndpointStart.of(settings);
        if (!start.opens()) {
            start.offLine().ifPresent(log::info);
            return new Started(Optional.empty());
        }
        try {
            return new Started(Optional.of(open(plugin, settings, log, dataFolder, clock, monotonic)));
        } catch (IOException | RuntimeException cannotStart) {
            log.warning(LoopLines.notStarted(settings.port(), String.valueOf(cannotStart.getMessage())));
            return new Started(Optional.empty());
        }
    }

    private static AiLoop open(JavaPlugin plugin, LoopSettings settings, Logger log, Path dataFolder,
                               InstantSource clock, LoopClock monotonic) throws IOException {
        GsonJson json = new GsonJson();
        DecisionLogFile logFile = DecisionLogFile.in(dataFolder, json, log::warning);
        PaperLoopGame game = new PaperLoopGame(plugin, settings, logFile, clock);
        Loop loop = Loop.of(game, settings, monotonic);
        game.tell(loop);
        List<Tool> tools = Tool.of(loop);
        List<Map<String, Object>> entries = ToolEntries.served(ToolListResource.read(plugin), tools);
        McpProtocol protocol = new McpProtocol(tools, entries, plugin.getPluginMeta().getVersion(), json, log::warning,
                loop::clientConnected, loop::heardFrom, loop::heardAStop);
        LoopListener listener = LoopListener.open(new McpEndpoint(settings.port(), protocol));
        log.info(LoopLines.listening(settings.port()));
        AiLoop started = new AiLoop(settings, loop, game, listener, startClock(plugin, game, listener), logFile);
        keep(logFile, game, settings, log);
        return started;
    }

    /**
     * Loop contract, section 5: files older than {@code ai-loop.log-days} days are deleted when the loop starts, 0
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
