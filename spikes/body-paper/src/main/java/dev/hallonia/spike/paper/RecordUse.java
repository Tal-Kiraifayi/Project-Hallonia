package dev.hallonia.spike.paper;

/**
 * The release toggle of bug #434's step 4 (the stored-record page, section 10.8): what a demo does with its owners'
 * records. Chosen once, where the demo is made ({@link DemoMode}); nobody has an option, a command or a setting for it.
 * The plugin's own start is live ({@link CompanionPlugin}). It goes out with the shadow (#478).
 */
enum RecordUse {
    /** Written in the background and never read for play ({@link ShadowRecords}): only the checks that ask for it. */
    SHADOW,
    /**
     * Read at a join, and the pack's word from one login to the next ({@link LiveRecords}): the plugin's own demo, and
     * the checks' demos.
     */
    LIVE
}
