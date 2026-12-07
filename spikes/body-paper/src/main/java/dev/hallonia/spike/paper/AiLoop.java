package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EndpointStart;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopLines;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.McpEndpoint;
import dev.hallonia.spike.core.loop.McpProtocol;
import dev.hallonia.spike.core.loop.Tool;
import dev.hallonia.spike.core.loop.ToolEntries;
import dev.hallonia.spike.paper.transport.GsonJson;
import dev.hallonia.spike.paper.transport.LoopListener;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import org.bukkit.configuration.Configuration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The AI loop as the plugin runs it: settings, the core, the Paper side of its interface, and the listener. Started when
 * the plugin is enabled, in demo and check mode alike, and stopped when it is disabled. With {@code ai-loop.enabled}
 * false, or a port that cannot be opened, or no tool list, there is no loop: one line says why, and the game runs on.
 *
 * @platform.paper ai-loop-start: Opened in JavaPlugin#onEnable on the main server thread and closed in onDisable, after
 *     the demo's companions have ended. Tested headless (loop_off_opens_no_port, loop_port_taken_server_runs_on).
 */
final class AiLoop {
    private final LoopSettings settings;
    private final Loop loop;
    private final PaperLoopGame game;
    private final LoopListener listener;

    private AiLoop(LoopSettings settings, Loop loop, PaperLoopGame game, LoopListener listener) {
        this.settings = settings;
        this.loop = loop;
        this.game = game;
        this.listener = listener;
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
        Logger log = plugin.getLogger();
        LoopSettings settings = LoopSettingsFile.read(settingsFile, log);
        EndpointStart start = EndpointStart.of(settings);
        if (!start.opens()) {
            start.offLine().ifPresent(log::info);
            return new Started(Optional.empty());
        }
        try {
            return new Started(Optional.of(open(plugin, settings, log)));
        } catch (IOException | RuntimeException cannotStart) {
            log.warning(LoopLines.notStarted(settings.port(), String.valueOf(cannotStart.getMessage())));
            return new Started(Optional.empty());
        }
    }

    private static AiLoop open(JavaPlugin plugin, LoopSettings settings, Logger log) throws IOException {
        PaperLoopGame game = new PaperLoopGame(plugin, settings);
        Loop loop = Loop.of(game, settings);
        game.tell(loop);
        List<Tool> tools = Tool.of(loop);
        List<Map<String, Object>> entries = ToolEntries.served(ToolListResource.read(plugin), tools);
        McpProtocol protocol = new McpProtocol(tools, entries, plugin.getPluginMeta().getVersion(), new GsonJson(), log::warning);
        LoopListener listener = LoopListener.open(new McpEndpoint(settings.port(), protocol));
        log.info(LoopLines.listening(settings.port()));
        return new AiLoop(settings, loop, game, listener);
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
        listener.close();
    }
}
