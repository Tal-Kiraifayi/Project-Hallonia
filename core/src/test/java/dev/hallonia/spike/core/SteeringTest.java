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
            Walk walk = walkAtTheEdgeOf(new BlockWorld().floor(-20, -20, 200, 20).fill(10, 1, -20, 40, 1, 20), ownerX,
                    false);
            assertTrue(walk.hopped(), "it asked for the hop at the step, owner at " + ownerX);
            assertTrue(walk.longestStall() <= 10,
                    "owner at " + ownerX + ": ticks in a row pressed on the step: " + walk.longestStall());
            assertTrue(walk.beside() > 0.5, "it hopped at once, still beside the lane by " + walk.beside());
        }
    }

    /**
     * HAL-DEF-44: what still holds. A wall two blocks high is no step: a search finds no way over it, and it asks for
     * no hop. Catches a copy that hops at whatever is in the way.
     */
    @Test
    void reachingAWallTwoBlocksHighAtAnAngleItStandsWithoutAHop() {
        Walk walk = walkAtTheEdgeOf(new BlockWorld().floor(-20, -20, 200, 20).fill(10, 1, -20, 40, 2, 20), 30.5, false);
        assertFalse(walk.hopped(), "no hop against a wall two blocks high");
    }

    /**
     * HAL-DEF-44: something the ground does not show (a door jamb, a mob) holds the body back and lets it slide. The
     * ground ahead is flat, so there is no climb: after 5 ticks in a row of sliding it looks for a way round, and asks
     * for no hop. Catches a copy that hops at whatever blocks it.
     */
    @Test
    void slidingAlongWhatTheGroundDoesNotShowItSearchesAndAsksForNoHop() {
        Walk walk = walkAtTheEdgeOf(new BlockWorld().floor(-20, -20, 200, 20), 30.5, false);
        assertFalse(walk.hopped(), "no hop: the ground ahead is flat");
        assertTrue(walk.searches() >= 1, "it looked for a way round");
    }

    /**
     * HAL-DEF-44: closing in on a work spot or a foe jumps at anything in its way, with no look at the climb. It keeps
     * the old test, so a slide along a wall is no reason to hop: it hops only once the slide has brought it in line.
     */
    @Test
    void closingInItKeepsSlidingAlongAWallAndHopsOnlyWhenInLine() {
        Walk walk = walkAtTheEdgeOf(new BlockWorld().floor(-20, -20, 200, 20).fill(10, 1, -20, 40, 1, 20), 30.5, true);
        assertTrue(walk.hopped(), "it hops once in line");
        assertTrue(walk.beside() < 0.5, "in line when it hopped, it was beside the lane by " + walk.beside());
    }

    /** One tick of following a leader far along x, then these moves of the body, each followed by a tick. */
    private Steering followedAfter(FakeSteeredBody walker, double... sidewaysThenAhead) {
        Steering steering = new Steering(walker, new FakeGround().with(WORLD,
                new BlockWorld().floor(-20, -20, 200, 20)), () -> false, WayTurns.unlimited());
        walker.lives();
        steering.tick(at(30.5));
        for (double dz : sidewaysThenAhead) {
            Position was = walker.standing().at();
            walker.moveTo(dz == 0.0 ? was.offset(0.2, 0.0, 0.0) : was.offset(0.0, 0.0, dz));
            walker.lives();
            steering.tick(at(30.5));
        }
        return steering;
    }

    /**
     * HAL-DEF-44: one tick of knockback or a door jamb starts no search and no hop; four sideways ticks in a row
     * neither, and a tick ahead makes the count start again. Catches a copy that is blocked by a single tick.
     */
    @Test
    void oneAndFourSidewaysTicksAreNotBlockedAndTheFifthIs() {
        FakeSteeredBody one = new FakeSteeredBody(at(0.5));
        assertEquals(0, followedAfter(one, 0.05).searches());
        assertFalse(one.jumps);
        FakeSteeredBody four = new FakeSteeredBody(at(0.5));
        assertEquals(0, followedAfter(four, 0.05, 0.05, 0.05, 0.05, 0.0, 0.05, 0.05, 0.05, 0.05).searches(),
                "four, a tick ahead, four: never five in a row");
        assertFalse(four.jumps);
        FakeSteeredBody five = new FakeSteeredBody(at(0.5));
        assertEquals(1, followedAfter(five, 0.05, 0.05, 0.05, 0.05, 0.05).searches(), "the fifth in a row");
    }

    /**
     * HAL-DEF-44: what still holds for a fall, WayRoundTest's passage down two drops, tick by tick through the
     * steering with the body in the air where it was: no search and no hop. Catches a copy that counts the tick of
     * being carried sideways in a fall.
     */
    @Test
    void walkingStraightDownTwoDropsItNeitherSearchesNorHops() {
        BlockWorld blocks = new BlockWorld().floor(-20, -20, 200, 20).fill(-6, 3, 0, -1, 3, 0).solid(0, 0, 0)
                .fill(1, -3, 0, 12, -3, 0);
        FakeSteeredBody walker = new FakeSteeredBody(new Position(WORLD, -1.628, 4.0, 0.5));
        Steering steering = new Steering(walker, new FakeGround().with(WORLD, blocks), () -> false,
                WayTurns.unlimited());
        Position leader = new Position(WORLD, 10.5, -2.0, 0.5);
        double[][] moments = {
            {-1.628, 4.000, 1}, {-1.347, 4.000, 1}, {-1.067, 4.000, 1}, {-0.786, 4.000, 1}, {-0.506, 4.000, 1},
            {-0.225, 4.000, 1}, {0.055, 4.000, 1}, {0.336, 4.000, 1}, {0.617, 3.922, 0}, {0.750, 3.766, 0},
            {0.852, 3.536, 0}, {0.926, 3.232, 0}, {0.973, 2.855, 0}, {0.996, 2.407, 0}, {0.996, 1.890, 0},
            {1.015, 1.305, 0}, {1.053, 1.000, 1}, {1.214, 1.000, 1}, {1.430, 1.000, 1}, {1.675, 0.922, 0},
            {1.789, 0.766, 0}, {1.873, 0.536, 0}, {1.931, 0.232, 0}, {1.963, -0.145, 0}, {1.973, -0.593, 0},
            {1.962, -1.110, 0}, {1.972, -1.695, 0}, {2.001, -2.000, 1}, {2.154, -2.000, 1}};
        for (double[] moment : moments) {
            walker.lives();
            walker.moveTo(new Position(WORLD, moment[0], moment[1], 0.5));
            walker.onTheGround = moment[2] == 1;
            steering.tick(leader);
            String at = "at " + moment[0] + ", " + moment[1];
            assertEquals(0, steering.searches(), "searched " + at);
            assertFalse(walker.jumps && !walker.onTheGround, "jumped in the air " + at);
        }
    }

    /**
     * HAL-DEF-44, the scene of a play test (one-block wall at x 10, flat floor after it): the owner walks on steadily
     * along +X at a walking player's 0.2159 a tick, the companion straight at them has reached the wall's face at
     * z 0.17, 4.8 blocks behind, and is held at x 9.7 while its z drifts towards the owner's lane. Each tick it moves
     * 0.015 falling to 0.003 sideways: over the old rule's 0.003, so the old rule (blocked when under 0.003 across)
     * sees headway and asks for the hop only once the drift has died away, after more than 10 ticks; the new one asks
     * within 5 to 10. The body does not hop here, so both rules are read off the same ticks.
     */
    @Test
    void heldAtTheFaceOfAWallWhileDriftingSidewaysItHopsWithin10TicksThoughTheOldRuleWaitedLonger() {
        BlockWorld blocks = new BlockWorld().floor(-20, -20, 200, 20).fill(10, 1, -20, 10, 1, 20);
        FakeSteeredBody walker = new FakeSteeredBody(new Position(WORLD, 9.7, 1.0, 0.17));
        Steering steering = new Steering(walker, new FakeGround().with(WORLD, blocks), () -> false,
                WayTurns.unlimited());
        int hopAskedAt = -1;
        int oldRuleWouldAskAt = -1;
        double mostAcross = 0.0;
        double leastSideways = Double.MAX_VALUE;
        for (int tick = 1; tick <= 60; tick++) {
            walker.lives();
            Position before = walker.standing().at();
            steering.tick(new Position(WORLD, 14.5 + 0.2159 * tick, 1.0, 0.5));
            hopAskedAt = hopAskedAt < 0 && walker.jumps ? tick : hopAskedAt;
            double yaw = Math.toRadians(walker.faces.yaw());
            Position after = new Position(WORLD, Math.min(before.x() - Math.sin(yaw) * 0.2159, 9.7), 1.0,
                    before.z() + Math.cos(yaw) * 0.2159);
            walker.moveTo(after);
            double moved = Math.hypot(after.x() - before.x(), after.z() - before.z());
            oldRuleWouldAskAt = oldRuleWouldAskAt < 0 && tick > 5 && moved < 0.003 ? tick : oldRuleWouldAskAt;
            if (tick <= 10) {
                mostAcross = Math.max(mostAcross, after.x() - before.x());
                leastSideways = Math.min(leastSideways, Math.abs(after.z() - before.z()));
            }
        }
        assertTrue(mostAcross < 0.003, "held at the face: across at most " + mostAcross);
        assertTrue(leastSideways > 0.003, "drifting over the old rule's threshold: at least " + leastSideways);
        assertTrue(oldRuleWouldAskAt > 10, "the old rule asks for the hop at tick " + oldRuleWouldAskAt);
        assertTrue(hopAskedAt >= 5 && hopAskedAt <= 10, "the hop is asked at tick " + hopAskedAt);
    }

    private record Walk(boolean hopped, int longestStall, int searches, double beside) {
    }

    /**
     * Walks from 8.5 along x, 1.5 beside the lane of an owner this far on, to the edge of what the ground holds. The
     * stall: ticks in a row that its x did not move 0.003 blocks, for it is pressed on the wall while its z slides.
     */
    private static Walk walkAtTheEdgeOf(BlockWorld blocks, double ownerX, boolean closingIn) {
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
            if (closingIn) {
                steering.closeIn(owner, 1.5);
            } else {
                steering.tick(owner);
            }
            hopped = walker.jumps && before.x() > 9.6;
            Position after = slide(walker, before);
            stalled = after.x() - before.x() < 0.003 ? stalled + 1 : 0;
            longest = Math.max(longest, stalled);
        }
        return new Walk(hopped, longest, steering.searches(), Math.abs(walker.standing().at().z() - 0.5));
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
