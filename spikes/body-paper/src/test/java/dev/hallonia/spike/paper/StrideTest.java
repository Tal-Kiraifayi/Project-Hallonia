package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

/** What a body does in one tick of its walk. A place needs no world here: only where it is matters. */
class StrideTest {
    /**
     * WayRound.java:88, the plain steering's stride: "straight at the leader, jumping whenever it makes no
     * headway". Catches a stride that aims anywhere but at the leader, stands, jumps with headway, or does not jump
     * without it.
     */
    @Test
    void thePlainStrideAimsAtTheLeaderAndJumpsOnlyWhenBlocked() {
        Location leader = new Location(null, 1.0, 2.0, 3.0);

        WayRound.Stride withHeadway = WayRound.Stride.straight(leader, false);
        assertEquals(leader, withHeadway.aim());
        assertFalse(withHeadway.stands());
        assertFalse(withHeadway.jump());

        WayRound.Stride blocked = WayRound.Stride.straight(leader, true);
        assertEquals(leader, blocked.aim());
        assertFalse(blocked.stands());
        assertTrue(blocked.jump());
    }

    /** WayRound.java:86, a stride is to "walk towards a point, jumping or not, or stand where it is". */
    @Test
    void aStandingStrideStandsAndDoesNotJump() {
        WayRound.Stride standing = WayRound.Stride.stand();

        assertTrue(standing.stands());
        assertFalse(standing.jump());
    }
}
