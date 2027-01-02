package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.LoopClock;
import dev.hallonia.spike.paper.companion.Stance;
import java.time.Duration;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Loop contract, N16, as an AI app would meet it over HTTP: the game's server ends a loop after so many tool calls.
 * Owner decision of 2027-01-01, "Yes, 300 calls (Recommended)": "Same limit for every AI app. A long evening needs a
 * restart of the AI; the number is a setting."
 *
 * <p>Each check starts a loop of its own with {@code calls-per-loop} at the least it takes, 50, and the wait timer at
 * its least, 5 seconds. Most of the calls are {@code get_status}, which answers at once, so the limit is reached in
 * seconds. The owner's lines are the ones there were: W2 as for a {@code stop}, and "No AI is attached to Ranger."
 */
final class AiCallLimitChecks {
    private static final int LIMIT = 50;
    private static final String SETTINGS = "  calls-per-loop: " + LIMIT + "\n";
    private static final long WAIT_MILLIS = 5_000L;
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    private static final String NO_AI_LINE = "No AI is attached to Ranger.";
    private static final Map<String, Object> ENDED = Map.of("session_ended", true);
    private static final Map<String, Object> NOTHING_YET = Map.of("nothing_yet", true, "companion", "here");
    /** In the server's seconds, 20 ticks each ({@link AiGoneChecks.GoneCheck#untilTicked}). */
    private static final long LINE_LIMIT_SECONDS = 15;

    private AiCallLimitChecks() {
    }

    static List<Check> all() {
        return List.of(new EndsAtTheLimit(), new HeldWhileItDoesNotListen(), new NewAttachCountsAnew(),
                new OrderForTheEventInHand());
    }

    private abstract static class LimitCheck extends AiGoneChecks.GoneCheck {
        @Override
        String settings() {
            return SETTINGS;
        }

        /** One call and no second one, whatever it answers: a call made again when busy would be counted too. */
        Map<String, Object> one(String tool, Map<String, ?> arguments) {
            return AiOrderChecks.sentOnce(own.port(), tool, arguments);
        }

        /**
         * A wait call, which attaches the AI, and then {@code get_status} until {@code calls} calls are made; fails the
         * check if the loop ended one of them. It stops at the first that was ended: each is held for the wait timer, so
         * going on would run the check out of its time before it could say what it saw.
         */
        void served(int calls, String when) {
            expectEqual(NOTHING_YET, one("wait_for_event", Map.of()), "the wait call " + when);
            List<Integer> endedEarly = new ArrayList<>();
            for (int call = 2; call <= calls && endedEarly.isEmpty(); call++) {
                if (ENDED.equals(one("get_status", Map.of()))) {
                    endedEarly.add(call);
                }
            }
            expectEqual(List.of(), endedEarly, "the calls of " + calls + " that were ended " + when);
            expect(attached(), "not attached after " + calls + " calls " + when);
        }

        void expectBodyStillThere() throws Exception {
            expect(onMain(() -> owner.companion() != null && owner.companion().body() != null),
                    "the companion is not there any more");
        }
    }

    /** At the limit everything is as before it; the next call ends the loop, and the companion goes on. */
    private static final class EndsAtTheLimit extends LimitCheck {
        @Override
        public String id() {
            return "loop_call_limit_ends_the_loop_at_the_limit_and_not_before";
        }

        @Override
        public String claim() {
            return "With calls-per-loop " + LIMIT + ", " + LIMIT + " tool calls are served, the AI stays attached and the"
                    + " owner hears nothing; the next wait call answers session_ended, the AI is gone, the owner gets \""
                    + GONE_LINE + "\" once, and the companion stays and keeps the order hold";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            served(LIMIT, "up to the limit");
            quietly();
            expectEqual(List.of(), heardSince(owner, heard), "the lines at the limit");
            expect(attached(), "gone at the limit, before a call past it");
            expectEqual(ENDED, one("wait_for_event", Map.of()), "the call past the limit");
            expect(!attached(), "still attached past the limit");
            untilTicked(() -> lineHeard(heard), LINE_LIMIT_SECONDS, "no line after the end");
            quietly();
            List<String> lines = heardSince(owner, heard);
            expectEqual(List.of(GONE_LINE), lines, "the lines after the end");
            expectTheOrderKept();
            expectBodyStillThere();
            seen.add(LIMIT + " calls served, told nothing; call " + (LIMIT + 1) + " answered " + ENDED + "; told " + lines
                    + "; there, the order still hold");
        }

        private boolean lineHeard(int from) {
            try {
                return heardCount(owner) > from;
            } catch (Exception unreadable) {
                return false;
            }
        }
    }

    /** Each tool, called on and on past the limit: held for the wait timer, nothing applied, never attached again. */
    private static final class HeldWhileItDoesNotListen extends LimitCheck {
        @Override
        public String id() {
            return "loop_past_the_call_limit_a_loop_that_does_not_listen_is_held";
        }

        @Override
        public String claim() {
            return "Past the limit wait_for_event, get_status, give_order and wait_for_event again each answer"
                    + " session_ended after 5 seconds or more, the wait timer, so calling on makes no fast loop; no AI is"
                    + " attached, /companion ask tells \"" + NO_AI_LINE + "\", the companion keeps the order hold, and stop"
                    + " still answers stopped";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            served(LIMIT, "up to the limit");
            List<String> took = new ArrayList<>();
            took.add(held("wait_for_event", Map.of()));
            took.add(held("get_status", Map.of()));
            took.add(held("give_order", Map.of("event_id", "1-1", "word", "follow")));
            took.add(held("wait_for_event", Map.of()));
            expect(!attached(), "attached again by a call past the limit");
            quietly();
            int heard = heardCount(owner);
            onMain(() -> owner.type("ask", "come", "here"));
            quietly();
            expectEqual(List.of(NO_AI_LINE), heardSince(owner, heard), "the lines after /companion ask");
            expectTheOrderKept();
            expectEqual(Map.of("stopped", true), one("stop", Map.of()), "stop past the limit");
            seen.add("past " + LIMIT + " calls: " + String.join(", ", took) + "; ask told " + NO_AI_LINE);
        }

        private String held(String tool, Map<String, ?> arguments) {
            long sent = System.nanoTime();
            expectEqual(ENDED, one(tool, arguments), tool + " past the limit");
            long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - sent);
            expect(millis >= WAIT_MILLIS, tool + " was answered after " + millis + " ms, before the wait timer");
            return tool + " " + millis + " ms";
        }
    }

    /**
     * The request the last call of the limit delivered: its order comes one call past it. Planted fault: {@code
     * Loop.isForTheEventInHand} answering false.
     */
    private static final class OrderForTheEventInHand extends LimitCheck {
        @Override
        public String id() {
            return "loop_call_limit_the_order_for_the_event_in_hand_is_still_served";
        }

        @Override
        public String claim() {
            return "Call " + LIMIT + " of " + LIMIT + " is the wait that delivers the owner's request; the order for it,"
                    + " follow, is done and the companion follows, with no gone line yet; the same order again answers"
                    + " session_ended, and then the owner gets \"" + GONE_LINE + "\" once and the companion still follows";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            served(LIMIT - 1, "before the request");
            Map<String, Object> event = askedWhileWaiting(owner, "follow", "me");
            int heard = heardCount(owner);
            Map<String, Object> order = Map.of("event_id", event.get("event_id"), "word", "follow");
            Map<String, Object> answer = one("give_order", order);
            expectEqual("done", answer.get("outcome"), "the outcome of the order for the request");
            expectFollowing("after the order");
            quietly();
            expect(!heardSince(owner, heard).contains(GONE_LINE), "gone at the order, before a call past it");
            expectEqual(ENDED, one("give_order", order), "the same order again");
            expect(!attached(), "still attached past the limit");
            quietly();
            List<String> lines = heardSince(owner, heard);
            expectEqual(1L, lines.stream().filter(GONE_LINE::equals).count(), "gone lines in " + lines);
            expectFollowing("after the end");
            seen.add("the order past " + LIMIT + " calls answered " + answer + "; the same again " + ENDED + "; told "
                    + lines);
        }

        private void expectFollowing(String when) throws Exception {
            expectEqual(Stance.Order.FOLLOW, onMain(() -> owner.companion().order()), "the companion's order " + when);
        }
    }

    /** The two ways a person's restart is told from a loop that calls on: a stop, and two minutes of no calls. */
    private static final class NewAttachCountsAnew extends LimitCheck {
        private final AiLeaveChecks.MovableClock clock = new AiLeaveChecks.MovableClock();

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

        @Override
        public String id() {
            return "loop_call_limit_counts_anew_after_a_stop_and_after_two_minutes_with_no_call";
        }

        @Override
        public String claim() {
            return "One call short of the limit a stop, and the next attach has all " + LIMIT + " calls again and ends at"
                    + " the one after; a call 119 seconds after that held one was answered is ended too, on a clock the"
                    + " check moves; then 120 seconds with no call, and the next wait call attaches the AI and has all "
                    + LIMIT + " again";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            served(LIMIT - 1, "before the stop");
            expectEqual(Map.of("stopped", true), one("stop", Map.of()), "stop");
            served(LIMIT, "after the stop");
            expectEqual(ENDED, one("wait_for_event", Map.of()), "the call past the second count");
            expect(!attached(), "still attached past the second count");
            clock.reach(clock.nanos() + Duration.ofSeconds(119).toNanos());
            expectEqual(ENDED, one("wait_for_event", Map.of()), "a call 119 seconds after a held one was answered");
            clock.reach(clock.nanos() + Duration.ofSeconds(120).toNanos());
            served(LIMIT, "after two minutes with no call");
            expectEqual(ENDED, one("wait_for_event", Map.of()), "the call past the third count");
            expectTheOrderKept();
            expectBodyStillThere();
            seen.add((LIMIT - 1) + " calls, stop, " + LIMIT + " calls and the end; two minutes, " + LIMIT
                    + " calls and the end");
        }
    }
}
