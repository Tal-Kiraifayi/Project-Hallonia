package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.HeldBodies;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.World;

/**
 * Runs the checks, each in its own arena and up to {@link #ARENAS_IN_HAND} at a time, then writes the results and
 * stops the server.
 *
 * @platform.paper headless-freeze: With nobody online Paper treats every entity as inactive, so headless runs
 *     set the entity activation ranges in spigot.yml to 0. Not needed in play: a companion is near its owner.
 * @platform.neoforge headless-freeze: No such setting was needed for the headless run on 26.1.2.
 * @platform.paper name-cache: Only {@link RealPlayer} puts a player on the server's list; the other checks' players are
 *     {@link StandInPlayer}s, proxies the server never sees. A join would write usercache.json: RealPlayer keeps the
 *     name in memory while it joins and takes it out as it goes, so the headless run puts no name file back. Read in
 *     the jar of 26.3 build 273, not run.
 */
final class SpikeRun {
    private static final int SETTLE_TICKS = 60;
    /** An arena whose chunks are not ticking by then is an error, so that the run cannot hang. */
    private static final int GIVE_UP_TICKS = 600;
    /**
     * How many arenas are forced in and running at once; the next is taken in when one is let go. 130 is a third of
     * the 395 arenas, and an arena holds about 44 loaded chunks, shared edges included (17413 loaded with all 395 in
     * hand, 26.3, 2026-12-26): a projection of about 5700, not a maximum, as a chunk let go is not unloaded at once.
     * The checks' own wall time summed to about 2240 s with all in hand and
     * the longest took 90 s, so a run lasts about the longest plus the rest over 130: 110 s, not 90 s, of checks.
     */
    static final int ARENAS_IN_HAND = 130;
    private static final Path RESULTS = Path.of("spike-results.tsv");

    private final Logger logger;
    private final World world;
    private final List<Slot> slots = new ArrayList<>();
    private final Intake intake;
    private int serverTick;
    private boolean finished;

    SpikeRun(Logger logger, World world, List<Check> checks, HeldBodies held, BedMarks beds) {
        this.logger = logger;
        this.world = world;
        world.setDifficulty(Difficulty.NORMAL);
        keepTheWeatherClear(world);
        for (int i = 0; i < checks.size(); i++) {
            slots.add(new Slot(checks.get(i), new Arena(world, i, held, beds)));
        }
        intake = new Intake(ARENAS_IN_HAND, slots.size());
    }

    /**
     * Clear weather, and the game's rule that changes it off, for the whole run: so no check meets rain or lightning by
     * chance. It sets the scene, as the difficulty does, and no check reads or needs weather.
     *
     * @platform.paper check-weather: World#setGameRule with GameRules.ADVANCE_WEATHER, World#setStorm and
     *     World#setThundering. Done in every run; no check looks at the weather.
     * @platform.neoforge check-weather: The NeoForge runner leaves the weather to the game. Not built.
     */
    private static void keepTheWeatherClear(World world) {
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setStorm(false);
        world.setThundering(false);
    }

    void tick() {
        if (finished) {
            return;
        }
        serverTick++;
        intake.takeIn(index -> slots.get(index).admit(serverTick))
                .forEach((index, thrown) -> slots.get(index).failBecause("forcing its chunks", thrown));
        advanceInOrder();
        slots.forEach(this::letGoOfWhenDone);
        if (slots.stream().allMatch(Slot::isDone)) {
            finish();
        }
    }

    /**
     * One server tick of every slot, in the list's order. A check starts only when all before it have started or are
     * done: some look through the whole world as they start, and must come before those that put things there for
     * themselves ({@link SavedBodyChecks#atTheStart}, {@link BedMarkChecks#all}).
     */
    private void advanceInOrder() {
        boolean allBeforeStarted = true;
        for (Slot slot : slots) {
            slot.advance(serverTick, allBeforeStarted);
            allBeforeStarted &= slot.settling.hasStarted() || slot.isDone();
            if (slot.isBodyFoundStill()) {
                tellOfTheStillBody(slot);
            }
            slot.takeTraceThrown().ifPresent(thrown ->
                    logger.log(Level.WARNING, "trace of the first body of " + slot.check.id()
                            + " threw; told once, the probe goes on", thrown));
        }
    }

    /** One line, once for a check; how many other checks' first bodies are ageing tells it from a stop of them all. */
    private void tellOfTheStillBody(Slot slot) {
        try {
            long ageing = slots.stream().filter(Slot::isFirstBodyAgeing).count();
            logger.info("HALLONIA|still|" + slot.check.id() + "|its first body was not ticked: "
                    + slot.arena.firstBody().map(slot.arena::whyStill).orElse("gone since")
                    + "; other checks' first bodies ageing: " + ageing);
        } catch (RuntimeException telling) {
            logger.log(Level.WARNING, "no trace of the still body of " + slot.check.id(), telling);
        }
    }

    /**
     * Takes a finished check's entities and its forced chunks away at once, not at the end of the run: the arenas are
     * forced for the whole run otherwise, and every one of them stays loaded until the last check ends (issue #411).
     * Then the one line of what is loaded and the heap in use, after that check; how many ticks its arena waited for
     * its start; and at which tick its first body had been ticked, 1 as it should be ({@link FirstAge}).
     */
    private void letGoOfWhenDone(Slot slot) {
        if (!slot.isDone() || slot.release.isDone()) {
            return;
        }
        slot.release.once(slot.arena::cleanup, () -> slot.arena.forceChunks(false))
                .ifPresent(thrown -> slot.failBecauseLettingGoThrew(thrown));
        intake.released();
        try {
            logger.info("HALLONIA|chunks|" + slot.check.id() + "|" + ChunkCount.line(world)
                    + " waited=" + slot.settling.waited() + " firstAged=" + slot.firstAge.line());
        } catch (RuntimeException counting) {
            logger.log(Level.WARNING, "no chunk count after " + slot.check.id(), counting);
        }
    }

    /**
     * A cell holds one line and no tab: an item's text with line breaks would break its row in the results file. It holds
     * whole characters only: half a surrogate pair can't be written in UTF-8, so the file would end there. There the
     * encoder of {@link String#getBytes} puts "?".
     */
    static String inOneCell(String text) {
        String whole = new String(String.valueOf(text).getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        return whole.replaceAll("\\r\\n|[\\r\\n]", " / ").replace('\t', ' ');
    }

    private void finish() {
        finished = true;
        List<String> lines = new ArrayList<>();
        lines.add("id\tresult\tclaim\tdetail");
        for (Slot slot : slots) {
            slot.failOnUntaughtCalls();
            String result = slot.crashed ? "ERROR" : slot.outcome.pass() ? "PASS" : "FAIL";
            logger.info("HALLONIA|" + slot.check.id() + "|" + result + "|" + slot.outcome.detail());
            lines.add(String.join("\t", slot.check.id(), result, inOneCell(slot.check.claim()),
                    inOneCell(slot.outcome.detail())));
            letGoOfWhenDone(slot);
        }
        // No check can be named for these, so they get a row of their own, which is in no list of expected results.
        List<String> outside = UntaughtCalls.of(UntaughtCalls.OUTSIDE);
        if (!outside.isEmpty()) {
            lines.add(String.join("\t", "stand_in_untaught_calls_outside_a_check", "ERROR",
                    "No stand-in player is asked something it was not taught", String.join(", ", outside)));
        }
        try {
            Files.write(RESULTS, lines);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "could not write " + RESULTS, e);
        }
        UntaughtCalls.report().forEach(logger::info);
        logger.info("HALLONIA|chunks|end|" + ChunkCount.line(world));
        long passed = slots.stream().filter(slot -> slot.outcome.pass()).count();
        logger.info("HALLONIA|done|" + passed + " of " + slots.size() + " passed");
        Bukkit.shutdown();
    }

    private static final class Slot {
        final Check check;
        final Arena arena;
        Check.Outcome outcome;
        /** True if the check threw or its stand-in made up an answer: broken, which must not pass for a known gap. */
        boolean crashed;
        /** Lets its entities and forced chunks go once, when its outcome is set. */
        final Release release = new Release();

        Slot(Check check, Arena arena) {
            this.check = check;
            this.arena = arena;
        }

        /** When its check may start; its ticks count from there. */
        final Settling settling = new Settling(SETTLE_TICKS, GIVE_UP_TICKS);
        final FirstAge firstAge = new FirstAge();
        private boolean bodyFoundStill;
        private RuntimeException traceThrown;
        private boolean traceTold;

        boolean isDone() {
            return outcome != null;
        }

        /** One server tick of this slot: nothing while it waits or settles, its start, then its own ticks. */
        void advance(int serverTick, boolean allBeforeStarted) {
            bodyFoundStill = false;
            if (isDone()) {
                return;
            }
            if (settling.hasStarted()) {
                lookAtTheFirstBody();
                tick(settling.checkTick(serverTick));
            } else {
                startWhenSettled(serverTick, allBeforeStarted);
            }
        }

        private void startWhenSettled(int serverTick, boolean allBeforeStarted) {
            try {
                switch (settling.at(serverTick, allBeforeStarted, arena::isTicking)) {
                    case START -> start();
                    case GIVE_UP -> {
                        outcome = Check.Outcome.fail("its chunks were not ticking " + GIVE_UP_TICKS
                                + " ticks after they were forced in");
                        crashed = true;
                    }
                    case WAIT -> { }
                }
            } catch (RuntimeException | Error thrown) {
                failBecause("asking whether its chunks are ticking", thrown);
            }
        }

        /** Before the check's own tick, so that a body made in the last tick has had the server's tick since. */
        private void lookAtTheFirstBody() {
            try {
                arena.firstBody().ifPresent(body -> bodyFoundStill = firstAge.look(body.getTicksLived()));
            } catch (RuntimeException thrown) {
                // A trace never fails a check: it is told once, as tellOfTheStillBody does, and the check goes on.
                traceThrown = thrown;
            }
        }

        /** The throw of the trace probe, once per slot; the caller logs it. */
        Optional<RuntimeException> takeTraceThrown() {
            RuntimeException thrown = traceThrown;
            traceThrown = null;
            if (thrown == null || traceTold) {
                return Optional.empty();
            }
            traceTold = true;
            return Optional.of(thrown);
        }

        boolean isFirstBodyAgeing() {
            return !isDone() && arena.firstBody().isPresent() && firstAge.isAgeing();
        }

        /** True on the one tick at which its first body was found not ticked. */
        boolean isBodyFoundStill() {
            return bodyFoundStill;
        }

        void start() {
            UntaughtCalls.enter(check.id());
            try {
                arena.build();
                check.start(arena);
            } catch (RuntimeException | Error e) {
                outcome = Check.Outcome.fail("start threw " + e);
                crashed = true;
                putBack();
            } finally {
                UntaughtCalls.leave();
            }
        }

        void tick(int checkTick) {
            if (isDone()) {
                return;
            }
            UntaughtCalls.enter(check.id());
            try {
                outcome = check.tick(arena, checkTick);
                if (outcome == null && checkTick >= check.timeoutTicks()) {
                    outcome = check.onTimeout(arena);
                }
            } catch (RuntimeException | Error e) {
                // An Error too: left uncaught, the server's scheduler would swallow it and tick the check again.
                outcome = Check.Outcome.fail("tick " + checkTick + " threw " + e);
                crashed = true;
                putBack();
            } finally {
                UntaughtCalls.leave();
            }
        }

        /** A throw while letting go is an error of this slot's, its earlier detail kept; the other slots go on. */
        void failBecauseLettingGoThrew(Throwable thrown) {
            failBecause("letting its arena go", thrown);
        }

        /** The slot's error, with what it had said before kept. */
        void failBecause(String what, Throwable thrown) {
            String before = outcome == null ? "" : outcome.detail() + "; ";
            outcome = Check.Outcome.fail(before + what + " threw " + thrown);
            crashed = true;
        }

        /** Forced in at this server tick; if forcing throws, the slot is done and let go by the one release path. */
        void admit(int serverTick) {
            settling.forcedAt(serverTick);
            arena.forceChunks(true);
        }

        /** A verdict that rests on an answer nobody taught the stand-in player is none. */
        void failOnUntaughtCalls() {
            List<String> calls = UntaughtCalls.of(check.id());
            if (!calls.isEmpty()) {
                String verdict = crashed ? "error" : outcome.pass() ? "pass" : "fail";
                outcome = Check.Outcome.fail("its stand-in player was not taught " + String.join(", ", calls)
                        + "; the check's own verdict was " + verdict + ": " + outcome.detail());
                crashed = true;
            }
        }

        /** Lets the check that threw put back what it held; a throw from that is added to the first, not instead of it. */
        private void putBack() {
            try {
                check.onThrow(arena);
            } catch (RuntimeException | Error again) {
                outcome = Check.Outcome.fail(outcome.detail() + "; putting back threw " + again);
            }
        }
    }
}
