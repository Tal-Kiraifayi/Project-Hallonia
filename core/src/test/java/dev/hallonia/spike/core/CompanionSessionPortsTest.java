package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * The session's ports, over a member of the test's own that only writes down what it is asked: the listener, a
 * companion made fresh, the words and the join rule it is given, and what it can be asked. Everything goes into one
 * list, in the order it came. What the session does with the core's own companion is {@link CompanionSessionTest}'s.
 */
class CompanionSessionPortsTest {
    private static final UUID ID = new UUID(0, 1);
    private static final UUID OTHER = new UUID(0, 2);
    private static final Standing STOOD = new Standing(new Position("world", 5.5, 1.0, 0.5), new Facing(37.0F, 20.0F));
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final String JOINING = "T|Wren|joining: no kept place";
    private static final String WAITS = "T|Wren|left for a second login: the companion waits";
    private static final String TOO_LATE = "T|Wren|their owner did not come back in time";
    private static final String REFUSED = "T|Wren|left for a second login refused: already waiting; nothing changes";
    private static final Duration LIMIT = Duration.ofSeconds(120);
    private static final String ARRIVES = "arrives by [BESIDE_THE_OWNER, WITHIN_A_CHUNK_OF_THE_OWNER]";

    private final List<String> lines = new ArrayList<>();
    private final List<Member> members = new ArrayList<>();
    private final Listener listener = new Listener();
    private Instant now = START;
    /** What the next member made throws as it arrives, if anything. */
    private boolean nextThrowsAsItArrives;
    private boolean makerThrows;
    private boolean logThrows;
    /** The log of what goes on throws, not the one of troubles. */
    private boolean lineThrows;
    /** Troubles go here as they were thrown, not into the lines, for the one test that asks. */
    private List<RuntimeException> troubles;
    private final CompanionSession<Login, Member> session = sessionWith(LIMIT);

    private CompanionSession<Login, Member> sessionWith(Duration secondLoginWait) {
        return sessionMadeBy(MemberMaker.keepingNothing(this::make), secondLoginWait);
    }

    private CompanionSession<Login, Member> sessionMadeBy(MemberMaker<Login, Member> maker, Duration secondLoginWait) {
        return new CompanionSession<>(
            new SessionWords("Wren", "T|", name -> "Hello from " + name + "."), maker,
            new JoinRule(new CompanionSettings(1), () -> now), listener, new SessionLog() {
                @Override
                public void line(String line) {
                    if (lineThrows) {
                        throw new IllegalStateException("line");
                    }
                    lines.add(line);
                }

                @Override
                public void trouble(String line, RuntimeException trouble) {
                    if (logThrows) {
                        throw new IllegalStateException("log");
                    }
                    if (troubles == null) {
                        SessionLog.super.trouble(line, trouble);
                    } else {
                        lines.add(line);
                        troubles.add(trouble);
                    }
                }
            }, secondLoginWait, () -> now);
    }

    private Member make(OwnerSeat<Login> owner) {
        if (makerThrows) {
            throw new IllegalStateException("maker");
        }
        Member member = new Member(owner, nextThrowsAsItArrives);
        nextThrowsAsItArrives = false;
        members.add(member);
        return member;
    }

    private Login login(String name) {
        return new Login(name);
    }

    private List<String> linesOf(Runnable work) {
        int from = lines.size();
        work.run();
        return List.copyOf(lines.subList(from, lines.size()));
    }

    @Test
    void aJoinTellsTheListenerAfterTheArrivalAndBeforeTheWelcome() {
        assertEquals(List.of(JOINING, ARRIVES, "made 1 JOINED", "Ann hears: Hello from Wren."),
                linesOf(() -> session.joined(ID, login("Ann"))));
        assertSame(members.getFirst(), session.companionOf(ID).orElse(null), "the member the listener was told of");
    }

    /** The owner the maker and the listener are given is the seat: it answers for whichever login is in it. */
    @Test
    void aSecondJoinTellsTheListenerNothingAndTheOwnerItWasGivenIsTheNewLogin() {
        session.joined(ID, login("Ann"));
        assertEquals(List.of("T|Wren|joining: their companion is still here", "Ann again hears: Hello from Wren."),
                linesOf(() -> session.joined(ID, login("Ann again"))));
        assertAll(
                () -> assertEquals(List.of("Ann again hears: hi"), linesOf(() -> listener.owner.tell("hi"))),
                () -> assertEquals("Ann again", listener.owner.login().name, "what only the platform's owner answers"),
                () -> assertSame(listener.owner, members.getFirst().owner, "the maker's owner and the listener's"));
    }

    @Test
    void aLeaveTellsTheListenerBeforeTheCompanionIsRemoved() {
        session.joined(ID, login("Ann"));
        assertEquals(List.of("ended 1 LEFT", "removed"), linesOf(() -> session.left(ID)));
        assertEquals(List.of(), linesOf(() -> session.left(ID)), "a second leave");
    }

    /** A death since its last tick, as at a quit in the same tick, would else be told by nobody. */
    @Test
    void whatNoTickHasToldIsToldBeforeEachEnd() {
        for (Runnable end : List.<Runnable>of(() -> session.left(ID), session::stopping,
                () -> session.fresh(ID, login("Ann")))) {
            session.joined(ID, login("Ann"));
            members.getLast().diedSinceItsLastTick = true;
            List<String> told = linesOf(end).stream()
                    .filter(line -> line.startsWith("ended 1") || line.equals("tells its death")).toList();
            assertEquals(2, told.size(), told.toString());
            assertEquals("tells its death", told.getFirst());
        }
    }

    @Test
    void aThrowAsItTellsThatKeepsNobodyIn() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsAsItTells = true;
        List<String> leave = linesOf(() -> session.left(ID));
        assertEquals(List.of("ended 1 LEFT", "removed"), leave.subList(leave.size() - 2, leave.size()));
    }

    @Test
    void theStopTellsTheEndOfEachBeforeItIsRemoved() {
        session.joined(ID, login("Ann"));
        session.joined(OTHER, login("Bo"));
        List<String> stop = linesOf(session::stopping);
        assertAll(
                () -> assertEquals(4, stop.size(), "lines of the stop: " + stop),
                () -> assertEquals("removed", stop.get(stop.indexOf("ended 1 SERVER_STOP") + 1), stop.toString()),
                () -> assertEquals("removed", stop.get(stop.indexOf("ended 2 SERVER_STOP") + 1), stop.toString()));
    }

    @Test
    void aJoinWhoseArrivalThrewTellsTheListenerNothing() {
        nextThrowsAsItArrives = true;
        List<String> join = linesOf(() -> session.joined(ID, login("Ann")));
        assertAll(
                () -> assertTrue(join.stream().noneMatch(line -> line.startsWith("made") || line.startsWith("ended")),
                        join.toString()),
                () -> assertTrue(join.contains("removed"), join.toString()));
    }

    /** The stored-record page, section 10.3: the owner is told the maker's own line, and that one alone. */
    @Test
    void aJoinWhoseMakerMakesNobodyOnPurposeTellsTheOwnerTheMakersLineAndLogsOnce() {
        MemberMaker<Login, Member> noOne = owner -> {
            throw new StaysAway("They stay away.", "the record cannot be read");
        };
        List<String> join = linesOf(() -> sessionMadeBy(noOne, LIMIT).joined(ID, login("Ann")));
        assertAll(
                () -> assertEquals(List.of("Ann hears: They stay away."),
                        join.stream().filter(line -> line.contains("hears")).toList()),
                () -> assertEquals(1, join.stream().filter(line -> line.contains("joining threw")).count(),
                        join.toString()));
    }

    @Test
    void aJoinWhoseWelcomeThrewTellsTheListenerTheyLeft() {
        Login ann = login("Ann");
        ann.throwsWhenToldOnce = true;
        List<String> join = linesOf(() -> session.joined(ID, ann));
        assertAll(
                () -> assertTrue(join.indexOf("made 1 JOINED") >= 0, join.toString()),
                () -> assertTrue(join.indexOf("ended 1 LEFT") > join.indexOf("made 1 JOINED"), join.toString()),
                () -> assertTrue(join.indexOf("removed") > join.indexOf("ended 1 LEFT"), join.toString()),
                () -> assertFalse(session.hasCompanion(ID), "a companion"));
    }

    /** The stored-record page, section 10.2, all or nothing: an Error goes on, but nobody stays to be ticked. */
    @Test
    void aJoinWhoseWelcomeThrewAnErrorPassesItOnAndNobodyStays() {
        Login ann = login("Ann");
        Error error = new AssertionError("welcome");
        ann.errorWhenToldOnce = error;
        List<String> join = linesOf(() -> assertSame(error,
                assertThrows(AssertionError.class, () -> session.joined(ID, ann))));
        session.tick();
        assertAll(
                () -> assertEquals(List.of(JOINING, ARRIVES, "made 1 JOINED", "ended 1 LEFT", "removed",
                        KnownError.unknownLine("joining", error)), join),
                () -> assertFalse(session.hasCompanion(ID), "a companion"),
                () -> assertEquals(0, members.getFirst().ticks, "ticks of the one that was made"));
    }

    @Test
    void aJoinWhoseArrivalThrewAnErrorPassesItOnAndNobodyStays() {
        Error error = new AssertionError("arrival");
        Member[] made = new Member[1];
        CompanionSession<Login, Member> arriving = sessionMadeBy(MemberMaker.keepingNothing(owner -> {
            made[0] = make(owner);
            made[0].errorAsItArrives = error;
            return made[0];
        }), LIMIT);
        assertEquals(List.of(JOINING, "removed", KnownError.unknownLine("joining", error)),
                linesOf(() -> assertSame(error,
                        assertThrows(AssertionError.class, () -> arriving.joined(ID, login("Ann"))))));
        arriving.tick();
        assertAll(
                () -> assertFalse(arriving.hasCompanion(ID), "a companion"),
                () -> assertEquals(0, made[0].ticks, "ticks of the one that was made"));
    }

    /** As on a server of another version, and with a log that throws: the caller sees what the join threw. */
    @Test
    void aLogThatThrowsAtAnErrorsLineDoesNotHideThatError() {
        Error error = new NoSuchMethodError("staged");
        CompanionSession<Login, Member> missing = sessionMadeBy(MemberMaker.keepingNothing(owner -> {
            lineThrows = true;
            throw error;
        }), LIMIT);
        assertSame(error, assertThrows(NoSuchMethodError.class, () -> missing.joined(ID, login("Ann"))));
        assertFalse(missing.hasCompanion(ID), "a companion");
    }

    /** The very same Error thrown again as the body goes out is still the one the caller sees. */
    @Test
    void aJoinWhoseErrorIsThrownAgainAsTheBodyGoesOutPassesThatOneOn() {
        Error error = new AssertionError("both");
        MemberMaker<Login, Member> same = MemberMaker.keepingNothing(owner -> {
            Member member = make(owner);
            member.errorAsItArrives = error;
            member.errorAsItIsRemoved = error;
            return member;
        });
        CompanionSession<Login, Member> twice = sessionMadeBy(same, LIMIT);
        assertSame(error, assertThrows(AssertionError.class, () -> twice.joined(ID, login("Ann"))));
        assertFalse(twice.hasCompanion(ID), "a companion");
    }

    /** A log that throws as it is told of the trouble keeps nobody in the session, and no body in the world. */
    @Test
    void aJoinThatThrewWithALogThatThrowsTooKeepsNobody() {
        Login ann = login("Ann");
        ann.throwsWhenToldOnce = true;
        logThrows = true;
        listener.throwingAtTheEnd = true;
        List<String> join = linesOf(() -> assertThrows(IllegalStateException.class, () -> session.joined(ID, ann)));
        assertAll(
                () -> assertEquals("removed", join.getLast(), join.toString()),
                () -> assertFalse(session.hasCompanion(ID), "a companion"));
    }

    @Test
    void aListenerWhoThrowsIsLoggedAndNothingElseChanges() {
        listener.throwing = true;
        List<String> join = linesOf(() -> session.joined(ID, login("Ann")));
        assertAll(
                () -> assertEquals("T|Wren|telling the listener threw: java.lang.IllegalStateException: listener",
                        join.get(2), join.toString()),
                () -> assertEquals("Ann hears: Hello from Wren.", join.getLast()),
                () -> assertTrue(session.hasCompanion(ID), "a companion"));
        List<String> leave = linesOf(() -> session.left(ID));
        assertAll(
                () -> assertEquals("removed", leave.getLast(), leave.toString()),
                () -> assertEquals(Optional.of(STOOD), session.keptPlaceOf(ID), "the place kept by that leave"));
    }

    @Test
    void madeFreshTheOldOneEndsThenTheNewOneArrivesBesideTheOwner() {
        session.joined(ID, login("Ann"));
        Member[] fresh = new Member[1];
        assertEquals(List.of("removed", "ended 1 FRESH", "arrives beside", "made 1 FRESH", "T|Wren|made fresh"),
                linesOf(() -> fresh[0] = session.fresh(ID, login("Ann"))));
        assertAll(
                () -> assertSame(members.get(1), fresh[0], "the companion given back"),
                () -> assertSame(members.get(1), session.companionOf(ID).orElse(null), "the owner's companion"),
                () -> assertEquals(1, session.companions(), "companions"));
    }

    /** What {@code /companion fresh} hands over, as a platform's maker does: the number of each member made is its place. */
    private MemberMaker<Login, Member> keepingMaker(boolean handOverThrows) {
        return keepingMaker(() -> {
            if (handOverThrows) {
                throw new IllegalStateException("hand-over");
            }
        });
    }

    private MemberMaker<Login, Member> keepingMaker(Runnable atTheEndOfTheHandOver) {
        return new MemberMaker<>() {
            @Override
            public Member make(OwnerSeat<Login> owner) {
                return CompanionSessionPortsTest.this.make(owner);
            }

            @Override
            public Member makeFresh(OwnerSeat<Login> owner, Member old) {
                Member next = CompanionSessionPortsTest.this.make(owner);
                lines.add("made " + (members.indexOf(next) + 1) + " while " + (members.indexOf(old) + 1) + " stands");
                return next;
            }

            @Override
            public Optional<Staged> stage(Member next, Member old) {
                return Optional.of(() -> {
                    lines.add("hands " + (members.indexOf(old) + 1) + " over to " + (members.indexOf(next) + 1));
                    atTheEndOfTheHandOver.run();
                });
            }
        };
    }

    /** The order that keeps everything safe: the new one made while the old stands, the old one out, then the hand-over. */
    @Test
    void madeFreshTheNewOneIsMadeWhileTheOldStandsThenTheOldIsOutThenWhatItHeldGoesOver() {
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(false), LIMIT);
        keeping.joined(ID, login("Ann"));
        assertEquals(List.of("made 2 while 1 stands", "removed", "ended 1 FRESH", "hands 1 over to 2",
                        "arrives beside", "made 1 FRESH", "T|Wren|made fresh"),
                linesOf(() -> keeping.fresh(ID, login("Ann"))));
        assertSame(members.get(1), keeping.companionOf(ID).orElse(null), "the owner's companion");
    }

    /** One that throws as it is made changes nothing: the old one is not ended, removed or told of. */
    @Test
    void madeFreshWhenTheNewOneCannotBeMadeTheOldOneIsAsItWas() {
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(false), LIMIT);
        keeping.joined(ID, login("Ann"));
        makerThrows = true;
        assertEquals(List.of(), linesOf(() -> assertThrows(IllegalStateException.class,
                () -> keeping.fresh(ID, login("Ann")))));
        assertSame(members.getFirst(), keeping.companionOf(ID).orElse(null), "the old one stays");
    }

    /** Issue 447: a body whose removal threw at a log-out and at a login is not forgotten; no second is made. */
    @Test
    void aBodyThatCouldNotBeRemovedAtALogOutIsTakenOutBeforeTheNextLoginMakesAnother() {
        session.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        session.left(ID);
        assertFalse(session.hasCompanion(ID));
        List<String> join = linesOf(() -> session.joined(ID, login("Ann")));
        assertAll(
                () -> assertEquals(1, members.size(), "no second body is made while the first stands"),
                () -> assertFalse(session.hasCompanion(ID), "a companion"),
                () -> assertTrue(join.stream().anyMatch(line -> line.equals(KnownError.EARLIER_BODY.line())), join.toString()),
                () -> assertTrue(session.loginWaits(ID), "the login waits"));
        first.throwsAsItIsRemoved = false;
        List<String> next = linesOf(() -> session.joined(ID, login("Ann")));
        assertAll(
                () -> assertEquals(2, members.size(), "the second is made once the first is out"),
                () -> assertTrue(next.contains("removed"), next.toString()),
                () -> assertFalse(session.loginWaits(ID), "the login no longer waits"));
    }

    /** The listener hears why nobody came, once a login, and that its owner left; not once a companion has come. */
    @Test
    void theListenerHearsWhyNobodyCameAndThatTheirOwnerLeftWithNobody() {
        makerThrows = true;
        List<String> join = linesOf(() -> session.joined(ID, login("Ann")));
        List<String> leave = linesOf(() -> session.left(ID));
        makerThrows = false;
        session.joined(ID, login("Ann"));
        List<String> leaveWithOne = linesOf(() -> session.left(ID));
        assertAll(
                () -> assertEquals(1, join.stream().filter("didNotCome 1 unknown"::equals).count(), join.toString()),
                () -> assertEquals(1, join.stream().filter(line -> line.startsWith("HALLONIA|error|unknown|joining|"))
                        .count(), join.toString()),
                () -> assertEquals(List.of("leftWithNobody 1"), leave),
                () -> assertFalse(leaveWithOne.contains("leftWithNobody 1"), leaveWithOne.toString()));
    }

    /** A log-in that waits for an earlier body: told once, and no longer with nobody once the companion is made. */
    @Test
    void theListenerHearsOfAnEarlierBodyInTheWayOnce() {
        session.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        session.left(ID);
        List<String> joins = linesOf(() -> {
            session.joined(ID, login("Ann"));
            session.joined(ID, login("Ann"));
        });
        first.throwsAsItIsRemoved = false;
        session.joined(ID, login("Ann"));
        List<String> leave = linesOf(() -> session.left(ID));
        assertAll(
                () -> assertEquals(1, joins.stream().filter("didNotCome 1 earlier-body"::equals).count(),
                        joins.toString()),
                () -> assertFalse(leave.contains("leftWithNobody 1"), leave.toString()));
    }

    /**
     * Issue 454, case 1: a log-out whose removal threw does not leave the place of an earlier log-out standing: the
     * place of this visit is not kept, and the older one no longer counts.
     */
    @Test
    void aLeaveWhoseRemovalThrewDoesNotLeaveTheOlderPlaceStanding() {
        session.joined(ID, login("Ann"));
        session.left(ID);
        assertEquals(Optional.of(STOOD), session.keptPlaceOf(ID), "the place of the first log-out");
        session.joined(ID, login("Ann"));
        members.getLast().throwsAsItIsRemoved = true;
        session.left(ID);
        assertEquals(Optional.empty(), session.keptPlaceOf(ID), "a place kept after the log-out that threw");
    }

    /**
     * As the case above, for an Error from reading the place: the companion is taken out and the Error goes on to the
     * caller, and the older place does not stand either (the clean-up of a leave is on every way out). Came in with
     * #481, so main has it.
     */
    @Test
    void aLeaveWhoseLastPlaceThrowsAnErrorTakesTheCompanionOutAndDoesNotLeaveTheOlderPlaceStanding() {
        session.joined(ID, login("Ann"));
        session.left(ID);
        assertEquals(Optional.of(STOOD), session.keptPlaceOf(ID), "the place of the first log-out");
        session.joined(ID, login("Ann"));
        AssertionError error = new AssertionError("staged");
        members.getLast().errorAsItsPlaceIsRead = error;
        assertSame(error, assertThrows(AssertionError.class, () -> session.left(ID)), "the Error goes on");
        assertAll(
                () -> assertFalse(session.hasCompanion(ID), "a companion"),
                () -> assertEquals(Optional.empty(), session.keptPlaceOf(ID), "a place kept after the Error"));
    }

    /** A leave by an owner with no companion keeps what was kept for them. */
    @Test
    void aLeaveForAnOwnerWithNoCompanionKeepsWhatWasKeptForThem() {
        session.joined(ID, login("Ann"));
        session.left(ID);
        session.left(ID);
        assertEquals(Optional.of(STOOD), session.keptPlaceOf(ID));
    }

    /**
     * Issue 454, low: {@code /companion fresh} that finds the last left-over body gone drops the note of the waiting
     * login. Otherwise a later debt, here the old one of a replacement, is drained and joins that login again, though
     * its owner has a companion: the "still here" line and a second welcome.
     */
    @Test
    void freshThatTakesOutTheLastLeftOverBodyDropsTheNoteOfTheWaitingLogin() {
        MemberMaker<Login, Member> keeping = keepingMaker(false);
        CompanionSession<Login, Member> replacing = sessionMadeBy(new MemberMaker<>() {
            @Override
            public Member make(OwnerSeat<Login> owner) {
                return keeping.make(owner);
            }

            @Override
            public Member makeFresh(OwnerSeat<Login> owner, Member old) {
                return keeping.makeFresh(owner, old);
            }

            @Override
            public Optional<Staged> stage(Member next, Member old) {
                return keeping.stage(next, old);
            }

            @Override
            public Optional<Replacement<Member>> makeInPlaceOf(OwnerSeat<Login> owner, Member old) {
                return Optional.of(new Replacement<>(make(owner), "replaced"));
            }
        }, LIMIT);
        replacing.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        replacing.left(ID);
        replacing.joined(ID, login("Ann"));
        first.throwsAsItIsRemoved = false;
        replacing.fresh(ID, login("Ann"));
        Member fresh = members.getLast();
        fresh.asksToBeReplaced = true;
        fresh.throwsAsItIsRemoved = true;
        replacing.tick();
        fresh.throwsAsItIsRemoved = false;
        List<String> then = linesOf(() -> {
            for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS; tick++) {
                replacing.tick();
            }
        });
        assertTrue(then.stream().noneMatch(line -> line.contains("their companion is still here")), then.toString());
    }

    /** Issue 447: it is tried again on the server's ticks, once a second, and at the stop; then a join is no wait. */
    @Test
    void aBodyThatCouldNotBeRemovedIsTriedAgainEverySecondAndAtTheStop() {
        session.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        session.left(ID);
        for (int tick = 0; tick < 3 * Resurrection.TRY_EVERY_TICKS; tick++) {
            session.tick();
        }
        first.throwsAsItIsRemoved = false;
        List<String> ticks = linesOf(() -> {
            for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS; tick++) {
                session.tick();
            }
        });
        assertEquals(1, ticks.stream().filter("removed"::equals).count(), ticks.toString());
        session.joined(ID, login("Ann"));
        assertEquals(2, members.size());
    }

    /** Issue 447, a second login's wait runs out: the failed removal is kept, and only that body is retried. */
    @Test
    void aBodyThatCouldNotBeRemovedWhenASecondLoginsWaitRunsOutIsTakenOutAndNoNewBodyIsTakenForIt() {
        session.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        session.leftForSecondLogin(ID);
        now = START.plus(LIMIT);
        session.tick();
        assertFalse(session.hasCompanion(ID));
        session.joined(ID, login("Ann"));
        assertEquals(1, members.size(), "no second body while the first stands");
        first.throwsAsItIsRemoved = false;
        for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS; tick++) {
            session.tick();
        }
        session.joined(ID, login("Ann"));
        Member second = members.get(1);
        List<String> later = linesOf(() -> {
            for (int tick = 0; tick < 3 * Resurrection.TRY_EVERY_TICKS; tick++) {
                session.tick();
            }
        });
        assertAll(
                () -> assertEquals(2, members.size()),
                () -> assertSame(second, session.companionOf(ID).orElse(null), "the new body is the owner's"),
                () -> assertTrue(later.stream().noneMatch("removed"::equals), "an old retry reached it: " + later));
    }

    private static final String ON_ITS_WAY =
            "Ann hears: Wren will join you as soon as the server has cleared away their old body.";

    /** Issue 447: a login that waits is told once, and joined by the retry as soon as the old body is out. */
    @Test
    void aLoginThatWaitsForTheOldBodyIsToldOnceAndJoinedWhenItIsOut() {
        session.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        session.left(ID);
        List<String> waiting = linesOf(() -> {
            session.joined(ID, login("Ann"));
            session.joined(ID, login("Ann"));
        });
        assertEquals(1, waiting.stream().filter(ON_ITS_WAY::equals).count(), waiting.toString());
        assertTrue(waiting.stream().noneMatch(line -> line.contains("could not join")), waiting.toString());
        first.throwsAsItIsRemoved = false;
        List<String> then = linesOf(() -> {
            for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS; tick++) {
                session.tick();
            }
        });
        assertAll(
                () -> assertEquals(2, members.size(), "joined by the retry"),
                () -> assertSame(members.get(1), session.companionOf(ID).orElse(null)),
                () -> assertTrue(then.contains("Ann hears: Hello from Wren."), then.toString()),
                () -> assertTrue(then.stream().noneMatch(ON_ITS_WAY::equals), "told again: " + then));
    }

    /**
     * Issue 447, round 3: {@code fresh} while an earlier body stands and a login waits makes nothing, hands nothing
     * over and tells the caller; the waiting login is joined once when the body is out, and welcomed once.
     */
    @Test
    void freshWhileAnEarlierBodyStandsAndALoginWaitsMakesNothingAndTheLoginIsJoinedOnce() {
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(false), LIMIT);
        keeping.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        keeping.left(ID);
        keeping.joined(ID, login("Ann"));
        int made = members.size();
        List<String> fresh = linesOf(() -> assertThrows(IllegalStateException.class,
                () -> keeping.fresh(ID, login("Ann"))));
        assertAll(
                () -> assertEquals(made, members.size(), "no member made by fresh"),
                () -> assertFalse(keeping.hasCompanion(ID)),
                () -> assertTrue(fresh.stream().noneMatch(line -> line.startsWith("hands")), fresh.toString()));
        first.throwsAsItIsRemoved = false;
        List<String> then = linesOf(() -> {
            for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS; tick++) {
                keeping.tick();
            }
        });
        assertAll(
                () -> assertEquals(made + 1, members.size(), "the waiting login was joined once"),
                () -> assertSame(members.getLast(), keeping.companionOf(ID).orElse(null)),
                () -> assertEquals(1, then.stream().filter("Ann hears: Hello from Wren."::equals).count(),
                        then.toString()));
    }

    /** Issue 447, round 3: the gate every member is given asks the owner's debts, and is open once they are out. */
    @Test
    void theGateOfEveryMemberIsClosedWhileTheOwnersEarlierBodyStands() {
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(false), LIMIT);
        keeping.joined(ID, login("Ann"));
        Member first = members.getFirst();
        assertTrue(first.gate.getAsBoolean(), "no debt: open");
        keeping.fresh(ID, login("Ann"));
        Member second = members.getLast();
        assertTrue(second.gate != null && second.gate.getAsBoolean(), "a fresh member is gated, open without a debt");
        second.throwsAsItIsRemoved = true;
        keeping.left(ID);
        assertFalse(second.gate.getAsBoolean(), "closed while its own body stands");
        second.throwsAsItIsRemoved = false;
        assertTrue(second.gate.getAsBoolean(), "open once the body is out");
    }

    /** Issue 447: an owner who leaves while they wait is not joined later. */
    @Test
    void anOwnerWhoLeavesWhileTheyWaitIsNotJoinedWhenTheBodyIsOut() {
        session.joined(ID, login("Ann"));
        Member first = members.getFirst();
        first.throwsAsItIsRemoved = true;
        session.left(ID);
        session.joined(ID, login("Ann"));
        session.left(ID);
        first.throwsAsItIsRemoved = false;
        for (int tick = 0; tick < 2 * Resurrection.TRY_EVERY_TICKS; tick++) {
            session.tick();
        }
        assertAll(
                () -> assertEquals(1, members.size(), "no body for an owner who has gone"),
                () -> assertFalse(session.hasCompanion(ID)));
    }

    /** Issue 447: a body that still stands is said once when the tries begin and once after a minute of them. */
    @Test
    void aBodyThatStaysIsLoggedWhenTheTriesBeginAndOnceAfterAMinuteNotEachTime() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsAsItIsRemoved = true;
        List<String> logged = linesOf(() -> {
            session.left(ID);
            for (int tick = 0; tick < 70 * Resurrection.TRY_EVERY_TICKS; tick++) {
                session.tick();
            }
        });
        assertEquals(1, logged.stream().filter(line -> line.contains("taking the body out threw")).count(),
                logged.toString());
        assertEquals(1, logged.stream().filter(line -> line.contains("still stands after a minute")).count(),
                logged.toString());
    }

    /** One whose removal throws is not handed over: the items stay with the old one, which stays in the session. */
    @Test
    void madeFreshWhenTheOldOneWillNotBeRemovedNothingIsHandedOver() {
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(false), LIMIT);
        keeping.joined(ID, login("Ann"));
        members.getFirst().throwsAsItIsRemoved = true;
        List<String> fresh = linesOf(() -> assertThrows(IllegalStateException.class,
                () -> keeping.fresh(ID, login("Ann"))));
        assertAll(
                () -> assertTrue(fresh.stream().noneMatch(line -> line.startsWith("hands")), fresh.toString()),
                () -> assertSame(members.getFirst(), keeping.companionOf(ID).orElse(null), "the old one stays"));
        // Its end was not told, so the events that follow are not skipped: the leave tells it.
        members.getFirst().throwsAsItIsRemoved = false;
        assertEquals(List.of("ended 1 LEFT", "removed"), linesOf(() -> keeping.left(ID)), "the old one's own end");
    }

    /** A hand-over that throws is logged and the new one goes on: it is in the session, arrived and told of. */
    @Test
    void madeFreshAHandOverThatThrowsIsLoggedAndTheNewOneGoesOn() {
        troubles = new ArrayList<>();
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(true), LIMIT);
        keeping.joined(ID, login("Ann"));
        List<String> fresh = linesOf(() -> keeping.fresh(ID, login("Ann")));
        assertAll(
                () -> assertEquals(List.of("made 2 while 1 stands", "removed", "ended 1 FRESH", "hands 1 over to 2",
                        "T|Wren|handing over to the new companion threw; it goes on as it is", "arrives beside",
                        "made 1 FRESH", "T|Wren|made fresh"), fresh),
                () -> assertEquals(1, troubles.size(), "troubles logged"),
                () -> assertSame(members.get(1), keeping.companionOf(ID).orElse(null), "the owner's companion"));
    }

    /** HAL-DEF-31: with the listener not told, nothing of the new one was written to the record any more. */
    @Test
    void madeFreshAHandOverThatThrowsAnErrorStillArrivesAndIsToldOfAndThenTheErrorGoesOn() {
        AssertionError error = new AssertionError("hand-over");
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(() -> {
            throw error;
        }), LIMIT);
        keeping.joined(ID, login("Ann"));
        assertEquals(List.of("made 2 while 1 stands", "removed", "ended 1 FRESH", "hands 1 over to 2",
                        "arrives beside", "made 1 FRESH", "T|Wren|made fresh"),
                linesOf(() -> assertSame(error, assertThrows(AssertionError.class,
                        () -> keeping.fresh(ID, login("Ann"))))));
        assertSame(members.get(1), keeping.companionOf(ID).orElse(null), "the owner's companion");
    }

    /** One put away is replaced like any: its mark ends, the loop hears the old one end and the new one made. */
    @Test
    void madeFreshWhilePutAwayBringsTheNewOneAndEndsTheMark() {
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(false), LIMIT);
        keeping.joined(ID, login("Ann"));
        keeping.putAway(ID, LINES);
        assertTrue(keeping.isPutAway(ID), "put away");
        List<String> fresh = linesOf(() -> keeping.fresh(ID, login("Ann")));
        assertAll(
                () -> assertEquals(List.of("made 2 while 1 stands", "removed", "ended 1 FRESH", "hands 1 over to 2",
                        "arrives beside", "made 1 FRESH", "T|Wren|made fresh"), fresh),
                () -> assertFalse(keeping.isPutAway(ID), "still put away"),
                () -> assertFalse(keeping.isLeaving(ID), "still leaving"),
                () -> assertEquals(1, tickedOnce(keeping, members.get(1)), "ticks of the new one"));
    }

    private static int tickedOnce(CompanionSession<Login, Member> session, Member member) {
        session.tick();
        return member.ticks;
    }

    /** A return asked for by the putting away's number, after fresh used it up, brings nobody and makes no body. */
    @Test
    void madeFreshWhilePutAwayUsesUpThePuttingAwayANumberAskedForBeforeBringsNobodyBack() {
        CompanionSession<Login, Member> keeping = sessionMadeBy(keepingMaker(false), LIMIT);
        keeping.joined(ID, login("Ann"));
        keeping.putAway(ID, LINES);
        long number = keeping.putAwayNumber(ID).orElseThrow();
        keeping.fresh(ID, login("Ann"));
        assertEquals(List.of(), linesOf(() -> assertFalse(keeping.comeBack(ID, number), "brought back")));
    }

    @Test
    void madeFreshWithNoCompanionBeforeOnlyTheNewOneComes() {
        assertEquals(List.of("arrives beside", "made 1 FRESH", "T|Wren|made fresh"),
                linesOf(() -> session.fresh(ID, login("Ann"))));
    }

    @Test
    void madeFreshLeavesWhatIsKept() {
        session.joined(ID, login("Ann"));
        session.left(ID);
        session.joined(ID, login("Ann"));
        session.fresh(ID, login("Ann"));
        assertEquals(Optional.of(STOOD), session.keptPlaceOf(ID));
    }

    /** The old one's trouble is not the new one's: a throw on the new one's first tick is logged and told. */
    @Test
    void madeFreshTheOldOnesTroubleIsForgotten() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsOnTick = true;
        session.tick();
        session.fresh(ID, login("Ann"));
        members.get(1).throwsOnTick = true;
        List<String> tick = linesOf(session::tick);
        assertEquals("Ann hears: Wren has run into a problem and may not respond.", tick.getLast(), tick.toString());
    }

    @Test
    void madeFreshAThrowGoesToTheCallerAndACompanionStays() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsAsItIsRemoved = true;
        assertThrows(IllegalStateException.class, () -> session.fresh(ID, login("Ann")), "the old one's removal");
        assertSame(members.getFirst(), session.companionOf(ID).orElse(null), "the old one stays");
        members.getFirst().throwsAsItIsRemoved = false;
        nextThrowsAsItArrives = true;
        assertThrows(IllegalStateException.class, () -> session.fresh(ID, login("Ann")), "the new one's arrival");
        // The first try made a companion before its old one would not go, and dropped it: this one is the third.
        assertSame(members.get(2), session.companionOf(ID).orElse(null), "the new one stays");
        assertEquals(List.of("ended 1 LEFT", "removed"), linesOf(() -> session.left(ID)),
                "told of once it was committed, so its end is told");
    }

    /**
     * The new one is made before the old one is touched, so that what the old one holds is never left with nobody: a
     * maker that throws changes nothing, and the old one is still the owner's companion.
     */
    @Test
    void madeFreshAMakerThatThrowsChangesNothingAndTheOldOneStays() {
        session.joined(ID, login("Ann"));
        makerThrows = true;
        assertEquals(List.of(), linesOf(() -> assertThrows(IllegalStateException.class,
                () -> session.fresh(ID, login("Ann")))), "lines");
        assertSame(members.getFirst(), session.companionOf(ID).orElse(null), "the old one stays");
        makerThrows = false;
        assertEquals(List.of("T|Wren|joining: their companion is still here", "Ann again hears: Hello from Wren."),
                linesOf(() -> session.joined(ID, login("Ann again"))));
    }

    // What the maker says of a second login (the stored-record page, section 10.2, the second table).

    /** A maker that answers a second login so; the seat still has the old login then. */
    private CompanionSession<Login, Member> askingAtASecondLogin(Supplier<MemberMaker.GoneOn> answer) {
        return sessionMadeBy(new MemberMaker<>() {
            @Override
            public Member make(OwnerSeat<Login> owner) {
                return CompanionSessionPortsTest.this.make(owner);
            }

            @Override
            public GoneOn goesOn(Login newLogin, Member inMemory) {
                Login inTheSeat = (Login) ((OwnerSeat<?>) inMemory.owner).login();
                lines.add(newLogin.name + " asks, " + inTheSeat.name + " is in the seat");
                return answer.get();
            }
        }, LIMIT);
    }

    @Test
    void aSecondLoginAsksTheMakerFirstThenKeepsThemThenTellsItsLineThenDoesTheLastStep() {
        CompanionSession<Login, Member> asking = askingAtASecondLogin(() -> new MemberMaker.GoneOn(
                Optional.of("As it was."), () -> lines.add("last, for " + listener.owner.login().name)));
        asking.joined(ID, login("Ann"));
        asking.leftForSecondLogin(ID);
        assertEquals(List.of("Ann again asks, Ann is in the seat", "isBack 1",
                        "T|Wren|joining: their companion is still here", "Ann again hears: Hello from Wren.",
                        "T|Wren|joining: their companion is put back to what the stored record holds",
                        "Ann again hears: As it was.", "last, for Ann again"),
                linesOf(() -> asking.joined(ID, login("Ann again"))));
        assertSame(members.getFirst(), asking.companionOf(ID).orElse(null), "the companion");
    }

    @Test
    void aSecondLoginWhoseMakerThrowsEndsTheCompanionAndTellsTheNewLogin() {
        CompanionSession<Login, Member> asking = askingAtASecondLogin(() -> {
            throw new StaysAway("They stay away.", "unreadable");
        });
        asking.joined(ID, login("Ann"));
        asking.leftForSecondLogin(ID);
        List<String> join = linesOf(() -> asking.joined(ID, login("Ann again")));
        asking.tick();
        assertAll(
                () -> assertEquals(List.of("ended 1 LEFT", "removed", "Ann again hears: They stay away."),
                        join.subList(join.size() - 3, join.size()), join.toString()),
                () -> assertFalse(asking.hasCompanion(ID), "a companion"),
                () -> assertEquals(Optional.empty(), asking.keptPlaceOf(ID), "a place kept"),
                () -> assertEquals(0, members.getFirst().ticks, "ticks"));
    }

    @Test
    void aSecondLoginWhoseMakerThrowsAnErrorPassesItOnAndNobodyStays() {
        Error error = new AssertionError("compared");
        CompanionSession<Login, Member> asking = askingAtASecondLogin(() -> {
            throw error;
        });
        asking.joined(ID, login("Ann"));
        assertSame(error, assertThrows(AssertionError.class, () -> asking.joined(ID, login("Ann again"))));
        assertEquals(KnownError.unknownLine("joining", error), lines.getLast(), "the error's line");
        assertFalse(asking.hasCompanion(ID), "a companion");
    }

    /** After the point of no return nothing takes the companion out, an Error neither. */
    @Test
    void aSecondLoginWhoseLastStepThrowsKeepsTheCompanion() {
        Error error = new AssertionError("dressing");
        List<Runnable> steps = new ArrayList<>();
        steps.add(() -> {
            throw new IllegalStateException("dressing");
        });
        steps.add(() -> {
            throw error;
        });
        CompanionSession<Login, Member> asking = askingAtASecondLogin(
                () -> new MemberMaker.GoneOn(Optional.empty(), steps.removeFirst()));
        asking.joined(ID, login("Ann"));
        asking.joined(ID, login("Ann again"));
        assertTrue(lines.stream().anyMatch(line -> line.contains("the last step of a second login threw")),
                lines.toString());
        assertSame(error, assertThrows(AssertionError.class, () -> asking.joined(ID, login("Ann, third"))));
        assertAll(
                () -> assertSame(members.getFirst(), asking.companionOf(ID).orElse(null), "the companion"),
                () -> assertEquals("Ann, third", listener.owner.login().name, "the login in the seat"));
    }

    @Test
    void aLogThatThrowsAtASecondLoginDoesNotStopItsLastStep() {
        CompanionSession<Login, Member> asking = askingAtASecondLogin(
                () -> new MemberMaker.GoneOn(Optional.empty(), () -> lines.add("last")));
        asking.joined(ID, login("Ann"));
        Login again = login("Ann again");
        again.throwsWhenToldOnce = true;
        logThrows = true;
        assertThrows(IllegalStateException.class, () -> asking.joined(ID, again));
        assertEquals("last", lines.getLast(), lines.toString());
    }

    /** Fails if the log and the owner's line are one attempt: the owner then does not hear that it was put back. */
    @Test
    void aSecondLoginWhoseLogThrowsStillTellsTheOwnerThatItWasPutBack() {
        CompanionSession<Login, Member> asking = askingAtASecondLogin(
                () -> new MemberMaker.GoneOn(Optional.of("As it was."), () -> lines.add("last")));
        asking.joined(ID, login("Ann"));
        int from = lines.size();
        lineThrows = true;
        assertThrows(IllegalStateException.class, () -> asking.joined(ID, login("Ann again")));
        assertEquals(List.of("Ann again asks, Ann is in the seat", "Ann again hears: Hello from Wren.",
                "Ann again hears: As it was.", "last"), List.copyOf(lines.subList(from, lines.size())));
    }

    /** Fails if the seat is taken after the listener was told: the old login then stays in it. */
    @Test
    void aSecondLoginWhoseListenerAndLogThrowStillHasTheSeat() {
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        listener.throwing = true;
        logThrows = true;
        assertThrows(IllegalStateException.class, () -> session.joined(ID, login("Ann again")));
        assertAll(
                () -> assertTrue(session.hasCompanion(ID), "a companion"),
                () -> assertEquals("Ann again", listener.owner.login().name, "the login in the seat"));
    }

    @Test
    void aMakerThatOnlyMakesOrKeepsNothingLeavesTheCompanionAsItIsAtASecondLogin() {
        MemberMaker<Login, Member> asked = new MemberMaker<>() {
            @Override
            public Member make(OwnerSeat<Login> owner) {
                return CompanionSessionPortsTest.this.make(owner);
            }

            @Override
            public GoneOn goesOn(Login newLogin, Member inMemory) {
                return new GoneOn(Optional.of("asked"), () -> { });
            }
        };
        assertAll(
                () -> assertEquals(Optional.empty(), ((MemberMaker<Login, Member>) this::make)
                        .goesOn(login("Ann"), null).ownerLine(), "by default"),
                () -> assertEquals(Optional.of("asked"), MemberMaker.keepingNothing(asked)
                        .goesOn(login("Ann"), null).ownerLine(), "one that is wrapped is asked"));
    }

    /** The settings given count: a kept place is used within their minute, not after it. */
    @Test
    void theJoinRuleGivenIsTheOneAsked() {
        session.joined(ID, login("Ann"));
        session.left(ID);
        now = START.plus(Duration.ofSeconds(59));
        assertEquals("T|Wren|joining: at the kept place", linesOf(() -> session.joined(ID, login("Ann"))).getFirst());
        session.left(ID);
        now = now.plus(Duration.ofSeconds(60));
        assertEquals("T|Wren|joining: away for the expiry", linesOf(() -> session.joined(ID, login("Ann"))).getFirst());
    }

    @Test
    void aPlatformThatLogsTroubleItsOwnWayIsGivenWhatWasThrown() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsOnTick = true;
        troubles = new ArrayList<>();
        assertEquals("T|Wren|its tick threw; the other companions carry on, and this is not logged again while it"
                + " lasts", linesOf(session::tick).getFirst());
        assertAll(
                () -> assertEquals(1, troubles.size(), "troubles"),
                () -> assertEquals("member", troubles.getFirst().getMessage()));
    }

    @Test
    void itAnswersEveryCompanionAndWhatIsKept() {
        assertAll(
                () -> assertEquals(List.of(), session.all()),
                () -> assertEquals(Optional.empty(), session.companionOf(ID)),
                () -> assertEquals(Optional.empty(), session.keptPlaceOf(ID)));
        session.joined(ID, login("Ann"));
        session.joined(OTHER, login("Bo"));
        assertAll(
                () -> assertEquals(2, session.all().size()),
                () -> assertTrue(session.all().containsAll(members)));
        List<Member> before = session.all();
        session.left(ID);
        assertAll(
                () -> assertEquals(2, before.size(), "a list read before the leave"),
                () -> assertEquals(1, session.all().size(), "one read after it"));
    }

    /** A companion that writes down what it is asked. It always stood at the same place. */
    private final class Member implements SessionMember {
        private final Owner owner;
        private final boolean throwsAsItArrives;
        private Error errorAsItArrives;
        private Error errorAsItsPlaceIsRead;
        private Error errorAsItIsRemoved;
        private boolean throwsOnTick;
        private int ticks;
        private boolean throwsAsItIsRemoved;
        private boolean throwsAsItPauses;
        private boolean asksToBeReplaced;
        private boolean diedSinceItsLastTick;
        private boolean throwsAsItTells;
        /** What the test does as the member is paused, before it answers. */
        private Runnable duringPause = () -> { };
        /** How many tries at putting it away throw, from now; after them one works. */
        private int triesThatThrow;
        /** While true a try answers that a body is still in the world. */
        private boolean staysInTheWorld;
        /** The gate the session gave it for its bodies, or null. */
        private java.util.function.BooleanSupplier gate;

        Member(Owner owner, boolean throwsAsItArrives) {
            this.owner = owner;
            this.throwsAsItArrives = throwsAsItArrives;
        }

        @Override
        public void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
            throwIf(throwsAsItArrives);
            if (errorAsItArrives != null) {
                throw errorAsItArrives;
            }
            lines.add("arrives by " + tries);
        }

        @Override
        public void arriveBesideOwner() {
            throwIf(throwsAsItArrives);
            lines.add("arrives beside");
        }

        @Override
        public Optional<Standing> lastPlace() {
            if (errorAsItsPlaceIsRead != null) {
                throw errorAsItsPlaceIsRead;
            }
            return Optional.of(STOOD);
        }

        @Override
        public void tick() {
            ticks++;
            owner.position();
            throwIf(throwsOnTick);
        }

        @Override
        public void pause() {
            lines.add("pauses");
            duringPause.run();
            throwIf(throwsAsItPauses);
        }

        @Override
        public void startsToLeave() {
            lines.add("starts to leave");
        }

        @Override
        public boolean putAway() {
            lines.add("tries to go");
            if (triesThatThrow > 0) {
                triesThatThrow--;
                throwIf(true);
            }
            return !staysInTheWorld;
        }

        @Override
        public void comesBack() {
            lines.add("comes back");
        }

        @Override
        public boolean asksToBeReplaced() {
            return asksToBeReplaced;
        }

        @Override
        public void gateBodiesOn(java.util.function.BooleanSupplier earlierBodiesOut) {
            gate = earlierBodiesOut;
        }

        @Override
        public void beforeItsEndIsTold() {
            throwIf(throwsAsItTells);
            if (diedSinceItsLastTick) {
                lines.add("tells its death");
            }
        }

        @Override
        public void remove() {
            throwIf(throwsAsItIsRemoved);
            if (errorAsItIsRemoved != null) {
                throw errorAsItIsRemoved;
            }
            lines.add("removed");
        }

        private static void throwIf(boolean throwing) {
            if (throwing) {
                throw new IllegalStateException("member");
            }
        }
    }

    private final class Listener implements SessionListener<Login, Member> {
        private OwnerSeat<Login> owner;
        private boolean throwing;
        private boolean throwingAtTheEnd;

        @Override
        public void made(UUID id, Member member, OwnerSeat<Login> owner, Made how) {
            tell("made " + id.getLeastSignificantBits() + " " + how);
            this.owner = owner;
            assertSame(members.getLast(), member, "the companion told of");
        }

        @Override
        public void ended(UUID id, Ended how) {
            throwing |= throwingAtTheEnd;
            tell("ended " + id.getLeastSignificantBits() + " " + how);
        }

        @Override
        public void waits(UUID id) {
            tell("waits " + id.getLeastSignificantBits());
        }

        @Override
        public void isBack(UUID id) {
            tell("isBack " + id.getLeastSignificantBits());
        }

        @Override
        public void isPutAway(UUID id, long number) {
            tell("isPutAway " + id.getLeastSignificantBits());
        }

        @Override
        public void cameBack(UUID id) {
            tell("cameBack " + id.getLeastSignificantBits());
        }

        @Override
        public void didNotCome(UUID id, Login owner, KnownError why) {
            tell("didNotCome " + id.getLeastSignificantBits() + " " + why.code());
        }

        @Override
        public void leftWithNobody(UUID id) {
            tell("leftWithNobody " + id.getLeastSignificantBits());
        }

        private void tell(String line) {
            if (throwing) {
                throw new IllegalStateException("listener");
            }
            lines.add(line);
        }
    }

    private final class Login implements Owner {
        private final String name;
        private boolean throwsWhenToldOnce;
        private Error errorWhenToldOnce;
        private boolean throwsWhenAsked;

        Login(String name) {
            this.name = name;
        }

        @Override
        public Position position() {
            if (throwsWhenAsked) {
                throw new IllegalStateException("asked");
            }
            return STOOD.at();
        }

        @Override
        public Facing facing() {
            return STOOD.facing();
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public void tell(String line) {
            if (throwsWhenToldOnce) {
                throwsWhenToldOnce = false;
                throw new IllegalStateException("login");
            }
            if (errorWhenToldOnce != null) {
                Error error = errorWhenToldOnce;
                errorWhenToldOnce = null;
                throw error;
            }
            lines.add(name + " hears: " + line);
        }
    }

    /**
     * R1: the body stays, nothing is kept or forgotten, one line is logged; the listener hears that the companion waits
     * and nothing else: not that it ended.
     */
    @Test
    void aLeaveForASecondLoginKeepsTheCompanionAndTheBodyAndTellsTheListenerOnlyThatItWaits() {
        session.joined(ID, login("Ann"));
        assertEquals(List.of(WAITS, "pauses", "waits 1"), linesOf(() -> session.leftForSecondLogin(ID)));
        assertAll(
                () -> assertTrue(session.hasCompanion(ID), "a companion"),
                () -> assertEquals(1, session.companions(), "companions"),
                () -> assertEquals(Optional.empty(), session.keptPlaceOf(ID), "a place kept by it"));
    }

    /**
     * The wait is recorded and the guard has forgotten the companion before the pause, and the listener is told only
     * after it: the pause comes between the wait's log line and the listener's telling, once.
     */
    @Test
    void theCompanionIsPausedOnceAsTheWaitBeginsAfterItIsRecordedAndBeforeTheListenerIsTold() {
        session.joined(ID, login("Ann"));
        Member member = members.getFirst();
        List<String> seen = new ArrayList<>();
        member.duringPause = () -> {
            session.tick();
            seen.add("ticks " + member.ticks + ", companion " + session.hasCompanion(ID));
        };
        assertEquals(List.of(WAITS, "pauses", "waits 1"), linesOf(() -> session.leftForSecondLogin(ID)));
        assertEquals(List.of("ticks 0, companion true"), seen, "a tick inside the pause already skips it");
    }

    /** The pause throws: that is a trouble in the session's usual way, and the companion waits all the same. */
    @Test
    void aPauseThatThrowsIsLoggedAsATroubleAndTheCompanionStillWaits() {
        troubles = new ArrayList<>();
        session.joined(ID, login("Ann"));
        members.getFirst().throwsAsItPauses = true;
        assertEquals(List.of(WAITS, "pauses",
                "T|Wren|pausing it as the wait begins threw; the companion waits all the same", "waits 1"),
                linesOf(() -> session.leftForSecondLogin(ID)));
        assertEquals(1, troubles.size(), "troubles");
        assertEquals("member", troubles.getFirst().getMessage());
        assertEquals(List.of(), linesOf(session::tick), "a tick while it waits");
        assertEquals(0, members.getFirst().ticks, "ticks");
        now = START.plus(LIMIT);
        assertEquals(List.of("T|Wren|their owner did not come back in time", "ended 1 LEFT", "removed"),
                linesOf(session::tick), "the end of the wait");
    }

    /** An ordinary leave, a limit of zero, an owner with no companion and a refused second call pause nobody. */
    @Test
    void onlyTheStartOfAWaitPausesTheCompanion() {
        session.joined(ID, login("Ann"));
        session.left(ID);
        session.leftForSecondLogin(OTHER);
        assertFalse(lines.contains("pauses"), "paused by a leave, or for no one: " + lines);
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        session.leftForSecondLogin(ID);
        assertEquals(1, lines.stream().filter("pauses"::equals).count(), "paused once for one wait");
        CompanionSession<Login, Member> off = sessionWith(Duration.ZERO);
        off.joined(OTHER, login("Bo"));
        off.leftForSecondLogin(OTHER);
        assertEquals(1, lines.stream().filter("pauses"::equals).count(), "a limit of zero pauses nobody");
    }

    /** R1: what an earlier leave kept stays as it is. */
    @Test
    void aLeaveForASecondLoginForgetsNothingThatWasKept() {
        session.joined(ID, login("Ann"));
        session.left(ID);
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        assertEquals(Optional.of(STOOD), session.keptPlaceOf(ID), "the place kept by the earlier leave");
    }

    /** R4: at 119.999 s the companion still waits; at 120 s it is an ordinary leave, the place kept at that time. */
    @Test
    void theWaitRunsOutAtTheLimitExactlyAndThenIsAnOrdinaryLeaveWithThePlaceKept() {
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        now = START.plus(LIMIT).minusMillis(1);
        assertEquals(List.of(), linesOf(session::tick), "the tick at 119.999 s");
        assertTrue(session.hasCompanion(ID), "a companion at 119.999 s");
        now = START.plus(LIMIT);
        assertEquals(List.of(TOO_LATE, "ended 1 LEFT", "removed"), linesOf(session::tick), "the tick at 120 s");
        assertAll(
                () -> assertFalse(session.hasCompanion(ID), "a companion at 120 s"),
                () -> assertEquals(Optional.of(STOOD), session.keptPlaceOf(ID), "the place kept"));
        now = now.plusSeconds(30);
        assertEquals("T|Wren|joining: at the kept place", linesOf(() -> session.joined(ID, login("Ann"))).getFirst(),
                "the place was kept at 120 s, not at the start of the wait");
    }

    /** R4: a body that throws as it is taken out at the limit is contained as in any leave. */
    @Test
    void aThrowWhenTheWaitRunsOutIsContainedAsInALeaveThatThrows() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsAsItIsRemoved = true;
        session.leftForSecondLogin(ID);
        now = START.plus(LIMIT);
        List<String> tick = linesOf(session::tick);
        assertAll(
                () -> assertEquals(List.of(TOO_LATE, "ended 1 LEFT"), tick.subList(0, 2), tick.toString()),
                () -> assertTrue(tick.getLast().startsWith(
                        "T|Wren|taking the body out threw; it is kept and taken out again: "), tick.toString()),
                () -> assertFalse(session.hasCompanion(ID), "a companion"),
                () -> assertEquals(Optional.empty(), session.keptPlaceOf(ID), "a place kept"));
    }

    /** R5: the stop during a wait is as any stop. */
    @Test
    void theStopDuringAWaitIsAsAnyStop() {
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        assertEquals(List.of("ended 1 SERVER_STOP", "removed"), linesOf(session::stopping));
        assertAll(
                () -> assertFalse(session.hasCompanion(ID), "a companion"),
                () -> assertEquals(Optional.empty(), session.keptPlaceOf(ID), "a place kept"));
        now = START.plus(LIMIT);
        assertEquals(List.of(), linesOf(session::tick), "a tick after the stop");
    }

    /** R5: nothing of a wait outlives the companion: one made after the stop is ticked. */
    @Test
    void aWaitDoesNotOutliveItsCompanionPastTheStop() {
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        session.stopping();
        session.joined(ID, login("Ann"));
        session.tick();
        assertEquals(1, members.getLast().ticks, "ticks of the companion made after the stop");
    }

    /** R6: a second call for one already waiting is refused loudly, and the wait keeps its first time. */
    @Test
    void aSecondCallForOneAlreadyWaitingIsRefusedAndKeepsTheFirstTime() {
        troubles = new ArrayList<>();
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        now = START.plusSeconds(60);
        assertEquals(List.of(REFUSED), linesOf(() -> session.leftForSecondLogin(ID)));
        assertEquals(1, troubles.size(), "troubles logged");
        now = START.plus(LIMIT);
        assertEquals(List.of(TOO_LATE, "ended 1 LEFT", "removed"), linesOf(session::tick),
                "the tick 60 s after the second call, 120 s after the first");
    }

    /** An owner whose join threw has no companion: their leave for a second login does nothing. */
    @Test
    void aLeaveForASecondLoginForAnIdWithNoCompanionDoesNothing() {
        troubles = new ArrayList<>();
        session.joined(OTHER, login("Bo"));
        assertEquals(List.of(), linesOf(() -> session.leftForSecondLogin(ID)));
        assertAll(
                () -> assertEquals(0, troubles.size(), "troubles logged"),
                () -> assertFalse(session.hasCompanion(ID), "a companion for that id"),
                () -> assertTrue(session.hasCompanion(OTHER), "the other's companion"),
                () -> assertEquals(1, session.companions(), "companions"));
    }

    /** R2: while waiting nothing is ticked and the owner is not asked; it is never asked, whatever the time. */
    @Test
    void whileWaitingTheCompanionIsNotTickedAndItsOwnerIsNeverAsked() {
        Login ann = login("Ann");
        session.joined(ID, ann);
        session.leftForSecondLogin(ID);
        ann.throwsWhenAsked = true;
        List<String> ticks = linesOf(() -> {
            for (int second : new int[] {0, 30, 60, 119}) {
                now = START.plusSeconds(second);
                session.tick();
            }
        });
        assertAll(
                () -> assertEquals(List.of(), ticks, "what the ticks logged"),
                () -> assertEquals(0, members.getFirst().ticks, "ticks of the companion"));
    }

    /** R2: the tick guard forgets the companion at the leave, as on every way out: a trouble is told again. */
    @Test
    void theTickGuardForgetsTheCompanionAtTheLeaveForASecondLogin() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsOnTick = true;
        session.tick();
        session.tick();
        assertEquals(1, lines.stream().filter(line -> line.contains("its tick threw")).count(), "before the leave");
        session.leftForSecondLogin(ID);
        session.joined(ID, login("Ann again"));
        session.tick();
        assertEquals(2, lines.stream().filter(line -> line.contains("its tick threw")).count(), "after the join");
    }

    /** R3: a join while waiting is part 1's path: the same companion, the welcome, and ticking goes on. */
    @Test
    void aJoinWhileWaitingKeepsTheSameCompanionAndTicksGoOnPastTheLimit() {
        session.joined(ID, login("Ann"));
        Member member = members.getFirst();
        session.leftForSecondLogin(ID);
        now = START.plusSeconds(60);
        assertEquals(List.of("isBack 1", "T|Wren|joining: their companion is still here",
                "Ann again hears: Hello from Wren."), linesOf(() -> session.joined(ID, login("Ann again"))));
        now = START.plus(LIMIT).plusSeconds(600);
        assertEquals(List.of(), linesOf(session::tick), "the tick long after the limit");
        assertAll(
                () -> assertSame(member, session.companionOf(ID).orElse(null), "the companion"),
                () -> assertEquals(1, members.size(), "members made"),
                () -> assertEquals(1, member.ticks, "ticks of the companion"),
                () -> assertEquals("Ann again", listener.owner.login().name, "the login in the seat"));
    }

    /** The listener is told it is back only for a companion that waited: a plain second join is not that. */
    @Test
    void aJoinOfACompanionThatDoesNotWaitTellsTheListenerNothingOfIt() {
        session.joined(ID, login("Ann"));
        assertEquals(List.of("T|Wren|joining: their companion is still here", "Ann again hears: Hello from Wren."),
                linesOf(() -> session.joined(ID, login("Ann again"))));
    }

    /** The wait ended by the limit is an end, not a return: the listener hears ended and no isBack. */
    @Test
    void aWaitThatRunsOutIsToldAsAnEndAndNotAsAReturn() {
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        now = START.plus(LIMIT);
        assertEquals(List.of(TOO_LATE, "ended 1 LEFT", "removed"), linesOf(session::tick));
    }

    /** Waiting is told once a wait: a refused second call is not told, a new wait after a return is. */
    @Test
    void theListenerIsToldOfEachWaitAndEachReturnOnceAndNotOfARefusedCall() {
        troubles = new ArrayList<>();
        session.joined(ID, login("Ann"));
        session.leftForSecondLogin(ID);
        assertEquals(List.of(REFUSED), linesOf(() -> session.leftForSecondLogin(ID)), "the refused second call");
        session.joined(ID, login("Ann again"));
        assertEquals(List.of(WAITS, "pauses", "waits 1"), linesOf(() -> session.leftForSecondLogin(ID)), "a new wait");
    }

    /** One made fresh whose arrival threw is in the session, so the listener is told of it, and of its wait. */
    @Test
    void aWaitIsToldForACompanionMadeFreshWhoseArrivalThrew() {
        nextThrowsAsItArrives = true;
        List<String> fresh = linesOf(() -> assertThrows(IllegalStateException.class,
                () -> session.fresh(ID, login("Ann"))));
        assertAll(
                () -> assertTrue(fresh.contains("made 1 FRESH"), fresh.toString()),
                () -> assertTrue(session.hasCompanion(ID), "a companion that stays in the session"),
                () -> assertEquals(List.of(WAITS, "pauses", "waits 1"),
                        linesOf(() -> session.leftForSecondLogin(ID)), "a wait, told"));
    }

    /**
     * Staged first: a new one that cannot be given all of the old one's pack is thrown away, and the old one is given
     * back with nothing removed, ended or told.
     */
    @Test
    void madeFreshWhenTheStageSaysNoTheOldOneStaysAsItWasWithNothingToldOrRemoved() {
        MemberMaker<Login, Member> refusing = new MemberMaker<>() {
            @Override
            public Member make(OwnerSeat<Login> owner) {
                return CompanionSessionPortsTest.this.make(owner);
            }

            @Override
            public Optional<Staged> stage(Member next, Member old) {
                lines.add("stage " + (members.indexOf(old) + 1) + " to " + (members.indexOf(next) + 1) + " says no");
                return Optional.empty();
            }
        };
        CompanionSession<Login, Member> keeping = sessionMadeBy(refusing, LIMIT);
        keeping.joined(ID, login("Ann"));
        Member[] given = new Member[1];
        List<String> fresh = linesOf(() -> given[0] = keeping.fresh(ID, login("Ann")));
        assertAll(
                () -> assertEquals(List.of("stage 1 to 2 says no",
                        "T|Wren|fresh stopped: the maker gave no hand-over (no stage step, or the new companion could not"
                                + " be given all of the old one's pack); the old one stays"), fresh),
                () -> assertSame(members.getFirst(), given[0], "the old one is given back"),
                () -> assertSame(members.getFirst(), keeping.companionOf(ID).orElse(null), "the owner's companion"),
                () -> assertEquals(1, keeping.companions(), "companions"));
    }

    /**
     * A maker that has makeFresh and forgets the stage step (the platform's mistake of run 41): with a default that
     * said yes the swap went on and the old pack was lost in silence. Now fresh stops: the old one stays in the
     * session with its pack, nothing is removed or told, and no new body is made.
     */
    @Test
    void aMakerWithMakeFreshAndNoStageStepStopsFreshAndTheOldOneStaysWithItsPack() {
        MemberMaker<Login, Member> forgetful = new MemberMaker<>() {
            @Override
            public Member make(OwnerSeat<Login> owner) {
                return CompanionSessionPortsTest.this.make(owner);
            }

            @Override
            public Member makeFresh(OwnerSeat<Login> owner, Member old) {
                lines.add("made while " + (members.indexOf(old) + 1) + " stands");
                return CompanionSessionPortsTest.this.make(owner);
            }
        };
        CompanionSession<Login, Member> forgetting = sessionMadeBy(forgetful, LIMIT);
        forgetting.joined(ID, login("Ann"));
        Member[] given = new Member[1];
        List<String> fresh = linesOf(() -> given[0] = forgetting.fresh(ID, login("Ann")));
        assertAll(
                () -> assertSame(members.getFirst(), given[0], "the old one is given back"),
                () -> assertSame(members.getFirst(), forgetting.companionOf(ID).orElse(null), "the owner's companion"),
                () -> assertEquals(1, forgetting.companions(), "companions"),
                () -> assertTrue(fresh.stream().noneMatch(line -> line.contains("removed") || line.contains("ended")),
                        fresh.toString()),
                () -> assertTrue(fresh.stream().anyMatch(line -> line.contains("fresh stopped: the maker gave no")),
                        fresh.toString()),
                () -> assertEquals(2, members.size(), "the new one was made but never given a body or the place"));
    }

    /** Each telling is contained as the others are: a listener who throws is logged and nothing else changes. */
    @Test
    void aListenerThatThrowsAsItIsToldOfAWaitOrAReturnIsContained() {
        session.joined(ID, login("Ann"));
        listener.throwing = true;
        assertEquals(List.of(WAITS, "pauses",
                "T|Wren|telling the listener threw: java.lang.IllegalStateException: listener"),
                linesOf(() -> session.leftForSecondLogin(ID)), "the wait");
        assertTrue(session.hasCompanion(ID), "the companion after the wait");
        assertEquals(List.of("T|Wren|telling the listener threw: java.lang.IllegalStateException: listener",
                "T|Wren|joining: their companion is still here", "Ann again hears: Hello from Wren."),
                linesOf(() -> session.joined(ID, login("Ann again"))), "the return");
        listener.throwing = false;
        now = START.plus(LIMIT).plusSeconds(600);
        assertEquals(List.of(), linesOf(session::tick), "a tick long after: the wait ended with the return");
        assertEquals(1, members.getFirst().ticks, "ticks of the companion");
    }

    /** A limit of 0 is the rule off: the call is an ordinary leave. */
    @Test
    void aLimitOfZeroMakesTheCallAnOrdinaryLeave() {
        CompanionSession<Login, Member> off = sessionWith(Duration.ZERO);
        off.joined(ID, login("Ann"));
        assertEquals(List.of("ended 1 LEFT", "removed"), linesOf(() -> off.leftForSecondLogin(ID)));
        assertAll(
                () -> assertFalse(off.hasCompanion(ID), "a companion"),
                () -> assertEquals(Optional.of(STOOD), off.keptPlaceOf(ID), "the place kept"),
                () -> assertEquals(List.of(), linesOf(() -> off.leftForSecondLogin(ID)), "a call for no one"));
    }

    private static final PutAwayLines LINES = new PutAwayLines("not yet", "away");
    private static final String LEAVES = "T|Wren|" + CompanionSession.LEAVES_LINE;
    private static final String NOT_YET = "T|Wren|" + CompanionSession.NOT_AWAY_YET_LINE;
    private static final String PUT_AWAY = "T|Wren|" + CompanionSession.PUT_AWAY_LINE;
    private static final String COMES_BACK = "T|Wren|" + CompanionSession.COMES_BACK_LINE;
    private static final String PUT_AWAY_REFUSED =
            "T|Wren|putting it away refused: it waits for its owner, or is leaving already; nothing changes";

    /** Ann's companion, joined and put away by the first try. Returns the number of that putting away. */
    private long putAway() {
        session.joined(ID, login("Ann"));
        session.putAway(ID, LINES);
        return session.putAwayNumber(ID).orElseThrow();
    }

    @Test
    void putAwayItStaysInTheSessionNotTickedAndTheListenerThenTheOwnerAreTold() {
        session.joined(ID, login("Ann"));
        Member member = members.getFirst();
        assertEquals(List.of(LEAVES, "starts to leave", "tries to go", PUT_AWAY, "isPutAway 1", "Ann hears: away"),
                linesOf(() -> assertTrue(session.putAway(ID, LINES))));
        assertEquals(List.of(), linesOf(session::tick), "a tick while it is put away");
        assertAll(
                () -> assertSame(member, session.companionOf(ID).orElse(null), "the companion"),
                () -> assertTrue(session.isPutAway(ID), "put away"),
                () -> assertFalse(session.isLeaving(ID), "leaving"),
                () -> assertEquals(0, member.ticks, "ticks"),
                () -> assertEquals(Optional.empty(), session.keptPlaceOf(ID), "a place kept by it"));
    }

    /** Until a try works it is leaving: no notice, no tick, one trouble logged and its owner told once. */
    @Test
    void aTryThatFailsIsMadeAgainEachTickAndTheTroubleIsLoggedAndToldOnce() {
        troubles = new ArrayList<>();
        session.joined(ID, login("Ann"));
        Member member = members.getFirst();
        member.triesThatThrow = 2;
        assertEquals(List.of(LEAVES, "starts to leave", "tries to go", NOT_YET, "Ann hears: not yet"),
                linesOf(() -> assertTrue(session.putAway(ID, LINES))));
        assertAll(
                () -> assertTrue(session.isLeaving(ID), "leaving"),
                () -> assertFalse(session.isPutAway(ID), "put away"),
                () -> assertTrue(session.putAwayNumber(ID).isEmpty(), "a number to come back by"));
        assertEquals(List.of("tries to go"), linesOf(session::tick), "the second try throws too");
        assertEquals(List.of("tries to go", PUT_AWAY, "isPutAway 1", "Ann hears: away"), linesOf(session::tick));
        assertEquals(List.of(), linesOf(session::tick), "no try after that");
        assertEquals(1, troubles.size(), "troubles");
        assertEquals(0, member.ticks, "ticks");
    }

    /** No throw, but a body still in the world: that is not put away either. */
    @Test
    void aTryThatLeavesABodyInTheWorldDoesNotCount() {
        troubles = new ArrayList<>();
        session.joined(ID, login("Ann"));
        members.getFirst().staysInTheWorld = true;
        session.putAway(ID, LINES);
        assertTrue(session.isLeaving(ID));
        assertEquals("its body is still in the world", troubles.getFirst().getMessage());
        members.getFirst().staysInTheWorld = false;
        session.tick();
        assertTrue(session.isPutAway(ID));
    }

    /** The notices come after it is put away, each on its own: one that throws is logged, not tried again. */
    @Test
    void noticesThatThrowChangeNothingAndAreNotGivenAgain() {
        troubles = new ArrayList<>();
        Login ann = login("Ann");
        session.joined(ID, ann);
        listener.throwing = true;
        ann.throwsWhenToldOnce = true;
        assertEquals(List.of(LEAVES, "starts to leave", "tries to go", PUT_AWAY, "T|Wren|telling the listener threw",
                "T|Wren|telling their owner threw"), linesOf(() -> session.putAway(ID, LINES)));
        listener.throwing = false;
        assertEquals(List.of(), linesOf(session::tick));
        assertTrue(session.isPutAway(ID));
    }

    @Test
    void broughtBackItIsTickedAgainAndTheListenerIsTold() {
        long number = putAway();
        assertEquals(List.of("comes back", COMES_BACK, "cameBack 1"),
                linesOf(() -> assertTrue(session.comeBack(ID, number))));
        session.tick();
        assertAll(
                () -> assertEquals(1, members.size(), "members made"),
                () -> assertEquals(1, members.getFirst().ticks, "ticks"),
                () -> assertFalse(session.isPutAway(ID), "put away"),
                () -> assertFalse(session.isLeaving(ID), "leaving"));
    }

    /** A number is good for one return, and only of the putting away it is of; one that is leaving has none. */
    @Test
    void aReturnWithAnOldNumberOrASecondOneWithTheSameDoesNothing() {
        long first = putAway();
        assertTrue(session.comeBack(ID, first));
        assertEquals(List.of(), linesOf(() -> assertFalse(session.comeBack(ID, first), "a second one")));
        session.putAway(ID, LINES);
        assertEquals(List.of(), linesOf(() -> assertFalse(session.comeBack(ID, first), "at a later leave")));
        assertTrue(session.isPutAway(ID));
        session.left(ID);
        long next = putAway();
        assertEquals(List.of(), linesOf(() -> assertFalse(session.comeBack(ID, next - 1), "of one that ended")));
        assertFalse(session.comeBack(OTHER, 0), "nobody's");
        assertTrue(session.comeBack(ID, next));
        members.getLast().staysInTheWorld = true;
        troubles = new ArrayList<>();
        session.putAway(ID, LINES);
        assertFalse(session.comeBack(ID, next + 1), "while it is leaving");
    }

    @Test
    void puttingAwayNobodyOrOneAlreadyLeavingOrWaitingChangesNothing() {
        troubles = new ArrayList<>();
        assertEquals(List.of(), linesOf(() -> assertFalse(session.putAway(ID, LINES), "nobody")));
        long number = putAway();
        assertEquals(List.of(PUT_AWAY_REFUSED), linesOf(() -> assertTrue(session.putAway(ID, LINES))));
        assertEquals(number, session.putAwayNumber(ID).orElseThrow(), "its number stays good");
        session.joined(OTHER, login("Bo"));
        session.leftForSecondLogin(OTHER);
        assertEquals(List.of(PUT_AWAY_REFUSED), linesOf(() -> assertTrue(session.putAway(OTHER, LINES))));
        assertFalse(session.isLeaving(OTHER) || session.isPutAway(OTHER), "their owner is not here");
    }

    /** A second login keeps it put away: nothing to pause, and the listener hears neither that it waits nor is back. */
    @Test
    void aSecondLoginKeepsItPutAwayAndTheListenerIsToldNeitherOfAWaitNorOfAReturn() {
        long number = putAway();
        assertEquals(List.of(WAITS), linesOf(() -> session.leftForSecondLogin(ID)));
        assertFalse(session.comeBack(ID, number), "while its owner is gone");
        assertEquals(List.of("isPutAway 1", "T|Wren|joining: their companion is still here",
                "Ann again hears: Hello from Wren."), linesOf(() -> session.joined(ID, login("Ann again"))));
        assertTrue(session.isPutAway(ID));
        assertFalse(session.comeBack(ID, number), "a return asked for before or during the wait is of the old number");
        assertTrue(session.comeBack(ID, session.putAwayNumber(ID).orElseThrow()), "a fresh ask is good");
    }

    /** Leaving, its owner gone for a second login: its body is paused, and no try is made until they are back. */
    @Test
    void whileItsOwnerIsGoneForASecondLoginOneThatIsLeavingIsNotTriedAgain() {
        troubles = new ArrayList<>();
        session.joined(ID, login("Ann"));
        members.getFirst().triesThatThrow = 1;
        session.putAway(ID, LINES);
        assertEquals(List.of(WAITS, "pauses"), linesOf(() -> session.leftForSecondLogin(ID)));
        assertEquals(List.of(), linesOf(session::tick));
        session.joined(ID, login("Ann again"));
        assertEquals(List.of("tries to go", PUT_AWAY, "isPutAway 1", "Ann again hears: away"),
                linesOf(session::tick));
    }

    /** Every end is the ordinary one, leaving or put away, and nothing of it is left for the next companion. */
    @Test
    void aLogOutTheStopAndAFreshOneEndItAsAnyOther() {
        putAway();
        assertEquals(List.of("ended 1 LEFT", "removed"), linesOf(() -> session.left(ID)));
        putAway();
        assertEquals(List.of("ended 1 SERVER_STOP", "removed"), linesOf(session::stopping));
        putAway();
        session.fresh(ID, login("Ann"));
        session.tick();
        assertEquals(1, members.getLast().ticks, "ticks of the fresh one");
        troubles = new ArrayList<>();
        members.getLast().staysInTheWorld = true;
        session.putAway(ID, LINES);
        assertEquals(List.of("ended 1 LEFT", "removed"), linesOf(() -> session.left(ID)), "while it is leaving");
        assertEquals(List.of(), linesOf(session::tick));
    }

    /** The wait of a second login runs out while it is put away: the ordinary leave. */
    @Test
    void aWaitThatRunsOutEndsOneThatIsPutAway() {
        putAway();
        session.leftForSecondLogin(ID);
        now = START.plus(LIMIT);
        assertEquals(List.of(TOO_LATE, "ended 1 LEFT", "removed"), linesOf(session::tick));
        assertFalse(session.hasCompanion(ID));
    }

    /** The guard forgets a trouble as it is put away: one after its return is told again. */
    @Test
    void aTroubleFromBeforeItWasPutAwayIsForgotten() {
        session.joined(ID, login("Ann"));
        members.getFirst().throwsOnTick = true;
        session.tick();
        session.putAway(ID, LINES);
        session.comeBack(ID, session.putAwayNumber(ID).orElseThrow());
        List<String> tick = linesOf(session::tick);
        assertEquals("Ann hears: Wren has run into a problem and may not respond.", tick.getLast(), tick.toString());
    }
}
