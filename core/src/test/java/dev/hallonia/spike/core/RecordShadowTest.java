package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 3 (the base: what a write is compared with) and step 3 of section 6
 * (a shadow that only writes). Each expected count and result is worked out from those rules.
 */
class RecordShadowTest {
    private static final byte[] SWORD = {1, 2, 3};
    private static final byte[] WORN_SWORD = {1, 2, 4};
    private static final byte[] BREAD = {5};

    /** One login's container: a store of maps, that can be made to throw. */
    private static final class Container implements RecordShadow.Target {
        final MapRecordStore store = new MapRecordStore();
        boolean there;
        int throwsLeft;
        int readThrowsLeft;
        int writes;

        @Override
        public Reading read() {
            if (readThrowsLeft > 0) {
                readThrowsLeft--;
                throw new IllegalStateException("cannot read");
            }
            return there ? CompanionRecord.read(store) : Reading.missing();
        }

        @Override
        public CompanionRecord.Written write(CompanionRecord record) {
            if (throwsLeft > 0) {
                throwsLeft--;
                throw new IllegalStateException("out of memory, say");
            }
            CompanionRecord.Written written = there ? record.replace(store) : record.write(store);
            there = true;
            writes++;
            return written;
        }

        CompanionRecord held() {
            return CompanionRecord.read(store).record();
        }
    }

    private final List<String> said = new ArrayList<>();
    private final long[] now = {0};
    private final LongSupplier clock = () -> now[0] += 5;
    private final Container container = new Container();

    private RecordShadow login(Container into) {
        return new RecordShadow(into, new BoundedLog(said::add, 10), clock);
    }

    private static CompanionRecord pack(Map<Integer, byte[]> slots) {
        return new CompanionRecord(slots, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
    }

    @Test
    void theFirstCallWritesWhenNothingIsThereAndTheSamePackThenWritesNothing() {
        RecordShadow shadow = login(container);
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(RecordShadow.Result.UNCHANGED, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(RecordShadow.Result.UNCHANGED, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(1, container.writes);
        assertEquals(pack(Map.of(0, SWORD)), container.held());
    }

    @Test
    void anEmptyPackIsWrittenToo() {
        assertEquals(RecordShadow.Result.WRITTEN, login(container).update(pack(Map.of()), List.of()));
        assertEquals(1, container.writes);
    }

    @Test
    void wearChangedInPlaceIsAChangeBecauseTheBaseIsBytes() {
        RecordShadow shadow = login(container);
        shadow.update(pack(Map.of(0, SWORD)), List.of());
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(pack(Map.of(0, WORN_SWORD)), List.of()));
        assertEquals(pack(Map.of(0, WORN_SWORD)), container.held());
    }

    @Test
    void foodHealthAndSaturationAreChangesToo() {
        RecordShadow shadow = login(container);
        shadow.update(pack(Map.of()), List.of());
        CompanionRecord hungry = new CompanionRecord(Map.of(), List.of(), List.of(), 17, 5.0, OptionalDouble.empty());
        CompanionRecord hurt = new CompanionRecord(Map.of(), List.of(), List.of(), 17, 5.0, OptionalDouble.of(9.5));
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(hungry, List.of()));
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(hurt, List.of()));
        assertEquals(RecordShadow.Result.UNCHANGED, shadow.update(hurt, List.of()));
        assertEquals(hurt, container.held());
    }

    @Test
    void aWriteThatThrowsIsLoggedOnceAndTriedAgainAtTheNextCallWithTheWholePack() {
        RecordShadow shadow = login(container);
        container.throwsLeft = 2;
        assertEquals(RecordShadow.Result.FAILED, shadow.update(pack(Map.of(0, SWORD, 1, BREAD)), List.of()));
        assertEquals(RecordShadow.Result.FAILED, shadow.update(pack(Map.of(0, SWORD, 1, BREAD)), List.of()));
        assertEquals(1, said.size());
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(pack(Map.of(0, SWORD, 1, BREAD)), List.of()));
        assertEquals(pack(Map.of(0, SWORD, 1, BREAD)), container.held());
        assertEquals(1, said.size());
    }

    @Test
    void aWriteThatThrowsAgainAfterAGoodOneIsSaidAgain() {
        RecordShadow shadow = login(container);
        shadow.update(pack(Map.of(0, SWORD)), List.of());
        container.throwsLeft = 1;
        shadow.update(pack(Map.of(0, WORN_SWORD)), List.of());
        shadow.update(pack(Map.of(0, WORN_SWORD)), List.of());
        container.throwsLeft = 1;
        shadow.update(pack(Map.of(0, SWORD)), List.of());
        assertEquals(2, said.size());
    }

    @Test
    void theBaseDoesNotMoveOnWithoutAWrite() {
        RecordShadow shadow = login(container);
        shadow.update(pack(Map.of(0, SWORD)), List.of());
        container.throwsLeft = 1;
        assertEquals(RecordShadow.Result.FAILED, shadow.update(pack(Map.of(0, BREAD)), List.of()));
        // Back to the pack the container holds: that is the base, so nothing is due. Had the base moved on to the
        // pack that failed, this would be a write.
        assertEquals(RecordShadow.Result.UNCHANGED, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(1, container.writes);
        assertEquals(pack(Map.of(0, SWORD)), container.held());
    }

    @Test
    void aNewLoginTakesWhatItsContainerHoldsAsItsBase() {
        login(container).update(pack(Map.of(0, SWORD)), List.of());
        RecordShadow second = login(container);
        assertEquals(RecordShadow.Result.UNCHANGED, second.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(1, container.writes);
        assertEquals(RecordShadow.Result.WRITTEN, second.update(pack(Map.of(0, SWORD, 1, BREAD)), List.of()));
        assertEquals(2, container.writes);
    }

    @Test
    void aContainerThatCannotBeReadIsLeftAsItIsAndOnceSaid() {
        container.store.putInteger("format", 99);
        container.there = true;
        RecordShadow shadow = login(container);
        assertEquals(RecordShadow.Result.SHUT, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(RecordShadow.Result.SHUT, shadow.update(pack(Map.of(0, BREAD)), List.of()));
        assertTrue(shadow.isShut());
        assertEquals(0, container.writes);
        assertEquals(99, container.store.integer("format"));
        assertEquals(1, said.size());
    }

    @Test
    void aReadThatThrowsIsTriedAgainAtTheNextCall() {
        container.readThrowsLeft = 1;
        RecordShadow shadow = login(container);
        assertEquals(RecordShadow.Result.FAILED, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertFalse(shadow.isShut());
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(1, said.size());
    }

    @Test
    void unreadBytesOfTheContainerAreWrittenBackAsTheyWere() {
        CompanionRecord.Unread unread = new CompanionRecord.Unread(2, new byte[900_000]);
        new CompanionRecord(Map.of(0, SWORD), List.of(), List.of(unread), 20, 5.0, OptionalDouble.empty())
                .write(container.store);
        container.there = true;
        RecordShadow shadow = login(container);
        assertEquals(RecordShadow.Result.UNCHANGED, shadow.update(pack(Map.of(0, SWORD)), List.of()));
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(pack(Map.of(0, SWORD, 1, BREAD)), List.of()));
        assertEquals(List.of(unread), container.held().unread());
        assertEquals(2, container.held().slots().size());
    }

    @Test
    void aRecordReadInOverTheBoundIsWrittenWholeAndSaidOnce() {
        CompanionRecord.Unread unread = new CompanionRecord.Unread(2, new byte[1_100_000]);
        new CompanionRecord(Map.of(), List.of(), List.of(unread), 20, 5.0, OptionalDouble.empty())
                .write(container.store);
        container.there = true;
        RecordShadow shadow = login(container);
        shadow.update(pack(Map.of(0, SWORD)), List.of());
        shadow.update(pack(Map.of(0, WORN_SWORD)), List.of());
        assertEquals(2, container.writes);
        assertEquals(List.of(unread), container.held().unread());
        assertEquals(1, said.stream().filter(line -> line.contains("over the bound")).count());
    }

    @Test
    void anItemTooBigForOneArrayIsLeftOutSaidOnceAndCausesNoWriteUntilThePackChanges() {
        RecordShadow shadow = login(container);
        byte[] heavy = new byte[RecordBound.ARRAY_LIMIT];
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(pack(Map.of(0, SWORD, 3, heavy)), List.of()));
        assertEquals(RecordShadow.Result.UNCHANGED, shadow.update(pack(Map.of(0, SWORD, 3, heavy)), List.of()));
        assertEquals(RecordShadow.Result.UNCHANGED, shadow.update(pack(Map.of(0, SWORD, 3, heavy)), List.of()));
        assertEquals(1, container.writes);
        assertEquals(1, said.size());
        assertEquals(pack(Map.of(0, SWORD)), container.held());
        assertEquals(RecordShadow.Result.WRITTEN, shadow.update(pack(Map.of(0, SWORD, 1, BREAD, 3, heavy)), List.of()));
        assertEquals(pack(Map.of(0, SWORD, 1, BREAD)), container.held());
    }

    @Test
    void aPieceWithoutBytesIsSaidOnceForAsLongAsItStaysSoAndAgainAfterItWasWhole() {
        RecordShadow shadow = login(container);
        shadow.update(pack(Map.of(0, SWORD)), List.of("slot 3"));
        shadow.update(pack(Map.of(0, SWORD)), List.of("slot 3"));
        shadow.update(pack(Map.of(0, SWORD)), List.of("slot 3", "beside 0"));
        assertEquals(2, said.size());
        shadow.update(pack(Map.of(0, SWORD)), List.of());
        shadow.update(pack(Map.of(0, SWORD)), List.of("slot 3"));
        assertEquals(3, said.size());
        assertEquals(1, container.writes);
    }

    @Test
    void theCostIsCountedFromTheWritesTheCheckedCallsAndTheClock() {
        RecordShadow shadow = login(container);
        CompanionRecord first = pack(Map.of(0, SWORD));
        shadow.update(first, List.of());
        shadow.update(first, List.of());
        shadow.update(pack(Map.of(0, SWORD, 1, BREAD)), List.of());
        container.throwsLeft = 1;
        shadow.update(pack(Map.of(0, BREAD)), List.of());
        // Three calls reached the comparison before the failing one, which also did: four. Two writes took the clock's
        // 5 nanoseconds each; one write threw.
        RecordShadow.Cost cost = shadow.cost();
        assertEquals(4, cost.checks());
        assertEquals(2, cost.writes());
        assertEquals(1, cost.failures());
        assertEquals(first.counted(0) + pack(Map.of(0, SWORD, 1, BREAD)).counted(0), cost.bytes());
        assertEquals(10, cost.nanos());
        assertEquals(5, cost.slowest());
    }
}
