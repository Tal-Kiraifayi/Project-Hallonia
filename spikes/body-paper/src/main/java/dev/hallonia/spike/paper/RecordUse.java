package dev.hallonia.spike.paper;

/**
 * The release toggle of bug #434's step 4 (the stored-record page, section 10.8): what a demo does with its owners'
 * records. Chosen once, where the demo is made ({@link DemoMode}); no player has an option, a command or a setting for
 * it; the one start option is the start check's, and counts in that check's own world only ({@link SpikePlugin}). It
 * goes out with the shadow, once the plugin's own demo is live.
 */
enum RecordUse {
    /** Written in the background and never read for play ({@link ShadowRecords}): the plugin's own demo today. */
    SHADOW,
    /**
     * Read at a join, and the pack's word from one login to the next ({@link LiveRecords}): the checks' demos, and the
     * plugin's own demo when the start check's option says so and the main world is that check's own.
     */
    LIVE
}
