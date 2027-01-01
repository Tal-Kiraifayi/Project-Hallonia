package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * A companion whose tick keeps failing is replaced by a new one, in the session, over the core's fakes. The tick's
 * throws come from the owner's ask whether they sneak, which reaches only the pose. Expected values are the rules: 100
 * throws in a row give a new body, 100 more a replacement companion, 100 more only a log line, and 1200 clean ticks in
 * a row end the trouble; the replacement stands where the old one stood, at its health, in its seat, and goes on with
 * its trouble; the owner is told each line once; the listener hears the old one end and the new one made.
 */
class CompanionSessionReplacementTest {
    private static final String WORLD = "world";
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    private static final String NAME = "Ranger";
    private static final String LINE = "HALLONIA|demo|Ranger|";
    private static final UUID ID = UUID.nameUUIDFromBytes("fails".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final UUID OTHER = UUID.nameUUIDFromBytes("sound".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final String REPLACED_TOLD = "Ranger could not recover, so a new Ranger has taken their place."
            + " They have everything the old one carried.";
    private static final String RESET_TOLD = "Ranger kept running into a problem and was reset on the spot."
            + " They still have everything they carry.";
    private static final String IN_TROUBLE = "Ranger has run into a problem and may not respond.";
    private static final String STILL = LINE + "its tick still throws with its new body: nothing more is done about it";
    private static final String RESET_LOGGED = LINE + "its tick kept throwing: it was given a new body where it stood";
    private static final String REPLACED_LOGGED = LINE + "its tick kept throwing: a new companion has taken its place";
    private static final String NOT_REPLACED = LINE + "its tick kept throwing: a new companion in its place did not"
            + " work";
    private static final String TELL_THREW = LINE + "telling their owner threw: ";
    private static final String LISTENER_THREW = LINE + "telling the listener threw: ";
    private static final Standing MOVED = new Standing(new Position(WORLD, 6.5, 1.0, -3.5), new Facing(37.0F, 20.0F));

    /** How the maker answers the next replacement. */
    private enum Answer { REAL, EMPTY, THROWS }

    private final List<String> lines = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();
    private final List<OwnerSeat<Owner>> seats = new ArrayList<>();
    private final List<String> done = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    private Answer answer = Answer.REAL;
    private boolean listenerThrows;
    private Consumer<FakeBody> staging = body -> {
    };
    private Consumer<FakeBody> onBodyMade = body -> {
    };
    private final SessionWords words = new SessionWords(NAME, "HALLONIA|demo|", JoinLines::welcome);
    private final MemberMaker<Owner, SessionCompanion<FakeBody>> real = SessionCompanion.maker(words,
            name -> at -> {
                FakeBody body = new FakeBody("body " + (made.size() + 1), at, done);
                made.add(body);
                staging.accept(body);
                return Optional.of(body);
            }, new FakeGround().with(WORLD, new BlockWorld().floor(-20, -20, 20, 20)), WayTurns.unlimited(),
            body -> onBodyMade.accept(body), FakeReturnWorld::new, lines::add);
    private final MemberMaker<Owner, SessionCompanion<FakeBody>> staged = new MemberMaker<>() {
        @Override
        public SessionCompanion<FakeBody> make(OwnerSeat<Owner> owner) {
            return real.make(owner);
        }

        @Override
        public Optional<Replacement<SessionCompanion<FakeBody>>> makeInPlaceOf(OwnerSeat<Owner> owner,
                SessionCompanion<FakeBody> old) {
            return switch (answer) {
                case REAL -> real.makeInPlaceOf(owner, old);
                case EMPTY -> Optional.empty();
                case THROWS -> throw new IllegalStateException("staged: the maker throws");
            };
        }

        @Override
        public Optional<Staged> stage(SessionCompanion<FakeBody> next, SessionCompanion<FakeBody> old) {
            return Optional.of(Staged.nothingToKeep());
        }
    };
    private final CompanionSession<Owner, SessionCompanion<FakeBody>> session = new CompanionSession<>(words, staged,
            new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), new SessionListener<>() {
                @Override
                public void made(UUID id, SessionCompanion<FakeBody> member, OwnerSeat<Owner> owner, Made how) {
                    heard.add("made " + id.equals(ID) + " " + how);
                    seats.add(owner);
                    if (listenerThrows) {
                        throw new IllegalStateException("staged: the listener throws");
                    }
                }

                @Override
                public void ended(UUID id, Ended how) {
                    heard.add("ended " + id.equals(ID) + " " + how);
                    if (listenerThrows) {
                        throw new IllegalStateException("staged: the listener throws");
                    }
                }
            }, lines::add, Duration.ZERO, () -> Instant.EPOCH);

    private final SessionOwner owner = new SessionOwner();

    private FakeBody joined() {
        session.joined(ID, owner);
        owner.throwWhenAskedIfSneaking = true;
        return body();
    }

    private FakeBody body() {
        return session.companionOf(ID).flatMap(SessionCompanion::body).orElseThrow();
    }

    private void tickTimes(int times) {
        for (int i = 0; i < times; i++) {
            session.tick();
        }
    }

    private long logged(String start) {
        return lines.stream().filter(line -> line.startsWith(start)).count();
    }

    private long inTheWorld() {
        return made.stream().filter(FakeBody::isInTheWorld).count();
    }

    @Test
    void theLadderGoesOneBodyOneCompanionThenOnlyALogLineAndTheOwnerIsToldEachLineOnce() {
        FakeBody first = joined();
        SessionCompanion<FakeBody> firstCompanion = session.companionOf(ID).orElseThrow();
        tickTimes(99);
        assertSame(first, body(), "the body after 99");
        tickTimes(1);
        FakeBody second = body();
        assertNotSame(first, second, "the body after 100");
        assertSame(firstCompanion, session.companionOf(ID).orElseThrow(), "the companion after 100");
        tickTimes(99);
        assertSame(second, body(), "the body after 199");
        assertSame(firstCompanion, session.companionOf(ID).orElseThrow(), "the companion after 199");
        tickTimes(1);
        SessionCompanion<FakeBody> replacement = session.companionOf(ID).orElseThrow();
        assertNotSame(firstCompanion, replacement, "the companion after 200");
        assertNotSame(second, body(), "the body after 200");
        assertEquals(0, logged(STILL), "still throwing logged after 299");
        tickTimes(99);
        assertEquals(0, logged(STILL), "still throwing logged after 299");
        tickTimes(1);
        assertEquals(1, logged(STILL), "still throwing logged after 300");
        tickTimes(700);
        assertAll(
                () -> assertSame(replacement, session.companionOf(ID).orElseThrow(), "the companion after 1000"),
                () -> assertEquals(1, logged(STILL), "still throwing logged after 1000"),
                () -> assertEquals(3, made.size(), "bodies made in all"),
                () -> assertEquals(1, inTheWorld(), "bodies in the world"),
                () -> assertEquals(1, owner.told(IN_TROUBLE), "the trouble line told"),
                () -> assertEquals(1, owner.told(RESET_TOLD), "the reset line told"),
                () -> assertEquals(1, owner.told(REPLACED_TOLD), "the replacement line told"),
                () -> assertEquals(1, logged(RESET_LOGGED), "the reset line logged"),
                () -> assertEquals(1, logged(REPLACED_LOGGED), "the replacement line logged"),
                () -> assertEquals(1, session.companions(), "companions in the session"));
    }

    @Test
    void theReplacementStandsWhereTheOldOneStoodWithItsHealthAndOnlyItsBodyIsInTheWorld() {
        FakeBody first = joined();
        tickTimes(100);
        FakeBody second = body();
        second.moveTo(MOVED);
        second.hurtTo(9.0);
        tickTimes(100);
        FakeBody third = body();
        assertAll(
                () -> assertNotSame(second, third, "the body"),
                () -> assertEquals(MOVED, third.standing(), "where it stands"),
                () -> assertEquals(9.0, third.health(), "its health"),
                () -> assertFalse(first.isInTheWorld(), "the first body in the world"),
                () -> assertFalse(second.isInTheWorld(), "the second body in the world"),
                () -> assertEquals(1, inTheWorld(), "bodies in the world"));
    }

    /** Catches a replacement that follows again when its old companion was told to hold. */
    @Test
    void theReplacementGoesOnWithTheOrder() {
        joined();
        session.companionOf(ID).orElseThrow().order(Stance.Order.HOLD);
        tickTimes(200);
        FakeBody third = body();
        third.moveTo(new Standing(new Position(WORLD, 15.5, 1.0, 0.5), NORTH));
        third.lives();
        session.tick();
        assertAll(
                () -> assertEquals(3, made.size(), "the scene: a replacement was made"),
                () -> assertEquals(Optional.empty(), third.walks, "on hold, its owner far off"));
    }

    @Test
    void theListenerHearsTheOldOneEndThenTheNewOneMadeInTheSameSeat() {
        joined();
        tickTimes(200);
        assertEquals(List.of("made true JOINED", "ended true REPLACED", "made true REPLACED"), heard);
        assertSame(seats.get(0), seats.get(1), "the seat of the new one");
        session.stopping();
        assertEquals("ended true SERVER_STOP", heard.getLast(), "the stop ends the new one");
    }

    @Test
    void theReplacementAnswersTheOwnersNextLoginInTheSameSeat() {
        joined();
        tickTimes(200);
        SessionOwner second = new SessionOwner();
        session.joined(ID, second);
        owner.throwWhenAskedIfSneaking = false;
        second.sneaking = true;
        session.tick();
        assertEquals(Pose.SNEAKING, body().pose(), "the pose follows the new login");
    }

    @Test
    void aMakerThatAnswersEmptyLeavesTheOldCompanionTickedAndTheLogSaysSoOnce() {
        joined();
        tickTimes(100);
        SessionCompanion<FakeBody> old = session.companionOf(ID).orElseThrow();
        FakeBody second = body();
        answer = Answer.EMPTY;
        tickTimes(100);
        assertAll(
                () -> assertSame(old, session.companionOf(ID).orElseThrow(), "the companion"),
                () -> assertSame(second, body(), "the body"),
                () -> assertTrue(second.isInTheWorld(), "the body in the world"),
                () -> assertEquals(1, logged(NOT_REPLACED), "the did-not-work line logged"),
                () -> assertEquals(0, owner.told(REPLACED_TOLD), "the replacement line told"),
                () -> assertEquals(List.of("made true JOINED"), heard, "what the listener heard"));
        tickTimes(100);
        assertAll(
                () -> assertEquals(1, logged(STILL), "still throwing logged, so it was ticked all the while"),
                () -> assertEquals(1, logged(NOT_REPLACED), "the did-not-work line logged"),
                () -> assertEquals(2, made.size(), "bodies made"));
    }

    @Test
    void aMakerThatThrowsLeavesTheOldCompanionAndTheLogNamesWhatThrew() {
        joined();
        tickTimes(100);
        SessionCompanion<FakeBody> old = session.companionOf(ID).orElseThrow();
        answer = Answer.THROWS;
        tickTimes(100);
        assertAll(
                () -> assertSame(old, session.companionOf(ID).orElseThrow(), "the companion"),
                () -> assertEquals(1, logged(NOT_REPLACED + ": java.lang.IllegalStateException: staged: the maker"
                        + " throws"), "the did-not-work line logged, with what threw"),
                () -> assertEquals(0, owner.told(REPLACED_TOLD), "the replacement line told"),
                () -> assertEquals(List.of("made true JOINED"), heard, "what the listener heard"));
    }

    @Test
    void aNewBodyTheWorldRefusesLeavesTheOldCompanionItsBodyAndTheNewBodyIsTakenOut() {
        joined();
        tickTimes(100);
        FakeBody second = body();
        staging = FakeBody::goneWithItsChunk;
        tickTimes(100);
        assertAll(
                () -> assertSame(second, body(), "the body"),
                () -> assertTrue(second.isInTheWorld(), "the old body in the world"),
                () -> assertEquals(3, made.size(), "bodies made"),
                () -> assertFalse(made.get(2).isInTheWorld(), "the refused body in the world"),
                () -> assertEquals(1, logged(NOT_REPLACED), "the did-not-work line logged"),
                () -> assertEquals(0, owner.told(REPLACED_TOLD), "the replacement line told"));
    }

    @Test
    void anOldBodyThatThrowsAsItIsTakenOutLeavesTheOldCompanionAndTakesTheNewBodyOut() {
        joined();
        tickTimes(100);
        FakeBody second = body();
        second.refusesTakeOut = true;
        SessionCompanion<FakeBody> old = session.companionOf(ID).orElseThrow();
        tickTimes(100);
        assertAll(
                () -> assertSame(old, session.companionOf(ID).orElseThrow(), "the companion"),
                () -> assertSame(second, body(), "the body"),
                () -> assertTrue(second.isInTheWorld(), "the old body in the world"),
                () -> assertFalse(made.get(2).isInTheWorld(), "the new body in the world"),
                () -> assertEquals(1, logged(NOT_REPLACED + ": java.lang.IllegalStateException: staged: no body can"
                        + " be taken out"), "the did-not-work line logged, with what threw"),
                () -> assertEquals(0, owner.told(REPLACED_TOLD), "the replacement line told"));
    }

    @Test
    void aHandOverThatThrowsDoesNotUndoTheReplacementAndIsLogged() {
        joined();
        tickTimes(100);
        onBodyMade = body -> {
            throw new IllegalStateException("staged: the platform throws");
        };
        tickTimes(100);
        assertAll(
                () -> assertSame(made.get(2), body(), "the body"),
                () -> assertTrue(made.get(2).isInTheWorld(), "the new body in the world"),
                () -> assertFalse(made.get(1).isInTheWorld(), "the old body in the world"),
                () -> assertEquals(1, logged(LINE + "telling the new body's companion after taking the place of the"
                        + " old body threw; nothing is undone: java.lang.IllegalStateException: staged: the platform"
                        + " throws"), "the throw logged"),
                () -> assertEquals(1, owner.told(REPLACED_TOLD), "the replacement line told"),
                () -> assertEquals(0, logged(NOT_REPLACED), "the did-not-work line logged"));
    }

    @Test
    void aListenerThatThrowsDoesNotStopTheReplacement() {
        joined();
        tickTimes(100);
        listenerThrows = true;
        tickTimes(100);
        assertAll(
                () -> assertSame(made.get(2), body(), "the body"),
                () -> assertEquals(2, logged(LISTENER_THREW), "the listener's throws logged"),
                () -> assertEquals(1, owner.told(REPLACED_TOLD), "the replacement line told"),
                () -> assertEquals(1, logged(REPLACED_LOGGED), "the replacement line logged"));
    }

    @Test
    void anOwnerThatThrowsAsTheyAreToldDoesNotStopTheReplacement() {
        joined();
        tickTimes(100);
        owner.throwsWhenTold = true;
        tickTimes(100);
        assertAll(
                () -> assertSame(made.get(2), body(), "the body"),
                () -> assertTrue(made.get(2).isInTheWorld(), "the new body in the world"),
                () -> assertEquals(1, logged(TELL_THREW + "java.lang.IllegalStateException: staged: the owner throws"),
                        "the owner's throw logged"),
                () -> assertEquals(1, logged(REPLACED_LOGGED), "the replacement line logged"),
                () -> assertEquals(List.of("made true JOINED", "ended true REPLACED", "made true REPLACED"), heard));
    }

    @Test
    void aLeaveRightAfterAReplacementTakesTheNewBodyOut() {
        joined();
        tickTimes(200);
        FakeBody third = body();
        session.left(ID);
        assertAll(
                () -> assertFalse(third.isInTheWorld(), "the new body in the world"),
                () -> assertFalse(session.hasCompanion(ID), "a companion"),
                () -> assertEquals("ended true LEFT", heard.getLast(), "the listener's last"),
                () -> assertEquals(0, inTheWorld(), "bodies in the world"));
    }

    @Test
    void theStopRightAfterAReplacementTakesTheNewBodyOutOnce() {
        joined();
        tickTimes(200);
        FakeBody third = body();
        session.stopping();
        assertAll(
                () -> assertFalse(third.isInTheWorld(), "the new body in the world"),
                () -> assertEquals(1, done.stream().filter("body 3 taken out"::equals).count(), "taken out"),
                () -> assertEquals(0, logged(LINE + "taking the body out threw"), "a take-out throw logged"));
    }

    @Test
    void freshRightAfterAReplacementEndsTheNewOneAndMakesAnotherBesideTheOwner() {
        joined();
        tickTimes(200);
        FakeBody third = body();
        SessionCompanion<FakeBody> replacement = session.companionOf(ID).orElseThrow();
        owner.throwWhenAskedIfSneaking = false;
        SessionCompanion<FakeBody> fresh = session.fresh(ID, owner);
        assertAll(
                () -> assertNotSame(replacement, fresh, "the companion"),
                () -> assertFalse(third.isInTheWorld(), "the replacement's body in the world"),
                () -> assertEquals(1, inTheWorld(), "bodies in the world"),
                () -> assertEquals(List.of("made true JOINED", "ended true REPLACED", "made true REPLACED",
                        "ended true FRESH", "made true FRESH"), heard));
    }

    @Test
    void theThirdHundredThrowsOnlyLogAndNothingMoreIsMadeOrTold() {
        joined();
        tickTimes(200);
        int toldBefore = owner.toldCount();
        int madeBefore = made.size();
        tickTimes(100);
        assertAll(
                () -> assertEquals(1, logged(STILL), "still throwing logged"),
                () -> assertEquals(madeBefore, made.size(), "bodies made"),
                () -> assertEquals(toldBefore, owner.toldCount(), "lines told"),
                () -> assertEquals(3, heard.size(), "what the listener heard"));
    }

    @Test
    void aCleanMinuteAfterTheFirstResetEndsTheTroubleSoTheNextHundredThrowsResetAgain() {
        joined();
        tickTimes(100);
        owner.throwWhenAskedIfSneaking = false;
        tickTimes(1200);
        owner.throwWhenAskedIfSneaking = true;
        tickTimes(100);
        assertAll(
                () -> assertEquals(3, made.size(), "bodies made"),
                () -> assertEquals(2, logged(RESET_LOGGED), "the reset line logged"),
                () -> assertEquals(0, logged(REPLACED_LOGGED), "the replacement line logged"),
                () -> assertEquals(List.of("made true JOINED"), heard, "what the listener heard"));
    }

    @Test
    void aCleanMinuteAfterTheReplacementEndsTheTroubleSoTheNextHundredThrowsResetTheReplacement() {
        joined();
        tickTimes(200);
        SessionCompanion<FakeBody> replacement = session.companionOf(ID).orElseThrow();
        owner.throwWhenAskedIfSneaking = false;
        tickTimes(1200);
        owner.throwWhenAskedIfSneaking = true;
        tickTimes(100);
        assertAll(
                () -> assertSame(replacement, session.companionOf(ID).orElseThrow(), "the companion"),
                () -> assertEquals(4, made.size(), "bodies made"),
                () -> assertEquals(2, logged(RESET_LOGGED), "the reset line logged"),
                () -> assertEquals(1, logged(REPLACED_LOGGED), "the replacement line logged"));
    }

    @Test
    void elevenHundredNinetyNineCleanTicksAfterTheReplacementEndNothing() {
        joined();
        tickTimes(200);
        owner.throwWhenAskedIfSneaking = false;
        tickTimes(1199);
        owner.throwWhenAskedIfSneaking = true;
        tickTimes(100);
        assertAll(
                () -> assertEquals(1, logged(STILL), "still throwing logged"),
                () -> assertEquals(3, made.size(), "bodies made"));
    }

    @Test
    void anotherOwnersCompanionIsNotTouchedByTheLadder() {
        joined();
        SessionOwner sound = new SessionOwner();
        session.joined(OTHER, sound);
        FakeBody soundBody = session.companionOf(OTHER).flatMap(SessionCompanion::body).orElseThrow();
        SessionCompanion<FakeBody> soundCompanion = session.companionOf(OTHER).orElseThrow();
        tickTimes(300);
        assertAll(
                () -> assertSame(soundCompanion, session.companionOf(OTHER).orElseThrow(), "the other's companion"),
                () -> assertSame(soundBody, session.companionOf(OTHER).flatMap(SessionCompanion::body).orElseThrow(),
                        "the other's body"),
                () -> assertTrue(soundBody.isInTheWorld(), "the other's body in the world"),
                () -> assertEquals(List.of("Ranger is your companion."), sound.toldAll(), "the other owner told"),
                () -> assertEquals(4, made.size(), "bodies made: three for the failing one, one for the other"),
                () -> assertEquals(2, inTheWorld(), "bodies in the world"));
    }

    @Test
    void theKeptPlaceAndTheOwnersLoginAreAsTheyWereAfterAReplacement() {
        session.joined(ID, owner);
        FakeBody before = body();
        before.moveTo(MOVED);
        session.left(ID);
        Optional<Standing> kept = session.keptPlaceOf(ID);
        assertTrue(kept.isPresent(), "a place kept at the leave");
        session.joined(ID, owner);
        owner.throwWhenAskedIfSneaking = true;
        tickTimes(200);
        assertEquals(kept, session.keptPlaceOf(ID), "the kept place after the replacement");
    }

    @Test
    void aCompanionAsksOnceUntilItIsAskedAndAMakerWithoutTheWayAnswersEmpty() {
        OwnerSeat<Owner> seat = new OwnerSeat<>(owner);
        SessionCompanion<FakeBody> companion = real.make(seat);
        companion.arriveBesideOwner();
        owner.throwWhenAskedIfSneaking = true;
        for (int i = 0; i < 199; i++) {
            assertThrows(IllegalStateException.class, companion::tick);
        }
        assertFalse(companion.asksToBeReplaced(), "asks after 199 throws");
        assertThrows(IllegalStateException.class, companion::tick);
        assertTrue(companion.asksToBeReplaced(), "asks after 200 throws");
        assertFalse(companion.asksToBeReplaced(), "asks when asked a second time");
        MemberMaker<Owner, SessionMember> plain = ignored -> null;
        assertEquals(Optional.empty(), plain.makeInPlaceOf(seat, null), "what a maker without the way answers");
    }

    /** A companion that is only a name, to see what the session does with the old one as it is replaced. */
    private static final class Plain implements SessionMember {
        private final String called;
        private final List<String> calls;
        boolean asks;
        boolean removeThrows;

        Plain(String called, List<String> calls) {
            this.called = called;
            this.calls = calls;
        }

        @Override
        public void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
        }

        @Override
        public void arriveBesideOwner() {
        }

        @Override
        public Optional<Standing> lastPlace() {
            return Optional.empty();
        }

        @Override
        public void tick() {
            calls.add(called + " ticked");
        }

        @Override
        public void pause() {
        }

        @Override
        public void startsToLeave() {
        }

        @Override
        public boolean putAway() {
            return true;
        }

        @Override
        public void comesBack() {
        }

        @Override
        public boolean asksToBeReplaced() {
            boolean now = asks;
            asks = false;
            return now;
        }

        @Override
        public void remove() {
            calls.add(called + " removed");
            if (removeThrows) {
                throw new IllegalStateException("staged: remove throws");
            }
        }
    }

    private List<String> plainCalls(boolean removeThrows) {
        List<String> calls = new ArrayList<>();
        List<Plain> companions = new ArrayList<>();
        MemberMaker<Owner, Plain> plainMaker = new MemberMaker<>() {
            @Override
            public Plain make(OwnerSeat<Owner> seat) {
                Plain plain = new Plain("old", calls);
                plain.removeThrows = removeThrows;
                companions.add(plain);
                return plain;
            }

            @Override
            public Optional<Replacement<Plain>> makeInPlaceOf(OwnerSeat<Owner> seat, Plain old) {
                Plain next = new Plain("new", calls);
                companions.add(next);
                return Optional.of(new Replacement<>(next, "the line"));
            }
        };
        CompanionSession<Owner, Plain> plains = new CompanionSession<>(words, plainMaker,
                new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), new SessionListener<>() {
                    @Override
                    public void made(UUID id, Plain member, OwnerSeat<Owner> seat, Made how) {
                        calls.add("made " + how);
                    }

                    @Override
                    public void ended(UUID id, Ended how) {
                        calls.add("ended " + how);
                    }
                }, lines::add, Duration.ZERO, () -> Instant.EPOCH);
        plains.joined(ID, owner);
        calls.clear();
        companions.getFirst().asks = true;
        plains.tick();
        plains.tick();
        return calls;
    }

    @Test
    void theOldCompanionIsRemovedOnItsOwnAfterTheNewOneIsMadeAndThenOnlyTheNewOneIsTicked() {
        assertEquals(List.of("old ticked", "ended REPLACED", "made REPLACED", "old removed", "new ticked"),
                plainCalls(false));
        assertEquals(1, owner.told("the line"), "the owner told the maker's line");
    }

    @Test
    void anOldCompanionThatThrowsAsItIsRemovedIsLoggedAndTheReplacementStands() {
        // The old one's body is tried again on the next tick (issue 447), before the new one is ticked.
        assertEquals(List.of("old ticked", "ended REPLACED", "made REPLACED", "old removed", "old removed",
                "new ticked"), plainCalls(true));
        assertEquals(1, logged(LINE + "taking the old companion out after replacing it threw; it is kept and taken out"
                + " again: java.lang.IllegalStateException: staged: remove throws"), "the throw logged");
        assertEquals(1, owner.told("the line"), "the owner told the maker's line");
    }

    /** A test owner: where they stand, whether they sneak, and what throws. */
    /** A member that asks to be replaced and, in its own tick, does what the test says. */
    private static final class Leaver implements SessionMember {
        Runnable inItsTick = () -> {
        };
        int removed;

        @Override
        public void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
        }

        @Override
        public void arriveBesideOwner() {
        }

        @Override
        public Optional<Standing> lastPlace() {
            return Optional.empty();
        }

        @Override
        public void tick() {
            inItsTick.run();
        }

        @Override
        public void pause() {
        }

        @Override
        public void startsToLeave() {
        }

        @Override
        public boolean putAway() {
            return true;
        }

        @Override
        public void comesBack() {
        }

        @Override
        public boolean asksToBeReplaced() {
            return true;
        }

        @Override
        public void remove() {
            removed++;
        }
    }

    @Test
    void aCompanionThatLeavesTheSessionDuringItsOwnTickIsNotReplacedAndDoesNotComeBack() {
        Leaver leaver = new Leaver();
        List<Leaver> replacements = new ArrayList<>();
        int[] asked = new int[1];
        MemberMaker<Owner, Leaver> maker = new MemberMaker<>() {
            @Override
            public Leaver make(OwnerSeat<Owner> seat) {
                return leaver;
            }

            @Override
            public Optional<Replacement<Leaver>> makeInPlaceOf(OwnerSeat<Owner> seat, Leaver old) {
                asked[0]++;
                Leaver next = new Leaver();
                replacements.add(next);
                return Optional.of(new Replacement<>(next, "replaced"));
            }
        };
        CompanionSession<Owner, Leaver> own = new CompanionSession<>(words, maker,
                new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), new SessionListener<>() {
                    @Override
                    public void made(UUID id, Leaver member, OwnerSeat<Owner> seat, Made how) {
                        heard.add("made " + how);
                    }

                    @Override
                    public void ended(UUID id, Ended how) {
                        heard.add("ended " + how);
                    }
                }, lines::add, Duration.ZERO, () -> Instant.EPOCH);
        own.joined(ID, owner);
        leaver.inItsTick = () -> own.left(ID);
        own.tick();
        assertAll(
                () -> assertEquals(0, asked[0], "the maker was asked to replace it"),
                () -> assertEquals(List.of(), replacements, "replacements made"),
                () -> assertTrue(own.companionOf(ID).isEmpty(), "a companion is in the session for the owner"),
                () -> assertEquals(0, own.companions(), "companions in the session"),
                () -> assertEquals(1, leaver.removed, "times it was removed"),
                () -> assertEquals(List.of("made JOINED", "ended LEFT"), heard, "what the listener heard"),
                () -> assertEquals(0, owner.told(REPLACED_TOLD), "the replacement line told"));
    }

    @Test
    void aCompanionThatWasTakenOutAndMadeAgainDuringItsOwnTickIsNotReplacedInPlaceOfTheNewOne() {
        Leaver first = new Leaver();
        Leaver second = new Leaver();
        List<Leaver> queue = new ArrayList<>(List.of(first, second));
        int[] asked = new int[1];
        MemberMaker<Owner, Leaver> maker = new MemberMaker<>() {
            @Override
            public Leaver make(OwnerSeat<Owner> seat) {
                return queue.remove(0);
            }

            @Override
            public Optional<Staged> stage(Leaver next, Leaver old) {
                return Optional.of(Staged.nothingToKeep());
            }

            @Override
            public Optional<Replacement<Leaver>> makeInPlaceOf(OwnerSeat<Owner> seat, Leaver old) {
                asked[0]++;
                return Optional.empty();
            }
        };
        CompanionSession<Owner, Leaver> own = new CompanionSession<>(words, maker,
                new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), new SessionListener<>() {
                    @Override
                    public void made(UUID id, Leaver member, OwnerSeat<Owner> seat, Made how) {
                    }

                    @Override
                    public void ended(UUID id, Ended how) {
                    }
                }, lines::add, Duration.ZERO, () -> Instant.EPOCH);
        own.joined(ID, owner);
        second.inItsTick = () -> {
        };
        first.inItsTick = () -> own.fresh(ID, owner);
        own.tick();
        assertAll(
                () -> assertEquals(0, asked[0], "the maker was asked to replace"),
                () -> assertSame(second, own.companionOf(ID).orElseThrow(), "the companion in the session"));
    }

    private static final class SessionOwner implements Owner {
        private final List<String> told = new ArrayList<>();
        boolean sneaking;
        boolean throwWhenAskedIfSneaking;
        boolean throwsWhenTold;

        long told(String line) {
            return told.stream().filter(line::equals).count();
        }

        int toldCount() {
            return told.size();
        }

        List<String> toldAll() {
            return List.copyOf(told);
        }

        @Override
        public Position position() {
            return new Position(WORLD, 0.5, 1.0, 0.5);
        }

        @Override
        public Facing facing() {
            return NORTH;
        }

        @Override
        public boolean isSneaking() {
            if (throwWhenAskedIfSneaking) {
                throw new IllegalStateException("staged: the owner throws when asked if they sneak");
            }
            return sneaking;
        }

        @Override
        public void tell(String line) {
            if (throwsWhenTold && line.equals(REPLACED_TOLD)) {
                throw new IllegalStateException("staged: the owner throws");
            }
            told.add(line);
        }
    }
}
