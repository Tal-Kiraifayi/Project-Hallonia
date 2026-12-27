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
    void aStoreJustMadeIsWrittenAsNewEvenWithOnlyUnknownKeys() {
        MapRecordStore unknownOnly = new MapRecordStore();
        unknownOnly.putBytes("from_a_newer_version", NEWER);
        sample(List.of()).write(new MapRecordStore());
        sample(List.of()).write(unknownOnly);
        assertEquals(Reading.Kind.FOUND, CompanionRecord.read(unknownOnly).kind());
    }

    @Test
    void aContainerThatIsThereAndEmptyOrHoldsOnlyUnknownKeysIsRefusedAndUnchanged() {
        MapRecordStore empty = new MapRecordStore();
        MapRecordStore unknownOnly = new MapRecordStore();
        unknownOnly.putBytes("from_a_newer_version", NEWER);
        for (MapRecordStore store : List.of(empty, unknownOnly)) {
            assertThrows(IllegalStateException.class, () -> sample(List.of()).replace(store));
            assertEquals(false, store.has("format"));
            assertEquals(false, store.has("slots"));
        }
        assertArrayEquals(NEWER, unknownOnly.bytes("from_a_newer_version"));
    }

    @Test
    void aContainerThatReadsAsARecordIsReplaced() {
        MapRecordStore store = new MapRecordStore();
        sample(List.of()).write(store);
        new CompanionRecord(Map.of(), List.of(), List.of(), 20, 5.0, OptionalDouble.empty()).write(store);
        assertEquals(Reading.Kind.EMPTY, CompanionRecord.read(store).kind());
        sample(List.of()).replace(store);
        assertEquals(Reading.Kind.FOUND, CompanionRecord.read(store).kind());
    }

    @Test
    void aSmallListKeptFromANewerVersionLeavesTheItemsWhole() {
        MapRecordStore store = new MapRecordStore();
        store.putRaw("from_a_newer_version", List.of("one", "two"));
        CompanionRecord.Written written = sample(List.of()).write(store);
        assertEquals(List.of(), written.leftOut());
        assertEquals(0, written.stillOver());
        assertEquals(Reading.Kind.FOUND, CompanionRecord.read(store).kind());
    }

    @Test
    void keptContentThatAloneIsTooBigNeverPushesItemsOutAndIsSaid() {
        MapRecordStore store = new MapRecordStore();
        store.putRaw("from_a_newer_version", List.of(new byte[600_000], new byte[600_000]));
        CompanionRecord.Written written = sample(List.of()).write(store);
        assertEquals(List.of(), written.leftOut());
        assertTrue(written.stillOver() > 100_000);
        assertEquals(Reading.Kind.FOUND, CompanionRecord.read(store).kind());
        assertEquals(2, store.list("from_a_newer_version").size());
    }

    @Test
    void itemsAreTrimmedForTheirOwnSizeWhateverIsKept() {
        MapRecordStore store = new MapRecordStore();
        store.putBytes("from_a_newer_version", new byte[600_000]);
        CompanionRecord given = new CompanionRecord(Map.of(0, new byte[600_000], 1, new byte[600_000]), List.of(),
                List.of(), 20, 5.0, OptionalDouble.empty());
        CompanionRecord.Written written = given.write(store);
        assertEquals(1, written.leftOut().size());
        assertEquals(0, written.leftOut().get(0).slot());
        assertTrue(written.stillOver() > 0);
    }

    @Test
    void aSizeBeyondAnIntDoesNotWrapAndTheItemsStay() {
        MapRecordStore store = new MapRecordStore();
        store.reportExtra(Integer.MAX_VALUE);
        CompanionRecord.Written written = sample(List.of()).write(store);
        assertEquals(List.of(), written.leftOut());
        assertTrue(written.stillOver() > Integer.MAX_VALUE - RecordBound.BYTES);
    }

    @Test
    void whenTheKeptContentCannotBeMeasuredTheItemsAreWritten() {
        MapRecordStore store = new MapRecordStore();
        store.failToMeasure();
        CompanionRecord.Written written = sample(List.of()).write(store);
        assertEquals(new CompanionRecord.Written(List.of(), 0, false), written);
        assertEquals(Reading.Kind.FOUND, CompanionRecord.read(store).kind());
    }

    @Test
    void theRecordOwnsItsBytes() {
        byte[] mine = {1, 2, 3};
        CompanionRecord record = new CompanionRecord(Map.of(0, mine), List.of(mine), List.of(
                new CompanionRecord.Unread(5, mine)), 20, 5.0, OptionalDouble.empty());
        mine[0] = 9;
        assertArrayEquals(new byte[] {1, 2, 3}, record.slots().get(0));
        assertArrayEquals(new byte[] {1, 2, 3}, record.beside().get(0));
        assertArrayEquals(new byte[] {1, 2, 3}, record.unread().get(0).bytes());
    }

    private static Map<Integer, byte[]> fullPack(int each) {
        Map<Integer, byte[]> pack = new java.util.TreeMap<>();
        for (int slot = 0; slot < CompanionRecord.SLOT_COUNT; slot++) {
            pack.put(slot, new byte[each]);
        }
        return pack;
    }

    @Test
    void oneHeavyBesideItemIsTheOnlyOneLeftOutOf42FilledSlots() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord given = new CompanionRecord(fullPack(10), List.of(new byte[RecordBound.BYTES]), List.of(), 20,
                5.0, OptionalDouble.empty());
        List<CompanionRecord.LeftOut> left = given.write(store).leftOut();
        assertEquals(1, left.size());
        assertEquals(CompanionRecord.BESIDE, left.get(0).slot());
        assertEquals(0, left.get(0).besideIndex());
        CompanionRecord stored = CompanionRecord.read(store).record();
        assertEquals(42, stored.slots().size());
        assertEquals(0, stored.beside().size());
    }

    @Test
    void severalHeavyOnesGoHeaviestFirstUntilTheRestFits() {
        MapRecordStore store = new MapRecordStore();
        byte[] third = new byte[600_000];
        third[0] = 3;
        CompanionRecord given = new CompanionRecord(fullPack(10),
                List.of(new byte[600_000], new byte[600_000], third), List.of(), 20, 5.0, OptionalDouble.empty());
        List<CompanionRecord.LeftOut> left = given.write(store).leftOut();
        assertEquals(List.of(0, 1), left.stream().map(CompanionRecord.LeftOut::besideIndex).toList());
        CompanionRecord stored = CompanionRecord.read(store).record();
        assertEquals(1, stored.beside().size());
        assertArrayEquals(third, stored.beside().get(0));
        assertTrue(stored.size() <= RecordBound.BYTES);
    }

    @Test
    void whatWriteReturnsAndWhatStandsAddUpToWhatWasGiven() {
        java.util.Random random = new java.util.Random(434);
        for (int round = 0; round < 60; round++) {
            Map<Integer, byte[]> slots = new java.util.TreeMap<>();
            for (int slot = 0; slot < CompanionRecord.SLOT_COUNT; slot++) {
                if (random.nextInt(3) > 0) {
                    slots.put(slot, new byte[random.nextInt(60_000)]);
                }
            }
            List<byte[]> beside = new java.util.ArrayList<>();
            for (int index = random.nextInt(4); index > 0; index--) {
                beside.add(new byte[random.nextInt(900_000)]);
            }
            List<CompanionRecord.Unread> unread = random.nextBoolean() ? List.of()
                    : List.of(new CompanionRecord.Unread(random.nextInt(42), new byte[random.nextInt(50_000)]));
            CompanionRecord given = new CompanionRecord(slots, beside, unread, 20, 5.0, OptionalDouble.empty());
            MapRecordStore store = new MapRecordStore();
            List<CompanionRecord.LeftOut> left = given.write(store).leftOut();
            CompanionRecord stored = CompanionRecord.read(store).record();
            int leftBytes = left.stream().mapToInt(each -> each.bytes().length).sum();
            assertEquals(given.size(), stored.size() + leftBytes, "round " + round);
            int unreadBytes = unread.stream().mapToInt(each -> each.bytes().length).sum();
            assertTrue(stored.size() - unreadBytes <= RecordBound.BYTES, "round " + round);
            Map<Integer, byte[]> restSlots = new java.util.TreeMap<>(slots);
            List<byte[]> restBeside = new java.util.ArrayList<>();
            for (CompanionRecord.LeftOut each : left) {
                if (each.besideIndex() < 0) {
                    restSlots.remove(each.slot());
                }
            }
            for (int index = 0; index < beside.size(); index++) {
                int at = index;
                if (left.stream().noneMatch(each -> each.besideIndex() == at)) {
                    restBeside.add(beside.get(index));
                }
            }
            assertEquals(new CompanionRecord(restSlots, restBeside, unread, 20, 5.0, OptionalDouble.empty()), stored,
                    "round " + round);
        }
    }

    @Test
    void aRecordThatFitsLeavesNothingOut() {
        assertEquals(new CompanionRecord.Written(List.of(), 0, true),
                sample(List.of()).write(new MapRecordStore()));
    }

    @Test
    void anUnreadRowWithABadSlotKeepsItsBytesAsOneBeside() {
        MapRecordStore store = new MapRecordStore();
        sample(List.of()).write(store);
        RecordStore row = store.child();
        row.putInteger("slot", 42);
        row.putBytes("bytes", NEWER);
        store.putList("unread", List.of(row));
        Reading reading = CompanionRecord.read(store);
        assertEquals(Reading.Kind.FOUND, reading.kind());
        assertEquals(new CompanionRecord.Unread(CompanionRecord.BESIDE, NEWER), reading.record().unread().get(0));
    }

    @Test
    void anUnreadRowWithNoBytesMakesTheRecordUnreadable() {
        MapRecordStore store = new MapRecordStore();
        sample(List.of()).write(store);
        RecordStore row = store.child();
        row.putInteger("slot", 3);
        store.putList("unread", List.of(row));
        assertEquals(Reading.Kind.UNREADABLE, CompanionRecord.read(store).kind());
    }

    @Test
    void framingCountsAsWellAsItemBytes() {
        MapRecordStore store = new MapRecordStore();
        Map<Integer, byte[]> many = new java.util.TreeMap<>();
        for (int slot = 0; slot < CompanionRecord.SLOT_COUNT; slot++) {
            many.put(slot, new byte[(RecordBound.BYTES - RecordBound.FIXED) / CompanionRecord.SLOT_COUNT]);
        }
        CompanionRecord given = new CompanionRecord(many, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
        assertEquals(1, given.write(store).leftOut().size());
    }
}
