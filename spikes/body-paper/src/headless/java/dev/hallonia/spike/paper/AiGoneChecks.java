package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.GameTime;
import dev.hallonia.spike.paper.companion.Stance;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Story S0.2.4 of the Epic 0 design, "The AI goes away", as the owner and an AI app would meet it: criterion 2, both
 * cases (an attached AI goes, and the owner gets one line, once; no AI ever attached, and there is no such line), and
 * the AI's {@code stop} over HTTP (loop contract, sections 1 and 4, N7 and N10).
 *
 * <p>The owner's line is the design's, open point f2, in the form the owner confirmed on 2026-12-08 ("They/them
 * (Recommended)"): "Ranger's AI has gone. They keep their last order."
 *
 * <p>How each set-up came to be: each check starts a loop of its own through the one method the plugin's start-up calls
 * ({@link AiLoop#start}), on a free loopback port, with a settings file the check writes: the wait timer at its least,
 * 5 seconds, and for the checks that wait for the clock {@code gone-after-seconds} at its least, 60. A demo is told of
 * the loop as the plugin tells its own; the companion is made by that demo's join handler, for a stand-in player who
 * joins. Orders and requests are typed through the command a player types; the AI's calls go over HTTP to 127.0.0.1
 * from a thread of the check's own. Nothing a player built is touched.
 */
final class AiGoneChecks {
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    /** {@code ai-loop.gone-after-seconds} at the least it takes (the Epic 0 design, the settings under S0.2.1). */
    private static final int GONE_AFTER_SECONDS = 60;
    private static final String LEAST_GONE_AFTER = "  gone-after-seconds: " + GONE_AFTER_SECONDS + "\n";
    /**
     * Clock time the line may take beyond the limit, or after a stop: the question is asked once a second, on the main
     * server thread, so a slow server's scheduling has 5 seconds, or {@link #QUIET_TICKS} of its ticks where those
     * last longer.
     */
    private static final long LINE_LATE_LIMIT_SECONDS = 5;
    /**
     * The server's own ticks a check listens for a line that must not come: 41. The question that tells the line is asked
     * every 20 ticks ({@link AiLoop}'s clock), so they hold two of its runs at any tick rate.
     */
    private static final int QUIET_TICKS = 2 * GameTime.TICKS_PER_SECOND + 1;
    /**
     * Clock time those ticks may take, 2 seconds at the game's normal rate. It never ends the listening early: past it
     * the check fails, as a server this slow has not shown that no line comes.
     */
    private static final long QUIET_LIMIT_SECONDS = 60;
    /** One moment of the server: its clock and its tick, read together on the main thread. */
    private record Moment(long nanos, int tick) {
        static Moment now() {
            return new Moment(System.nanoTime(), Bukkit.getCurrentTick());
        }
    }

    /** The due tick before the server has ticked past the due moment. */
    private static final int NOT_YET = -1;
    /** How often a check looks whether the owner has heard a line. */
    private static final long POLL_MILLIS = 100;

    /** How late a line may be by the clock, in nanoseconds. */
    private static final long LATE_LIMIT_NANOS = TimeUnit.SECONDS.toNanos(LINE_LATE_LIMIT_SECONDS);

    private AiGoneChecks() {
    }

    /**
     * Whether a line came too late: late by the clock (more than {@link #LINE_LATE_LIMIT_SECONDS} seconds past the due
     * moment) and more than {@link #QUIET_TICKS} server ticks past the due tick. Either alone is a slow machine.
     */
    static boolean isTooLate(long nanosPastDue, long ticksPastDue) {
        return nanosPastDue > LATE_LIMIT_NANOS && ticksPastDue > QUIET_TICKS;
    }

    /**
     * Whether a wait of so many seconds for something the server's own ticks bring is over: the clock has run them out
     * and the server has ticked them, at {@link GameTime#TICKS_PER_SECOND} a second. By the clock alone a server that
     * stands still is taken for a companion that does not do what it should (HAL-CHK-32).
     */
    static boolean isWaitOver(long limitSeconds, long nanosWaited, long ticksSeen) {
        return nanosWaited > TimeUnit.SECONDS.toNanos(limitSeconds)
                && ticksSeen > limitSeconds * GameTime.TICKS_PER_SECOND;
    }

    static List<Check> all() {
        return List.of(new AttachedAiGoneTellsTheOwnerOnce(), new NeverAttachedNoGoneLine(), new StopOverHttp());
    }

    /** A check of this story: the loop's own, a stand-in owner who joined, and their typed {@code hold}. */
    abstract static class GoneCheck extends AiOrderChecks.AiPlayCheck {
        AiOrderChecks.TypedScene owner;

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        public int timeoutTicks() {
            return 2400;
        }

        boolean attached() {
            return own.loop().loop().isAttached();
        }

        /** Once their body is there, the owner types {@code hold}: the last order, which going away must keep. */
        void holdTyped() throws Exception {
            untilTicked(() -> bodyIsThere(), 15, "the companion had no body within 15 seconds");
            onMain(() -> owner.type("hold"));
        }

        private boolean bodyIsThere() {
            try {
                return onMain(() -> owner.companion() != null && owner.companion().body() != null);
            } catch (Exception notYet) {
                return false;
            }
        }

        void expectTheOrderKept() throws Exception {
            Stance.Order order = onMain(() -> owner.companion().order());
            expectEqual(Stance.Order.HOLD, order, "the companion's order");
        }

        /**
         * Waits for something the server's own ticks bring, such as what the question asked every 20 ticks leads to, or
         * a body. The limit is in the server's seconds: it is over only when the clock and the server's ticks both say
         * so ({@link #isWaitOver}), so a server with few ticks in it has the ticks it needs, and one at its usual rate
         * no more time than before. What a thread of the listener's brings is waited for with {@link #until}, by the
         * clock. On a server that has stopped it goes on, as the check's own limit does, until the plugin is disabled.
         */
        void untilTicked(BooleanSupplier holds, long limitSeconds, String otherwise) throws Exception {
            long since = System.nanoTime();
            int from = NOT_YET;
            while (!holds.getAsBoolean()) {
                long waited = System.nanoTime() - since;
                if (from == NOT_YET) {
                    from = tickOr(NOT_YET);
                } else if (waited > TimeUnit.SECONDS.toNanos(limitSeconds)) {
                    int ticks = tickOr(from) - from;
                    if (isWaitOver(limitSeconds, waited, ticks)) {
                        throw new IllegalStateException(otherwise + " (the server ticked " + ticks + " times in "
                                + TimeUnit.NANOSECONDS.toSeconds(waited) + " seconds)");
                    }
                }
                Thread.sleep(10);
            }
        }

        /** The server's tick, or {@code unknown} if its main thread does not answer in time. */
        private int tickOr(int unknown) throws Exception {
            try {
                return onMain(Bukkit::getCurrentTick);
            } catch (TimeoutException noTickYet) {
                // Waited out, as in quietly(): an interrupt or a disabled plugin ends the check.
                return unknown;
            }
        }

        /**
         * Listens for a line that must not come, for {@link #QUIET_TICKS} of the server's own ticks, read on the main
         * server thread; fails the check if they have not come within {@link #QUIET_LIMIT_SECONDS} seconds.
         */
        void quietly() throws Exception {
            long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(QUIET_LIMIT_SECONDS);
            int from = onMain(Bukkit::getCurrentTick);
            int now = from;
            while (now - from < QUIET_TICKS) {
                expectTicksBefore(giveUp);
                Thread.sleep(10);
                try {
                    now = onMain(Bukkit::getCurrentTick);
                } catch (TimeoutException noTickYet) {
                    // The one thing waited out: the limit above decides. An interrupt or a disabled plugin ends the check.
                }
            }
        }

        private static void expectTicksBefore(long giveUp) {
            if (System.nanoTime() > giveUp) {
                throw new IllegalStateException("the server's ticks did not come: fewer than " + QUIET_TICKS + " in "
                        + QUIET_LIMIT_SECONDS + " seconds, so this does not show that no line came");
            }
        }

        /**
         * Waits for a line that must come: the first the owner hears after the first {@code heard} lines, due
         * {@code dueSeconds} from {@code since} (a {@link System#nanoTime} reading). It may be
         * {@link #LINE_LATE_LIMIT_SECONDS} late by the clock, or {@link #QUIET_TICKS} of the server's own ticks where
         * those last longer: on a busy machine 5 seconds may hold no run of the question that tells it. Judged by the
         * moment the line came, not by when it was seen here, and from the first server tick at or past the due
         * moment, noted by a task on the main thread ({@link #isTooLate}); the check fails if it came later or not at
         * all. Returns the seconds from {@code since} to that moment, or to the end of the wait if none came (not a
         * measurement).
         */
        double firstLineDueIn(long dueSeconds, int heard, long since) throws Exception {
            long due = since + TimeUnit.SECONDS.toNanos(dueSeconds);
            AtomicInteger dueTick = new AtomicInteger(NOT_YET);
            // The due tick is the server's, noted on its main thread: the polling thread here may see it a tick late.
            BukkitTask noting = onMain(() -> Bukkit.getScheduler().runTaskTimer(
                    JavaPlugin.getPlugin(SpikePlugin.class), () -> noteDueTick(dueTick, due), 1L, 1L));
            try {
                return firstLineDueAt(due, dueTick, heard, since);
            } finally {
                noting.cancel();
            }
        }

        /** The same for a line due at once, by the clock and the tick of the moment right before its cause was sent. */
        double firstLineAfter(Moment sent, int heard) throws Exception {
            return firstLineDueAt(sent.nanos(), new AtomicInteger(sent.tick()), heard, sent.nanos());
        }

        private double firstLineDueAt(long due, AtomicInteger dueTick, int heard, long since) throws Exception {
            waitForALine(heard, () -> System.nanoTime() < due);
            waitForALine(heard, () -> mayStillCome(due, dueTick));
            StandInPlayer.Arrival line = heardCount(owner) == heard ? null : onMain(() -> owner.arrivalOf(heard));
            if (line == null) {
                expect(false, "no line within " + LINE_LATE_LIMIT_SECONDS + " seconds and " + QUIET_TICKS
                        + " ticks of when it was due");
                return secondsBetween(since, System.nanoTime());
            }
            long ticksPastDue = ticksPastDue(dueTick, line.tick());
            expect(!isTooLate(line.nanos() - due, ticksPastDue), "the line came " + secondsBetween(due, line.nanos())
                    + " seconds and " + ticksPastDue + " ticks after it was due");
            return secondsBetween(since, line.nanos());
        }

        /** On the main thread, every tick: the first tick at or past the due moment is kept. */
        private static void noteDueTick(AtomicInteger dueTick, long due) {
            if (dueTick.get() == NOT_YET && System.nanoTime() >= due) {
                dueTick.set(Bukkit.getCurrentTick());
            }
        }

        /** The server's ticks are read only once the clock says the line is late; until then it may still come. */
        private boolean mayStillCome(long due, AtomicInteger dueTick) throws Exception {
            long nanosPastDue = System.nanoTime() - due;
            if (nanosPastDue <= LATE_LIMIT_NANOS) {
                return true;
            }
            int now = onMain(Bukkit::getCurrentTick);
            return !isTooLate(nanosPastDue, ticksPastDue(dueTick, now));
        }

        /** Ticks from the due tick to {@code tick}; none while the server has not ticked past the due moment yet. */
        private static long ticksPastDue(AtomicInteger dueTick, int tick) {
            return dueTick.get() == NOT_YET ? 0 : tick - dueTick.get();
        }

        private void waitForALine(int heard, Callable<Boolean> mayStillCome) throws Exception {
            while (heardCount(owner) == heard && mayStillCome.call()) {
                Thread.sleep(POLL_MILLIS);
            }
        }

        private static double secondsBetween(long from, long to) {
            return (to - from) / 1.0e9;
        }
    }

    // ---- criterion 2: an attached AI goes ----

    private static final class AttachedAiGoneTellsTheOwnerOnce extends GoneCheck {
        @Override
        public String id() {
            return "loop_attached_ai_gone_tells_the_owner_once";
        }

        @Override
        public String claim() {
            return "With gone-after-seconds 60, an AI that made one wait call over HTTP and then nothing is gone"
                    + " within 60 to 65 seconds of that call, or 41 server ticks after the 60: the owner gets \""
                    + GONE_LINE + "\" once and nothing else, and the companion keeps the order hold";
        }

        @Override
        String settings() {
            return LEAST_GONE_AFTER;
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            long called = System.nanoTime();
            Map<String, Object> first = call("wait_for_event", Map.of());
            expectEqual(Map.of("nothing_yet", true, "companion", "here"), first, "the one wait call");
            expect(attached(), "not attached after the wait call");
            double after = firstLineDueIn(GONE_AFTER_SECONDS, heard, called);
            quietly();
            List<String> lines = heardSince(owner, heard);
            expectEqual(List.of(GONE_LINE), lines, "the lines after the wait call");
            expect(after >= GONE_AFTER_SECONDS,
                    "the line came " + after + " seconds after the wait call, before the limit");
            expect(!attached(), "still attached after the line");
            expectTheOrderKept();
            seen.add(String.format(Locale.ROOT, "one wait call answered %s; told %s, %.1f seconds after it; the order"
                    + " still hold", first, lines, after));
        }
    }

    // ---- criterion 2: no AI ever attached ----

    private static final class NeverAttachedNoGoneLine extends GoneCheck {
        @Override
        public String id() {
            return "loop_never_attached_no_gone_line";
        }

        @Override
        public String claim() {
            return "With gone-after-seconds 60 and no AI ever attached, the owner is told nothing in 65 seconds and the"
                    + " server's next 41 ticks, nothing is attached, and the companion keeps the order hold";
        }

        @Override
        String settings() {
            return LEAST_GONE_AFTER;
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            // Clock time: the gone-after time, and 5 seconds more as for an AI that was attached. Then the server's own
            // ticks, as on a slow server those seconds may hold no run of the question that would tell the line.
            Thread.sleep(TimeUnit.SECONDS.toMillis(GONE_AFTER_SECONDS + LINE_LATE_LIMIT_SECONDS));
            quietly();
            List<String> lines = heardSince(owner, heard);
            expectEqual(List.of(), lines, "the lines with no AI ever attached");
            expect(!attached(), "attached with no wait call");
            expectTheOrderKept();
            seen.add("no AI attached for " + (GONE_AFTER_SECONDS + LINE_LATE_LIMIT_SECONDS) + " seconds and "
                    + QUIET_TICKS + " ticks: told " + lines
                    + "; the order still hold");
        }
    }

    // ---- the AI's stop over HTTP ----

    /**
     * {@code stop} never attached, attached with a request queued, and again; then a wait call attaches the AI again.
     * The request is typed with {@code /companion ask} while the AI is attached and no wait call is open, so it waits
     * queued.
     */
    private static final class StopOverHttp extends GoneCheck {
        @Override
        public String id() {
            return "loop_stop_over_http";
        }

        @Override
        public String claim() {
            return "stop over HTTP answers {\"stopped\": true}: never attached, it tells nothing; attached, the AI is"
                    + " gone at once, the queued request is dropped, the owner gets \"" + GONE_LINE + "\" once and the"
                    + " companion keeps hold; stopped again, it tells nothing; the next wait call attaches again and"
                    + " gets the next request";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            Map<String, Object> stopped = Map.of("stopped", true);
            int heard = heardCount(owner);
            expectEqual(stopped, call("stop", Map.of()), "stop never attached");
            quietly();
            expectEqual(List.of(), heardSince(owner, heard), "the lines after stop with no AI attached");
            expect(!attached(), "attached by stop");

            call("wait_for_event", Map.of());
            onMain(() -> owner.type("ask", "come", "and", "look"));
            expectEqual(1, queued(), "requests queued before stop");
            heard = heardCount(owner);
            // Right before the send, so that the line is due from the send and not from the reply.
            Moment stopSent = onMain(Moment::now);
            expectEqual(stopped, call("stop", Map.of()), "stop attached");
            expect(!attached(), "still attached after stop");
            expectEqual(0, queued(), "events queued after stop");
            firstLineAfter(stopSent, heard);
            quietly();
            List<String> lines = heardSince(owner, heard);
            expectEqual(List.of(GONE_LINE), lines, "the lines after stop");
            expectTheOrderKept();

            int afterTheLine = heardCount(owner);
            expectEqual(stopped, call("stop", Map.of()), "stop when gone");
            quietly();
            expectEqual(List.of(), heardSince(owner, afterTheLine), "the lines after a second stop");

            Map<String, Object> event = askedWhileWaiting(owner, "follow", "me");
            expect(attached(), "not attached again by the next wait call");
            expectEqual(Map.of("text", "follow me", "from", "owner", "cut", false), event.get("words"),
                    "the next request");
            expectEqual(List.of(), heardSince(owner, afterTheLine), "the lines once attached again");
            seen.add("never attached: stopped, told nothing; attached with one request queued: stopped, queue emptied,"
                    + " told " + lines + ", order hold; again: stopped, told nothing; the next wait call attached and"
                    + " got event " + event.get("event_id"));
        }

        private int queued() throws Exception {
            return onMain(() -> own.loop().loop().queued(owner.key()).size());
        }
    }
}
