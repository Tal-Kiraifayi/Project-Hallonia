package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Expectations: issue 478. A look at a pack that nobody changed copies no item bytes, whatever the pack weighs. The
 * looks run through the core's own classes, put together as the platform's {@code PackDraft} and live record do; what
 * the platform itself allocates as it reads its inventory is not in these numbers.
 */
class IdleLookCostTest {
    private static final int LOOKS = 200;
    private static final int WARMING_LOOKS = 200;
    private static final int FILLED_SLOTS = 36;
    private static final int ORDINARY_ITEM_BYTES = 200;
    /** 36 of these and their framing are just under {@link RecordBound#BYTES}. */
    private static final int HEAVY_ITEM_BYTES = 29_000;
    /** Under the bytes of the whole ordinary pack, and of one heavy item: no copy of either goes unseen. */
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

    private final Map<Integer, Stack> pack = new TreeMap<>();
    private final CountingContainer container = new CountingContainer();
    private final RecordKeeper<Stack> keeper =
            new RecordKeeper<>(container, new BoundedLog(line -> { }, 10), Stack::isSameAs);
    private final ChangedSlots<Stack> changes =
            new ChangedSlots<>(Stack::copy, Stack::isSameAs, Stack::encoded);
    private final SameRecordAgain<CompanionRecord> sameRecord = new SameRecordAgain<>();

    @BeforeEach
    void theJvmCountsWhatAThreadAllocates() {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean meter
                && meter.isThreadAllocatedMemorySupported());
    }

    private void fill(int itemBytes) {
        for (int slot = 0; slot < FILLED_SLOTS; slot++) {
            byte[] data = new byte[itemBytes];
            Arrays.fill(data, (byte) slot);
            pack.put(slot, new Stack(data, true));
        }
    }

    private void open() {
        keeper.read();
        keeper.openWithFirst(packNow());
    }

    /** As {@code PackDraft.drawn} does it. */
    private RecordKeeper.Pack<Stack> packNow() {
        ChangedSlots.Result[] taken = new ChangedSlots.Result[1];
        CompanionRecord record = sameRecord.look(() -> {
            taken[0] = changes.update(pack);
            return new SameRecordAgain.Signs(taken[0].changed(), false, taken[0].failed(), List.of(), 20, 5.0,
                    OptionalDouble.empty());
        }, signs -> new CompanionRecord(taken[0].slots(), List.of(), List.of(), signs.food(), signs.saturation(),
                signs.health()));
        List<Stack> withoutBytes = new ArrayList<>();
        taken[0].failed().forEach(slot -> withoutBytes.add(pack.get(slot).copy()));
        return new RecordKeeper.Pack<>(record, withoutBytes, place -> pack.get(place.slot()).copy(), true);
    }

    private RecordKeeper.Result look() {
        return keeper.compareAndWrite(packNow());
    }

    private static long allocatedALook(Runnable look) {
        for (int warming = 0; warming < WARMING_LOOKS; warming++) {
            look.run();
        }
        long before = allocatedByThisThread();
        for (int each = 0; each < LOOKS; each++) {
            look.run();
        }
        return (allocatedByThisThread() - before) / LOOKS;
    }

    private static long allocatedByThisThread() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
    }

    private void anIdleLookCopiesNoItemBytes() {
        int written = container.writes;
        long allocated = allocatedALook(() -> assertEquals(RecordKeeper.Result.UNCHANGED, look()));
        assertTrue(allocated < ALLOWED_A_LOOK, allocated + " bytes allocated by one idle look");
        assertEquals(written, container.writes, "an idle look writes nothing");
    }

    @Test
    void anIdleLookAtAnOrdinaryPackCopiesNoItemBytes() {
        fill(ORDINARY_ITEM_BYTES);
        open();
        anIdleLookCopiesNoItemBytes();
    }

    @Test
    void anIdleLookAtAPackNearTheBoundCopiesNoItemBytes() {
        fill(HEAVY_ITEM_BYTES);
        open();
        long counted = packNow().asRecord().counted(0);
        assertTrue(counted > RecordBound.BYTES / 10 * 9 && counted <= RecordBound.BYTES, "not staged: " + counted);
        anIdleLookCopiesNoItemBytes();
    }

    /** What no record can hold is named at every look, and still not copied. */
    @Test
    void anIdleLookAtPiecesNoRecordCanHoldCopiesNoItemBytes() {
        fill(ORDINARY_ITEM_BYTES);
        pack.put(0, new Stack(new byte[RecordBound.ARRAY_LIMIT], true));
        pack.put(1, new Stack(new byte[HEAVY_ITEM_BYTES], false));
        open();
        assertEquals(2, keeper.leftOut().size(), "not staged");
        anIdleLookCopiesNoItemBytes();
        assertEquals(2, keeper.leftOut().size());
    }

    /** The control: the meter sees a look that makes the record again, as every look did before issue 478's mend. */
    @Test
    void aLookThatMakesTheRecordAgainIsSeenByTheMeter() {
        fill(HEAVY_ITEM_BYTES);
        open();
        long allocated = allocatedALook(() -> {
            sameRecord.forget();
            look();
        });
        assertTrue(allocated > RecordBound.BYTES, allocated + " bytes allocated by a look that copies the record");
    }

    /** The other side of the bargain: after many idle looks, a stack that changed in place is written at the next. */
    @Test
    void aStackThatChangesInPlaceAfterIdleLooksIsWrittenAtTheNextLook() {
        fill(HEAVY_ITEM_BYTES);
        open();
        anIdleLookCopiesNoItemBytes();
        int written = container.writes;
        pack.get(7).amount++;
        assertEquals(RecordKeeper.Result.WRITTEN, look());
        assertEquals(written + 1, container.writes);
    }
}
