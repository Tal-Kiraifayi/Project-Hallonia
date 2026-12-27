package dev.hallonia.spike.core.loop;

import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The AI loop's settings, read once when the plugin starts from the {@code ai-loop} section of its settings file (Epic 0
 * design, S0.2.1, criterion 7 and the table under it). The ranges and defaults are the owner's (decision 22); the
 * {@code enabled} key is the owner's ruling of 2026-12-06 ("EP yes").
 *
 * @param owner empty, or the name of the one player whose companion the AI drives (contract N2, option b)
 */
public record LoopSettings(boolean enabled, int port, int waitSeconds, int nudgeMinutes, int goneAfterSeconds,
                           int leaveAfterSeconds, int queueLength, int logDays, String owner) {
    /** The key of the settings file the settings are under. */
    public static final String SECTION = "ai-loop";
    public static final LoopSettings DEFAULTS = new LoopSettings(true, 25580, 45, 5, 120, 200, 16, 30, "");

    /**
     * Reads the settings from the section's keys and values as the platform loaded them. Each value that is missing gives
     * its default; each that is of the wrong type or out of range gives its default and one line to {@code log}; each
     * unknown key gives one line too.
     */
    public static LoopSettings read(Map<String, ?> section, Consumer<String> log) {
        return new LoopSettingsReader(section, log).read();
    }

    /**
     * As {@link #read}, from whatever the settings file holds under {@code ai-loop}: nothing gives every default with no
     * line; a mapping is read; anything else gives every default and one line.
     */
    @SuppressWarnings("unchecked")
    public static LoopSettings readSection(Object section, Consumer<String> log) {
        if (section == null) {
            return DEFAULTS;
        }
        if (section instanceof Map<?, ?> mapping) {
            return read((Map<String, ?>) mapping, log);
        }
        log.accept(LoopLines.sectionNotAMapping(SECTION, LoopSettingsReader.shown(section)));
        return DEFAULTS;
    }

    public LoopSettings withPort(int newPort) {
        return new LoopSettings(enabled, newPort, waitSeconds, nudgeMinutes, goneAfterSeconds, leaveAfterSeconds,
                queueLength, logDays, owner);
    }

    /** True if the AI drives this player's companion: every player's with no owner named, else only the one named. */
    public boolean drives(String ownerName) {
        return owner.isEmpty() || PlayerNames.same(owner, ownerName);
    }

    public Duration waitLimit() {
        return Duration.ofSeconds(waitSeconds);
    }

    /** The interval of open point e, after which E-06 row 13 escalates "timer": {@code nudge-minutes} of wall time. */
    public Duration nudgeInterval() {
        return Duration.ofMinutes(nudgeMinutes);
    }

    /** Contract N3: how long an attached AI may go with no wait call open or arriving before it counts as gone. */
    public Duration goneAfter() {
        return Duration.ofSeconds(goneAfterSeconds);
    }

    /**
     * Owner ruling of 2026-12-25, with the count from the last contact (2026-12-26): how long after the AI app was last
     * heard from a companion it drove leaves, when the app is gone (contract section 4) and has not come back.
     */
    public Duration leaveAfter() {
        return Duration.ofSeconds(leaveAfterSeconds);
    }
}
