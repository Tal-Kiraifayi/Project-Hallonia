package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.PersonText;
import dev.hallonia.spike.paper.body.Companions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A companion that does not come, as the three who hear of it do: one line of the server's log with the error's code
 * and what to do ({@link KnownError}), the owner's sentence as it has always been, and the AI app, over HTTP, the code
 * and what to do beside the answer it has always had (loop contract, section 1, "Why there is no companion"). What the
 * core's unit tests cannot show is that a join on the server, its log and the endpoint are one chain.
 */
final class AiKnownErrorChecks {
    private static final Map<String, Object> NO_COMPANION = Map.of("refused", "no_companion");

    private AiKnownErrorChecks() {
    }

    static List<Check> all() {
        return List.of(new JoinThatThrows(), new RefusedBody());
    }

    private abstract static class ErrorCheck extends AiGoneChecks.GoneCheck {
        /** The error lines the plugin logged while the owner joined: one main-thread task, so no other check's. */
        final List<String> errorLines = new ArrayList<>();

        /** The owner joins, with the plugin's log read meanwhile. Main thread only. */
        final void joins(StandInPlayer player) {
            Handler reader = new ErrorLines(errorLines);
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().addHandler(reader);
            try {
                own.demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            } finally {
                JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(reader);
            }
        }

        final StandInPlayer playerIn(Arena arena) {
            StandInPlayer player = new StandInPlayer(
                    arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X), StandInPlayer.NAME);
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            owner = new AiOrderChecks.TypedScene(own.demo, player);
            return player;
        }

        static Map<String, Object> told(KnownError error) {
            return Map.of("code", error.code(), "do", error.action());
        }

        static Map<String, Object> with(Map<String, Object> answer, KnownError error) {
            Map<String, Object> both = new HashMap<>(answer);
            both.put("error", told(error));
            return both;
        }
    }

    private static final class ErrorLines extends Handler {
        private final List<String> lines;

        ErrorLines(List<String> lines) {
            this.lines = lines;
        }

        @Override
        public void publish(LogRecord entry) {
            if (entry.getMessage().startsWith("HALLONIA|error|")) {
                lines.add(entry.getMessage());
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    /** The welcome line throws once, so the join is undone; the same player's next join is sound. */
    private static final class JoinThatThrows extends ErrorCheck {
        private static final String COULD_NOT_JOIN = "Ranger could not join you because of a problem on the server."
                + " Leave and join again to try once more.";

        @Override
        public String id() {
            return "loop_a_join_that_throws_is_told_to_the_ai_with_its_code";
        }

        @Override
        public String claim() {
            return "A join that throws: one log line with the code unknown, where and a fingerprint; get_status,"
                    + " give_order and wait_for_event answer as with no companion and carry that code and what to do; the"
                    + " owner hears the sentence there was; after they leave, and after a sound join, no error is told";
        }

        @Override
        void setUp(Arena arena) {
            StandInPlayer player = playerIn(arena);
            player.throwOnTheNextMessage(id());
            joins(player);
        }

        @Override
        void play() throws Exception {
            expect(errorLines.size() == 1 && errorLines.getFirst().startsWith(
                            "HALLONIA|error|unknown|joining|java.lang.IllegalStateException at ")
                            && errorLines.getFirst().endsWith("|do: " + KnownError.UNKNOWN.action()),
                    "the log's error lines: " + errorLines);
            expectEqual(List.of(COULD_NOT_JOIN), heardSince(owner, 0), "what the owner heard");
            expectEqual(with(NO_COMPANION, KnownError.UNKNOWN), call("get_status", Map.of()), "get_status");
            Map<String, Object> order = order("1-1", "hold");
            expectEqual("refused_no_companion", order.get("outcome"), "the order's outcome");
            expectEqual(told(KnownError.UNKNOWN), order.get("error"), "the order's error");
            expectEqual(with(Map.of("nothing_yet", true, "companion", "none"), KnownError.UNKNOWN),
                    call("wait_for_event", Map.of()), "the wait call");
            onMain(owner::quit);
            expectEqual(NO_COMPANION, call("get_status", Map.of()), "get_status after they left");
            onMain(() -> joins(owner.player));
            expectEqual(List.of("snapshot"), List.copyOf(call("get_status", Map.of()).keySet()),
                    "get_status after a sound join");
            expectEqual(1, errorLines.size(), "error lines after a sound join");
            seen.add("logged " + errorLines + "; told the AI " + order);
        }
    }

    /** Another plugin cancels the spawn of each body near this arena, until the check lets them through. */
    private static final class RefusedBody extends ErrorCheck implements Listener {
        private static final double NEAR = 20.0;
        private Location middle;
        private boolean refusing = true;

        @Override
        public String id() {
            return "loop_a_refused_body_is_told_to_the_ai_with_its_code";
        }

        @Override
        public String claim() {
            return "A body whose spawn another plugin cancels: one log line with the code body-refused; get_status has the"
                    + " snapshot and that code with what to do, give_order is refused_not_arrived with the same; once the"
                    + " plugin lets it, the companion is there and no error is told";
        }

        @EventHandler
        public void onSpawn(CreatureSpawnEvent event) {
            Location at = event.getLocation();
            if (refusing && Companions.isCompanion(event.getEntity()) && at.getWorld().equals(middle.getWorld())
                    && at.distance(middle) < NEAR) {
                event.setCancelled(true);
            }
        }

        @Override
        void setUp(Arena arena) {
            middle = arena.at(0, 0, 0.0F);
            Checks.listen(this);
            ending.onEnd(() -> HandlerList.unregisterAll(this));
            joins(playerIn(arena));
        }

        /** The demo is not the plugin's own, so nobody else ticks it: a refused body is tried again on its tick. */
        @Override
        void everyTick(int tick) {
            own.demo.tick();
        }

        @Override
        void play() throws Exception {
            expectEqual(List.of(KnownError.BODY_REFUSED.line()), errorLines, "the log's error lines");
            expectEqual(1L, heardSince(owner, 0).stream().filter(KnownError.BODY_REFUSED.ownerLine("Ranger")
                    .orElseThrow()::equals).count(), "how often the owner heard why");
            Map<String, Object> status = call("get_status", Map.of());
            expect(status.containsKey("snapshot"), "get_status has no snapshot: " + status);
            expectEqual(told(KnownError.BODY_REFUSED), status.get("error"), "the error of get_status");
            call("wait_for_event", Map.of());
            onMain(() -> own.loop().loop().raise(owner.key(),
                    new EventDetail.Request(PersonText.byOwner("come here"))));
            Map<String, Object> order = order((String) nextEvent().get("event_id"), "follow");
            expectEqual(with(answer("refused_not_arrived", List.of(), List.of(), 0L), KnownError.BODY_REFUSED), order,
                    "the order");
            onMain(() -> refusing = false);
            untilTicked(this::isThere, 30, "no body within 30 seconds of the plugin letting it");
            expectEqual(List.of("snapshot"), List.copyOf(call("get_status", Map.of()).keySet()),
                    "get_status once the body is there");
            seen.add("logged " + errorLines + "; told the AI " + order);
        }

        private boolean isThere() {
            try {
                return onMain(() -> owner.companion().body() != null);
            } catch (Exception notYet) {
                return false;
            }
        }
    }
}
