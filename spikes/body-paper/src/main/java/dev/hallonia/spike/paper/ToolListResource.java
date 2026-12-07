package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The tool list's words, from the data file {@code ai/loop-tools.json} that the build copies into the plugin jar. The
 * file is {@code {"version": 1, "tools": [...]}}; the game serves the entries and ignores the version. A missing or
 * unreadable file is a build defect: the caller does not start the endpoint.
 *
 * @platform.paper ai-loop-tool-list: JavaPlugin#getResource reads the file from the plugin jar. Tested headless (every
 *     loop check starts from it) and by ToolListResourceTest against the repository's file.
 */
final class ToolListResource {
    static final String NAME = "loop-tools.json";

    private ToolListResource() {
    }

    /** @throws IOException if the file is not in the jar, or is not in the file's form */
    static List<?> read(JavaPlugin plugin) throws IOException {
        InputStream in = plugin.getResource(NAME);
        if (in == null) {
            throw new IOException(NAME + " is not in the plugin jar");
        }
        try (Reader text = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return entries(new GsonJson().parse(text));
        } catch (RuntimeException unreadable) {
            throw new IOException(NAME + " cannot be read: " + unreadable.getMessage(), unreadable);
        }
    }

    /** The {@code tools} list of the file's top-level object. */
    static List<?> entries(Object file) throws IOException {
        if (file instanceof Map<?, ?> top && top.get("tools") instanceof List<?> tools) {
            return tools;
        }
        throw new IOException(NAME + " is not {\"version\", \"tools\": [...]}");
    }
}
