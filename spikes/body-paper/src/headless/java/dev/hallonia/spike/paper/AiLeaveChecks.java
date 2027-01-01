package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.LoopClock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Issue 420, the owner's ruling for the AI app closed mid-play and in no other case: "1, for up to 200sec then 2" (keep
 * the last order, then leave), the 200 seconds counted "At the last contact (Recommended)" (2026-12-25 and 2026-12-26).
 * The loop contract's "gone" (section 4) is the condition that the app is closed; the loop's settings are the defaults,
 * 120 seconds to "gone" and 200 to leaving. The checks move the loop's own clock ({@link MovableClock}) instead of
 * waiting 200 seconds; the loop's own waits (the wait timer, 5 seconds) take about as long as they do in play, and the
 * server's ticks run as they do.
 *
 * <p>The owner's lines: "Ranger's AI has gone. They keep their last order." at "gone", and one line at leaving
 * (contract W5, Proposed). The expected values are the ruling's: the times, what the owner is told, and who is still
 * there; none comes from running the code.
 */
final class AiLeaveChecks {
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    private static final String LEAVE_LINE = PutAwayChecks.LEFT_LINE;
    /** In the server's seconds, 20 ticks each ({@link AiGoneChecks.GoneCheck#untilTicked}). */
    private static final long LIMIT_SECONDS = 15;

    private AiLeaveChecks() {
    }

    static List<Check> all() {
        return List.of(new LeavesAtTheCount(), new ContactMovesTheCountOn(), new QuietButConnectedAndNeverLedStay());
    }

    /**
     * The loop's two clocks as a check moves them, forward and never back. The wall time ({@link #instant}), which
     * "gone" is judged by, starts at the system's and moves only when the check moves it. The monotonic time
     * ({@link #nanos}), which the loop's waits and the count of leaving run on, also moves while the loop waits on it:
     * each slice of a wait moves it on by as long as the slice may block (20 ms, also if the wait is woken earlier,
     * so the sum can run ahead of the time really spent). So every wait ends by its own limit though
     * nobody moves the clock, and between waits it stands still, however long the server's ticks take.
     */
    static final class MovableClock implements InstantSource, LoopClock {
        private static final long SLICE_NANOS = Duration.ofMillis(20).toNanos();

        private final Instant start = Instant.now();
        private final AtomicLong wallNanos = new AtomicLong();
        private final AtomicLong monotonicNanos = new AtomicLong();

        @Override
        public Instant instant() {
            return start.plusNanos(wallNanos.get());
        }

        @Override
        public long nanos() {
            return monotonicNanos.get();
        }

        @Override
        public long waitSlice(long remainingNanos) {
            long slice = Math.min(remainingNanos, SLICE_NANOS);
            monotonicNanos.addAndGet(slice);
            return slice;
        }

        /**
         * Moves the wall time on, and the monotonic time up to it. What the loop's waits took is part of the seconds,
         * not added to them, so 199 seconds after a wait call arrived are 199 on both, though the call took 5.
         */
        void advance(long seconds) {
            advanceWall(seconds);
            reach(wallNanos.get());
        }

        /** Moves the wall time alone, so no wait timer runs out by it; the next {@link #advance} closes the gap. */
        void advanceWall(long seconds) {
            wallNanos.addAndGet(Duration.ofSeconds(seconds).toNanos());
        }

        /** Moves the monotonic time on to {@code nanos}, a reading of {@link #nanos} or later, if it is not past it. */
        void reach(long nanos) {
            monotonicNanos.accumulateAndGet(nanos, Math::max);
        }
    }

    /** A check on the loop's own clock; {@link PutAwayChecks} has more of them. */
    abstract static class LeaveCheck extends AiGoneChecks.GoneCheck {
        final MovableClock clock = new MovableClock();

        @Override
        InstantSource clock() {
            return clock;
        }

        @Override
        LoopClock loopClock() {
            return clock;
        }

        @Override
        public int timeoutTicks() {
            return 3600;
        }

        boolean companionHere() throws Exception {
            return onMain(() -> owner.companion() != null && !own.demo.isPutAway(owner.player.id()));
        }

        void expectCompanionHere(String when) throws Exception {
            expect(companionHere(), "the companion was gone " + when);
        }

        /** A line or a state that the question asked every 20 ticks brings: watched for, never a fixed tick. */
        void within(java.util.function.BooleanSupplier holds, String otherwise) throws Exception {
            untilTicked(holds, LIMIT_SECONDS, otherwise);
        }

        List<String> lines(int from) throws Exception {
            return heardSince(owner, from);
        }

        boolean goneLineHeard(int from) {
            try {
                return lines(from).contains(GONE_LINE);
            } catch (Exception unreadable) {
                return false;
            }
        }

        boolean companionAbsent() {
            try {
                return !companionHere();
            } catch (Exception unreadable) {
                return false;
            }
        }
    }

    /** The ruling itself: last contact at 0; "gone" at 120, nothing before; leaves at 200, not before. */
    private static final class LeavesAtTheCount extends LeaveCheck {
        @Override
        public String id() {
            return "loop_ai_app_closed_companion_leaves_after_the_count";
        }

        @Override
        public String claim() {
            return "An AI app that made one wait call and then nothing: at 119 seconds after it nothing has been told;"
                    + " at 120 the owner is told \"" + GONE_LINE + "\" and the companion keeps hold; at 199 the"
                    + " companion is still there; at 200 the owner is told \"" + LEAVE_LINE + "\" and the companion"
                    + " is put away; 600 more seconds of silence bring nothing back";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            expectEqual(Map.of("nothing_yet", true, "companion", "here"), call("wait_for_event", Map.of()),
                    "the one wait call");
            expect(attached(), "not attached after the wait call");
            clock.advance(119);
            quietly();
            expectEqual(List.of(), lines(heard), "the lines 119 seconds after the last contact");
            expect(attached(), "gone before 120 seconds");
            clock.advance(1);
            within(() -> goneLineHeard(heard), "no gone line within " + LIMIT_SECONDS + " seconds of 120");
            expect(!attached(), "still attached at 120");
            expectTheOrderKept();
            clock.advance(79);
            quietly();
            expectCompanionHere("at 199 seconds");
            expectEqual(List.of(GONE_LINE), lines(heard), "the lines at 199 seconds");
            clock.advance(1);
            within(this::companionAbsent,
                    "the companion had not left within " + LIMIT_SECONDS + " seconds of 200");
            quietly();
            expectEqual(List.of(GONE_LINE, LEAVE_LINE), lines(heard), "the lines at 200 seconds");
            clock.advance(600);
            quietly();
            expect(!companionHere(), "600 more seconds of silence brought the companion back");
            expectEqual(List.of(GONE_LINE, LEAVE_LINE), lines(heard), "the lines after 600 more seconds");
            seen.add("one wait call; nothing at 119; told " + GONE_LINE + " at 120; still there at 199; told "
                    + LEAVE_LINE + " and gone at 200; nothing more after 600 seconds of silence");
        }
    }

    /** A contact during the count stops it: the 200 seconds run again from the contact. */
    private static final class ContactMovesTheCountOn extends LeaveCheck {
        @Override
        public String id() {
            return "loop_ai_app_contact_during_the_count_moves_it_on";
        }

        @Override
        public String claim() {
            return "After \"gone\" at 120, a get_status call at 150 is contact: the companion is still there at 200 and"
                    + " at 349 (199 after the call was made), and has left once 200 seconds have passed since its"
                    + " answer, once; the count starts at the call's arrival, which a busy server may make one"
                    + " hand-off later than 150, so the bounds allow that much drift";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            call("wait_for_event", Map.of());
            clock.advance(120);
            within(() -> goneLineHeard(heard), "no gone line within " + LIMIT_SECONDS + " seconds of 120");
            clock.advance(30);
            call("get_status", Map.of());
            // The contact is the call's arrival: at 150, or later if a busy server had it made again. The leaving is
            // looked for 200 seconds after its answer, so after the last arrival by the length of one hand-off at most.
            // The exact second is LoopLeaveTest's, in the core; here it is these bounds.
            long answered = clock.nanos();
            clock.advance(50);
            quietly();
            expectCompanionHere("at 200 seconds, after a contact at 150");
            clock.advance(149);
            quietly();
            expectCompanionHere("at 349 seconds, 199 after the contact");
            expectEqual(List.of(GONE_LINE), lines(heard), "the lines at 349 seconds");
            clock.advance(1);
            clock.reach(answered + Duration.ofSeconds(200).toNanos());
            within(this::companionAbsent,
                    "the companion had not left within " + LIMIT_SECONDS + " seconds of 350");
            quietly();
            expectEqual(List.of(GONE_LINE, LEAVE_LINE), lines(heard), "the lines at 350 seconds");
            seen.add("gone at 120; get_status at 150; there at 200 and 349; told " + LEAVE_LINE + " and gone at 350");
        }
    }

    /**
     * Nothing leaves while the app is only quiet but connected (a wait call open is contact), and a companion no app
     * ever led is not touched, however much time passes.
     */
    private static final class QuietButConnectedAndNeverLedStay extends LeaveCheck {
        /**
         * Longer in real time than the wait timer (30 seconds, and what its slices run over), so a call ending on its
         * timer is no failure here.
         */
        private static final long WAIT_ANSWER_LIMIT_SECONDS = 60;

        @Override
        public String id() {
            return "loop_ai_app_not_closed_or_never_attached_companion_stays";
        }

        @Override
        public String claim() {
            return "With no app ever attached, 1000 seconds on the loop's clock tell the owner nothing and the"
                    + " companion stays; once an app attaches, 300 seconds of the game's time with one wait call open,"
                    + " then two waits one after another, each ended by its timer after the clocks moved 100 seconds"
                    + " on (the loop's own clock moves 400 the first time, as it did not follow the 300 before),"
                    + " leave the companion there and tell nothing";
        }

        /**
         * The wait timer at 30 seconds of real time, so a wait call stays open through the listening that follows
         * it, and the nudge
         * at 10 minutes, more than the check moves the clock on once an app has attached: at its default a nudge would
         * answer the wait call, and the 300 seconds would not be spent with one open.
         */
        @Override
        String settings() {
            return "  wait-seconds: 30\n  nudge-minutes: 10\n";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            clock.advance(1000);
            quietly();
            expectEqual(List.of(), lines(heard), "the lines with no app ever attached");
            expectCompanionHere("with no app ever attached");
            CompletableFuture<Map<String, Object>> open = callInTheBackground("wait_for_event");
            untilAWaitIsOpen();
            // The game's time alone, which "gone" is judged by. The wait timer (at most 45 seconds) runs on the other
            // clock, so the one call stays open through all of the 300 seconds; moving both would end it at once.
            clock.advanceWall(300);
            quietly();
            expect(own.loop().loop().hasOpenWait(),
                    "the wait call should still be open; it may have timed out (30 seconds of real time) or answered"
                    + " early, and then this shows nothing of an open one; its reply: "
                    + (open.isDone() && !open.isCompletedExceptionally() ? open.join() : "none"));
            expect(attached(), "not attached with a wait call open");
            expectCompanionHere("with a wait call open for 300 seconds");
            // The next call takes over while the first is still open, so no moment is without a wait call open: the
            // first answers replaced. Were the first to end on its own timer before, there would be a gap of 300
            // seconds since the last arrival, and the question asked in it would tell "gone" and bring the leaving.
            CompletableFuture<Map<String, Object>> next = callInTheBackground("wait_for_event");
            Map<String, Object> first = open.get(WAIT_ANSWER_LIMIT_SECONDS, TimeUnit.SECONDS);
            expectEqual(Map.of("replaced", true), first,
                    "the reply of the first wait call, which should have answered replaced when the next one came; it"
                    + " may have timed out or answered early, and then for a moment none was open, 300 seconds after"
                    + " the last arrived, and the question asked then tells \"gone\"");
            for (int round = 0; round < 2; round++) {
                if (round > 0) {
                    next = callInTheBackground("wait_for_event");
                    untilAWaitIsOpen();
                }
                // Both clocks: the open call ends on its timer, and then none is open.
                clock.advance(100);
                expectEqual(Map.of("nothing_yet", true, "companion", "here"),
                        next.get(WAIT_ANSWER_LIMIT_SECONDS, TimeUnit.SECONDS), "a later wait call, ended by its timer");
                // The gap with no wait call open: the question is asked in it, 100 seconds of game time after the last
                // arrived (on the loop's own clock 400 in the first round, 100 in the second).
                quietly();
            }
            List<String> told = lines(heard);
            expectEqual(List.of(), told, "the lines while the app kept calling");
            expectCompanionHere("while the app kept calling");
            seen.add("never attached: 1000 seconds, no lines; attached: the first wait call answered " + first
                    + " after 300 seconds, two waits, the clocks 100 seconds on each"
                    + " followed by a gap with no wait open; lines read " + told + "; companion there");
        }
    }
}
