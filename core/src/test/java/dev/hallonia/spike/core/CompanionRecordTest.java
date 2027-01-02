package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    /**
     * Key by key and by its literal names, as 49e33f3a wrote it, the first build that wrote into players' files: files
     * with it are out there.
     */
    @Test
    void aRecordAsTheFirstBuildWroteItIsRead() {
        MapRecordStore store = new MapRecordStore();
        RecordStore inSlot = store.child();
        inSlot.putInteger("slot", 41);
        inSlot.putBytes("item", SWORD);
        RecordStore besideThePack = store.child();
        besideThePack.putBytes("item", new byte[] {7});
        RecordStore notRead = store.child();
        notRead.putInteger("slot", 5);
        notRead.putBytes("bytes", NEWER);
        store.putInteger("format", 1);
        store.putList("slots", List.of(inSlot));
        store.putList("beside", List.of(besideThePack));
        store.putList("unread", List.of(notRead));
        store.putInteger("food", 17);
        store.putDecimal("saturation", 3.5);
        store.putDecimal("health", 11.5);
        assertEquals(new CompanionRecord(Map.of(41, SWORD), List.of(new byte[] {7}),
                List.of(new CompanionRecord.Unread(5, NEWER)), 17, 3.5, OptionalDouble.of(11.5)),
                CompanionRecord.read(store).record());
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

    private static final OwnerPages WRITTEN = OwnerPages.in(List.of("", "", "", "Hello", "", "\u00e9"));

    private static CompanionRecord written(OwnerPages pages) {
        return new CompanionRecord(Map.of(0, SWORD), List.of(), List.of(), 17, 3.5, OptionalDouble.empty(), pages);
    }

    /** The Book of Life's design, section 5: what its owner wrote is kept in the record, beside the pack. */
    @Test
    void theOwnersPagesComeBackAndStayWithEveryCopyOfTheRecord() {
        MapRecordStore store = new MapRecordStore();
        written(WRITTEN).write(store);
        CompanionRecord read = CompanionRecord.read(store).record();
        assertEquals(WRITTEN, read.ownerPages());
        assertEquals(WRITTEN, read.copy().ownerPages());
        assertEquals(WRITTEN, read.withUnread(List.of()).ownerPages());
        assertEquals(WRITTEN, read.without(List.of(new CompanionRecord.LeftOut(0, -1, SWORD))).ownerPages());
        assertFalse(read.equals(written(OwnerPages.BLANK)));
    }

    @Test
    void blankPagesHaveNoKeyAndARecordWithoutItHasBlankOnes() {
        MapRecordStore store = new MapRecordStore();
        written(WRITTEN).write(store);
        assertTrue(store.has("pages"));
        written(OwnerPages.BLANK).write(store);
        assertFalse(store.has("pages"));
        assertEquals(OwnerPages.BLANK, CompanionRecord.read(store).record().ownerPages());
    }

    @Test
    void theOwnersPagesCountForTheBoundAndAreNotANewerVersionsKey() {
        MapRecordStore store = new MapRecordStore();
        written(WRITTEN).write(store);
        assertEquals(0, CompanionRecord.outsideOf(store));
        assertEquals(written(OwnerPages.BLANK).counted(0) + WRITTEN.bytes().length, written(WRITTEN).counted(0));
    }

    @Test
    void pagesThatAreNoBytesMakeTheRecordUnreadable() {
        MapRecordStore store = new MapRecordStore();
        written(WRITTEN).write(store);
        store.putInteger("pages", 6);
        assertEquals(Reading.Kind.UNREADABLE, CompanionRecord.read(store).kind());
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
    void anUnreadableRecordNamesItsCauseAndTheFormatItCarries() {
        MapRecordStore newer = new MapRecordStore();
        newer.putInteger("format", CompanionRecord.FORMAT + 1);
        MapRecordStore noFormat = new MapRecordStore();
        noFormat.putBytes("slots", SWORD);
        MapRecordStore zero = new MapRecordStore();
        zero.putInteger("format", 0);
        MapRecordStore badRow = new MapRecordStore();
        sample(List.of()).write(badRow);
        badRow.putBytes("slots", SWORD);
        Reading ofNewer = CompanionRecord.read(newer);
        assertEquals(Reading.Cause.NEWER_FORMAT, ofNewer.cause());
        assertEquals(Integer.valueOf(CompanionRecord.FORMAT + 1), ofNewer.formatFound());
        assertEquals(Reading.Cause.NOT_OUR_SHAPE, CompanionRecord.read(noFormat).cause());
        assertNull(CompanionRecord.read(noFormat).formatFound());
        assertEquals(Reading.Cause.NOT_OUR_SHAPE, CompanionRecord.read(zero).cause(), "below 1 is no newer format");
        assertEquals(Integer.valueOf(0), CompanionRecord.read(zero).formatFound());
        assertEquals(Reading.Cause.NOT_OUR_SHAPE, CompanionRecord.read(badRow).cause());
        assertEquals(Integer.valueOf(CompanionRecord.FORMAT), CompanionRecord.read(badRow).formatFound());
    }

    @Test
    void theEmptyPackOfAPackThatCannotBeReadHasNoItemAndFullFoodAndHealth() {
        CompanionRecord empty = CompanionRecord.emptyPack();
        assertFalse(empty.hasItems());
        assertEquals(HungerRules.MAX_FOOD, empty.food());
        assertEquals(HungerRules.START_SATURATION, empty.saturation());
        assertTrue(empty.health().isEmpty(), "absent: full");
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

    private static CompanionRecord of(Map<Integer, byte[]> slots, List<byte[]> beside) {
        return new CompanionRecord(slots, beside, List.of(), 20, 5.0, OptionalDouble.empty());
    }

    @Test
    void aRecordOverTheBoundIsWrittenWholeAndSaysByHowMuch() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord given = of(Map.of(0, new byte[600_000], 1, new byte[600_000]), List.of());
        CompanionRecord.Written written = given.write(store);
        assertEquals(List.of(), written.leftOut());
        // Two arrays of 600,000, our keys (512) and two rows of 96: 1,200,704; the bound is 1,048,576.
        assertEquals(152_128, written.stillOver());
        assertEquals(given, CompanionRecord.read(store).record());
    }

    @Test
    void theBoundIsAParameterAndOnlyChangesTheReport() {
        CompanionRecord given = of(Map.of(0, new byte[100]), List.of());
        assertEquals(0, given.write(new MapRecordStore(), 708).stillOver());
        // 100 + 512 + 96 = 708 is what it takes; a bound of 700 is 8 under.
        assertEquals(8, given.write(new MapRecordStore(), 700).stillOver());
        assertEquals(8, given.replace(sampleStored(), 700).stillOver());
    }

    private static MapRecordStore sampleStored() {
        MapRecordStore store = new MapRecordStore();
        sample(List.of()).write(store);
        return store;
    }

    @Test
    void countedIsTheBytesOurKeysAndTheFramingOfEachRow() {
        CompanionRecord given = new CompanionRecord(Map.of(0, new byte[10], 3, new byte[20]), List.of(new byte[5]),
                List.of(new CompanionRecord.Unread(2, new byte[7])), 20, 5.0, OptionalDouble.empty());
        // 10 + 20 + 5 + 7 item bytes, 512 for our keys, four rows of 96, and 1,000 kept by a newer version.
        assertEquals(42 + 512 + 4 * 96 + 1_000, given.counted(1_000));
    }

    // Section 10.6: the mark of a try to lift a freeze stands beside the record and is no part of it.

    private static Optional<SavedMark> markOf(int attempt) {
        return Optional.of(new SavedMark(new byte[SavedMark.RANDOM_LENGTH], attempt));
    }

    /** Fails if a mark stays after an ordinary write, or if one of its two values is not replaced or not taken out. */
    @Test
    void aMarkIsReplacedByTheNextTryAndTakenOutByAnyOtherWrite() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord given = sample(List.of());
        given.write(store, RecordBound.BYTES, markOf(1));
        assertEquals(1, store.integer("mark_try"));
        assertArrayEquals(new byte[SavedMark.RANDOM_LENGTH], store.bytes("mark"));
        byte[] others = new byte[SavedMark.RANDOM_LENGTH];
        others[3] = 5;
        given.replace(store, RecordBound.BYTES, Optional.of(new SavedMark(others, 2)));
        assertEquals(2, store.integer("mark_try"));
        assertArrayEquals(others, store.bytes("mark"));
        given.replace(store);
        assertFalse(store.has("mark"));
        assertFalse(store.has("mark_try"));
    }

    @Test
    void aRecordWithAMarkReadsAsTheSameRecord() {
        MapRecordStore store = new MapRecordStore();
        sample(List.of()).write(store, RecordBound.BYTES, markOf(1));
        assertEquals(sample(List.of()), CompanionRecord.read(store).record());
    }

    /** Fails if the mark's keys are not the record's own: they would count as what a newer version keeps. */
    @Test
    void theDoorCountsTheSameBeforeDuringAndAfterAMark() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord given = sample(List.of());
        store.putRaw("of_a_newer_version", "text");
        given.write(store);
        long before = given.counted(CompanionRecord.outsideOf(store));
        CompanionRecord.Written marked = given.replace(store, before, markOf(1));
        assertEquals(before, given.counted(CompanionRecord.outsideOf(store)));
        assertEquals(0, marked.stillOver());
        given.replace(store);
        assertEquals(before, given.counted(CompanionRecord.outsideOf(store)));
    }

    @Test
    void anItemOfTheArrayLimitIsLeftOutAndTheRestIsWhole() {
        MapRecordStore store = new MapRecordStore();
        byte[] heavy = new byte[RecordBound.ARRAY_LIMIT];
        CompanionRecord given = of(Map.of(0, SWORD, 5, heavy), List.of(new byte[] {7}));
        CompanionRecord.Written written = given.write(store);
        assertEquals(1, written.leftOut().size());
        assertEquals(5, written.leftOut().get(0).slot());
        assertEquals(-1, written.leftOut().get(0).besideIndex());
        assertEquals(of(Map.of(0, SWORD), List.of(new byte[] {7})), CompanionRecord.read(store).record());
        assertEquals(0, written.stillOver());
    }

    @Test
    void anItemJustUnderTheArrayLimitIsWritten() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord.Written written = of(Map.of(0, new byte[RecordBound.ARRAY_LIMIT - 1]), List.of()).write(store);
        assertEquals(List.of(), written.leftOut());
        assertTrue(written.stillOver() > 15_000_000);
    }

    @Test
    void aBesideItemOfTheArrayLimitIsLeftOutByItsPlace() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord given = of(Map.of(), List.of(new byte[] {1}, new byte[RecordBound.ARRAY_LIMIT], new byte[] {3}));
        List<CompanionRecord.LeftOut> left = given.write(store).leftOut();
        assertEquals(1, left.size());
        assertEquals(CompanionRecord.BESIDE, left.get(0).slot());
        assertEquals(1, left.get(0).besideIndex());
        assertEquals(2, CompanionRecord.read(store).record().beside().size());
    }

    @Test
    void withoutTakesAwayWhatAWriteLeftOutAndNothingElse() {
        byte[] heavy = new byte[RecordBound.ARRAY_LIMIT];
        CompanionRecord given = of(Map.of(0, SWORD, 5, heavy), List.of(new byte[] {7}, heavy));
        CompanionRecord.Written written = given.write(new MapRecordStore());
        assertEquals(of(Map.of(0, SWORD), List.of(new byte[] {7})), given.without(written.leftOut()));
        // A slot that holds other bytes now is not what was left out.
        CompanionRecord changed = of(Map.of(0, SWORD, 5, new byte[] {1}), List.of(new byte[] {7}));
        assertEquals(changed, changed.without(written.leftOut()));
    }

    @Test
    void withUnreadCarriesTheUnreadBytesOverAndChangesNothingElse() {
        CompanionRecord.Unread kept = new CompanionRecord.Unread(4, NEWER);
        CompanionRecord given = sample(List.of()).withUnread(List.of(kept));
        assertEquals(List.of(kept), given.unread());
        assertEquals(sample(List.of(kept)), given);
    }

    @Test
    void aRecordReadInOverTheBoundByItsUnreadBytesIsWrittenBackWhole() {
        MapRecordStore store = new MapRecordStore();
        CompanionRecord.Unread big = new CompanionRecord.Unread(3, new byte[900_000]);
        sample(List.of(big)).write(store);
        CompanionRecord read = CompanionRecord.read(store).record();
        CompanionRecord.Written written = of(Map.of(0, new byte[300_000]), List.of()).withUnread(read.unread())
                .replace(store);
        assertEquals(List.of(), written.leftOut());
        assertEquals(List.of(big), CompanionRecord.read(store).record().unread());
        // 900,000 + 300,000 item bytes, 512, and two rows of 96: 1,200,704.
        assertEquals(152_128, written.stillOver());
    }

    @Test
    void aWriteThatIsWholeHoldsEveryItemWhateverItsSize() {
        java.util.Random random = new java.util.Random(434);
        for (int round = 0; round < 40; round++) {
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
            CompanionRecord given = of(slots, beside);
            MapRecordStore store = new MapRecordStore();
            CompanionRecord.Written written = given.write(store);
            assertEquals(List.of(), written.leftOut(), "round " + round);
            assertEquals(given, CompanionRecord.read(store).record(), "round " + round);
            assertEquals(Math.max(0L, given.counted(0) - RecordBound.BYTES), written.stillOver(), "round " + round);
        }
    }
}
