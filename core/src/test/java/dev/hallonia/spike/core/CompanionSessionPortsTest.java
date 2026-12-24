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
    /** Troubles go here as they were thrown, not into the lines, for the one test that asks. */
    private List<RuntimeException> troubles;
    private final CompanionSession<Login, Member> session = sessionWith(LIMIT);

    private CompanionSession<Login, Member> sessionWith(Duration secondLoginWait) {
        return new CompanionSession<>(
            new SessionWords("Wren", "T|", name -> "Hello from " + name + "."), this::make,
            new JoinRule(new CompanionSettings(1), () -> now), listener, new SessionLog() {
                @Override
                public void line(String line) {
                    lines.add(line);
                }

                @Override
                public void trouble(String line, RuntimeException trouble) {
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
        assertEquals(List.of("ended 1 FRESH", "removed", "arrives beside", "made 1 FRESH", "T|Wren|made fresh"),
                linesOf(() -> fresh[0] = session.fresh(ID, login("Ann"))));
        assertAll(
                () -> assertSame(members.get(1), fresh[0], "the companion given back"),
                () -> assertSame(members.get(1), session.companionOf(ID).orElse(null), "the owner's companion"),
                () -> assertEquals(1, session.companions(), "companions"));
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
        assertSame(members.get(1), session.companionOf(ID).orElse(null), "the new one stays");
        assertEquals(List.of("removed"), linesOf(() -> session.left(ID)), "never told of, so no end is told");
    }

    /** The old one is out and no new one came: a companion already removed must not answer the next join. */
    @Test
    void madeFreshAMakerThatThrowsLeavesNoCompanionAndTheNextJoinMakesOne() {
        session.joined(ID, login("Ann"));
        makerThrows = true;
        assertThrows(IllegalStateException.class, () -> session.fresh(ID, login("Ann")));
        assertFalse(session.hasCompanion(ID), "a companion");
        makerThrows = false;
        assertEquals(List.of(JOINING, ARRIVES, "made 1 JOINED", "Ann hears: Hello from Wren."),
                linesOf(() -> session.joined(ID, login("Ann"))));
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
        private boolean throwsOnTick;
        private int ticks;
        private boolean throwsAsItIsRemoved;
        private boolean throwsAsItPauses;
        /** What the test does as the member is paused, before it answers. */
        private Runnable duringPause = () -> { };

        Member(Owner owner, boolean throwsAsItArrives) {
            this.owner = owner;
            this.throwsAsItArrives = throwsAsItArrives;
        }

        @Override
        public void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
            throwIf(throwsAsItArrives);
            lines.add("arrives by " + tries);
        }

        @Override
        public void arriveBesideOwner() {
            throwIf(throwsAsItArrives);
            lines.add("arrives beside");
        }

        @Override
        public Optional<Standing> lastPlace() {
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
        public void remove() {
            throwIf(throwsAsItIsRemoved);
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

        @Override
        public void made(UUID id, Member member, OwnerSeat<Login> owner, Made how) {
            tell("made " + id.getLeastSignificantBits() + " " + how);
            this.owner = owner;
            assertSame(members.getLast(), member, "the companion told of");
        }

        @Override
        public void ended(UUID id, Ended how) {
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
                        "T|Wren|taking the body out threw; nothing more is tried: "), tick.toString()),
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

    /** Only for a companion the listener was told of: one made fresh whose arrival threw is not. */
    @Test
    void aWaitIsNotToldForACompanionTheListenerWasNotToldOf() {
        nextThrowsAsItArrives = true;
        assertThrows(IllegalStateException.class, () -> session.fresh(ID, login("Ann")));
        assertTrue(session.hasCompanion(ID), "a companion that stays in the session");
        assertEquals(List.of(WAITS, "pauses"), linesOf(() -> session.leftForSecondLogin(ID)),
                "a wait, told to no one");
        nextThrowsAsItArrives = false;
        assertEquals(List.of("T|Wren|joining: their companion is still here", "Ann again hears: Hello from Wren."),
                linesOf(() -> session.joined(ID, login("Ann again"))), "a return, told to no one");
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
}
