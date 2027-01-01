package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@link Steering}'s own decisions. The numbers are those the plugin followed by before the class moved here, as its
 * README and {@code docs/architecture.md} give them (stops within 3 blocks, walks again beyond 4, sprints beyond 8,
 * keeps up to two chunks short of the simulation distance), written out and not read from the class. The way round has
 * tests of its own ({@link WayRoundTest}).
 */
class SteeringTest {
    private static final String WORLD = "world";
    private static final Optional<Gait> STANDS = Optional.empty();
    private static final Optional<Gait> WALKS = Optional.of(Gait.WALKING);
    private static final Optional<Gait> SPRINTS = Optional.of(Gait.SPRINTING);
    private final FakeSteeredBody body = new FakeSteeredBody(at(0.5));
    private boolean maySprint = true;
    private final Steering steering = new Steering(body,
            new FakeGround().with(WORLD, new BlockWorld().floor(-20, -20, 200, 20)), () -> maySprint,
            WayTurns.unlimited());

    private static Position at(double x) {
        return new Position(WORLD, x, 1.0, 0.5);
    }

    /** A tick of the body, then one of following a leader this far along x from it. */
    private void followOneAt(double blocksAway) {
        body.lives();
        steering.tick(at(body.standing().at().x() + blocksAway));
    }

    /** Catches one distance used for both, and either of them changed. */
    @Test
    void itWalksBeyondFourBlocksAndThenStopsOnlyWithinThree() {
        followOneAt(3.9);
        assertEquals(STANDS, body.walks, "3.9 blocks off, standing");
        followOneAt(4.1);
        assertEquals(WALKS, body.walks, "4.1 blocks off");
        followOneAt(3.1);
        assertEquals(WALKS, body.walks, "3.1 blocks off, walking");
        followOneAt(2.9);
        assertEquals(STANDS, body.walks, "2.9 blocks off, walking before");
        assertFalse(steering.isWalking());
    }

    @Test
    void itSprintsBeyondEightBlocksOnlyWhileItMay() {
        followOneAt(7.9);
        assertEquals(WALKS, body.walks);
        followOneAt(8.1);
        assertEquals(SPRINTS, body.walks);
        assertTrue(steering.isSprinting());
        maySprint = false;
        followOneAt(8.1);
        assertEquals(WALKS, body.walks);
        assertFalse(steering.isSprinting());
    }

    /** Catches a body turned to where it stands from, and a pitch of the wrong sign. */
    @Test
    void itFacesWhereItWalksAndItsLeaderWhenItStands() {
        followOneAt(6.0);
        assertFacing(-90.0F, 0.0F, "walking along +x");
        body.lives();
        steering.tick(new Position(WORLD, 0.5, 3.0, 2.5));
        assertFacing(0.0F, -45.0F, "standing, its leader 2 along +z and 2 up");
    }

    private void assertFacing(float yaw, float pitch, String when) {
        assertEquals(yaw, body.faces.yaw(), 0.001F, when);
        assertEquals(pitch, body.faces.pitch(), 0.001F, when);
    }

    /** HAL-DEF-20: a body the server does not tick is pushed once. */
    @Test
    void itWalksABodyOnceInEachOfItsTicks() {
        body.lives();
        steering.tick(at(6.5));
        steering.tick(at(6.5));
        assertEquals(1, body.strides);
        body.lives();
        steering.tick(at(6.5));
        assertEquals(2, body.strides);
    }

    /** More than 5 ticks of walking, and under 0.003 blocks across in the last: then it is blocked. */
    @Test
    void walkingStraightItJumpsOnTheSixthTickWithNoHeadway() {
        for (int tick = 1; tick <= 5; tick++) {
            body.lives();
            assertTrue(steering.closeIn(at(6.5), 1.5));
            assertFalse(body.jumps, "tick " + tick);
        }
        body.lives();
        steering.closeIn(at(6.5), 1.5);
        assertTrue(body.jumps);
        assertTrue(steering.isJumpingObstacle());
        body.lives();
        body.moveTo(at(0.6));
        steering.closeIn(at(6.5), 1.5);
        assertFalse(body.jumps, "a tenth of a block on");
    }

    @Test
    void closingInGivesUpBeyondTwentyFourBlocksAndStands() {
        body.lives();
        assertTrue(steering.closeIn(at(24.4), 1.5), "23.9 blocks off");
        body.lives();
        assertFalse(steering.closeIn(at(24.6), 1.5), "24.1 blocks off");
        assertEquals(STANDS, body.walks);
        assertFalse(steering.isAfterItsLeader());
    }

    /** With 10 chunks it keeps up to 8 of them, 128 blocks. */
    @Test
    void aLeaderBeyondTheServersReachLeavesItBehindWhereItStands() {
        followOneAt(127.0);
        assertEquals(SPRINTS, body.walks);
        assertFalse(steering.isLeftBehind());
        followOneAt(129.0);
        assertEquals(STANDS, body.walks);
        assertTrue(steering.isLeftBehind());
        assertEquals("its owner is 129 blocks away, beyond 128", steering.reason());
    }

    @Test
    void aLeaderInAnotherWorldLeavesItBehind() {
        followOneAt(6.0);
        Facing before = body.faces;
        body.lives();
        steering.tick(new Position("other", 0.5, 1.0, 9.5));
        assertEquals(STANDS, body.walks);
        assertTrue(steering.isLeftBehind());
        assertEquals("its owner is in another world", steering.reason());
        assertEquals(before, body.faces, "a place in another world is in no direction");
    }

    /** Catches a stop that leaves the body walking or jumping, and one that lets a body in water sink. */
    @Test
    void aStopLetsTheBodyGoAndKeepsItAfloat() {
        followOneAt(6.0);
        body.jumps = true;
        steering.stop();
        assertEquals(STANDS, body.walks);
        assertFalse(body.jumps);
        assertFalse(steering.isWalking());
        body.inWater = true;
        steering.stop();
        assertTrue(body.jumps);
    }

    /**
     * HAL-DEF-44. A one-block step across the way, the owner in the lane 1.5 blocks beside the body, 6 and 22 blocks
     * on: a wall keeps the body's x back and lets its z slide, as the game does. That slide is no headway towards the
     * owner: it asks for the hop within 10 ticks, as it does in line with the step. Catches a copy that judges
     * blocked by any movement across, which asks for the hop only once the slide has brought it in line.
     */
    @Test
    void reachingAStepAtAnAngleItHopsAsSoonAsItMakesNoHeadwayTowardsItsLeader() {
        for (double ownerX : new double[] {14.5, 30.5}) {
            Walk walk = walkAtTheEdgeOf(new BlockWorld().floor(-20, -20, 200, 20).fill(10, 1, -20, 40, 1, 20), ownerX);
            assertTrue(walk.hopped(), "it asked for the hop at the step, owner at " + ownerX);
            assertTrue(walk.longestStall() <= 10,
                    "owner at " + ownerX + ": ticks in a row pressed on the step: " + walk.longestStall());
        }
    }

    /** HAL-DEF-44: what still holds. A wall two blocks high is no step: it never asks for a hop against it. */
    @Test
    void reachingAWallTwoBlocksHighAtAnAngleItAsksForNoHop() {
        Walk walk = walkAtTheEdgeOf(new BlockWorld().floor(-20, -20, 200, 20).fill(10, 1, -20, 40, 2, 20), 30.5);
        assertFalse(walk.hopped(), "no hop against a wall two blocks high");
    }

    private record Walk(boolean hopped, int longestStall) {
    }

    /**
     * Walks from 8.5 along x, 1.5 beside the lane of an owner this far on, to the edge of what the ground holds. The
     * stall: ticks in a row that its x did not move 0.003 blocks, for it is pressed on the wall while its z slides.
     */
    private static Walk walkAtTheEdgeOf(BlockWorld blocks, double ownerX) {
        FakeSteeredBody walker = new FakeSteeredBody(new Position(WORLD, 8.5, 1.0, 2.0));
        Steering steering = new Steering(walker, new FakeGround().with(WORLD, blocks), () -> false,
                WayTurns.unlimited());
        Position owner = new Position(WORLD, ownerX, 2.0, 0.5);
        int stalled = 0;
        int longest = 0;
        boolean hopped = false;
        for (int tick = 0; tick < 200 && !hopped; tick++) {
            walker.lives();
            Position before = walker.standing().at();
            steering.tick(owner);
            hopped = walker.jumps && before.x() > 9.6;
            Position after = slide(walker, before);
            stalled = after.x() - before.x() < 0.003 ? stalled + 1 : 0;
            longest = Math.max(longest, stalled);
        }
        return new Walk(hopped, longest);
    }

    /** The game's motion for one walking tick at 0.2 blocks: a wall one block high holds x back at 9.7, z slides. */
    private static Position slide(FakeSteeredBody walker, Position before) {
        double yaw = Math.toRadians(walker.faces.yaw());
        double x = before.x() - Math.sin(yaw) * 0.2;
        double z = before.z() + Math.cos(yaw) * 0.2;
        double y = before.y();
        if (before.y() < 1.5 && x > 9.7) {
            x = 9.7;
            if (walker.jumps) {
                x = 10.3;
                y = 2.0;
            }
        }
        Position after = new Position(WORLD, x, y, z);
        walker.moveTo(after);
        return after;
    }
}
