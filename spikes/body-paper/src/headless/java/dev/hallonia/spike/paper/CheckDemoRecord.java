package dev.hallonia.spike.paper;

/**
 * The way the checks' demos use the owners' records when a check does not ask for the other: the one players have
 * once the stored pack is switched on ({@code docs/companion-persistence-stored-record.md}, section 11). A check of the
 * shadow itself asks for {@link RecordUse#SHADOW} by name. This is the only place the default is spelt.
 */
final class CheckDemoRecord {
    static final RecordUse DEFAULT = RecordUse.LIVE;

    private CheckDemoRecord() {
    }
}
