package dev.hallonia.spike.paper;

/**
 * The release toggle of bug #434's step 4 (the stored-record page, section 10.8): what a demo does with its owners'
 * records. Chosen once, where the demo is made ({@link DemoMode}); no player has an option, a command or a setting for
 * it. It goes out with the shadow, once the plugin's own demo is live.
 */
enum RecordUse {
    /** Written in the background and never read for play ({@link ShadowRecords}): the plugin's own demo today. */
    SHADOW,
    /**
     * Read at a join, and the pack's word from one login to the next ({@link LiveRecords}): the checks' demos only.
     * Not built yet: which moves a frozen companion still allows, what its owner is told, and what a stop hands over.
     */
    LIVE
}
