package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Expectations: the design's backlog (kept in the order set aside, at most 8, the oldest ready one first). */
class BacklogTest {
    private final Backlog<String> backlog = new Backlog<>();

    @Test
    void jobsWaitInTheOrderTheyWereSetAside() {
        backlog.add("wood");
        backlog.add("crops");
        backlog.add("charcoal");
        assertEquals(List.of("wood", "crops", "charcoal"), backlog.waiting());
    }

    @Test
    void eightMayWait() {
        for (int job = 1; job <= 8; job++) {
            assertTrue(backlog.add("job " + job));
        }
        assertEquals(8, backlog.size());
    }

    @Test
    void aNinthIsRefusedAndNothingChanges() {
        for (int job = 1; job <= 8; job++) {
            backlog.add("job " + job);
        }
        assertFalse(backlog.hasRoomFor(1));
        assertFalse(backlog.add("job 9"));
        assertEquals(8, backlog.size());
        assertEquals("job 8", backlog.waiting().getLast());
    }

    @Test
    void roomIsCountedForSeveralJobsAtOnce() {
        for (int job = 1; job <= 7; job++) {
            backlog.add("job " + job);
        }
        assertTrue(backlog.hasRoomFor(1));
        assertFalse(backlog.hasRoomFor(2));
    }

    @Test
    void theOldestJobIsTakenFirst() {
        backlog.add("wood");
        backlog.add("crops");
        assertEquals(Optional.of("wood"), backlog.takeOldest(job -> true));
        assertEquals(List.of("crops"), backlog.waiting());
    }

    @Test
    void aJobThatIsNotReadyIsPassedOverAndKeepsItsPlace() {
        backlog.add("far wood");
        backlog.add("near crops");
        backlog.add("near charcoal");
        assertEquals(Optional.of("near crops"), backlog.takeOldest(job -> job.startsWith("near")));
        assertEquals(List.of("far wood", "near charcoal"), backlog.waiting());
    }

    /** After a death the job in hand goes on first, and a death turns no job away (the Book of Life's design, section 4). */
    @Test
    void aJobPutFirstIsTakenBeforeTheOlderOnesAlsoWithAFullBacklog() {
        for (int job = 1; job <= 8; job++) {
            backlog.add("job " + job);
        }
        backlog.putFirst("in hand");
        assertEquals(9, backlog.size());
        assertFalse(backlog.hasRoomFor(1));
        assertEquals(Optional.of("in hand"), backlog.takeOldest(job -> true));
        assertEquals("job 1", backlog.waiting().getFirst());
    }

    @Test
    void withNoJobReadyNothingIsTaken() {
        backlog.add("far wood");
        assertEquals(Optional.empty(), backlog.takeOldest(job -> false));
        assertEquals(List.of("far wood"), backlog.waiting());
    }

    @Test
    void anEmptyBacklogGivesNothing() {
        assertTrue(backlog.isEmpty());
        assertEquals(Optional.empty(), backlog.takeOldest(job -> true));
    }

    @Test
    void clearingForgetsEveryJobAndSaysWhichOldestFirst() {
        backlog.add("wood");
        backlog.add("crops");
        assertEquals(List.of("wood", "crops"), backlog.clear());
        assertTrue(backlog.isEmpty());
    }

    @Test
    void theListHandedOutIsACopy() {
        backlog.add("wood");
        List<String> seen = backlog.waiting();
        backlog.add("crops");
        assertEquals(List.of("wood"), seen);
    }
}
