package dev.hallonia.spike.core;

/**
 * What reading a stored record gave. Four answers differ in what is done next: {@link Kind#MISSING}, no record ever
 * written (the kit is given); {@link Kind#EMPTY}, a record that holds no item (its owner emptied the pack: no kit);
 * {@link Kind#UNREADABLE}, a record this version cannot make sense of (the companion comes with an empty pack and no
 * kit, the old bytes are set aside, and the new pack is saved as usual; see {@link RecordAtJoin}). A record with items
 * is {@link Kind#FOUND}.
 *
 * @param record the record for EMPTY and FOUND, else null
 * @param reason why it cannot be read, for UNREADABLE, else null
 * @param cause the known cause of an UNREADABLE record, else null
 * @param formatFound the format number the record carries; null if it has none, and for every other answer
 */
public record Reading(Kind kind, CompanionRecord record, String reason, Cause cause, Integer formatFound) {
    public enum Kind { MISSING, EMPTY, FOUND, UNREADABLE }

    /** The two causes this version knows; each has its own text for the owner and for the log. */
    public enum Cause {
        /** The record says it was saved by a newer version of the server. */
        NEWER_FORMAT("newer-format"),
        /** The record is not in a shape this version knows: no format number, a wrong key, a wrong kind of value. */
        NOT_OUR_SHAPE("not-our-shape");

        private final String code;

        Cause(String code) {
            this.code = code;
        }

        /** The reason code of the log line. */
        public String code() {
            return code;
        }
    }

    public static Reading missing() {
        return new Reading(Kind.MISSING, null, null, null, null);
    }

    /** A record that is not in our shape. */
    public static Reading unreadable(String reason) {
        return new Reading(Kind.UNREADABLE, null, reason, Cause.NOT_OUR_SHAPE, null);
    }

    /** A record whose format number is above the one this version reads. */
    public static Reading newer(String reason, int formatFound) {
        return new Reading(Kind.UNREADABLE, null, reason, Cause.NEWER_FORMAT, formatFound);
    }

    /** This answer with the format number the record carries; null if it has none. */
    Reading withFormat(Integer found) {
        return new Reading(kind, record, reason, cause, found);
    }

    static Reading of(CompanionRecord record) {
        return new Reading(record.hasItems() ? Kind.FOUND : Kind.EMPTY, record, null, null, null);
    }
}
