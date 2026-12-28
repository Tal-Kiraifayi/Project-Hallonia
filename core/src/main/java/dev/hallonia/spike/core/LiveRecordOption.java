package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * The start option of the stop and kill start check (bug #434, the stored-record page, section 10.2). It lets the
 * check's driver answer the console, and nothing else: the plugin's own demo has the live record with it and without
 * it. The jar people test holds the checks too, so the option counts only if the server's main world is the start
 * check's own; anywhere else it is ignored.
 *
 * @param counts true if the start check's driver is to be there
 * @param line what the plugin says about the option; empty if it was not given
 */
public record LiveRecordOption(boolean counts, Optional<String> line) {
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
                    + "\", so it is ignored; the demo uses the live record without it"));
        }
        if (!startCheckWorld.equals(world)) {
            return new LiveRecordOption(false, Optional.of("the option is ignored: the main world is not the start"
                    + " check's own (" + startCheckWorld + "); the demo uses the live record without it"));
        }
        return new LiveRecordOption(true, Optional.of("the option counts: the main world is the start check's own,"
                + " so its driver answers the console"));
    }
}
