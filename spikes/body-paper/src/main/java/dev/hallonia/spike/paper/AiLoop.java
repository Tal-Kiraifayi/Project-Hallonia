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

    /** The running loop, or empty when it is off or could not start; either way one line is in the server's log. */
    static Optional<AiLoop> start(JavaPlugin plugin, LoopSettings settings) {
        Logger log = plugin.getLogger();
        EndpointStart start = EndpointStart.of(settings);
        if (!start.opens()) {
            start.offLine().ifPresent(log::info);
            return Optional.empty();
        }
        PaperLoopGame game = new PaperLoopGame(plugin, settings);
        Loop loop = Loop.of(game, settings);
        game.tell(loop);
        List<Tool> tools = Tool.of(loop);
        try {
            List<Map<String, Object>> entries = ToolEntries.served(ToolListResource.read(plugin), tools);
            McpProtocol protocol = new McpProtocol(tools, entries, plugin.getPluginMeta().getVersion(), new GsonJson());
            LoopListener listener = LoopListener.open(new McpEndpoint(settings.port(), protocol));
            log.info(LoopLines.listening(settings.port()));
            return Optional.of(new AiLoop(settings, loop, game, listener));
        } catch (IOException | IllegalArgumentException cannotStart) {
            log.warning(LoopLines.notStarted(settings.port(), String.valueOf(cannotStart.getMessage())));
            return Optional.empty();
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
        listener.close();
    }
}
