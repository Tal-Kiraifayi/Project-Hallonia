package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.HeldBodies;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.World;

/**
 * Runs every check at once, each in its own arena, then writes the results and stops the server.
 *
 * @platform.paper headless-freeze: With nobody online Paper treats every entity as inactive, so headless runs
 *     set the entity activation ranges in spigot.yml to 0. Not needed in play: a companion is near its owner.
 * @platform.neoforge headless-freeze: No such setting was needed for the headless run on 26.1.2.
 * @platform.paper name-cache: No check puts a player on the server's list: the checks' players are
 *     {@link StandInPlayer}s, proxies the server never sees, so the game writes no usercache.json and the headless run
 *     puts no name file back. Read (grep of the plugin and its checks for a real player made or added), not run.
 */
final class SpikeRun {
    private static final int SETTLE_TICKS = 60;
    private static final Path RESULTS = Path.of("spike-results.tsv");

    private final Logger logger;
    private final World world;
    private final List<Slot> slots = new ArrayList<>();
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
        if (serverTick == 1) {
            slots.forEach(slot -> slot.arena.forceChunks(true));
        }
        if (serverTick < SETTLE_TICKS) {
            return;
        }
        if (serverTick == SETTLE_TICKS) {
            slots.forEach(Slot::start);
            return;
        }
        int checkTick = serverTick - SETTLE_TICKS;
        slots.forEach(slot -> slot.tick(checkTick));
        slots.forEach(this::letGoOfWhenDone);
        if (slots.stream().allMatch(Slot::isDone)) {
            finish();
        }
    }

    /**
     * Takes a finished check's entities and its forced chunks away at once, not at the end of the run: the arenas are
     * forced for the whole run otherwise, and every one of them stays loaded until the last check ends (issue #411).
     * Then the one line of what is loaded and the heap in use, after that check.
     */
    private void letGoOfWhenDone(Slot slot) {
        if (!slot.isDone() || slot.release.isDone()) {
            return;
        }
        slot.release.once(slot.arena::cleanup, () -> slot.arena.forceChunks(false))
                .ifPresent(thrown -> slot.failBecauseLettingGoThrew(thrown));
        try {
            logger.info("SPIKE|chunks|" + slot.check.id() + "|" + ChunkCount.line(world));
        } catch (RuntimeException counting) {
            logger.log(Level.WARNING, "no chunk count after " + slot.check.id(), counting);
        }
    }

    private void finish() {
        finished = true;
        List<String> lines = new ArrayList<>();
        lines.add("id\tresult\tclaim\tdetail");
        for (Slot slot : slots) {
            slot.failOnUntaughtCalls();
            String result = slot.crashed ? "ERROR" : slot.outcome.pass() ? "PASS" : "FAIL";
            logger.info("SPIKE|" + slot.check.id() + "|" + result + "|" + slot.outcome.detail());
            lines.add(String.join("\t", slot.check.id(), result, slot.check.claim(), slot.outcome.detail()));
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
        logger.info("SPIKE|chunks|end|" + ChunkCount.line(world));
        long passed = slots.stream().filter(slot -> slot.outcome.pass()).count();
        logger.info("SPIKE|done|" + passed + " of " + slots.size() + " passed");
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

        boolean isDone() {
            return outcome != null;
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
            outcome = Check.Outcome.fail(outcome.detail() + "; letting its arena go threw " + thrown);
            crashed = true;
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
