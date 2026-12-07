package dev.hallonia.spike.core.loop;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * One MCP tool the endpoint serves: its name, and its answer as one JSON object. The words that describe it to the AI
 * are data, in the tool list file ({@code ai/loop-tools.json}), not here.
 */
public record Tool(String name, Supplier<Map<String, Object>> answer) {
    public static final String WAIT_FOR_EVENT = "wait_for_event";
    public static final String GET_STATUS = "get_status";

    /** The tools of S0.2.1. {@code give_order} and {@code stop} come with S0.2.2 and S0.2.4. */
    public static List<Tool> of(Loop loop) {
        return List.of(new Tool(WAIT_FOR_EVENT, loop::waitForEvent), new Tool(GET_STATUS, loop::getStatus));
    }
}
