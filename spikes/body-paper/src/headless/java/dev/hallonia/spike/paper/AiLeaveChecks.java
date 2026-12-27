package dev.hallonia.spike.paper;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Issue 420, the owner's ruling for the AI app closed mid-play and in no other case: "1, for up to 200sec then 2" (keep
 * the last order, then leave), the 200 seconds counted "At the last contact (Recommended)" (2026-12-25 and 2026-12-26).
 * The loop contract's "gone" (section 4) is the condition that the app is closed; the loop's settings are the defaults,
 * 120 seconds to "gone" and 200 to leaving. The checks move the loop's own clock ({@link MovableClock}) instead of
 * waiting 200 seconds; the loop's real waits (the wait timer, 5 seconds) and the server's ticks run as they do.
 *
 * <p>The owner's lines: "Ranger's AI has gone. They keep their last order." at "gone", and one line at leaving
 * (contract W5, Proposed). The expected values are the ruling's: the times, what the owner is told, and who is still
 * there; none comes from running the code.
 */
final class AiLeaveChecks {
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    private static final String LEAVE_LINE = PutAwayChecks.LEFT_LINE;
    private static final long CLOCK_LIMIT_SECONDS = 15;

    private AiLeaveChecks() {
    }

    static List<Check> all() {
        return List.of(new LeavesAtTheCount(), new ContactMovesTheCountOn(), new QuietButConnectedAndNeverLedStay());
    }

    /**
     * A loop clock a check moves forward, never back; starts at the system's time. The wall time ({@link #instant}) and
     * the monotonic time the count of leaving runs on ({@link #nanos}) move together.
     */
    static final class MovableClock implements InstantSource {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.now());
        private final long startNanos = System.nanoTime();
        private final AtomicLong skewNanos = new AtomicLong();

        @Override
        public Instant instant() {
            return now.get();
        }

        long nanos() {
            return startNanos + skewNanos.get();
        }

        void advance(long seconds) {
            skewNanos.addAndGet(Duration.ofSeconds(seconds).toNanos());
            now.updateAndGet(was -> was.plus(Duration.ofSeconds(seconds)));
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
        java.util.function.LongSupplier monotonicNanos() {
            return clock::nanos;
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

        /** Clock time: a line or a state the once-a-second question brings, watched for, never a fixed tick. */
        void within(java.util.function.BooleanSupplier holds, String otherwise) throws Exception {
            until(holds, CLOCK_LIMIT_SECONDS, otherwise);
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
            within(() -> goneLineHeard(heard), "no gone line within " + CLOCK_LIMIT_SECONDS + " seconds of 120");
            expect(!attached(), "still attached at 120");
            expectTheOrderKept();
            clock.advance(79);
            quietly();
            expectCompanionHere("at 199 seconds");
            expectEqual(List.of(GONE_LINE), lines(heard), "the lines at 199 seconds");
            clock.advance(1);
            within(this::companionAbsent,
                    "the companion had not left within " + CLOCK_LIMIT_SECONDS + " seconds of 200");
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
                    + " at 349 (199 after it), and has left at 350, once";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            call("wait_for_event", Map.of());
            clock.advance(120);
            within(() -> goneLineHeard(heard), "no gone line within " + CLOCK_LIMIT_SECONDS + " seconds of 120");
            clock.advance(30);
            call("get_status", Map.of());
            clock.advance(50);
            quietly();
            expectCompanionHere("at 200 seconds, after a contact at 150");
            clock.advance(149);
            quietly();
            expectCompanionHere("at 349 seconds, 199 after the contact");
            expectEqual(List.of(GONE_LINE), lines(heard), "the lines at 349 seconds");
            clock.advance(1);
            within(this::companionAbsent,
                    "the companion had not left within " + CLOCK_LIMIT_SECONDS + " seconds of 350");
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
        /** Longer in real time than the wait timer (30 seconds), so a call ending on its timer is no failure here. */
        private static final long WAIT_ANSWER_LIMIT_SECONDS = 60;

        @Override
        public String id() {
            return "loop_ai_app_not_closed_or_never_attached_companion_stays";
        }

        @Override
        public String claim() {
            return "With no app ever attached, 1000 seconds on the loop's clock tell the owner nothing and the"
                    + " companion stays; once an app attaches, 300 seconds with a wait call open, then two waits one after"
                    + " another 100 seconds apart, leave the companion there and tell nothing";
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
            clock.advance(300);
            quietly();
            expect(own.loop().loop().hasOpenWait(),
                    "the wait call did not stay open (expected: open; a timeout or an early answer, its 30-second"
                    + " real timer run out in the listening on a slow server, shows nothing of one); its reply: "
                    + (open.isDone() && !open.isCompletedExceptionally() ? open.join() : "none"));
            expect(attached(), "not attached with a wait call open");
            expectCompanionHere("with a wait call open for 300 seconds");
            // The next call takes over while the first is still open, so no moment is without a wait call open: the
            // first answers replaced. Were the first to end on its own timer before, there would be a gap of 300
            // seconds since the last arrival, and the question asked in it would tell "gone" and bring the leaving.
            CompletableFuture<Map<String, Object>> next = callInTheBackground("wait_for_event");
            Map<String, Object> first = open.get(WAIT_ANSWER_LIMIT_SECONDS, TimeUnit.SECONDS);
            expectEqual(Map.of("replaced", true), first,
                    "the reply of the wait call open for 300 seconds (expected: replaced by the"
                    + " next call; a timeout or an early answer means its real timer ran out before the next call"
                    + " arrived: for a moment no wait call was open, 300 seconds after the last arrived, and the"
                    + " question asked then tells \"gone\")");
            for (int round = 0; round < 2; round++) {
                if (round > 0) {
                    next = callInTheBackground("wait_for_event");
                    untilAWaitIsOpen();
                }
                clock.advance(100);
                next.get(WAIT_ANSWER_LIMIT_SECONDS, TimeUnit.SECONDS);
                // The gap with no wait call open: the question is asked in it, 100 seconds after the last arrived.
                quietly();
            }
            List<String> told = lines(heard);
            expectEqual(List.of(), told, "the lines while the app kept calling");
            expectCompanionHere("while the app kept calling");
            seen.add("never attached: 1000 seconds, no lines; attached: the first wait call answered " + first + " after 300 seconds, two waits 100 seconds apart each"
                    + " followed by a gap with no wait open; lines read " + told + "; companion there");
        }
    }
}
