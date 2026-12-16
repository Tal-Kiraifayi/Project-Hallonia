package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * The session's join, leave, tick and stop, over the core's fakes, for each claim of the mod's session checks that
 * needs no game. Every expected value is the session checks' own literal value or the mod's README, written here; none
 * was read from a run. The session's log lines and every owner's chat lines go into one list, in the order they came,
 * as in the checks. The ids are made from the same words as the checks' ids. Its two doubles, {@code SessionOwner} and
 * {@code ThrowingBody}, mirror the mod's {@code CheckOwner} and {@code ThrowingBody} across the module boundary, so a
 * change to either side's throw rules is made in both.
 */
class CompanionSessionTest {
    private static final String WORLD = "world";
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    private static final String LINE = "SPIKE|demo|Ranger|";
    private static final String JOINING = LINE + "joining: no kept place";
    private static final String SPAWNED = LINE + "body spawned";
    private static final String WELCOME = "Ranger is your companion.";
    private static final String WAIT_LOGGED = LINE
            + "waiting: no ground beside their owner or within 16 blocks of them";
    private static final String WAIT_TOLD = "Ranger is waiting: there is no ground under you they can stand on.";
    private static final String JOIN_THREW = LINE + "joining threw; the companion is taken out: ";
    private static final String TICK_THREW = LINE + "its tick threw; the companion is taken out: ";
    private static final String TAKE_OUT_THREW = LINE + "taking the body out threw; nothing more is tried: ";
    /** The no-ground check's: the waiting line is judged over 45 ticks, and a body is made within 25 of the ground. */
    private static final int WAIT = 45;
    private static final int BODY_WITHIN = 25;
    /** Where the no-ground test puts its ground once the wait is over: x, y, z. */
    private static final int[] STONE = {10, 63, 0};
    /** The throwing checks' 20 ticks. */
    private static final int TICKS = 20;

    /** The session's log lines and the owners' chat lines, in the order they came. */
    private final List<String> lines = new ArrayList<>();
    /** What is done to the bodies, kept apart from the lines. */
    private final List<String> done = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    private final BlockWorld blocks = new BlockWorld().floor(-20, -20, 20, 20);
    private final Function<String, BodyMaker<FakeBody>> makerFor = name -> standing -> {
        FakeBody body = new FakeBody(name + " " + (made.size() + 1), standing, done);
        made.add(body);
        return body;
    };
    private final CompanionSession<FakeBody> session = sessionOn(new FakeGround().with(WORLD, blocks), makerFor);

    private <B extends BodyLife & BodyState & BodyPose> CompanionSession<B> sessionOn(
            Ground ground, Function<String, ? extends BodyMaker<B>> maker) {
        return new CompanionSession<>(maker, ground, () -> Instant.parse("2026-01-01T00:00:00Z"), lines::add);
    }

    private static UUID idOf(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    /** An owner on the floor at this x, facing north. */
    private SessionOwner ownerAt(double x) {
        return new SessionOwner(new Position(WORLD, x + 0.5, 1.0, 0.5), lines);
    }

    private long count(String start) {
        return lines.stream().filter(line -> line.startsWith(start)).count();
    }

    private List<String> linesFrom(int start) {
        return List.copyOf(lines.subList(start, lines.size()));
    }

    @Test
    void aFirstJoinMakesOneBodyAndTellsTheWelcomeAfterItSpawns() {
        UUID id = idOf("first join");
        session.joined(id, ownerAt(0));
        assertAll(
                () -> assertEquals(1, made.size(), "bodies made by the join"),
                () -> assertSame(made.getFirst(), session.bodyOf(id).orElse(null), "the companion's body"),
                () -> assertEquals(List.of(JOINING, SPAWNED, WELCOME), lines));
    }

    @Test
    void aJoinWithNoGroundTellsTheWaitOnceThenAppearsOnceThereIsGround() {
        BlockWorld empty = new BlockWorld();
        CompanionSession<FakeBody> high = sessionOn(new FakeGround().with(WORLD, empty), makerFor);
        high.joined(idOf("no ground"), new SessionOwner(new Position(WORLD, 0.5, 64.0, 0.5), lines));
        assertEquals(List.of(JOINING, WAIT_LOGGED, WAIT_TOLD, WELCOME), lines, "lines at the join");
        for (int tick = 1; tick <= WAIT; tick++) {
            high.tick();
        }
        assertEquals(1, lines.stream().filter(WAIT_TOLD::equals).count(), "the waiting line told over 45 ticks");
        assertEquals(0, made.size(), "bodies made while waiting");
        empty.solid(STONE[0], STONE[1], STONE[2]);
        int ticks = 0;
        while (made.isEmpty() && ticks < BODY_WITHIN) {
            high.tick();
            ticks++;
        }
        FakeBody body = high.bodyOf(idOf("no ground")).orElse(null);
        Position onTheStone = new Position(WORLD, STONE[0] + 0.5, STONE[1] + 1.0, STONE[2] + 0.5);
        assertAll("the companion's body after the tick a body was made in, within 25 ticks of the ground",
                () -> assertTrue(body != null, "there"),
                () -> assertTrue(body != null && body.isInTheWorld(), "in the world"),
                () -> assertTrue(body != null && body.standing().at().squaredDistanceTo(onTheStone) <= 1.5 * 1.5,
                        "on the stone, within 1.5 blocks: " + (body == null ? "no body" : body.standing().at())));
    }

    @Test
    void aLeaveTakesTheBodyOutAndTheOwnerHasNoCompanion() {
        UUID leaving = idOf("leaving");
        session.joined(leaving, ownerAt(-4));
        FakeBody body = session.bodyOf(leaving).orElseThrow();
        session.left(leaving);
        assertAll(
                () -> assertFalse(body.isInTheWorld(), "after the leave, the body in the world"),
                () -> assertFalse(session.hasCompanion(leaving), "after the leave, the owner has a companion"));
    }

    @Test
    void aLeaveForAnIdWithNoCompanionChangesNothing() {
        UUID staying = idOf("staying");
        session.joined(staying, ownerAt(4));
        FakeBody other = session.bodyOf(staying).orElseThrow();
        int linesBefore = lines.size();
        assertDoesNotThrow(() -> session.left(idOf("never joined")), "a leave for an id with no companion");
        assertAll(
                () -> assertEquals(List.of(), linesFrom(linesBefore), "that leave: lines logged"),
                () -> assertEquals(1, session.companions(), "that leave: companions"),
                () -> assertSame(other, session.bodyOf(staying).orElse(null), "the other's body"),
                () -> assertTrue(other.isInTheWorld(), "the other's body in the world"));
    }

    @Test
    void theBodySneaksAfterItsOwnerSneaksAndStandsAfterTheyStand() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("sneaks"), owner);
        FakeBody body = session.bodyOf(idOf("sneaks")).orElseThrow();
        owner.sneak(true);
        session.tick();
        assertEquals(Pose.SNEAKING, body.pose(), "the owner sneaks; after the next tick the pose");
        owner.sneak(false);
        session.tick();
        assertEquals(Pose.STANDING, body.pose(), "the owner stands; after the next tick the pose");
    }

    @Test
    void aDeadBodyIsNotPosed() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("sneaks"), owner);
        FakeBody body = session.bodyOf(idOf("sneaks")).orElseThrow();
        body.killed();
        owner.sneak(true);
        session.tick();
        assertEquals(Pose.STANDING, body.pose(), "dead, the owner sneaks; after the next tick the pose");
    }

    @Test
    void aSecondJoinTakesTheFirstBodyOutAndLeavesTheSecond() {
        UUID id = idOf("second join");
        SessionOwner owner = ownerAt(0);
        session.joined(id, owner);
        FakeBody first = session.bodyOf(id).orElseThrow();
        session.joined(id, owner);
        FakeBody second = session.bodyOf(id).orElseThrow();
        assertAll(
                () -> assertNotSame(first, second, "each join made a body of its own"),
                () -> assertFalse(first.isInTheWorld(), "the first body in the world"),
                () -> assertTrue(second.isInTheWorld(), "the second body in the world"),
                () -> assertEquals(1, session.companions(), "companions"));
    }

    @Test
    void aJoinWhoseOwnerThrowsLeavesNoCompanionLogsItAndTheOtherCarriesOn() {
        UUID thrower = idOf("thrower");
        UUID other = idOf("other");
        session.joined(other, ownerAt(6));
        FakeBody othersBody = session.bodyOf(other).orElseThrow();
        SessionOwner throwing = ownerAt(-6);
        throwing.throwFromPositionAsk(2);
        int madeBefore = made.size();
        int linesBefore = lines.size();
        assertDoesNotThrow(() -> session.joined(thrower, throwing), "the thrower's join");
        List<String> logged = linesFrom(linesBefore);
        assertAll(
                () -> assertFalse(session.hasCompanion(thrower), "the thrower: a companion"),
                () -> assertEquals(madeBefore, made.size(), "bodies made for the thrower"),
                () -> assertEquals(2, logged.size(), "lines of that join: " + logged),
                () -> assertEquals(JOINING, logged.getFirst(), "the first line of that join"),
                () -> assertTrue(logged.getLast().startsWith(JOIN_THREW), "the last line of that join: " + logged));
        List<String> threwAt = new ArrayList<>();
        List<String> notThere = new ArrayList<>();
        for (int tick = 1; tick <= TICKS; tick++) {
            tickNoting(session, tick, threwAt);
            if (session.bodyOf(other).orElse(null) != othersBody || !othersBody.isInTheWorld()) {
                notThere.add("t" + tick);
            }
        }
        assertEquals(List.of(), threwAt, "the session's ticks that threw");
        assertEquals(List.of(), notThere, "the other's companion, the same body in the world");
        int madeBeforeLater = made.size();
        session.joined(thrower, ownerAt(-6));
        assertEquals(1, made.size() - madeBeforeLater,
                "bodies made by a later join for the thrower's id, its owner sound");
    }

    @Test
    void anOwnerWhoThrowsOnTheTickIsTakenOutAndLoggedOnceAndTheOtherCarriesOn() {
        UUID thrower = idOf("thrower");
        UUID other = idOf("other");
        SessionOwner throwing = ownerAt(-6);
        session.joined(thrower, throwing);
        session.joined(other, ownerAt(6));
        FakeBody throwersBody = session.bodyOf(thrower).orElseThrow();
        FakeBody othersBody = session.bodyOf(other).orElseThrow();
        throwing.throwOnEveryAsk();
        List<String> threwAt = new ArrayList<>();
        List<String> notThere = new ArrayList<>();
        for (int tick = 1; tick <= TICKS; tick++) {
            tickNoting(session, tick, threwAt);
            if (session.bodyOf(other).orElse(null) != othersBody || !othersBody.isInTheWorld()) {
                notThere.add("t" + tick);
            }
        }
        assertAll(
                () -> assertEquals(List.of(), threwAt, "the session's ticks that threw"),
                () -> assertEquals(1, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertFalse(throwersBody.isInTheWorld(), "the thrower's body in the world"),
                () -> assertFalse(session.hasCompanion(thrower), "the thrower has a companion"),
                () -> assertEquals(List.of(), notThere, "the other's companion, the same body in the world"));
    }

    @Test
    void aBodyThatThrowsAsItIsTakenOutIsLoggedAndALaterLeaveLogsOnlyThat() {
        List<ThrowingBody> bodies = new ArrayList<>();
        CompanionSession<ThrowingBody> throwingBodies = sessionOn(new FakeGround().with(WORLD, blocks),
                name -> standing -> {
                    ThrowingBody body = new ThrowingBody(makerFor.apply(name).make(standing));
                    bodies.add(body);
                    return body;
                });
        UUID thrower = idOf("thrower");
        UUID other = idOf("other");
        SessionOwner throwing = ownerAt(-6);
        throwingBodies.joined(thrower, throwing);
        throwingBodies.joined(other, ownerAt(6));
        ThrowingBody othersBody = throwingBodies.bodyOf(other).orElseThrow();
        throwing.throwOnEveryAsk();
        List<String> threwAt = new ArrayList<>();
        List<String> notThere = new ArrayList<>();
        for (int tick = 1; tick <= TICKS; tick++) {
            tickNoting(throwingBodies, tick, threwAt);
            if (throwingBodies.bodyOf(other).orElse(null) != othersBody || !othersBody.isInTheWorld()) {
                notThere.add("t" + tick);
            }
        }
        assertAll(
                () -> assertEquals(List.of(), threwAt, "the session's ticks that threw"),
                () -> assertEquals(1, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertEquals(1, count(TAKE_OUT_THREW), "\"taking the body out threw\" logged"),
                () -> assertFalse(throwingBodies.hasCompanion(thrower), "the thrower has a companion"),
                () -> assertEquals(List.of(), notThere, "the other's companion, the same body in the world"));
        int madeBefore = bodies.size();
        throwingBodies.joined(thrower, ownerAt(-6));
        assertEquals(1, bodies.size() - madeBefore,
                "bodies made by a later join for the thrower's id, its owner sound");
        int linesBefore = lines.size();
        throwingBodies.left(thrower);
        List<String> logged = linesFrom(linesBefore);
        assertAll(
                () -> assertFalse(throwingBodies.hasCompanion(thrower), "after that leave, a companion"),
                () -> assertEquals(1, logged.size(), "lines logged by that leave: " + logged),
                () -> assertTrue(logged.getFirst().startsWith(TAKE_OUT_THREW), "the line of that leave: " + logged));
    }

    @Test
    void theStopTakesEveryCompanionOutAndALeaveAfterwardsDoesNothing() {
        UUID first = idOf("first");
        UUID second = idOf("second");
        session.joined(first, ownerAt(-6));
        session.joined(second, ownerAt(6));
        List<FakeBody> bodies = List.of(session.bodyOf(first).orElseThrow(), session.bodyOf(second).orElseThrow());
        session.stopping();
        assertAll(
                () -> assertEquals(0, bodies.stream().filter(FakeBody::isInTheWorld).count(),
                        "bodies in the world after the stop"),
                () -> assertEquals(0, session.companions(), "companions in the session after the stop"));
        int linesBefore = lines.size();
        assertDoesNotThrow(() -> {
            session.left(first);
            session.left(second);
        }, "a leave afterwards for each");
        assertEquals(List.of(), linesFrom(linesBefore), "those leaves: lines logged");
    }

    /**
     * Two owners who both throw on every ask from just after their joins, so the first companion the tick walks is
     * taken out while the walk goes on, whichever the map gives first: the tick does not throw, and both are taken out.
     */
    @Test
    void theTickWalksACopyOfTheIdsSoACompanionTakenOutDuringItDoesNotBreakIt() {
        SessionOwner one = ownerAt(-6);
        SessionOwner two = ownerAt(6);
        session.joined(idOf("thrower"), one);
        session.joined(idOf("other"), two);
        one.throwOnEveryAsk();
        two.throwOnEveryAsk();
        assertDoesNotThrow(session::tick, "the session's tick");
        assertAll(
                () -> assertEquals(2, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertEquals(0, session.companions(), "companions after the tick"));
    }

    /** One tick of the session; a throw is noted as "t" and the tick, then the trouble, and not passed on. */
    private static void tickNoting(CompanionSession<?> session, int tick, List<String> threwAt) {
        try {
            session.tick();
        } catch (RuntimeException trouble) {
            threwAt.add("t" + tick + " " + trouble);
        }
    }

    /**
     * An owner as the session checks' own: where they stand (facing north), whether they sneak, and the chat lines they
     * are told, which go into the test's one list. It can be made to throw: from a given ask of its position on, or on
     * every ask from now on.
     */
    private static final class SessionOwner implements Owner {
        private final Position at;
        private final List<String> lines;
        private boolean sneaking;
        private int positionsBeforeThrowing = Integer.MAX_VALUE;
        private boolean throwing;

        SessionOwner(Position at, List<String> lines) {
            this.at = at;
            this.lines = lines;
        }

        void sneak(boolean sneaks) {
            sneaking = sneaks;
        }

        /** The {@code n}th ask of their position from now on throws, and every one after it. */
        void throwFromPositionAsk(int n) {
            positionsBeforeThrowing = n - 1;
        }

        /** Every ask from now on throws. */
        void throwOnEveryAsk() {
            throwing = true;
        }

        @Override
        public Position position() {
            ask();
            if (positionsBeforeThrowing <= 0) {
                throw new IllegalStateException("the test's owner throws when asked where they are");
            }
            positionsBeforeThrowing--;
            return at;
        }

        @Override
        public Facing facing() {
            ask();
            return NORTH;
        }

        @Override
        public boolean isSneaking() {
            ask();
            return sneaking;
        }

        @Override
        public void tell(String line) {
            ask();
            lines.add(line);
        }

        private void ask() {
            if (throwing) {
                throw new IllegalStateException("the test's owner throws at every ask");
            }
        }
    }

    /** A fake body that throws when it is taken out of the world, and is not taken out. */
    private record ThrowingBody(FakeBody body) implements BodyLife, BodyState, BodyPose {
        @Override
        public void takeOutOfTheWorld() {
            throw new IllegalStateException("the test's body throws when taken out");
        }

        @Override
        public boolean isInTheWorld() {
            return body.isInTheWorld();
        }

        @Override
        public boolean isDead() {
            return body.isDead();
        }

        @Override
        public double health() {
            return body.health();
        }

        @Override
        public double greatestHealth() {
            return body.greatestHealth();
        }

        @Override
        public void setHealth(double health) {
            body.setHealth(health);
        }

        @Override
        public Standing standing() {
            return body.standing();
        }

        @Override
        public Pose pose() {
            return body.pose();
        }

        @Override
        public void setPose(Pose pose) {
            body.setPose(pose);
        }
    }
}
