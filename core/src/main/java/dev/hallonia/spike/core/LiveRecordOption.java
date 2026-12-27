package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * The start option that switches the live record on for the plugin's own demo (bug #434, the stored-record page,
 * section 10.8, slice 8). The jar people test holds the checks too, so the option counts only if the server's main
 * world is the start check's own; anywhere else it is ignored, and the demo goes on with the shadow.
 *
 * @param live true if the demo is to use the live record
 * @param line what the plugin says about the option; empty if it was not given
 */
public record LiveRecordOption(boolean live, Optional<String> line) {
    /** The only value of the option that asks for anything. */
    public static final String LIVE = "live";

    /**
     * @param value what the option was given; null or empty for not given
     * @param world the name of the server's main world
     * @param startCheckWorld the one world the option counts in
     */
    public static LiveRecordOption of(String value, String world, String startCheckWorld) {
        if (value == null || value.isEmpty()) {
            return new LiveRecordOption(false, Optional.empty());
        }
        if (!LIVE.equals(value)) {
            return new LiveRecordOption(false, Optional.of("the option was given a value that is not \"" + LIVE
                    + "\", so it is ignored and the demo keeps the shadow"));
        }
        if (!startCheckWorld.equals(world)) {
            return new LiveRecordOption(false, Optional.of("the option is ignored: the main world is not the start"
                    + " check's own (" + startCheckWorld + "), so the demo keeps the shadow"));
        }
        return new LiveRecordOption(true, Optional.of("the option counts: the main world is the start check's own,"
                + " so the demo uses the live record"));
    }
}
