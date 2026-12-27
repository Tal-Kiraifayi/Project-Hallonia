package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The marks on beds, over beds of the test's own. The expected values are the rule of {@link BedMarks}: a mark is given
 * back while its chunk is loaded, only the mark's own bed is freed, no chunk is loaded for it, and what a hard stop
 * left in a chunk's record is undone as the chunk loads.
 */
class BedMarksTest {
    private static final String WORLD = "world";
    private static final int EAST = 1;
    private static final int WEST = -1;
    /** In chunk (0, 0). */
    private static final Cell BED_A = new Cell(3, 64, 5);
    /** In chunk (2, -1). */
    private static final Cell BED_B = new Cell(40, 64, -7);

    private final FakeBeds beds = new FakeBeds();
    private final BedMarks marks = new BedMarks(beds, () -> 0);
    private final BedMark markA = new BedMark(WORLD, BED_A, EAST, 0);
    private final BedMark markB = new BedMark(WORLD, BED_B, EAST, 0);

    BedMarksTest() {
        beds.put(BED_A, EAST);
        beds.put(BED_B, EAST);
    }

    @Test
    void aBedIsRecordedBeforeItIsMarked() {
        marks.take(markA);
        assertEquals(List.of("recorded 3", "taken 3"), beds.done);
        assertTrue(marks.stands(markA));
    }

    @Test
    void aBedGivenBackIsFreeAndOutOfTheRecord() {
        marks.take(markA);
        marks.giveBack(markA);
        assertFalse(beds.taken.contains(BED_A));
        assertEquals(List.of(), beds.recorded);
        assertFalse(marks.stands(markA));
    }

    @Test
    void aBedIsGivenBackAsItsChunkUnloads() {
        marks.take(markA);
        marks.unloading(WORLD, 0, 0);
        assertFalse(beds.taken.contains(BED_A));
        assertEquals(List.of(), beds.recorded);
    }

    @Test
    void anotherChunkOrWorldUnloadingLeavesTheMark() {
        marks.take(markA);
        marks.unloading(WORLD, 0, 1);
        marks.unloading(WORLD, 1, 0);
        marks.unloading("another world", 0, 0);
        assertTrue(marks.stands(markA));
    }

    @Test
    void gettingUpAfterTheUnloadTouchesNothing() {
        marks.take(markA);
        marks.unloading(WORLD, 0, 0);
        beds.unload(BED_A);
        beds.done.clear();
        marks.giveBack(markA);
        marks.giveAllBack();
        assertEquals(List.of(), beds.done);
    }

    @Test
    void bedAThenBedBThenBedAAgain() {
        marks.take(markA);
        marks.unloading(WORLD, 0, 0);
        beds.unload(BED_A);
        marks.take(markB);
        assertTrue(marks.stands(markB));
        beds.load(BED_A);
        assertFalse(beds.taken.contains(BED_A));
        marks.giveBack(markB);
        BedMark againA = new BedMark(WORLD, BED_A, EAST, 0);
        marks.take(againA);
        assertTrue(marks.stands(againA));
        assertFalse(beds.taken.contains(BED_B));
    }

    @Test
    void aMarkGivenBackDoesNotFreeTheSameBedMarkedAgainByAnother() {
        marks.take(markA);
        marks.unloading(WORLD, 0, 0);
        BedMark others = new BedMark(WORLD, BED_A, EAST, 0);
        marks.take(others);
        assertFalse(marks.stands(markA));
        marks.giveBack(markA);
        assertTrue(marks.stands(others));
    }

    @Test
    void aBedThatPointsAnotherWayIsAnotherBedAndIsLeft() {
        marks.take(markA);
        beds.put(BED_A, WEST);
        beds.taken.add(BED_A);
        assertFalse(marks.stands(markA));
        marks.giveBack(markA);
        assertTrue(beds.taken.contains(BED_A));
        assertEquals(List.of(), beds.recorded);
    }

    @Test
    void aBrokenBedIsNotWritten() {
        marks.take(markA);
        beds.remove(BED_A);
        beds.done.clear();
        assertFalse(marks.stands(markA));
        marks.giveBack(markA);
        assertEquals(List.of("forgotten 3"), beds.done);
    }

    @Test
    void aChunkNotLoadedIsNeverAskedForAndItsRecordIsUndoneAsItLoads() {
        marks.take(markA);
        beds.unload(BED_A);
        assertFalse(marks.stands(markA));
        marks.giveBack(markA);
        assertTrue(beds.taken.contains(BED_A));
        beds.load(BED_A);
        marks.loaded(List.copyOf(beds.recorded));
        assertFalse(beds.taken.contains(BED_A));
        assertEquals(List.of(), beds.recorded);
    }

    @Test
    void whatAHardStopLeftIsUndoneByTheNextRun() {
        marks.take(markA);
        BedMarks nextRun = new BedMarks(beds, () -> 0);
        nextRun.loaded(List.copyOf(beds.recorded));
        assertFalse(beds.taken.contains(BED_A));
        assertEquals(List.of(), beds.recorded);
    }

    @Test
    void aRecordedMarkThatIsHeldStaysAsItsChunkIsReadAgain() {
        marks.take(markA);
        marks.loaded(List.copyOf(beds.recorded));
        assertTrue(marks.stands(markA));
        assertEquals(List.of(markA), beds.recorded);
    }

    @Test
    void theStopGivesEveryBedBackAlsoWhenOneThrows() {
        marks.take(markA);
        marks.take(markB);
        beds.throwsOnFreeing = BED_A;
        assertThrows(IllegalStateException.class, marks::giveAllBack);
        assertFalse(beds.taken.contains(BED_B));
        beds.throwsOnFreeing = null;
        marks.giveAllBack();
        assertFalse(beds.taken.contains(BED_A));
    }

    @Test
    void aThrowInTakingIsGivenBackToo() {
        beds.throwsOnTaking = true;
        assertThrows(IllegalStateException.class, () -> marks.take(markA));
        marks.giveBack(markA);
        assertFalse(beds.taken.contains(BED_A));
        assertEquals(List.of(), beds.recorded);
    }

    @Test
    void aThrowAsTheChunkUnloadsLeavesTheRecordForItsNextLoad() {
        marks.take(markA);
        beds.throwsOnFreeing = BED_A;
        assertThrows(IllegalStateException.class, () -> marks.unloading(WORLD, 0, 0));
        beds.throwsOnFreeing = null;
        assertFalse(marks.stands(markA));
        marks.loaded(List.copyOf(beds.recorded));
        assertFalse(beds.taken.contains(BED_A));
    }

    /** The bed was broken and put back the same way round while nobody looked, and a player sleeps in it. */
    @Test
    void aBedAPlayerSleepsInIsLeftByTheNextRunAndItsRecordGoes() {
        marks.take(markA);
        beds.sleptIn.add(BED_A);
        beds.done.clear();
        new BedMarks(beds, () -> 0).loaded(List.copyOf(beds.recorded));
        assertTrue(beds.taken.contains(BED_A));
        assertEquals(List.of("forgotten 3"), beds.done);
    }

    @Test
    void aBedAPlayerSleepsInIsLeftAsTheCompanionGetsUp() {
        marks.take(markA);
        beds.sleptIn.add(BED_A);
        beds.done.clear();
        assertFalse(marks.stands(markA));
        marks.giveBack(markA);
        assertTrue(beds.taken.contains(BED_A));
        assertEquals(List.of("forgotten 3"), beds.done);
    }

    @Test
    void aBedAPlayerSleepsInIsLeftAsItsChunkUnloadsAndAtTheStop() {
        marks.take(markA);
        marks.take(markB);
        beds.sleptIn.addAll(List.of(BED_A, BED_B));
        marks.unloading(WORLD, 0, 0);
        marks.giveAllBack();
        assertEquals(Set.of(BED_A, BED_B), beds.taken);
        assertEquals(List.of(), beds.recorded);
    }

    @Test
    void aBedReplacedAndTakenByAnotherCompanionIsTheirs() {
        marks.take(markA);
        beds.taken.remove(BED_A);
        BedMark others = new BedMark(WORLD, BED_A, EAST, 0);
        marks.take(others);
        assertFalse(marks.stands(markA));
        marks.giveBack(markA);
        assertTrue(marks.stands(others));
        assertEquals(List.of(others), beds.recorded);
    }

    @Test
    void marksAreReadBackFromTheirNumbers() {
        BedMark besideA = new BedMark(WORLD, new Cell(9, 70, 15), 0, -1);
        int[] numbers = BedMark.toNumbers(List.of(markA, besideA));
        assertArrayEquals(new int[] {3, 64, 5, 1, 0, 9, 70, 15, 0, -1}, numbers);
        assertEquals(List.of(markA, besideA), readInChunk(0, 0, numbers));
    }

    @Test
    void numbersThatAreNoWholeMarkAreNone() {
        assertEquals(List.of(), readInChunk(0, 0, 3, 64, 5, 1));
        assertEquals(List.of(markA), readInChunk(0, 0, 3, 64, 5, 1, 0, 9));
    }

    /** A chunk copied from bed B's to bed A's place brings bed B's record; bed B is there, and marked. */
    @Test
    void aRecordFromAnotherChunkIsNoMarkAndItsBedIsNotAskedFor() {
        beds.taken.add(BED_B);
        beds.unload(BED_B);
        marks.loaded(readInChunk(0, 0, BedMark.toNumbers(List.of(markB))));
        assertEquals(List.of(), beds.done);
        assertTrue(beds.taken.contains(BED_B));
        assertEquals(List.of(markB), readInChunk(2, -1, BedMark.toNumbers(List.of(markB))));
    }

    @Test
    void aRecordBelowOrAboveTheWorldIsNoMark() {
        assertEquals(List.of(), readInChunk(0, 0, 3, -65, 5, 1, 0));
        assertEquals(List.of(), readInChunk(0, 0, 3, 320, 5, 1, 0));
        assertEquals(2, readInChunk(0, 0, 3, -64, 5, 1, 0, 3, 319, 5, 1, 0).size());
    }

    /** In a world from -64 up to below 320, as the overworld is. */
    private static List<BedMark> readInChunk(int chunkX, int chunkZ, int... numbers) {
        return BedMark.fromNumbers(WORLD, chunkX, chunkZ, -64, 320, numbers);
    }

    @Test
    void theChunkOfABedWestAndNorthOfTheMiddleIsBelowZero() {
        BedMark mark = new BedMark(WORLD, new Cell(-1, 64, -17), EAST, 0);
        assertEquals(-1, mark.chunkX());
        assertEquals(-2, mark.chunkZ());
    }

    /** Beds by their head's cell. What is asked of a chunk that is not loaded throws: a server would load it. */
    private static final class FakeBeds implements MarkedBeds {
        final List<String> done = new ArrayList<>();
        final Set<Cell> taken = new HashSet<>();
        /** The beds a player sleeps in. */
        final Set<Cell> sleptIn = new HashSet<>();
        final List<BedMark> recorded = new ArrayList<>();
        Cell throwsOnFreeing;
        boolean throwsOnTaking;
        private final Map<Cell, Integer> facings = new HashMap<>();
        private final Set<Cell> away = new HashSet<>();

        void put(Cell head, int facingX) {
            facings.put(head, facingX);
        }

        void remove(Cell head) {
            facings.remove(head);
            taken.remove(head);
        }

        void unload(Cell head) {
            away.add(head);
        }

        void load(Cell head) {
            away.remove(head);
        }

        @Override
        public boolean isLoaded(BedMark mark) {
            return !away.contains(mark.head());
        }

        @Override
        public boolean isTaken(BedMark mark) {
            needsLoaded(mark);
            Integer facing = facings.get(mark.head());
            return facing != null && facing == mark.facingX() && taken.contains(mark.head());
        }

        @Override
        public boolean isSleptIn(BedMark mark) {
            needsLoaded(mark);
            return sleptIn.contains(mark.head());
        }

        @Override
        public void setTaken(BedMark mark, boolean nowTaken) {
            needsLoaded(mark);
            if (nowTaken) {
                taken.add(mark.head());
                done.add("taken " + mark.head().x());
                if (throwsOnTaking) {
                    throw new IllegalStateException("staged: the bed was marked, then a throw");
                }
                return;
            }
            if (mark.head().equals(throwsOnFreeing)) {
                throw new IllegalStateException("staged: the bed cannot be written");
            }
            taken.remove(mark.head());
            done.add("freed " + mark.head().x());
        }

        @Override
        public void record(BedMark mark) {
            needsLoaded(mark);
            recorded.add(mark);
            done.add("recorded " + mark.head().x());
        }

        @Override
        public void forget(BedMark mark) {
            needsLoaded(mark);
            recorded.remove(mark);
            done.add("forgotten " + mark.head().x());
        }

        private void needsLoaded(BedMark mark) {
            if (!isLoaded(mark)) {
                throw new IllegalStateException("asked of a chunk that is not loaded: " + mark);
            }
        }
    }
}
