package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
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
    /** The companions' name and the log lines' prefix the tests give the session, as the mod's play start does. */
    private static final String NAME = "Ranger";
    private static final String LINE_PREFIX = "HALLONIA|demo|";
    private static final String LINE = "HALLONIA|demo|Ranger|";
    private static final String JOINING = LINE + "joining: no kept place";
    private static final String STILL_HERE = LINE + "joining: their companion is still here";
    private static final String SPAWNED = LINE + "body spawned";
    private static final String WELCOME = "Ranger is your companion.";
    private static final String WAIT_LOGGED = LINE
            + "waiting: no ground beside their owner or within 16 blocks of them";
    private static final String WAIT_TOLD = "Ranger is waiting: there is no ground under you they can stand on.";
    private static final String JOIN_THREW = LINE + "joining threw; the companion is taken out: ";
    private static final String TICK_THREW = LINE
            + "its tick threw; the other companions carry on, and this is not logged again while it lasts: ";
    private static final String TELL_THREW = LINE + "telling their owner threw: ";
    private static final String IN_TROUBLE = "Ranger has run into a problem and may not respond.";
    private static final String COULD_NOT_JOIN = "Ranger could not join you because of a problem on the server."
            + " Leave and join again to try once more.";
    private static final String TAKE_OUT_THREW = LINE + "taking the body out threw; it is kept and taken out again: ";
    /** The no-ground check's: the waiting line is judged over 45 ticks, and a body is made within 25 of the ground. */
    private static final int WAIT = 45;
    private static final int BODY_WITHIN = 25;
    /** Where the no-ground test puts its ground once the wait is over: x, y, z. */
    private static final int[] STONE = {10, 63, 0};
    /** The throwing checks' 20 ticks. */
    private static final int TICKS = 20;
    private static final String AT_THE_KEPT_PLACE = LINE + "joining: at the kept place";
    private static final String MORE_THAN_A_CHUNK_AWAY = LINE + "joining: more than a chunk away";
    private static final String AWAY_FOR_THE_EXPIRY = LINE + "joining: away for the expiry";
    private static final String JOINING_IN_ANOTHER_WORLD = LINE + "joining: other world";
    private static final String LEAVE_THREW = LINE + "leaving threw; the companion is taken out: ";
    private static final String OTHER_WORLD = "other";
    /** When the kept-place tests' owners leave, by the session's clock. */
    private static final Instant LEFT = Instant.parse("2026-01-01T00:00:00Z");
    /** Where a kept-place test's body stands when its owner leaves: on the floor, turned as nothing else turns it. */
    private static final Standing STOOD = new Standing(new Position(WORLD, 5.5, 1.0, 0.5), new Facing(37.0F, 20.0F));
    /** Where an owner joins again 10 blocks from {@link #STOOD}, within 16 of it. */
    private static final double NEAR_STOOD = -4.5;
    /**
     * Where the second visit's body is moved to: 4 blocks from an owner at {@link #NEAR_STOOD}, not at the kept place.
     */
    private static final Standing ELSEWHERE = new Standing(new Position(WORLD, -8.5, 1.0, 0.5), NORTH);
    /** A place on the floor in the chunk west of the owners' own. */
    private static final Standing IN_ANOTHER_CHUNK = new Standing(new Position(WORLD, -12.5, 1.0, 0.5), NORTH);
    /** Where an owner joins 20 blocks from {@link #STOOD}, more than 16: their companion appears beside them. */
    private static final double FAR_FROM_STOOD = -14.5;
    /** Off the floor, which ends at x 20: no ground beside an owner here, nor within 16 blocks. */
    private static final double OFF_THE_FLOOR = 40.5;

    /** The session's log lines and the owners' chat lines, in the order they came. */
    private final List<String> lines = new ArrayList<>();
    /** What is done to the bodies, kept apart from the lines. */
    private final List<String> done = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    /** The session's clock: it stands still unless a test moves it. */
    private Instant now = LEFT;
    private final BlockWorld blocks = new BlockWorld().floor(-20, -20, 20, 20);
    /**
     * What each companion's return asks, in the order they were made. A dead one stays dead here: its owner has no bed,
     * and a monster stands at the world's spawn. Coming back is {@link CompanionSessionReturnTest}'s.
     */
    private final List<FakeReturnWorld> returns = new ArrayList<>();
    private final Function<String, BodyMaker<FakeBody>> makerFor = name -> standing -> {
        FakeBody body = new FakeBody(name + " " + (made.size() + 1), standing, done);
        made.add(body);
        return Optional.of(body);
    };
    private final CompanionSession<Owner, SessionCompanion<FakeBody>> session = sessionOn(
            new FakeGround().with(WORLD, blocks), makerFor);

    private <B extends BodyLife & BodyPose & SteeredBody> CompanionSession<Owner, SessionCompanion<B>> sessionOn(
            Ground ground, Function<String, ? extends BodyMaker<B>> maker) {
        return sessionOn(new SessionWords(NAME, LINE_PREFIX, JoinLines::welcome), ground, maker);
    }

    private <B extends BodyLife & BodyPose & SteeredBody> CompanionSession<Owner, SessionCompanion<B>> sessionOn(
            SessionWords words, Ground ground, Function<String, ? extends BodyMaker<B>> maker) {
        return sessionOn(words, ground, maker, body -> {
        });
    }

    private <B extends BodyLife & BodyPose & SteeredBody> CompanionSession<Owner, SessionCompanion<B>> sessionOn(
            SessionWords words, Ground ground, Function<String, ? extends BodyMaker<B>> maker,
            Consumer<B> onBodyMade) {
        return new CompanionSession<>(words, SessionCompanion.maker(words, maker, ground,
                WayTurns.unlimited(), onBodyMade, this::heldReturnFor, lines::add),
                new JoinRule(CompanionSettings.DEFAULTS, () -> now), SessionListener.none(), lines::add,
                Duration.ZERO, () -> now);
    }

    private ReturnWorld heldReturnFor(OwnerSeat<Owner> owner) {
        returns.add(new FakeReturnWorld(owner).spawnAt(STOOD).monsterAt(STOOD.at()));
        return returns.getLast();
    }

    private static <B extends BodyLife & BodyPose & SteeredBody> Optional<B> bodyOf(
            CompanionSession<Owner, SessionCompanion<B>> on, UUID id) {
        return on.companionOf(id).flatMap(SessionCompanion::body);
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
                () -> assertSame(made.getFirst(), bodyOf(session, id).orElse(null), "the companion's body"),
                () -> assertEquals(List.of(JOINING, SPAWNED, WELCOME), lines));
    }

    /**
     * A session given another name and another line prefix: the body maker is asked for that name, every line is
     * logged with that prefix and name, and the welcome tells that name.
     */
    @Test
    void aSessionGivenAnotherNameAndPrefixUsesThemForTheMakerTheLinesAndTheWelcome() {
        List<String> asked = new ArrayList<>();
        CompanionSession<Owner, SessionCompanion<FakeBody>> wren = sessionOn(new SessionWords("Wren", "CORE|test|",
                JoinLines::welcome), new FakeGround().with(WORLD, blocks), name -> {
            asked.add(name);
            return makerFor.apply(name);
        });
        wren.joined(idOf("another name"), ownerAt(0));
        assertAll(
                () -> assertEquals(List.of("Wren"), asked, "the names the body maker was asked for"),
                () -> assertEquals(List.of("CORE|test|Wren|joining: no kept place", "CORE|test|Wren|body spawned",
                        "Wren is your companion."), lines));
    }

    /** HAL-DEF-34: a join whose body the world refuses is a join, not a trouble; the companion comes when it is let. */
    @Test
    void aJoinWhoseBodyIsRefusedKeepsTheCompanionAndTheBodyComesOnceItIsLet() {
        List<Boolean> lets = new ArrayList<>(List.of(false));
        CompanionSession<Owner, SessionCompanion<FakeBody>> refusing = sessionOn(new FakeGround().with(WORLD, blocks),
                name -> standing -> lets.getFirst() ? makerFor.apply(name).make(standing) : Optional.empty());
        UUID id = idOf("refused");
        refusing.joined(id, ownerAt(0));
        assertTrue(refusing.hasCompanion(id));
        assertEquals(List.of(JOINING, KnownError.BODY_REFUSED.line(), JoinLines.bodyRefused(NAME),
                WELCOME), lines);
        lets.set(0, true);
        for (int tick = 1; tick <= RemakeBackoff.FIRST_WAIT_TICKS; tick++) {
            assertEquals(0, made.size(), "bodies before tick " + tick);
            refusing.tick();
        }
        assertEquals(1, made.size());
        assertTrue(bodyOf(refusing, id).isPresent());
    }

    @Test
    void aJoinWithNoGroundTellsTheWaitOnceThenAppearsOnceThereIsGround() {
        BlockWorld empty = new BlockWorld();
        CompanionSession<Owner, SessionCompanion<FakeBody>> high = sessionOn(
                new FakeGround().with(WORLD, empty), makerFor);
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
        FakeBody body = bodyOf(high, idOf("no ground")).orElse(null);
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
        FakeBody body = bodyOf(session, leaving).orElseThrow();
        session.left(leaving);
        assertAll(
                () -> assertFalse(body.isInTheWorld(), "after the leave, the body in the world"),
                () -> assertFalse(session.hasCompanion(leaving), "after the leave, the owner has a companion"));
    }

    @Test
    void aLeaveForAnIdWithNoCompanionChangesNothing() {
        UUID staying = idOf("staying");
        session.joined(staying, ownerAt(4));
        FakeBody other = bodyOf(session, staying).orElseThrow();
        int linesBefore = lines.size();
        assertDoesNotThrow(() -> session.left(idOf("never joined")), "a leave for an id with no companion");
        assertAll(
                () -> assertEquals(List.of(), linesFrom(linesBefore), "that leave: lines logged"),
                () -> assertEquals(1, session.companions(), "that leave: companions"),
                () -> assertSame(other, bodyOf(session, staying).orElse(null), "the other's body"),
                () -> assertTrue(other.isInTheWorld(), "the other's body in the world"));
    }

    @Test
    void theBodySneaksAfterItsOwnerSneaksAndStandsAfterTheyStand() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("sneaks"), owner);
        FakeBody body = bodyOf(session, idOf("sneaks")).orElseThrow();
        owner.sneak(true);
        session.tick();
        assertEquals(Pose.SNEAKING, body.pose(), "the owner sneaks; after the next tick the pose");
        owner.sneak(false);
        session.tick();
        assertEquals(Pose.STANDING, body.pose(), "the owner stands; after the next tick the pose");
    }

    private static final String STILL_THROWING = LINE + BodyReset.STILL_THROWING_LINE;
    private static final String RESET_TOLD = JoinLines.reset(NAME);

    private void tickTimes(int times) {
        for (int i = 0; i < times; i++) {
            session.tick();
        }
    }

    private static long told(SessionOwner owner, String line) {
        return owner.told().stream().filter(line::equals).count();
    }

    @Test
    void ninetyNinePoseThrowsKeepTheBody() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        FakeBody first = bodyOf(session, idOf("fails")).orElseThrow();
        owner.throwWhenAskedIfSneaking();
        tickTimes(99);
        assertAll(
                () -> assertSame(first, bodyOf(session, idOf("fails")).orElse(null), "the body after 99 throws"),
                () -> assertEquals(1, made.size(), "bodies made"),
                () -> assertEquals(0, told(owner, RESET_TOLD), "the reset line told"));
    }

    @Test
    void theHundredthPoseThrowGivesAnotherBodyAtTheSameStandingAndHealthAndTheOwnerIsToldOnce() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        FakeBody first = bodyOf(session, idOf("fails")).orElseThrow();
        first.hurtTo(9.0);
        owner.throwWhenAskedIfSneaking();
        tickTimes(100);
        FakeBody now = bodyOf(session, idOf("fails")).orElseThrow();
        assertAll(
                () -> assertNotSame(first, now, "the body after 100 throws"),
                () -> assertEquals(first.standing(), now.standing(), "where it stands"),
                () -> assertEquals(9.0, now.health(), "its health"),
                () -> assertFalse(first.isInTheWorld(), "the old body in the world"),
                () -> assertEquals(1, told(owner, RESET_TOLD), "the reset line told"),
                () -> assertEquals(1, count(LINE + BodyReset.RESET_LINE), "the reset line logged"));
    }

    @Test
    void theNewBodyIsMadeThroughTheMakersOwnWayOfTakingOnABody() {
        List<FakeBody> taken = new ArrayList<>();
        CompanionSession<Owner, SessionCompanion<FakeBody>> own = sessionOn(
                new SessionWords(NAME, LINE_PREFIX, JoinLines::welcome), new FakeGround().with(WORLD, blocks),
                makerFor, taken::add);
        SessionOwner owner = ownerAt(0);
        own.joined(idOf("fails"), owner);
        owner.throwWhenAskedIfSneaking();
        for (int i = 0; i < 100; i++) {
            own.tick();
        }
        assertEquals(made, taken, "the bodies taken on, one for each made, the new one last");
    }

    @Test
    void aSecondHundredPoseThrowsGiveANewCompanionAndAThirdHundredLogStillThrowingOnce() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        owner.throwWhenAskedIfSneaking();
        tickTimes(100);
        SessionCompanion<FakeBody> first = session.companionOf(idOf("fails")).orElseThrow();
        FakeBody second = bodyOf(session, idOf("fails")).orElseThrow();
        tickTimes(100);
        assertAll(
                () -> assertNotSame(first, session.companionOf(idOf("fails")).orElseThrow(), "the companion after 200"),
                () -> assertNotSame(second, bodyOf(session, idOf("fails")).orElse(null), "the body after 200 throws"),
                () -> assertEquals(0, count(STILL_THROWING), "still throwing logged"),
                () -> assertEquals(1, told(owner, RESET_TOLD), "the reset line told"),
                () -> assertEquals(1, told(owner, JoinLines.replaced(NAME)), "the replacement line told"),
                () -> assertEquals(3, made.size(), "bodies made"));
        tickTimes(100);
        assertEquals(1, count(STILL_THROWING), "still throwing logged after 300");
    }

    @Test
    void twelveHundredCleanTicksEndTheTroubleSoAnotherHundredThrowsGiveAnotherBody() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        owner.throwWhenAskedIfSneaking();
        tickTimes(100);
        owner.stopThrowing();
        tickTimes(1200);
        owner.throwWhenAskedIfSneaking();
        tickTimes(100);
        assertAll(
                () -> assertEquals(3, made.size(), "bodies made"),
                () -> assertEquals(2, told(owner, RESET_TOLD), "the reset line told"),
                () -> assertEquals(0, count(STILL_THROWING), "still throwing logged"));
    }

    @Test
    void aDeadBodyIsNotCountedAndItsOwnerIsToldNothingOfAReset() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        bodyOf(session, idOf("fails")).orElseThrow().killed();
        owner.throwWhenAskedIfSneaking();
        tickTimes(300);
        assertAll(
                () -> assertEquals(1, made.size(), "bodies made"),
                () -> assertEquals(0, told(owner, RESET_TOLD), "the reset line told"));
    }

    /** A death ends the trouble: 99 throws before it and 99 after it are no hundred in a row. */
    @Test
    void theThrowsBeforeADeathAreNotCountedForTheBodyThatComesBack() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        owner.throwWhenAskedIfSneaking();
        tickTimes(99);
        owner.stopThrowing();
        bodyOf(session, idOf("fails")).orElseThrow().killed();
        returns.getFirst().monsterGone();
        tickTimes(101);
        assertEquals(2, made.size(), "bodies made once it is back");
        owner.throwWhenAskedIfSneaking();
        tickTimes(99);
        assertAll(
                () -> assertEquals(2, made.size(), "bodies made after 99 throws more"),
                () -> assertEquals(0, told(owner, RESET_TOLD), "the reset line told"));
        tickTimes(1);
        assertEquals(3, made.size(), "bodies made after the hundredth");
    }

    @Test
    void whatThePoseThrewStillReachesTheSessionsGuardOnceAndTheOwnerIsToldOfTheTrouble() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        owner.throwWhenAskedIfSneaking();
        tickTimes(100);
        assertAll(
                () -> assertEquals(1, count(TICK_THREW), "the trouble logged"),
                () -> assertEquals(1, told(owner, IN_TROUBLE), "the owner told of the trouble"),
                () -> assertTrue(session.hasCompanion(idOf("fails")), "the companion kept"));
    }

    @Test
    void anotherOwnersCompanionIsUntouchedByAResetOfTheFirst() {
        SessionOwner failing = ownerAt(-6);
        SessionOwner sound = ownerAt(6);
        session.joined(idOf("fails"), failing);
        session.joined(idOf("sound"), sound);
        FakeBody soundBody = bodyOf(session, idOf("sound")).orElseThrow();
        failing.throwWhenAskedIfSneaking();
        tickTimes(200);
        assertAll(
                () -> assertSame(soundBody, bodyOf(session, idOf("sound")).orElse(null), "the other's body"),
                () -> assertTrue(soundBody.isInTheWorld(), "the other's body in the world"),
                () -> assertEquals(4, made.size(), "bodies made in all: three for the failing one, one for the other"),
                () -> assertEquals(List.of("Ranger is your companion."), sound.told(), "the other owner told"),
                () -> assertEquals(1, count(LINE + BodyReset.RESET_LINE), "the reset line logged"));
    }

    @Test
    void afterTheThrowingStopsTheNewBodyIsPosedSneakingWhenItsOwnerSneaks() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("fails"), owner);
        owner.throwWhenAskedIfSneaking();
        tickTimes(100);
        owner.stopThrowing();
        owner.sneak(true);
        session.tick();
        assertEquals(Pose.SNEAKING, bodyOf(session, idOf("fails")).orElseThrow().pose(), "the new body's pose");
    }

    /** Joined, its body then put 10 blocks across the floor from its owner, as a walk of the owner's would leave it. */
    private FakeBody tenBlocksFrom(SessionOwner owner, UUID id) {
        session.joined(id, owner);
        FakeBody body = bodyOf(session, id).orElseThrow();
        body.moveTo(new Standing(new Position(WORLD, owner.position().x() + 10.0, 1.0, 0.5), NORTH));
        return body;
    }

    private void livesAndTicks(FakeBody body) {
        body.lives();
        session.tick();
    }

    /** It follows from its first tick, and holds and follows at the word. Catches a session that never walks it. */
    @Test
    void theCompanionFollowsAnOwnerWhoIsFarAndOnHoldStands() {
        UUID id = idOf("follows");
        FakeBody body = tenBlocksFrom(ownerAt(0), id);
        SessionCompanion<FakeBody> companion = session.companionOf(id).orElseThrow();
        livesAndTicks(body);
        assertEquals(Optional.of(Gait.SPRINTING), body.walks, "its owner 10 blocks off");
        companion.order(Stance.Order.HOLD);
        livesAndTicks(body);
        assertEquals(Optional.empty(), body.walks, "on hold");
        companion.order(Stance.Order.FOLLOW);
        livesAndTicks(body);
        assertEquals(Optional.of(Gait.SPRINTING), body.walks, "following again");
        assertEquals(0, count(LINE + "no way"), "no way logged");
    }

    /** As on Paper, where an order is not in the stored record (LIM-5): the companion of the next join follows. */
    @Test
    void aHoldEndsWithItsOwnersLeaving() {
        UUID id = idOf("holds, and its owner leaves");
        SessionOwner owner = ownerAt(0);
        FakeBody before = tenBlocksFrom(owner, id);
        session.companionOf(id).orElseThrow().order(Stance.Order.HOLD);
        livesAndTicks(before);
        assertEquals(Optional.empty(), before.walks, "the scene: on hold");
        session.left(id);
        FakeBody after = tenBlocksFrom(owner, id);
        livesAndTicks(after);
        assertEquals(Optional.of(Gait.SPRINTING), after.walks);
    }

    /** A body walked by input keeps walking until it is let go. Catches a tick that throws and leaves it walking. */
    @Test
    void aTickThatThrowsBeforeItWalksLeavesTheBodyStanding() {
        SessionOwner owner = ownerAt(0);
        FakeBody body = tenBlocksFrom(owner, idOf("throws as it follows"));
        livesAndTicks(body);
        assertEquals(Optional.of(Gait.SPRINTING), body.walks, "the scene: it walks");
        owner.throwOnEveryAskButBeingTold();
        livesAndTicks(body);
        assertEquals(Optional.empty(), body.walks, "after the tick that threw");
        assertEquals(1, count(TICK_THREW), "\"its tick threw\" logged");
    }

    /** No tick comes while it is paused, so nothing else would stop it. */
    @Test
    void aPauseStopsTheBodyWhereItIs() {
        UUID id = idOf("paused");
        FakeBody body = tenBlocksFrom(ownerAt(0), id);
        livesAndTicks(body);
        session.companionOf(id).orElseThrow().pause();
        assertEquals(Optional.empty(), body.walks);
    }

    /** With 10 chunks it keeps up to 128 blocks; its body goes with its area 140 blocks from its owner. */
    @Test
    void aBodyThatGoesWithItsAreaOutOfReachTellsItsOwnerThatItCannotKeepUpUnlessOnHold() {
        assertEquals(List.of(WELCOME, "Ranger cannot keep up with you. They wait at 140 1 0."),
                toldAsItsAreaGoes("follows", Stance.Order.FOLLOW));
        assertEquals(List.of(WELCOME), toldAsItsAreaGoes("holds", Stance.Order.HOLD));
    }

    private List<String> toldAsItsAreaGoes(String name, Stance.Order order) {
        FakeGround ground = new FakeGround().with(WORLD, blocks).notLoaded(WORLD, 8, 0);
        CompanionSession<Owner, SessionCompanion<FakeBody>> own = sessionOn(ground, makerFor);
        SessionOwner owner = ownerAt(0);
        own.joined(idOf(name), owner);
        own.companionOf(idOf(name)).orElseThrow().order(order);
        FakeBody body = bodyOf(own, idOf(name)).orElseThrow();
        body.moveTo(new Standing(new Position(WORLD, 140.5, 1.0, 0.5), NORTH));
        body.goneWithItsChunk();
        own.tick();
        return owner.told();
    }

    @Test
    void aDeadBodyIsNotPosed() {
        SessionOwner owner = ownerAt(0);
        session.joined(idOf("sneaks"), owner);
        FakeBody body = bodyOf(session, idOf("sneaks")).orElseThrow();
        body.killed();
        owner.sneak(true);
        session.tick();
        assertEquals(Pose.STANDING, body.pose(), "dead, the owner sneaks; after the next tick the pose");
    }

    /**
     * A join that finds the companion still there keeps them: the same body, where it stood, and from the next tick
     * they answer the new login, not the old one.
     */
    @Test
    void aSecondJoinKeepsTheCompanionWhoThenAnswersTheNewLogin() {
        UUID id = idOf("second join");
        SessionOwner first = ownerAt(0);
        session.joined(id, first);
        FakeBody body = bodyOf(session, id).orElseThrow();
        body.moveTo(STOOD);
        SessionOwner second = ownerAt(6);
        int from = lines.size();
        session.joined(id, second);
        assertAll(
                () -> assertEquals(1, made.size(), "bodies made by the two joins"),
                () -> assertSame(body, bodyOf(session, id).orElse(null), "the companion's body"),
                () -> assertTrue(body.isInTheWorld(), "the body in the world"),
                () -> assertEquals(STOOD, body.standing(), "where they stand"),
                () -> assertEquals(1, session.companions(), "companions"),
                () -> assertEquals(List.of(STILL_HERE, WELCOME), linesFrom(from), "lines of the second join"),
                () -> assertEquals(List.of(WELCOME), second.told(), "what the new login was told"));
        first.sneak(true);
        session.tick();
        assertEquals(Pose.STANDING, bodyOf(session, id).orElseThrow().pose(), "the old login sneaks; the pose");
        first.sneak(false);
        second.sneak(true);
        session.tick();
        assertEquals(Pose.SNEAKING, bodyOf(session, id).orElseThrow().pose(), "the new login sneaks; the pose");
    }

    /** A new login who throws as they are welcomed is logged, and the companion stays. */
    @Test
    void aSecondJoinWhoseOwnerThrowsOnTheWelcomeIsLoggedAndTheCompanionStays() {
        UUID id = idOf("second join throws");
        session.joined(id, ownerAt(0));
        FakeBody body = bodyOf(session, id).orElseThrow();
        SessionOwner second = ownerAt(0);
        second.throwWhenToldOnce();
        int from = lines.size();
        assertDoesNotThrow(() -> session.joined(id, second), "the second join");
        List<String> logged = linesFrom(from);
        assertAll(
                () -> assertSame(body, bodyOf(session, id).orElse(null), "the companion's body"),
                () -> assertTrue(body.isInTheWorld(), "the body in the world"),
                () -> assertEquals(2, logged.size(), "lines of the second join: " + logged),
                () -> assertEquals(STILL_HERE, logged.getFirst()),
                () -> assertTrue(logged.getLast().startsWith(TELL_THREW), "the last line: " + logged),
                () -> assertEquals(List.of(), second.told(), "what the new login was told"));
    }

    /** A trouble that lasts over a second join is not logged or told again: it is the same companion's. */
    @Test
    void aTroubleThatLastsOverASecondJoinIsNotToldAgain() {
        UUID id = idOf("second join in trouble");
        SessionOwner first = ownerAt(0);
        session.joined(id, first);
        first.throwOnEveryAskButBeingTold();
        session.tick();
        SessionOwner second = ownerAt(0);
        second.throwOnEveryAskButBeingTold();
        session.joined(id, second);
        session.tick();
        assertAll(
                () -> assertEquals(1, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertEquals(List.of(WELCOME, IN_TROUBLE), first.told(), "what the old login was told"),
                () -> assertEquals(List.of(WELCOME), second.told(), "what the new login was told"));
    }

    @Test
    void aJoinWhoseOwnerThrowsLeavesNoCompanionLogsItAndTheOtherCarriesOn() {
        UUID thrower = idOf("thrower");
        UUID other = idOf("other");
        SessionOwner sound = ownerAt(6);
        session.joined(other, sound);
        FakeBody othersBody = bodyOf(session, other).orElseThrow();
        SessionOwner throwing = ownerAt(-6);
        throwing.throwFromPositionAsk(2);
        int madeBefore = made.size();
        int linesBefore = lines.size();
        assertDoesNotThrow(() -> session.joined(thrower, throwing), "the thrower's join");
        List<String> logged = linesFrom(linesBefore);
        assertAll(
                () -> assertFalse(session.hasCompanion(thrower), "the thrower: a companion"),
                () -> assertEquals(madeBefore, made.size(), "bodies made for the thrower"),
                () -> assertEquals(4, logged.size(), "lines of that join: " + logged),
                () -> assertEquals(JOINING, logged.getFirst(), "the first line of that join"),
                () -> assertTrue(logged.get(1).startsWith(JOIN_THREW), "the second line of that join: " + logged),
                () -> assertTrue(logged.get(2).startsWith("HALLONIA|error|unknown|joining|java.lang."), logged.get(2)),
                () -> assertEquals(List.of(COULD_NOT_JOIN), throwing.told(), "what the thrower was told"),
                () -> assertEquals(List.of(WELCOME), sound.told(), "what the other owner was told"));
        List<String> threwAt = new ArrayList<>();
        List<String> notThere = new ArrayList<>();
        for (int tick = 1; tick <= TICKS; tick++) {
            tickNoting(session, tick, threwAt);
            if (bodyOf(session, other).orElse(null) != othersBody || !othersBody.isInTheWorld()) {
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

    /**
     * An owner who throws on every ask but being told, from just after the join, beside one who does not, over 20
     * ticks: no tick throws; the companion is kept, the same body in the world; "its tick threw" is logged once and
     * their owner told the trouble line once; the other owner is told nothing of it and keeps the same body.
     */
    @Test
    void anOwnerWhoThrowsOnTheTickKeepsTheirCompanionIsLoggedAndToldOnceAndTheOtherCarriesOn() {
        UUID thrower = idOf("thrower");
        UUID other = idOf("other");
        SessionOwner throwing = ownerAt(-6);
        SessionOwner sound = ownerAt(6);
        session.joined(thrower, throwing);
        session.joined(other, sound);
        FakeBody throwersBody = bodyOf(session, thrower).orElseThrow();
        FakeBody othersBody = bodyOf(session, other).orElseThrow();
        throwing.throwOnEveryAskButBeingTold();
        List<String> threwAt = new ArrayList<>();
        List<String> notThere = new ArrayList<>();
        for (int tick = 1; tick <= TICKS; tick++) {
            tickNoting(session, tick, threwAt);
            if (bodyOf(session, other).orElse(null) != othersBody || !othersBody.isInTheWorld()) {
                notThere.add("t" + tick);
            }
        }
        assertAll(
                () -> assertEquals(List.of(), threwAt, "the session's ticks that threw"),
                () -> assertEquals(1, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertSame(throwersBody, bodyOf(session, thrower).orElse(null), "the thrower's companion's body"),
                () -> assertTrue(throwersBody.isInTheWorld(), "the thrower's body in the world"),
                () -> assertEquals(List.of(WELCOME, IN_TROUBLE), throwing.told(), "what the thrower was told"),
                () -> assertEquals(List.of(WELCOME), sound.told(), "what the other owner was told"),
                () -> assertEquals(List.of(), notThere, "the other's companion, the same body in the world"));
    }

    /** The trouble over, the companion's tick runs again; a new trouble after a clean tick is logged and told again. */
    @Test
    void afterACleanTickTheCompanionTicksAgainAndANewTroubleIsLoggedAndToldAgain() {
        UUID id = idOf("thrower");
        SessionOwner owner = ownerAt(0);
        session.joined(id, owner);
        FakeBody body = bodyOf(session, id).orElseThrow();
        owner.throwOnEveryAskButBeingTold();
        session.tick();
        session.tick();
        owner.stopThrowing();
        owner.sneak(true);
        session.tick();
        Pose afterTheTrouble = body.pose();
        owner.throwOnEveryAskButBeingTold();
        session.tick();
        assertAll(
                () -> assertEquals(Pose.SNEAKING, afterTheTrouble, "the owner sneaks; the pose after the clean tick"),
                () -> assertEquals(2, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertEquals(List.of(WELCOME, IN_TROUBLE, IN_TROUBLE), owner.told(), "what the owner was told"));
    }

    /** A leave and a new join while the trouble lasts: the new companion's first trouble is logged and told. */
    @Test
    void aNewCompanionsFirstTroubleIsLoggedAndToldThoughTheOldOneWasInTrouble() {
        UUID id = idOf("thrower");
        SessionOwner first = ownerAt(0);
        session.joined(id, first);
        first.throwOnEveryAskButBeingTold();
        session.tick();
        session.left(id);
        SessionOwner second = ownerAt(0);
        session.joined(id, second);
        second.throwOnEveryAskButBeingTold();
        session.tick();
        assertAll(
                () -> assertEquals(2, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertEquals(List.of(WELCOME, IN_TROUBLE), second.told(), "what the new owner was told"));
    }

    /**
     * An owner who throws only on the first line they are told, the welcome: the join does not throw, no companion is
     * left, and the line of a join that threw still reaches them.
     */
    @Test
    void anOwnerWhoThrowsOnTheWelcomeOnlyIsToldTheJoinCouldNotBeMade() {
        UUID id = idOf("throws on the welcome");
        SessionOwner owner = ownerAt(0);
        owner.throwWhenToldOnce();
        assertDoesNotThrow(() -> session.joined(id, owner), "the join");
        assertAll(
                () -> assertEquals(List.of(COULD_NOT_JOIN), owner.told(), "what the owner was told"),
                () -> assertFalse(session.hasCompanion(id), "the owner has a companion"));
    }

    /** An owner who throws as they are told, too: that throw is logged, and the companion is kept. */
    @Test
    void anOwnerWhoThrowsAsTheyAreToldOfTheTroubleIsLoggedAndTheCompanionKept() {
        UUID id = idOf("thrower");
        SessionOwner owner = ownerAt(0);
        session.joined(id, owner);
        owner.throwOnEveryAsk();
        assertDoesNotThrow(session::tick, "the session's tick");
        assertAll(
                () -> assertEquals(1, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertEquals(1, count(TELL_THREW), "\"telling their owner threw\" logged"),
                () -> assertTrue(session.hasCompanion(id), "the thrower has a companion"));
    }

    @Test
    void aBodyThatThrowsAsItIsTakenOutIsLoggedAndALaterLeaveLogsOnlyThat() {
        List<ThrowingBody> bodies = new ArrayList<>();
        CompanionSession<Owner, SessionCompanion<ThrowingBody>> throwingBodies = sessionOn(
                new FakeGround().with(WORLD, blocks),
                name -> standing -> {
                    ThrowingBody body = new ThrowingBody(makerFor.apply(name).make(standing).orElseThrow());
                    bodies.add(body);
                    return Optional.of(body);
                });
        UUID thrower = idOf("thrower");
        UUID other = idOf("other");
        throwingBodies.joined(other, ownerAt(6));
        ThrowingBody othersBody = bodyOf(throwingBodies, other).orElseThrow();
        SessionOwner throwing = ownerAt(-6);
        throwing.throwWhenTold();
        assertDoesNotThrow(() -> throwingBodies.joined(thrower, throwing), "the thrower's join");
        List<String> threwAt = new ArrayList<>();
        List<String> notThere = new ArrayList<>();
        for (int tick = 1; tick <= TICKS; tick++) {
            tickNoting(throwingBodies, tick, threwAt);
            if (bodyOf(throwingBodies, other).orElse(null) != othersBody || !othersBody.isInTheWorld()) {
                notThere.add("t" + tick);
            }
        }
        assertAll(
                () -> assertEquals(List.of(), threwAt, "the session's ticks that threw"),
                () -> assertEquals(1, count(JOIN_THREW), "\"joining threw\" logged"),
                () -> assertEquals(1, count(TAKE_OUT_THREW), "\"taking the body out threw\" logged"),
                () -> assertEquals(1, count(TELL_THREW), "\"telling their owner threw\" logged"),
                () -> assertFalse(throwingBodies.hasCompanion(thrower), "the thrower has a companion"),
                () -> assertEquals(List.of(), notThere, "the other's companion, the same body in the world"));
        int madeBefore = bodies.size();
        throwingBodies.joined(thrower, ownerAt(-6));
        assertEquals(0, bodies.size() - madeBefore,
                "bodies made by a later join for the thrower's id while its first body cannot be removed (issue 447)");
        int linesBefore = lines.size();
        throwingBodies.left(thrower);
        List<String> logged = linesFrom(linesBefore);
        assertAll(
                () -> assertFalse(throwingBodies.hasCompanion(thrower), "after that leave, a companion"),
                () -> assertEquals(List.of(), logged, "lines logged by a leave with no companion"));
    }

    @Test
    void theStopTakesEveryCompanionOutAndALeaveAfterwardsDoesNothing() {
        UUID first = idOf("first");
        UUID second = idOf("second");
        session.joined(first, ownerAt(-6));
        session.joined(second, ownerAt(6));
        List<FakeBody> bodies = List.of(bodyOf(session, first).orElseThrow(), bodyOf(session, second).orElseThrow());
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
     * Two owners who both throw on every ask but being told from just after their joins, and who each leave as they
     * are told of the trouble, so the first companion the tick walks is taken out while the walk goes on, whichever the
     * map gives first: the tick does not throw, and both are taken out.
     */
    @Test
    void theTickWalksACopyOfTheIdsSoACompanionTakenOutDuringItDoesNotBreakIt() {
        SessionOwner one = ownerAt(-6);
        SessionOwner two = ownerAt(6);
        session.joined(idOf("thrower"), one);
        session.joined(idOf("other"), two);
        one.throwOnEveryAskButBeingTold();
        two.throwOnEveryAskButBeingTold();
        one.whenTold(() -> session.left(idOf("thrower")));
        two.whenTold(() -> session.left(idOf("other")));
        assertDoesNotThrow(session::tick, "the session's tick");
        assertAll(
                () -> assertEquals(2, count(TICK_THREW), "\"its tick threw\" logged"),
                () -> assertEquals(0, session.companions(), "companions after the tick"));
    }

    /**
     * A rejoin within 16 blocks of where the body stood, before the expiry: the join rule's row 5, the kept place. The
     * new body stands where the last one stood, facing as it did.
     */
    @Test
    void aRejoinWithin16BlocksBeforeTheExpiryStandsWhereTheLastStoodFacingAsItDid() {
        UUID id = idOf("where it stood");
        visitLeavingAt(session, id, STOOD);
        int from = lines.size();
        session.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(STOOD, standingOf(session, id), "where the new body stands, and its facing"),
                () -> assertEquals(List.of(AT_THE_KEPT_PLACE, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * The join rule's row 3: more than 16 blocks from where it stood, near the owner; exactly 16 counts as within, the
     * join rule's row 5.
     */
    @Test
    void aRejoinMoreThan16BlocksFromWhereItStoodIsBesideTheOwnerAndExactly16IsWithin() {
        UUID far = idOf("more than 16 blocks");
        UUID sixteen = idOf("exactly 16 blocks");
        visitLeavingAt(session, far, STOOD);
        visitLeavingAt(session, sixteen, STOOD);
        double farX = STOOD.at().x() - 16.5;
        double sixteenX = STOOD.at().x() - 16.0;
        int from = lines.size();
        session.joined(far, ownerExactlyAt(WORLD, farX));
        List<String> farLines = linesFrom(from);
        int fromSixteen = lines.size();
        session.joined(sixteen, ownerExactlyAt(WORLD, sixteenX));
        assertAll(
                () -> assertEquals(besideAnOwnerAt(WORLD, farX), standingOf(session, far), "16.5 blocks off"),
                () -> assertEquals(List.of(MORE_THAN_A_CHUNK_AWAY, SPAWNED, WELCOME), farLines),
                () -> assertEquals(STOOD, standingOf(session, sixteen), "exactly 16 blocks off"),
                () -> assertEquals(List.of(AT_THE_KEPT_PLACE, SPAWNED, WELCOME), linesFrom(fromSixteen)));
    }

    /**
     * The join rule's row 4: exactly 30 minutes away by the session's clock counts as expired, near the owner; 29:59
     * does not.
     */
    @Test
    void aRejoinAfterTheExpiryIsBesideTheOwnerAndOneSecondBeforeItIsAtTheKeptPlace() {
        UUID expired = idOf("expired");
        UUID notYet = idOf("not yet expired");
        visitLeavingAt(session, expired, STOOD);
        visitLeavingAt(session, notYet, STOOD);
        now = LEFT.plus(Duration.ofMinutes(30)).minusSeconds(1);
        int fromNotYet = lines.size();
        session.joined(notYet, ownerExactlyAt(WORLD, NEAR_STOOD));
        List<String> notYetLines = linesFrom(fromNotYet);
        now = LEFT.plus(Duration.ofMinutes(30));
        int from = lines.size();
        session.joined(expired, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(STOOD, standingOf(session, notYet), "29:59 away"),
                () -> assertEquals(List.of(AT_THE_KEPT_PLACE, SPAWNED, WELCOME), notYetLines),
                () -> assertEquals(besideAnOwnerAt(WORLD, NEAR_STOOD), standingOf(session, expired), "30:00 away"),
                () -> assertEquals(List.of(AWAY_FOR_THE_EXPIRY, SPAWNED, WELCOME), linesFrom(from)));
    }

    /** The join rule's row 2: the kept place in another world than the owner is in now, near the owner. */
    @Test
    void aRejoinInAnotherWorldThanTheKeptPlaceIsBesideTheOwner() {
        CompanionSession<Owner, SessionCompanion<FakeBody>> twoWorlds = sessionOn(new FakeGround().with(WORLD, blocks)
                .with(OTHER_WORLD, new BlockWorld().floor(-20, -20, 20, 20)), makerFor);
        UUID id = idOf("other world");
        visitLeavingAt(twoWorlds, id, STOOD);
        int from = lines.size();
        twoWorlds.joined(id, ownerExactlyAt(OTHER_WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(besideAnOwnerAt(OTHER_WORLD, NEAR_STOOD), standingOf(twoWorlds, id)),
                () -> assertEquals(List.of(JOINING_IN_ANOTHER_WORLD, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * The join rule's row 5, its last clause: the kept place 15.5 blocks from the owner, but walled over on the owner's
     * side (4 columns along x, 7 along z, 4 blocks high), so its nearest standing place is the column beyond, 16.5 off:
     * near the owner.
     */
    @Test
    void aKeptPlaceWhoseGroundIsBeyond16BlocksOfTheOwnerGivesThePlaceBesideThem() {
        UUID id = idOf("kept ground beyond 16 blocks");
        visitLeavingAt(session, id, STOOD);
        blocks.fill(2, 1, -3, 5, 4, 3);
        double ownerX = STOOD.at().x() - 15.5;
        int from = lines.size();
        session.joined(id, ownerExactlyAt(WORLD, ownerX));
        assertAll(
                () -> assertEquals(besideAnOwnerAt(WORLD, ownerX), standingOf(session, id)),
                () -> assertEquals(List.of(AT_THE_KEPT_PLACE, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * The body goes with its area and the owner leaves before the companion's tick has seen it go: where it stood is
     * kept all the same, and the rejoin within 16 blocks puts the new body there.
     */
    @Test
    void aBodyGoneWithItsAreaBeforeItsTickSawItIsKeptWhereItStood() {
        UUID id = idOf("gone with its area as they left");
        session.joined(id, ownerAt(0));
        FakeBody body = bodyOf(session, id).orElseThrow();
        body.moveTo(STOOD);
        body.goneWithItsChunk();
        session.left(id);
        int from = lines.size();
        session.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(STOOD, standingOf(session, id)),
                () -> assertEquals(List.of(AT_THE_KEPT_PLACE, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * A visit in which the companion never appeared (their owner off the floor, no ground within 16 blocks): the leave
     * forgets what the visit before kept, so the next join is the join rule's row 1.
     */
    @Test
    void aLeaveWhileTheCompanionNeverAppearedForgetsWhatWasKept() {
        UUID id = idOf("never appeared");
        visitLeavingAt(session, id, STOOD);
        session.joined(id, ownerExactlyAt(WORLD, OFF_THE_FLOOR));
        assertTrue(bodyOf(session, id).isEmpty(), "the scene: no body while waiting off the floor");
        session.left(id);
        int from = lines.size();
        session.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(besideAnOwnerAt(WORLD, NEAR_STOOD), standingOf(session, id)),
                () -> assertEquals(List.of(JOINING, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * A companion taken out by a join that threw (made beside an owner 20 blocks from where the first visit's body
     * stood, so a take-out that kept would keep another place), then a leave with no companion: what was kept before
     * stays, so the next join is at the first visit's place.
     */
    @Test
    void aLeaveWithNoCompanionLeavesWhatWasKept() {
        UUID id = idOf("taken out by a trouble");
        visitLeavingAt(session, id, STOOD);
        SessionOwner throwing = ownerExactlyAt(WORLD, FAR_FROM_STOOD);
        throwing.throwWhenTold();
        session.joined(id, throwing);
        assertFalse(session.hasCompanion(id), "the scene: taken out by the trouble of its join");
        session.left(id);
        int from = lines.size();
        session.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(STOOD, standingOf(session, id)),
                () -> assertEquals(List.of(AT_THE_KEPT_PLACE, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * A second leave straight after a leave, as NeoForge posts when a connection drops while the player is switched back
     * to the configuration phase (issue #274): it throws nothing, logs nothing, and what the first leave kept stays, so
     * the next join is at that place.
     */
    @Test
    void aSecondLeaveAfterALeaveLogsNothingAndKeepsWhatTheFirstKept() {
        UUID id = idOf("left twice");
        visitLeavingAt(session, id, STOOD);
        int afterFirst = lines.size();
        assertDoesNotThrow(() -> session.left(id), "the second leave");
        assertAll(
                () -> assertEquals(List.of(), linesFrom(afterFirst), "the second leave: lines logged"),
                () -> assertFalse(session.hasCompanion(id), "after the second leave, the owner has a companion"),
                () -> assertEquals(0, session.companions(), "after the second leave: companions"));
        int from = lines.size();
        session.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(STOOD, standingOf(session, id)),
                () -> assertEquals(List.of(AT_THE_KEPT_PLACE, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * A second join leaves what was kept as it was: with the companion then taken out by a leave whose body throws,
     * which keeps nothing and forgets the first visit's place too (issue 454), the next join has no kept place.
     */
    @Test
    void aSecondJoinLeavesWhatWasKeptAndALeaveThatThrowsThenForgetsIt() {
        CompanionSession<Owner, SessionCompanion<ToggledBody>> toggled = toggledSession(new ArrayList<>());
        UUID id = idOf("second join and the kept place");
        visitLeavingAt(toggled, id, STOOD, ToggledBody::moveTo, ownerAt(0));
        toggled.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        bodyOf(toggled, id).orElseThrow().moveTo(ELSEWHERE);
        toggled.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertEquals(ELSEWHERE, standingOf(toggled, id), "after the second join, where they stand");
        ToggledBody stubborn = bodyOf(toggled, id).orElseThrow();
        stubborn.throwWhenTakenOut();
        toggled.left(id);
        // Its removal is kept and tried again (issue 447): the join that follows is no join until the body is out.
        stubborn.takeOutWorksAgain();
        toggled.tick();
        toggled.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertEquals(besideAnOwnerAt(WORLD, NEAR_STOOD), standingOf(toggled, id), "the next join, no kept place");
    }

    /** The stop forgets every kept place: a join after it is the join rule's row 1. */
    @Test
    void theStopForgetsWhatWasKept() {
        UUID id = idOf("stop forgets");
        visitLeavingAt(session, id, STOOD);
        session.stopping();
        int from = lines.size();
        session.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(besideAnOwnerAt(WORLD, NEAR_STOOD), standingOf(session, id)),
                () -> assertEquals(List.of(JOINING, SPAWNED, WELCOME), linesFrom(from)));
    }

    /**
     * A throw while the last place is read on leaving, on the second visit: it is the leaving's trouble, the companion
     * is taken out, nothing from that visit is kept and the first visit's place is forgotten (issue 454); the
     * other owner is untouched.
     */
    @Test
    void aThrowWhileTheLastPlaceIsReadKeepsNothingFromThatVisit() {
        List<ToggledBody> bodies = new ArrayList<>();
        CompanionSession<Owner, SessionCompanion<ToggledBody>> toggled = toggledSession(bodies);
        UUID id = idOf("throws as its place is read");
        UUID other = idOf("other");
        toggled.joined(other, ownerAt(10));
        ToggledBody othersBody = bodyOf(toggled, other).orElseThrow();
        visitLeavingAt(toggled, id, STOOD, ToggledBody::moveTo, ownerAt(0));
        toggled.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        ToggledBody second = bodyOf(toggled, id).orElseThrow();
        second.moveTo(ELSEWHERE);
        second.throwWhenAskedWhereItStands();
        int from = lines.size();
        toggled.left(id);
        List<String> leaving = linesFrom(from);
        boolean companionAfter = toggled.hasCompanion(id);
        int fromRejoin = lines.size();
        toggled.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(1, leaving.size(), "lines of the leave: " + leaving),
                () -> assertTrue(leaving.getFirst().startsWith(LEAVE_THREW), "the line of the leave: " + leaving),
                () -> assertFalse(companionAfter, "a companion after the leave"),
                () -> assertFalse(second.isInTheWorld(), "the second visit's body in the world"),
                () -> assertSame(othersBody, bodyOf(toggled, other).orElse(null), "the other's body"),
                () -> assertTrue(othersBody.isInTheWorld(), "the other's body in the world"),
                () -> assertEquals(besideAnOwnerAt(WORLD, NEAR_STOOD), standingOf(toggled, id), "the rejoin, no place"),
                () -> assertEquals(List.of(JOINING, SPAWNED, WELCOME), linesFrom(fromRejoin)));
    }

    /**
     * A body that went with its area at health 10, its tick having seen it go; its owner leaves and joins again: the
     * new body has its full health, the fake's maximum, 20.
     */
    @Test
    void aRejoinAfterAHurtBodyWentWithItsAreaHasFullHealth() {
        FakeGround ground = new FakeGround().with(WORLD, blocks);
        CompanionSession<Owner, SessionCompanion<FakeBody>> hurtSession = sessionOn(ground, makerFor);
        UUID id = idOf("hurt body");
        hurtSession.joined(id, ownerAt(0));
        FakeBody hurt = bodyOf(hurtSession, id).orElseThrow();
        hurt.moveTo(IN_ANOTHER_CHUNK);
        hurt.hurtTo(10.0);
        hurt.goneWithItsChunk();
        ground.notLoaded(WORLD, -1, 0);
        hurtSession.tick();
        assertTrue(bodyOf(hurtSession, id).isEmpty(), "the scene: no body while its area is not loaded");
        hurtSession.left(id);
        hurtSession.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertEquals(20.0, bodyOf(hurtSession, id).orElseThrow().health(), "the new body's health");
    }

    /**
     * What the platform does with each new body is called once for each body made, with that body, in the order they
     * were made: the first body, and one made again after the first went with its area.
     */
    @Test
    void theBodyConsumerIsCalledOnceForEachBodyMadeWithThatBody() {
        FakeGround ground = new FakeGround().with(WORLD, blocks);
        List<FakeBody> dressed = new ArrayList<>();
        CompanionSession<Owner, SessionCompanion<FakeBody>> dressing = sessionOn(
                new SessionWords(NAME, LINE_PREFIX, JoinLines::welcome), ground, makerFor, dressed::add);
        UUID id = idOf("dressed body");
        dressing.joined(id, ownerAt(0));
        FakeBody first = bodyOf(dressing, id).orElseThrow();
        assertEquals(List.of(first), dressed, "after the first body: called once, with it");
        first.moveTo(IN_ANOTHER_CHUNK);
        first.goneWithItsChunk();
        ground.notLoaded(WORLD, -1, 0);
        dressing.tick();
        assertTrue(bodyOf(dressing, id).isEmpty(), "the scene: no body while its area is not loaded");
        assertEquals(List.of(first), dressed, "no body made: not called again");
        ground.loadedMeanwhile(WORLD, -1, 0);
        for (int tick = 0; tick < 25 && bodyOf(dressing, id).isEmpty(); tick++) { // the arrival retries 20 ticks on
            dressing.tick();
        }
        FakeBody again = bodyOf(dressing, id).orElseThrow();
        assertEquals(2, made.size(), "the scene: two bodies made");
        assertEquals(List.of(first, again), dressed, "after the body made again: called once more, with it");
    }

    /**
     * On the second visit the body throws as it is taken out on leaving: the take-out's line is logged once, nothing
     * from that visit is kept, the first visit's place is forgotten too (issue 454), and the next join has no kept
     * place.
     */
    @Test
    void aLeaveWhoseBodyThrowsAsItIsTakenOutKeepsNothingFromThatVisit() {
        List<ToggledBody> bodies = new ArrayList<>();
        CompanionSession<Owner, SessionCompanion<ToggledBody>> toggled = toggledSession(bodies);
        UUID id = idOf("throws as it is taken out");
        visitLeavingAt(toggled, id, STOOD, ToggledBody::moveTo, ownerAt(0));
        toggled.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        ToggledBody second = bodyOf(toggled, id).orElseThrow();
        second.moveTo(ELSEWHERE);
        second.throwWhenTakenOut();
        int from = lines.size();
        toggled.left(id);
        List<String> leaving = linesFrom(from);
        second.takeOutWorksAgain();
        toggled.tick();
        int fromRejoin = lines.size();
        toggled.joined(id, ownerExactlyAt(WORLD, NEAR_STOOD));
        assertAll(
                () -> assertEquals(1, leaving.size(), "lines of the leave: " + leaving),
                () -> assertTrue(leaving.getFirst().startsWith(TAKE_OUT_THREW), "the line of the leave: " + leaving),
                () -> assertEquals(besideAnOwnerAt(WORLD, NEAR_STOOD), standingOf(toggled, id), "the rejoin, no place"),
                () -> assertEquals(List.of(JOINING, SPAWNED, WELCOME), linesFrom(fromRejoin)));
    }

    /**
     * A visit: the owner joins at x 0.5, their body is moved to {@code stood}, as a walk would leave it, and they
     * leave, so that place is kept, at the time {@link #LEFT}.
     */
    private static <B extends BodyLife & BodyPose & SteeredBody> void visitLeavingAt(
            CompanionSession<Owner, SessionCompanion<B>> on, UUID id, Standing stood, BiConsumer<B, Standing> move,
            SessionOwner owner) {
        on.joined(id, owner);
        move.accept(bodyOf(on, id).orElseThrow(), stood);
        on.left(id);
    }

    private void visitLeavingAt(CompanionSession<Owner, SessionCompanion<FakeBody>> on, UUID id, Standing stood) {
        visitLeavingAt(on, id, stood, FakeBody::moveTo, ownerAt(0));
    }

    private static <B extends BodyLife & BodyPose & SteeredBody> Standing standingOf(
            CompanionSession<Owner, SessionCompanion<B>> on, UUID id) {
        return bodyOf(on, id).map(BodyState::standing).orElse(null);
    }

    /** An owner standing at exactly this x, on the floor, at z 0.5, facing as every test owner does. */
    private SessionOwner ownerExactlyAt(String world, double x) {
        return new SessionOwner(new Position(world, x, 1.0, 0.5), lines);
    }

    /**
     * Beside an owner at this x and z 0.5 facing yaw 0, by the core's rule for it: the middle of the block 2 in front
     * of them, along +z, facing them.
     */
    private static Standing besideAnOwnerAt(String world, double x) {
        return new Standing(new Position(world, Math.floor(x) + 0.5, 1.0, 2.5), new Facing(180.0F, 0.0F));
    }

    private CompanionSession<Owner, SessionCompanion<ToggledBody>> toggledSession(List<ToggledBody> bodies) {
        return sessionOn(new FakeGround().with(WORLD, blocks), name -> standing -> {
            ToggledBody body = new ToggledBody(makerFor.apply(name).make(standing).orElseThrow());
            bodies.add(body);
            return Optional.of(body);
        });
    }

    /** One tick of the session; a throw is noted as "t" and the tick, then the trouble, and not passed on. */
    private static void tickNoting(CompanionSession<?, ?> session, int tick, List<String> threwAt) {
        try {
            session.tick();
        } catch (RuntimeException trouble) {
            threwAt.add("t" + tick + " " + trouble);
        }
    }

    /**
     * An owner as the session checks' own: where they stand (facing north), whether they sneak, and the chat lines they
     * are told, which go into the test's one list and their own. It can be made to throw: from a given ask of its
     * position on, on every ask from now on, on every ask but being told, or only when told; and to do something when
     * told.
     */
    private static final class SessionOwner implements Owner {
        private final Position at;
        private final List<String> lines;
        private boolean sneaking;
        private final List<String> told = new ArrayList<>();
        private int positionsBeforeThrowing = Integer.MAX_VALUE;
        private boolean throwing;
        private boolean throwingWhenTold;
        private boolean throwingWhenToldOnce;
        private boolean throwingWhenAskedIfSneaking;
        private Runnable whenTold = () -> {
        };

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

        /** Every ask from now on throws, being told included. */
        void throwOnEveryAsk() {
            throwing = true;
            throwingWhenTold = true;
        }

        /** Every ask from now on throws but being told. */
        void throwOnEveryAskButBeingTold() {
            throwing = true;
        }

        /** The next line they are told throws; nothing else does. */
        void throwWhenToldOnce() {
            throwingWhenToldOnce = true;
        }

        /** Being told throws from now on; nothing else does. */
        void throwWhenTold() {
            throwingWhenTold = true;
        }

        /** Only the ask whether they sneak throws from now on, the one that reaches the pose and no more. */
        void throwWhenAskedIfSneaking() {
            throwingWhenAskedIfSneaking = true;
        }

        void stopThrowing() {
            throwing = false;
            throwingWhenTold = false;
            throwingWhenAskedIfSneaking = false;
        }

        /** Run after each line they are told. */
        void whenTold(Runnable action) {
            whenTold = action;
        }

        /** The lines they were told, in order. */
        List<String> told() {
            return List.copyOf(told);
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
            if (throwingWhenAskedIfSneaking) {
                throw new IllegalStateException("the test's owner throws when asked if they sneak");
            }
            return sneaking;
        }

        @Override
        public void tell(String line) {
            if (throwingWhenTold || throwingWhenToldOnce) {
                throwingWhenToldOnce = false;
                throw new IllegalStateException("the test's owner throws when told");
            }
            lines.add(line);
            told.add(line);
            whenTold.run();
        }

        private void ask() {
            if (throwing) {
                throw new IllegalStateException("the test's owner throws at every ask");
            }
        }
    }

    /** A fake body that throws when it is taken out of the world, and is not taken out. */
    private record ThrowingBody(FakeBody body) implements BodyLife, BodyPose, SteeredBody {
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

        @Override
        public boolean isOnTheGround() {
            return body.isOnTheGround();
        }

        @Override
        public boolean isInWater() {
            return body.isInWater();
        }

        @Override
        public int ageInTicks() {
            return body.ageInTicks();
        }

        @Override
        public long gameTime() {
            return body.gameTime();
        }

        @Override
        public int simulationDistanceInChunks() {
            return body.simulationDistanceInChunks();
        }

        @Override
        public void face(Facing facing) {
            body.face(facing);
        }

        @Override
        public void jump(boolean jumps) {
            body.jump(jumps);
        }

        @Override
        public void walk(float yaw, Gait gait) {
            body.walk(yaw, gait);
        }

        @Override
        public void stopWalking() {
            body.stopWalking();
        }
    }

    /** A fake body that can be made to throw when asked where it stands, or when it is taken out (and is not). */
    private static final class ToggledBody implements BodyLife, BodyPose, SteeredBody {
        private final FakeBody body;
        private boolean throwsOnStanding;
        private boolean throwsOnTakeOut;

        ToggledBody(FakeBody body) {
            this.body = body;
        }

        void throwWhenAskedWhereItStands() {
            throwsOnStanding = true;
        }

        void throwWhenTakenOut() {
            throwsOnTakeOut = true;
        }

        void takeOutWorksAgain() {
            throwsOnTakeOut = false;
        }

        void moveTo(Standing place) {
            body.moveTo(place);
        }

        @Override
        public void takeOutOfTheWorld() {
            if (throwsOnTakeOut) {
                throw new IllegalStateException("the test's body throws when taken out");
            }
            body.takeOutOfTheWorld();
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
            if (throwsOnStanding) {
                throw new IllegalStateException("the test's body throws when asked where it stands");
            }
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

        @Override
        public boolean isOnTheGround() {
            return body.isOnTheGround();
        }

        @Override
        public boolean isInWater() {
            return body.isInWater();
        }

        @Override
        public int ageInTicks() {
            return body.ageInTicks();
        }

        @Override
        public long gameTime() {
            return body.gameTime();
        }

        @Override
        public int simulationDistanceInChunks() {
            return body.simulationDistanceInChunks();
        }

        @Override
        public void face(Facing facing) {
            body.face(facing);
        }

        @Override
        public void jump(boolean jumps) {
            body.jump(jumps);
        }

        @Override
        public void walk(float yaw, Gait gait) {
            body.walk(yaw, gait);
        }

        @Override
        public void stopWalking() {
            body.stopWalking();
        }
    }
}
