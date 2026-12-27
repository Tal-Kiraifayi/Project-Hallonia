package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, sections 2 and 5. A record is the table of section 2 over bytes; bytes that
 * could not be read as an item come out as they went in; a key this version does not know survives a write; a record
 * that is missing, one that is empty and one that cannot be read are three different answers.
 */
class CompanionRecordTest {
    private static final byte[] SWORD = {1, 2, 3};
    private static final byte[] NEWER = {9, 9, 9, 9};

    private static CompanionRecord sample(List<CompanionRecord.Unread> unread) {
        return new CompanionRecord(Map.of(0, SWORD, 41, SWORD), List.of(new byte[] {7}), unread, 17, 3.5,
                OptionalDouble.of(11.5));
    }

    @Test
    void aRecordComesBackAsItWasWritten() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord written = sample(List.of());
        written.write(store);
        Reading reading = CompanionRecord.read(store);
        assertEquals(Reading.Kind.FOUND, reading.kind());
        assertEquals(written, reading.record());
    }

    @Test
    void healthLeftOutIsAbsentAndComesBackAbsent() {
        MapRecordStore store = new MapRecordStore();
        new CompanionRecord(Map.of(), List.of(), List.of(), 20, 5.0, OptionalDouble.of(4.0)).write(store);
        new CompanionRecord(Map.of(), List.of(), List.of(), 20, 5.0, OptionalDouble.empty()).write(store);
        assertTrue(CompanionRecord.read(store).record().health().isEmpty());
    }

    @Test
    void unreadBytesComeOutAsTheyWentInAtEveryWrite() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord.Unread newer = new CompanionRecord.Unread(5, NEWER);
        sample(List.of(newer)).write(store);
        CompanionRecord once = CompanionRecord.read(store).record();
        once.write(store);
        CompanionRecord twice = CompanionRecord.read(store).record();
        assertEquals(1, twice.unread().size());
        assertEquals(5, twice.unread().get(0).slot());
        assertArrayEquals(NEWER, twice.unread().get(0).bytes());
    }

    @Test
    void unreadBytesCountForTheBound() {
        assertEquals(sample(List.of()).size() + NEWER.length,
                sample(List.of(new CompanionRecord.Unread(5, NEWER))).size());
    }

    @Test
    void aKeyThisVersionDoesNotKnowSurvivesAWrite() {
        MapRecordStore store = new MapRecordStore();
        sample(List.of()).write(store);
        store.putBytes("from_a_newer_version", NEWER);
        sample(List.of()).write(store);
        assertArrayEquals(NEWER, store.bytes("from_a_newer_version"));
        assertEquals(Reading.Kind.FOUND, CompanionRecord.read(store).kind());
    }

    @Test
    void missingEmptyAndUnreadableAreThreeAnswers() {
        MapRecordStore empty = new MapRecordStore();
        new CompanionRecord(Map.of(), List.of(), List.of(), 20, 5.0, OptionalDouble.empty()).write(empty);
        MapRecordStore newer = new MapRecordStore();
        newer.putInteger("format", CompanionRecord.FORMAT + 1);
        assertEquals(Reading.Kind.MISSING, Reading.missing().kind());
        assertEquals(Reading.Kind.EMPTY, CompanionRecord.read(empty).kind());
        assertEquals(Reading.Kind.UNREADABLE, CompanionRecord.read(newer).kind());
    }

    @Test
    void aStoreNotOfOurShapeIsUnreadable() {
        MapRecordStore noFormat = new MapRecordStore();
        noFormat.putBytes("slots", SWORD);
        MapRecordStore badRow = new MapRecordStore();
        sample(List.of()).write(badRow);
        RecordStore row = badRow.child();
        row.putInteger("slot", 42);
        row.putBytes("item", SWORD);
        badRow.putList("slots", List.of(row));
        assertEquals(Reading.Kind.UNREADABLE, CompanionRecord.read(noFormat).kind());
        assertEquals(Reading.Kind.UNREADABLE, CompanionRecord.read(badRow).kind());
    }

    @Test
    void nothingIsWrittenOverARecordInANewerFormat() {
        MapRecordStore newer = new MapRecordStore();
        newer.putInteger("format", CompanionRecord.FORMAT + 1);
        newer.putBytes("slots", NEWER);
        assertThrows(IllegalStateException.class, () -> sample(List.of()).write(newer));
        assertArrayEquals(NEWER, newer.bytes("slots"));
    }

    @Test
    void writeRefusesWhateverReadRefuses() {
        MapRecordStore zero = new MapRecordStore();
        zero.putInteger("format", 0);
        MapRecordStore noFormat = new MapRecordStore();
        noFormat.putBytes("slots", NEWER);
        MapRecordStore badRow = new MapRecordStore();
        sample(List.of()).write(badRow);
        RecordStore row = badRow.child();
        row.putInteger("slot", 42);
        row.putBytes("item", SWORD);
        badRow.putList("slots", List.of(row));
        for (MapRecordStore store : List.of(zero, noFormat, badRow)) {
            assertEquals(Reading.Kind.UNREADABLE, CompanionRecord.read(store).kind());
            assertThrows(IllegalStateException.class, () -> sample(List.of()).write(store));
        }
        assertArrayEquals(NEWER, noFormat.bytes("slots"));
        assertEquals(0, zero.integer("format"));
    }

    @Test
    void anEmptyStoreAndOneWithOnlyUnknownKeysAreWrittenOver() {
        MapRecordStore unknownOnly = new MapRecordStore();
        unknownOnly.putBytes("from_a_newer_version", NEWER);
        sample(List.of()).write(new MapRecordStore());
        sample(List.of()).write(unknownOnly);
        assertEquals(Reading.Kind.FOUND, CompanionRecord.read(unknownOnly).kind());
    }

    @Test
    void aRecordOverTheBoundIsNeverWritten() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord heavy = new CompanionRecord(Map.of(), List.of(new byte[RecordBound.BYTES + 1]), List.of(),
                20, 5.0, OptionalDouble.empty());
        assertThrows(IllegalStateException.class, () -> heavy.write(store));
        assertEquals(false, store.has("format"));
    }

    @Test
    void anUnreadRowWithASlotOutOfRangeMakesTheRecordUnreadable() {
        MapRecordStore store = new MapRecordStore();
        sample(List.of()).write(store);
        RecordStore row = store.child();
        row.putInteger("slot", 42);
        row.putBytes("bytes", NEWER);
        store.putList("unread", List.of(row));
        assertEquals(Reading.Kind.UNREADABLE, CompanionRecord.read(store).kind());
    }
}
