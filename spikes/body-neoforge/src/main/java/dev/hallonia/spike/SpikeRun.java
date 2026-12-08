package dev.hallonia.spike;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;

/** Runs every check at once, each in its own arena, then writes the results and stops the server. */
final class SpikeRun {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SETTLE_TICKS = 60;
    private static final Path RESULTS = Path.of("spike-results.tsv");

    private final MinecraftServer server;
    private final List<Slot> slots = new ArrayList<>();
    private int serverTick;
    /** True once every check has started; the entities that join while they start are their own. */
    private boolean started;
    private boolean finished;

    SpikeRun(MinecraftServer server, List<Check> checks) {
        this.server = server;
        for (int i = 0; i < checks.size(); i++) {
            slots.add(new Slot(checks.get(i), new Arena(server.overworld(), i)));
        }
    }

    void tick() {
        if (finished) {
            return;
        }
        serverTick++;
        if (serverTick == 1) {
            server.setDifficulty(Difficulty.NORMAL, true);
            slots.forEach(slot -> slot.arena.forceChunks(true));
        }
        if (serverTick < SETTLE_TICKS) {
            return;
        }
        if (serverTick == SETTLE_TICKS) {
            slots.forEach(Slot::start);
            started = true;
            return;
        }
        int checkTick = serverTick - SETTLE_TICKS;
        slots.forEach(slot -> slot.tick(checkTick));
        if (slots.stream().allMatch(Slot::isDone)) {
            finish();
        }
    }

    /**
     * Passes an entity that joined the level to every check still running. What joins while the checks start, their own
     * mannequins and mobs, is not passed on; from then on every join is, the level's part of the first check tick
     * included, which comes before that tick's {@link #tick} has counted it.
     */
    void entityJoined(Entity entity) {
        if (!started || finished) {
            return;
        }
        slots.forEach(slot -> slot.entityJoined(entity));
    }

    private void finish() {
        finished = true;
        List<String> lines = new ArrayList<>();
        lines.add("id\tresult\tclaim\tdetail");
        for (Slot slot : slots) {
            String result = slot.crashed ? "ERROR" : slot.outcome.pass() ? "PASS" : "FAIL";
            LOGGER.info("SPIKE|{}|{}|{}", slot.check.id(), result, slot.outcome.detail());
            lines.add(String.join("\t", slot.check.id(), result, slot.check.claim(), slot.outcome.detail()));
            slot.arena.cleanup();
            slot.arena.forceChunks(false);
        }
        try {
            Files.write(RESULTS, lines);
        } catch (IOException e) {
            LOGGER.error("could not write {}", RESULTS, e);
        }
        long passed = slots.stream().filter(slot -> slot.outcome.pass()).count();
        LOGGER.info("SPIKE|done|{} of {} passed", passed, slots.size());
        server.halt(false);
    }

    private static final class Slot {
        final Check check;
        final Arena arena;
        Check.Outcome outcome;
        /** True if the check threw. That is a broken check, which must not pass for a known gap. */
        boolean crashed;

        Slot(Check check, Arena arena) {
            this.check = check;
            this.arena = arena;
        }

        boolean isDone() {
            return outcome != null;
        }

        void start() {
            try {
                arena.build();
                check.start(arena);
            } catch (RuntimeException | Error e) {
                outcome = Check.Outcome.fail("start threw " + e);
                crashed = true;
            }
        }

        void entityJoined(Entity entity) {
            if (isDone()) {
                return;
            }
            try {
                check.entityJoined(entity);
            } catch (RuntimeException | Error e) {
                outcome = Check.Outcome.fail("entityJoined threw " + e);
                crashed = true;
            }
        }

        void tick(int checkTick) {
            if (isDone()) {
                return;
            }
            try {
                outcome = check.tick(arena, checkTick);
                if (outcome == null && checkTick >= check.timeoutTicks()) {
                    outcome = check.onTimeout(arena);
                }
            } catch (RuntimeException | Error e) {
                // An Error too: left uncaught, the server's scheduler would swallow it and tick the check again.
                outcome = Check.Outcome.fail("tick " + checkTick + " threw " + e);
                crashed = true;
            }
        }
    }
}
