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
}
