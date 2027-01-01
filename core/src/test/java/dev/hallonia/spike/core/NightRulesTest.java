package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * The owner's ruling of 2026-12-26 on where a companion goes at night: a free bed within 30 blocks of the owner's bed,
 * no monster near by the repository's one distance, and else a post to guard from, one for each. Expected values come
 * from the ruling and from the rule of each class, not from running the code.
 */
class NightRulesTest {
    private static final Cell OWNER = new Cell(0, 64, 0);

    @Test
    void aBedThirtyBlocksAwayIsInReachAndThirtyOneIsNot() {
        assertTrue(BedReach.isWithin(OWNER, new Cell(30, 64, 0)));
        assertTrue(BedReach.isWithin(OWNER, new Cell(0, 64, -30)));
        assertFalse(BedReach.isWithin(OWNER, new Cell(31, 64, 0)));
    }

    @Test
    void theThirtyBlocksAreMeasuredInAStraightLineNotAsASquare() {
        assertFalse(BedReach.isWithin(OWNER, new Cell(22, 64, 22)));
        assertTrue(BedReach.isWithin(OWNER, new Cell(21, 64, 21)));
    }

    @Test
    void aBedTwoUpOrDownIsInReachAndThreeIsNot() {
        assertTrue(BedReach.isWithin(OWNER, new Cell(5, 66, 0)));
        assertTrue(BedReach.isWithin(OWNER, new Cell(5, 62, 0)));
        assertFalse(BedReach.isWithin(OWNER, new Cell(5, 67, 0)));
    }

    @Test
    void aMonsterTenBlocksToTheSideKeepsItOutOfBedAndOneFartherDoesNot() {
        assertTrue(MonsterClearance.keepsOutOfBed(10.0, 0.0, 10.0));
        assertTrue(MonsterClearance.keepsOutOfBed(-10.0, 0.0, -10.0));
        assertFalse(MonsterClearance.keepsOutOfBed(10.1, 0.0, 0.0));
        assertFalse(MonsterClearance.keepsOutOfBed(0.0, 0.0, -10.1));
    }

    @Test
    void aMonsterFiveUpOrDownKeepsItOutOfBedAndOneFartherDoesNot() {
        assertTrue(MonsterClearance.keepsOutOfBed(0.0, 5.0, 0.0));
        assertTrue(MonsterClearance.keepsOutOfBed(10.0, -5.0, 10.0));
        assertFalse(MonsterClearance.keepsOutOfBed(0.0, 5.1, 0.0));
        assertFalse(MonsterClearance.keepsOutOfBed(0.0, -5.1, 0.0));
    }

    @Test
    void postsAreTwoBlocksFromTheBedAndNeverBesideIt() {
        // A bed with its head at (0, 64, 0), pointing east: its two blocks are x -1 and 0, at z 0.
        List<Cell> around = GuardPosts.cellsAround(OWNER, 1, 0);
        assertFalse(around.isEmpty());
        for (Cell cell : around) {
            int out = Math.max(Math.max(-1 - cell.x(), cell.x() - 0), Math.abs(cell.z()));
            assertEquals(2, out, cell.toString());
            assertTrue(Math.abs(cell.y() - 64) <= 1);
        }
        assertFalse(around.contains(new Cell(1, 64, 0)), "the cell at the head end is beside the bed");
        assertFalse(around.contains(new Cell(0, 64, 1)), "the cell at the side is beside the bed");
        assertTrue(around.contains(new Cell(2, 64, 0)));
        assertTrue(around.contains(new Cell(-3, 64, 1)));
    }

    @Test
    void thereAreEighteenColumnsRoundABedAndThreeHeightsEach() {
        // 6 by 5 columns in all, less the 4 by 3 of the bed and the ring beside it.
        assertEquals(18 * 3, GuardPosts.cellsAround(OWNER, 1, 0).size());
        assertEquals(18 * 3, GuardPosts.cellsAround(OWNER, 0, -1).size());
    }

    @Test
    void onePostHasOneGuardAndALeaverGivesItUp() {
        GuardPosts posts = new GuardPosts();
        Object first = new Object();
        Object second = new Object();
        Cell post = new Cell(2, 64, 0);
        assertTrue(posts.claim("w", post, first));
        assertFalse(posts.claim("w", post, second));
        assertTrue(posts.isHeldByAnother("w", post, second));
        assertFalse(posts.isHeldByAnother("w", post, first));
        assertTrue(posts.claim("w", post, first), "the holder may claim its own again");
        posts.release(first);
        assertTrue(posts.claim("w", post, second));
        assertEquals(1, posts.count());
    }

    @Test
    void aGuardWhoMovesGivesUpItsFirstPost() {
        GuardPosts posts = new GuardPosts();
        Object guard = new Object();
        assertTrue(posts.claim("w", new Cell(2, 64, 0), guard));
        assertTrue(posts.claim("w", new Cell(3, 64, 0), guard));
        assertEquals(1, posts.count());
        assertTrue(posts.claim("w", new Cell(2, 64, 0), new Object()));
    }

    @Test
    void thesamePostInAnotherWorldIsAnotherPost() {
        GuardPosts posts = new GuardPosts();
        assertTrue(posts.claim("a", new Cell(2, 64, 0), new Object()));
        assertTrue(posts.claim("b", new Cell(2, 64, 0), new Object()));
    }

    @Test
    void theBedMarksKeepTheServersPosts() {
        BedMarks marks = new BedMarks(null, () -> 0);
        assertEquals(0, marks.posts().count());
    }

    /** The day clock stands still and is not asked: the turns go by the server's tick alone, whatever world asks. */
    @Test
    void withTheDayClockStoppedTheSecondSleeperHasItsTurnOnTheNextServerTick() {
        AtomicInteger serverTick = new AtomicInteger(100);
        SearchTurns turns = new BedMarks(null, serverTick::get).scans();
        assertTrue(turns.take(), "the first sleeper scans");
        assertFalse(turns.take(), "the second waits, in whatever world it is");
        assertFalse(turns.take(), "and is not let in by asking again on that tick");
        serverTick.incrementAndGet();
        assertTrue(turns.take(), "the second scans on the next server tick");
        assertFalse(turns.take());
        assertEquals(2, turns.taken());
    }

    @Test
    void theFirstTickAtZeroHasATurn() {
        assertTrue(new SearchTurns(() -> 0).take());
    }

    @Test
    void theRingsFurtherOutAreTheirOwnCells() {
        List<Cell> three = GuardPosts.cellsAround(OWNER, 1, 0, 3);
        assertTrue(three.contains(new Cell(3, 64, 0)));
        assertFalse(three.contains(new Cell(2, 64, 0)));
        assertEquals(26 * 3, three.size(), "8 by 7 columns less the 6 by 5 inside");
    }

    @Test
    void aGuardsPostIsToldByItsHolder() {
        GuardPosts posts = new GuardPosts();
        Object one = new Object();
        Object two = new Object();
        posts.claim("w", new Cell(2, 64, 0), one);
        posts.claim("w", new Cell(-3, 64, 1), two);
        assertEquals(new Cell(2, 64, 0), posts.postOf(one));
        assertEquals(new Cell(-3, 64, 1), posts.postOf(two));
        posts.releaseWithin("w", 0, 10, -5, 5);
        assertEquals(1, posts.count(), "the one outside the box stays");
        assertEquals(new Cell(-3, 64, 1), posts.postOf(two));
        posts.releaseWithin("other", -10, 10, -5, 5);
        assertEquals(1, posts.count(), "another world's box frees nothing here");
    }

    @Test
    void theColumnRuleAndTheBedRuleAreOne() {
        assertTrue(BedReach.isWithinAcross(30, 0));
        assertFalse(BedReach.isWithinAcross(22, 22));
        assertEquals(BedReach.isWithinAcross(21, 21), BedReach.isWithin(OWNER, new Cell(21, 64, 21)));
    }
}
