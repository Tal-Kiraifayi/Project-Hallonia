package dev.hallonia.spike.core;

/**
 * What reading a stored record gave. Three answers differ in what is done next: {@link Kind#MISSING}, no record ever
 * written (the kit is given); {@link Kind#EMPTY}, a record that holds no item (its owner emptied the pack: no kit);
 * {@link Kind#UNREADABLE}, a record this version cannot make sense of (no companion, nothing written over it). A
 * record with items is {@link Kind#FOUND}.
 *
 * @param record the record for EMPTY and FOUND, else null
 * @param reason why it cannot be read, for UNREADABLE, else null
 */
public record Reading(Kind kind, CompanionRecord record, String reason) {
    public enum Kind { MISSING, EMPTY, FOUND, UNREADABLE }

    public static Reading missing() {
        return new Reading(Kind.MISSING, null, null);
    }

    public static Reading unreadable(String reason) {
        return new Reading(Kind.UNREADABLE, null, reason);
    }

    static Reading of(CompanionRecord record) {
        return new Reading(record.hasItems() ? Kind.FOUND : Kind.EMPTY, record, null);
    }
}
