package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.LongSummaryStatistics;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Expectations: issue 478. A look at a pack that nobody changed copies no item bytes, whatever the pack weighs. What
 * may not happen at any idle look (a record made, an item encoded, a whole record compared, bytes copied) is counted
 * over all of them; what one look allocates has a budget of its own. The looks run through the core's own classes, put
 * together as the platform's {@code PackDraft} and live record do; what the platform itself allocates as it reads its
 * inventory is not in these numbers. The budget finds a full copy of the item bytes and an array that was replaced;
 * a partial copy that stays under {@link #ALLOWED_A_LOOK} it does not find.
 */
class IdleLookCostTest {
    /** Kept, since looking it up allocates too. */
    private static final ThreadMXBean METER = ManagementFactory.getThreadMXBean();
    private static final int LOOKS = 200;
    private static final int WARMING_LOOKS = 200;
    private static final int FILLED_SLOTS = 36;
    private static final int ORDINARY_ITEM_BYTES = 200;
    /** 36 of these and their framing are just under {@link RecordBound#BYTES}. */
    private static final int HEAVY_ITEM_BYTES = 29_000;
    /**
     * Safe on both sides. An idle look was measured at about 3,600 bytes for an ordinary pack and for a heavy one, and
     * at 4,400 with pieces no record can hold: maps and lists, no item bytes. One copy of the item bytes would add 7,200
     * for the ordinary pack, and 1,044,000 for the heavy one. The smallest of {@link #LOOKS} looks is held against
     * this, so that what a JVM or a busy machine adds to some looks does not count. It speaks for that look alone: what
     * the others may not do is counted.
     */
    private static final long ALLOWED_A_LOOK = 7_000;

    /** A stack that can change in place. A copy of it shares its data, so that only the core's own copies count. */
    private static final class Stack {
        final byte[] data;
        final boolean encodable;
        int amount = 1;

        Stack(byte[] data, boolean encodable) {
            this.data = data;
            this.encodable = encodable;
        }

        Stack copy() {
            Stack copy = new Stack(data, encodable);
            copy.amount = amount;
            return copy;
        }

        boolean isSameAs(Stack other) {
            return amount == other.amount && Arrays.equals(data, other.data);
        }

        byte[] encoded() {
            if (!encodable) {
                throw new IllegalArgumentException("cannot be made into bytes");
            }
            byte[] bytes = data.clone();
            bytes[0] = (byte) amount;
            return bytes;
        }
    }

    /** A container that only counts what it takes. */
    private static final class CountingContainer implements RecordKeeper.Container {
        int writes;

        @Override
        public Reading read() {
            return Reading.missing();
        }

        @Override
        public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
            CompanionRecord.Written written = record.write(new MapRecordStore());
            return new RecordKeeper.Built(written, () -> writes++);
        }

        @Override
        public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
            throw new IllegalStateException("there is nothing here that cannot be read");
        }
    }

    /** What the pack holds at the start. */
    private enum Load { ORDINARY, NEAR_THE_BOUND, WITH_PIECES_NO_RECORD_CAN_HOLD }

    /** What happened so far that an idle look may not add to. */
    private record Work(int recordsMade, int itemsEncoded, int wholeRecordsCompared, int writes) {
        Work andOneChange() {
            return new Work(recordsMade + 1, itemsEncoded + 1, wholeRecordsCompared + 1, writes + 1);
        }
    }

    private final Map<Integer, Stack> pack = new TreeMap<>();
    private final CountingContainer container = new CountingContainer();
    private final RecordKeeper<Stack> keeper =
            new RecordKeeper<>(container, new BoundedLog(line -> { }, 10), Stack::isSameAs);
    private final ChangedSlots<Stack> changes =
            new ChangedSlots<>(Stack::copy, Stack::isSameAs, this::encodedAndCounted);
    private final SameRecordAgain<CompanionRecord> sameRecord = new SameRecordAgain<>();
    private int itemsEncoded;

    private byte[] encodedAndCounted(Stack stack) {
        itemsEncoded++;
        return stack.encoded();
    }

    private Work workSoFar() {
        return new Work(sameRecord.built(), itemsEncoded, keeper.fullLooks(), container.writes);
    }

    /** The keeper is open, and has looked once at the pack it was opened with: every look from here on is idle. */
    private void openWith(Load load) {
        fill(load == Load.NEAR_THE_BOUND ? HEAVY_ITEM_BYTES : ORDINARY_ITEM_BYTES);
        if (load == Load.WITH_PIECES_NO_RECORD_CAN_HOLD) {
            pack.put(0, new Stack(new byte[RecordBound.ARRAY_LIMIT], true));
            pack.put(1, new Stack(new byte[HEAVY_ITEM_BYTES], false));
        }
        keeper.read();
        keeper.openWithFirst(packNow());
        idleLook();
        assertEquals(load == Load.WITH_PIECES_NO_RECORD_CAN_HOLD ? 2 : 0, keeper.leftOut().size(), "not staged");
    }

    private void fill(int itemBytes) {
        for (int slot = 0; slot < FILLED_SLOTS; slot++) {
            byte[] data = new byte[itemBytes];
            Arrays.fill(data, (byte) slot);
            pack.put(slot, new Stack(data, true));
        }
    }

    /**
     * As {@code PackDraft.drawn} does it for the slots. The pieces beside the pack, which it compares and encodes the
     * same way with a {@link ChangedSlots} of their own, are left out here: this pack has none.
     */
    private RecordKeeper.Pack<Stack> packNow() {
        ChangedSlots.Result[] taken = new ChangedSlots.Result[1];
        CompanionRecord record = sameRecord.look(() -> {
            taken[0] = changes.update(pack);
            return new SameRecordAgain.Signs(taken[0].changed(), false, taken[0].failed(), List.of(), 20, 5.0,
                    OptionalDouble.empty(), OwnerPages.BLANK);
        }, signs -> new CompanionRecord(taken[0].slots(), List.of(), List.of(), signs.food(), signs.saturation(),
                signs.health()));
        List<Stack> withoutBytes = new ArrayList<>();
        taken[0].failed().forEach(slot -> withoutBytes.add(pack.get(slot).copy()));
        return new RecordKeeper.Pack<>(record, withoutBytes, place -> pack.get(place.slot()).copy(), true);
    }

    private RecordKeeper.Result look() {
        return keeper.compareAndWrite(packNow());
    }

    private void idleLook() {
        assertEquals(RecordKeeper.Result.UNCHANGED, look());
    }

    private static void repeat(int times, Runnable look) {
        for (int each = 0; each < times; each++) {
            look.run();
        }
    }

    /** What each of many looks allocates, measured by itself. */
    private static LongSummaryStatistics allocatedByLooks(Runnable look) {
        repeat(WARMING_LOOKS, look);
        LongSummaryStatistics allocated = new LongSummaryStatistics();
        for (int each = 0; each < LOOKS; each++) {
            long before = allocatedByThisThread();
            look.run();
            allocated.accept(allocatedByThisThread() - before);
        }
        return allocated;
    }

    /** A meter that is switched off answers -1 each time, and every look would then seem to allocate nothing. */
    private static long allocatedByThisThread() {
        com.sun.management.ThreadMXBean meter = (com.sun.management.ThreadMXBean) METER;
        assertTrue(meter.isThreadAllocatedMemoryEnabled(), "the meter is switched off");
        long allocated = meter.getCurrentThreadAllocatedBytes();
        assertTrue(allocated >= 0, "the meter gives no reading");
        return allocated;
    }

    private static void needsAJvmThatCountsWhatAThreadAllocates() {
        assumeTrue(METER instanceof com.sun.management.ThreadMXBean meter && meter.isThreadAllocatedMemorySupported());
    }

    /** Over all the looks, so that one that does the work now and then is seen too. */
    @ParameterizedTest
    @EnumSource
    void noIdleLookDoesAnyOfTheWorkOfAChange(Load load) {
        openWith(load);
        Work before = workSoFar();
        repeat(LOOKS, this::idleLook);
        assertEquals(before, workSoFar());
    }

    @ParameterizedTest
    @EnumSource
    void everyIdleLookIsGivenTheVeryBytesOfTheFirstAndNoCopy(Load load) {
        openWith(load);
        Map<Integer, byte[]> first = changes.update(pack).slots();
        repeat(LOOKS, () -> {
            Map<Integer, byte[]> now = changes.update(pack).slots();
            assertEquals(first.keySet(), now.keySet());
            // Not assertSame: it would print the arrays, one of them of 16 MiB.
            now.forEach((slot, bytes) ->
                    assertTrue(first.get(slot) == bytes, () -> "slot " + slot + " is given as a copy"));
        });
    }

    @ParameterizedTest
    @EnumSource
    void theCheapestIdleLookStaysWithinItsBudget(Load load) {
        needsAJvmThatCountsWhatAThreadAllocates();
        openWith(load);
        long allocated = allocatedByLooks(this::idleLook).getMin();
        assertTrue(allocated < ALLOWED_A_LOOK, allocated + " bytes allocated by the cheapest idle look");
    }

    /** Wherever a copy were made: a JVM adds nothing near a million bytes to a look by itself. */
    @Test
    void theDearestIdleLookNearTheBoundAllocatesLessThanItsItemBytes() {
        needsAJvmThatCountsWhatAThreadAllocates();
        openWith(Load.NEAR_THE_BOUND);
        long itemBytes = packNow().asRecord().size();
        long allocated = allocatedByLooks(this::idleLook).getMax();
        assertTrue(allocated < itemBytes, allocated + " bytes allocated by the dearest idle look");
    }

    @Test
    void thePackNearTheBoundIsNearIt() {
        openWith(Load.NEAR_THE_BOUND);
        long counted = packNow().asRecord().counted(0);
        assertTrue(counted > RecordBound.BYTES / 10 * 9 && counted <= RecordBound.BYTES, "it counts " + counted);
    }

    /** The control of the budget: a look that makes the record again copies the item bytes, and the meter sees it. */
    @Test
    void theMeterSeesTheItemBytesOfALookThatMakesTheRecordAgain() {
        needsAJvmThatCountsWhatAThreadAllocates();
        openWith(Load.NEAR_THE_BOUND);
        long itemBytes = packNow().asRecord().size();
        long allocated = allocatedByLooks(() -> {
            sameRecord.forget();
            idleLook();
        }).getMin();
        assertTrue(allocated >= itemBytes, allocated + " bytes allocated by a look that copies " + itemBytes);
    }

    /** The other side of the bargain, and the control of the counts: each of them sees the one change. */
    @Test
    void aStackThatChangesInPlaceAfterIdleLooksIsEncodedAndWrittenAtTheNextLook() {
        openWith(Load.NEAR_THE_BOUND);
        repeat(LOOKS, this::idleLook);
        Work before = workSoFar();
        pack.get(7).amount++;
        assertEquals(RecordKeeper.Result.WRITTEN, look());
        assertEquals(before.andOneChange(), workSoFar());
    }
}
