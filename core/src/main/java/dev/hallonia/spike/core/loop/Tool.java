package dev.hallonia.spike.core.loop;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * One MCP tool the endpoint serves: its name, and its answer, one JSON object, to the call's arguments. The words that
 * describe it to the AI are data, in the tool list file ({@code ai/loop-tools.json}), not here.
 */
public record Tool(String name, Function<Map<String, Object>, Map<String, Object>> answer) {
    public static final String WAIT_FOR_EVENT = "wait_for_event";
    public static final String GIVE_ORDER = "give_order";
    public static final String GET_STATUS = "get_status";
    public static final String STOP = "stop";

    /**
     * The four tools of the loop contract's section 1: those of S0.2.1 and S0.2.2, and {@code stop} of S0.2.4. A tool
     * that takes no input ignores what it is sent.
     */
    public static List<Tool> of(Loop loop) {
        return List.of(
                new Tool(WAIT_FOR_EVENT, ignored -> loop.waitForEvent()),
                new Tool(GIVE_ORDER, loop::giveOrder),
                new Tool(GET_STATUS, ignored -> loop.getStatus()),
                new Tool(STOP, ignored -> loop.stop()));
    }
}
