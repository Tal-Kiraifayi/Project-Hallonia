package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.GameTime;
import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopLines;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.PersonText;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.settings.LoopSettingsFile;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The AI loop's endpoint, as an AI app and the owner would meet it (Epic 0, S0.2.1, criteria 1, 3, 4, 6 and 7, and the
 * owner's rulings of 2026-12-06 on {@code ai-loop.enabled} and a port taken at start-up). Each check talks to the plugin's
 * own endpoint, on the port it started with, over HTTP from a thread of its own.
 *
 * <p>How each set-up came to be: the companions are made by the checks, as the demo makes them (by its join handler
 * for a stand-in player, or as {@code /companion fresh} does); the events are put on the queue through the core, as the
 * game will put them in S0.2.2 and S0.2.3; nothing a player built is touched.
 */
final class LoopChecks {
    private static final String STAND_IN_NAME = "stand-in";
    private static final Pattern MADE_AT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z");
    private static final Pattern EVENT_ID = Pattern.compile("\\d+-1");

    private LoopChecks() {
    }

    static List<Check> all() {
        return List.of(
                new WaitReturnsQueuedRequest(),
                new WaitEndsWhenOwnerQuits(),
                new EndpointOnLoopbackOnly(),
                new EndpointRefusesForeignOriginAndHost(),
                new SettingOutOfRangeLogged(),
                new OffOpensNoPort(),
                new NormalStartWithNoSettingOpensNoPort(),
                new PortTakenServerRunsOn(),
                new ClockRunsWithTheLoop(),
                new ClockTaskRunsToATimerEvent());
    }

    static AiLoop pluginsLoop() {
        return JavaPlugin.getPlugin(SpikePlugin.class).aiLoop();
    }

    /**
     * The loop drives one candidate companion, and a second wait call replaces the first, so the checks that make a
     * candidate and wait take turns. Main thread only.
     */
    static final class Turn {
        private static Object holder;

        private Turn() {
        }

        static boolean take(Object check) {
            if (holder == null || holder == check) {
                holder = check;
                return true;
            }
            return false;
        }

        static void release(Object check) {
            if (holder == check) {
                holder = null;
            }
        }
    }

    /**
     * How one loop check ends, whatever ends it: an outcome, its timeout, or an exception from its start or its tick.
     * {@link #end} runs once: each clean-up in the order it was given, every one of them even if one throws, and then the
     * {@link Turn} is let go, if this check took it. An exception that ends the check is the one reported; a clean-up's
     * failure is added to it as suppressed, and the first of several clean-up failures carries the later ones.
     */
    static final class CheckEnd {
        private final Object check;
        private final List<Runnable> cleanUps = new ArrayList<>();
        private boolean holdsTurn;
        private boolean ended;

        CheckEnd(Object check) {
            this.check = check;
        }

        boolean takeTurn() {
            holdsTurn = Turn.take(check);
            return holdsTurn;
        }

        boolean holdsTurn() {
            return holdsTurn;
        }

        /** Something the check made, to be ended with it. */
        void onEnd(Runnable cleanUp) {
            cleanUps.add(cleanUp);
        }

        /** One step of the check: an outcome ends it, and so does anything thrown, which is thrown on. */
        <T> T guarded(Supplier<T> step, java.util.function.Predicate<T> endsIt) {
            T result;
            try {
                result = step.get();
            } catch (RuntimeException | Error thrown) {
                Throwable cleanUpFailed = endCollecting();
                if (cleanUpFailed != null) {
                    thrown.addSuppressed(cleanUpFailed);
                }
                throw thrown;
            }
            if (endsIt.test(result)) {
                end();
            }
            return result;
        }

        Check.Outcome guarded(Supplier<Check.Outcome> step) {
            return guarded(step, outcome -> outcome != null);
        }

        /** A start: nothing it returns ends the check, only what it throws. */
        void guardedStart(Runnable start) {
            guarded(() -> {
                start.run();
                return null;
            }, nothing -> false);
        }

        void end() {
            Throwable cleanUpFailed = endCollecting();
            if (cleanUpFailed instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cleanUpFailed instanceof Error error) {
                throw error;
            }
        }

        private Throwable endCollecting() {
            if (ended) {
                return null;
            }
            ended = true;
            Throwable first = null;
            for (Runnable cleanUp : cleanUps) {
                try {
                    cleanUp.run();
                } catch (RuntimeException | Error failed) {
                    if (first == null) {
                        first = failed;
                    } else {
                        first.addSuppressed(failed);
                    }
                }
            }
            if (holdsTurn) {
                Turn.release(check);
            }
            return first;
        }
    }

    /**
     * A demo companion beside a stand-in owner, made as {@code /companion fresh} makes one, which a check ticks itself and
     * can tell the plugin's loop of. Its owner stands at {@link ScriptedCompanionCheck#OWNER_DX}, facing +X.
     */
    static final class StandInCompanion {
        private final StandInOwner owner;
        private final DemoCompanion companion;
        private final List<String> said = new ArrayList<>();
        private org.bukkit.entity.Mannequin tracked;

        private StandInCompanion(Location ownerAt, CompanionEvents.Table table) {
            owner = new StandInOwner(ownerAt);
            companion = ScriptedCompanionCheck.makeCompanion(owner, said::add, table);
        }

        static StandInCompanion beside(Arena arena) {
            return beside(arena, CompanionEvents.TABLE);
        }

        /** With an events table of the check's own, to show that the workload acts on whatever its table answers. */
        static StandInCompanion beside(Arena arena, CompanionEvents.Table table) {
            return new StandInCompanion(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X), table);
        }

        void tick(Arena arena) {
            companion.tick();
            if (companion.body() != null && companion.body() != tracked) {
                tracked = arena.track(companion.body());
            }
        }

        /** Tells the loop of it as the demo tells of a player's companion; the hold ends it with the loop, then removes it. */
        void registerWith(AiLoop loop, CheckEnd hold) {
            hold.onEnd(() -> loop.companions().ended(owner.id(), DecisionLines.Ended.LEFT));
            hold.onEnd(companion::remove);
            loop.companions().made(owner.id(), STAND_IN_NAME, companion, owner, DecisionLines.Made.JOINED);
        }

        String key() {
            return owner.id().toString();
        }

        DemoCompanion companion() {
            return companion;
        }

        StandInOwner owner() {
            return owner;
        }

        String log() {
            return String.join(" / ", said);
        }
    }

    /** Lines the plugin's logger is given while it is listened to; only the AI loop's. */
    static final class LoopLog extends Handler {
        private final List<String> lines = Collections.synchronizedList(new ArrayList<>());

        static LoopLog listen() {
            LoopLog log = new LoopLog();
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().addHandler(log);
            return log;
        }

        List<String> stop() {
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(this);
            return List.copyOf(lines);
        }

        @Override
        public void publish(LogRecord record) {
            String message = record.getMessage();
            int start = message == null ? -1 : message.indexOf("HALLONIA|ai-loop|");
            if (start >= 0) {
                lines.add(message.substring(start));
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    /**
     * The tasks of the plugin on the server's scheduler that a piece of work left behind it, and that are still there
     * some ticks later: work handed to the main thread by any check's thread runs on the next tick and is gone, a task
     * that repeats stays. Taken before and after, on the main thread, so nothing the checks schedule there comes between.
     */
    static final class TasksLeft {
        private final Set<Integer> added;

        private TasksLeft(Set<Integer> added) {
            this.added = added;
        }

        static TasksLeft by(Runnable work) {
            Set<Integer> before = pending();
            work.run();
            Set<Integer> after = new HashSet<>(pending());
            after.removeAll(before);
            return new TasksLeft(after);
        }

        /** The ones still pending and not cancelled now. Ask at least two ticks after the work. */
        Set<Integer> stillRunning() {
            Set<Integer> running = new HashSet<>(added);
            running.retainAll(pending());
            return running;
        }

        private static Set<Integer> pending() {
            return Bukkit.getScheduler().getPendingTasks().stream()
                    .filter(task -> task.getOwner() == JavaPlugin.getPlugin(SpikePlugin.class) && !task.isCancelled())
                    .map(task -> task.getTaskId())
                    .collect(Collectors.toSet());
        }
    }

    static int freeLoopbackPort() {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("no free loopback port", e);
        }
    }

    // ---- criterion 1 ----

    /** A stand-in for an errand the owner gave: weighed as one (important, not urgent), never finished. */
    static final class Chores implements Errand {
        private final String name;

        Chores(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public boolean tick(Worker worker) {
            return true;
        }
    }

    private static final class WaitReturnsQueuedRequest implements Check {
        private static final String WORDS = "stay here while I look around";
        /**
         * How soon a queued event must come back. The check server's wait timer is the default 45 seconds (its settings
         * file sets only the port), so an event held for the timer misses this by 40 seconds; 5 seconds leaves room for a
         * slow server's scheduling.
         */
        private static final long AT_ONCE_MILLIS = 5_000L;
        private final List<String> wrong = new ArrayList<>();
        private final CheckEnd turn = new CheckEnd(this);
        private AiLoop loop;
        private StandInCompanion standIn;
        private boolean raised;
        private CompletableFuture<LoopHttp.Answer> waitCall;
        /** Through {@link AiOrderChecks#callTool}, which makes a call answered {@code server_busy} again once. */
        private CompletableFuture<Map<String, Object>> statusCall;
        /** The {@code server_busy} answers {@link AiOrderChecks#callTool} met for this check, told in its detail. */
        private final AtomicInteger busy = new AtomicInteger();
        private String found = "";

        @Override
        public String id() {
            return "loop_wait_returns_queued_request";
        }

        @Override
        public String claim() {
            return "With a request queued, wait_for_event over HTTP returns it at once, with its event id, kind, time made, "
                    + "version, the owner's words as an owner's text, and every snapshot field of the loop contract in its form";
        }

        @Override
        public int timeoutTicks() {
            return 1600;
        }

        @Override
        public void start(Arena arena) {
            loop = pluginsLoop();
            standIn = StandInCompanion.beside(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return turn.guarded(() -> step(arena, tick));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            turn.end();
            return Outcome.fail("timed out; wrong so far: " + wrong);
        }

        private Outcome step(Arena arena, int tick) {
            if (loop == null) {
                return Outcome.fail("the plugin's AI loop did not start; see HALLONIA|ai-loop| lines in the server log");
            }
            standIn.tick(arena);
            if (!turn.holdsTurn()) {
                if (!turn.takeTurn()) {
                    return null;
                }
                standIn.registerWith(loop, turn);
            }
            if (!raised) {
                if (standIn.companion().body() == null || tick < 10) {
                    return null;
                }
                giveItAJobAndAWaitingOne();
                loop.loop().raise(standIn.key(), new EventDetail.Request(PersonText.byOwner(WORDS)));
                raised = true;
                waitCall = LoopHttp.send(port(), LoopHttp.post(port(), LoopHttp.toolCall("wait_for_event")));
                return null;
            }
            if (statusCall == null) {
                if (!waitCall.isDone()) {
                    return null;
                }
                judgeEvent(waitCall.join());
                // Contract, section 2: held is what the live body's hand holds, not the pack's slot. Put there directly.
                standIn.companion().body().getEquipment().setItemInMainHand(new ItemStack(Material.BREAD));
                int port = port();
                statusCall = LoopHttp.inTheBackground(() -> AiOrderChecks.callTool(port, "get_status", Map.of(), busy));
                return null;
            }
            if (!statusCall.isDone()) {
                return null;
            }
            judgeStatus();
            found += "; busy " + busy;
            return wrong.isEmpty() ? Outcome.pass(found) : Outcome.fail("wrong: " + String.join("; ", wrong) + " / " + found);
        }

        private int port() {
            return loop.settings().port();
        }

        /** One errand set aside by a follow order, then another in hand: so {@code job} and {@code waiting_jobs} show. */
        private void giveItAJobAndAWaitingOne() {
            DemoCompanion companion = standIn.companion();
            companion.start(new Chores("chores set aside"));
            companion.order(Stance.Order.FOLLOW);
            companion.start(new Chores("chores in hand"));
        }

        @SuppressWarnings("unchecked")
        private void judgeEvent(LoopHttp.Answer answer) {
            if (answer.status() != 200) {
                wrong.add("wait_for_event answered HTTP " + answer.status() + " " + answer.body());
                return;
            }
            expect(answer.millis() < AT_ONCE_MILLIS, "the queued event came back after " + answer.millis() + " ms");
            Map<String, Object> tool = LoopHttp.toolAnswer(answer);
            if (!(tool.get("event") instanceof Map<?, ?> eventMap)) {
                wrong.add("no event: " + tool);
                return;
            }
            Map<String, Object> event = (Map<String, Object>) eventMap;
            expect(event.get("event_id") instanceof String id && EVENT_ID.matcher(id).matches(), "event_id " + event.get("event_id"));
            expect("request".equals(event.get("kind")), "kind " + event.get("kind"));
            expect(event.get("made_at") instanceof String at && MADE_AT.matcher(at).matches(), "made_at " + event.get("made_at"));
            expect(event.get("version") instanceof Long version && version == 0L, "version " + event.get("version"));
            expect(Map.of("text", WORDS, "from", "owner", "cut", false).equals(event.get("words")), "words " + event.get("words"));
            if (!(event.get("snapshot") instanceof Map<?, ?> snapshot)) {
                wrong.add("the event's snapshot is " + event.get("snapshot"));
                return;
            }
            List<String> absent = new SnapshotForm(wrong).judge((Map<String, Object>) snapshot, "iron_sword");
            found = "event " + event.get("event_id") + " made " + event.get("made_at") + ", back in " + answer.millis()
                    + " ms; every snapshot field present"
                    + (absent.isEmpty() ? "" : " except " + absent + ", which the contract lets be absent here");
        }

        @SuppressWarnings("unchecked")
        private void judgeStatus() {
            Map<String, Object> tool;
            try {
                tool = statusCall.join();
            } catch (CompletionException failed) {
                // An answer other than HTTP 200, or server_busy twice: callTool's message names which.
                wrong.add(String.valueOf(failed.getCause().getMessage()));
                return;
            }
            if (!(tool.get("snapshot") instanceof Map<?, ?> snapshot)) {
                wrong.add("get_status gave no snapshot: " + tool);
                return;
            }
            new SnapshotForm(wrong).judge((Map<String, Object>) snapshot, "bread");
            found += "; get_status then answered a snapshot through the main thread, with bread put in its hand";
        }

        private void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }
    }

    /** The form of every snapshot field of the loop contract's section 2, judged on what came over the wire. */
    @SuppressWarnings("unchecked")
    private record SnapshotForm(List<String> wrong) {
        private static final Set<String> STATES = Set.of("arriving", "alive", "dead", "unloaded");
        private static final Set<String> HUNGER = Set.of("fast_healing", "healing", "steady", "starving");
        private static final Set<String> WALKING = Set.of("following", "no_way", "left_behind", "going_round", "walking_back");
        /** The starting kit's storage: 8 bread. The worn kit and the sword are not storage (contract, section 2: "storage slots only"). */
        private static final Map<String, Object> STORAGE = Map.of("bread", 8L);

        /** Returns the fields the contract lets be absent that were absent. {@code held} is the item expected in hand. */
        List<String> judge(Map<String, Object> snapshot, String held) {
            List<String> absent = new ArrayList<>();
            Map<String, Object> companion = (Map<String, Object>) snapshot.get("companion");
            Map<String, Object> owner = (Map<String, Object>) snapshot.get("owner");
            if (companion == null || owner == null) {
                wrong.add("snapshot has no companion or no owner: " + snapshot);
                return absent;
            }
            expect("Ranger".equals(companion.get("name")), "companion.name " + companion.get("name"));
            expect("alive".equals(companion.get("state")) && STATES.contains(companion.get("state")), "companion.state " + companion.get("state"));
            place("companion.at", companion.get("at"));
            expect(companion.get("health") instanceof Number, "companion.health " + companion.get("health"));
            expect(companion.get("max_health") instanceof Number, "companion.max_health " + companion.get("max_health"));
            expect(companion.get("food") instanceof Long food && food >= 0 && food <= 20, "companion.food " + companion.get("food"));
            expect(HUNGER.contains(companion.get("hunger_state")), "companion.hunger_state " + companion.get("hunger_state"));
            expect("follow".equals(companion.get("order")), "companion.order " + companion.get("order"));
            optional(companion, "walking", value -> WALKING.contains(value), absent);
            Map<String, Object> job = (Map<String, Object>) companion.get("job");
            expect(job != null && "chores in hand".equals(job.get("name")) && job.get("doing") instanceof String
                    && job.get("progress") instanceof String, "companion.job " + job);
            List<Object> waiting = (List<Object>) companion.get("waiting_jobs");
            expect(waiting != null && waiting.size() == 1
                    && waiting.getFirst() instanceof Map<?, ?> first && "chores set aside".equals(first.get("name"))
                    && first.get("blocks_from_owner") instanceof Number, "companion.waiting_jobs " + waiting);
            expect(STORAGE.equals(companion.get("pack")), "companion.pack " + companion.get("pack"));
            expect(held.equals(companion.get("held")), "companion.held " + companion.get("held") + ", not " + held);
            optional(companion, "fighting", value -> value instanceof String, absent);
            place("owner.at", owner.get("at"));
            expect(owner.get("blocks_away") instanceof Number, "owner.blocks_away " + owner.get("blocks_away"));
            expect(Boolean.FALSE.equals(owner.get("dead")), "owner.dead " + owner.get("dead"));
            expect(Boolean.FALSE.equals(owner.get("asleep")), "owner.asleep " + owner.get("asleep"));
            return absent;
        }

        private void place(String field, Object value) {
            expect(value instanceof Map<?, ?> at && at.get("world") instanceof String && at.get("x") instanceof Long
                    && at.get("y") instanceof Long && at.get("z") instanceof Long && at.size() == 4, field + " " + value);
        }

        private void optional(Map<String, Object> part, String field, java.util.function.Predicate<Object> form, List<String> absent) {
            if (!part.containsKey(field)) {
                absent.add(field);
                return;
            }
            expect(form.test(part.get(field)), "companion." + field + " " + part.get(field));
        }

        private void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }
    }

    // ---- criterion 3 ----

    private static final class WaitEndsWhenOwnerQuits implements Check {
        private final CheckEnd turn = new CheckEnd(this);
        private AiLoop loop;
        private DemoMode demo;
        private StandInPlayer player;
        private CompletableFuture<LoopHttp.Answer> waitCall;
        private int quitAt = -1;
        /** How soon the open wait call must be answered after the quit. */
        private static final int ANSWER_TICKS = 40;
        /** When the owner quit, by the clock. */
        private long quitNanos;

        @Override
        public String id() {
            return "loop_wait_ends_when_owner_quits";
        }

        @Override
        public String claim() {
            return "A wait_for_event call open while the owner quits answers {\"session_ended\": true} at once";
        }

        @Override
        public int timeoutTicks() {
            return 1600;
        }

        @Override
        public void start(Arena arena) {
            loop = pluginsLoop();
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return turn.guarded(() -> step(tick));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            turn.end();
            return Outcome.fail("timed out");
        }

        private Outcome step(int tick) {
            if (loop == null) {
                return Outcome.fail("the plugin's AI loop did not start; see HALLONIA|ai-loop| lines in the server log");
            }
            if (!turn.holdsTurn()) {
                if (!turn.takeTurn()) {
                    return null;
                }
                SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
                demo = new DemoMode(plugin, plugin.heldBodies(), plugin.bedMarks(), loop.companions(),
                        CheckRecordFolders.fresh(), CheckDemoRecord.DEFAULT);
                turn.onEnd(demo::removeAll);
                demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
                int port = loop.settings().port();
                waitCall = LoopHttp.send(port, LoopHttp.post(port, LoopHttp.toolCall("wait_for_event")));
                return null;
            }
            demo.tick();
            if (quitAt < 0) {
                if (waitCall.isDone()) {
                    return Outcome.fail("the wait call answered before the owner quit: " + waitCall.join().body());
                }
                if (!loop.loop().hasOpenWait()) {
                    return null;
                }
                demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));
                quitAt = tick;
                quitNanos = System.nanoTime();
                return null;
            }
            if (!waitCall.isDone()) {
                // Both must pass: 40 ticks and the 2 seconds they take at the normal rate. After a stall the late ticks come
                // in a burst, and those alone say nothing about a thread that answers by the clock.
                boolean ticksPassed = tick - quitAt > ANSWER_TICKS;
                boolean clockPassed = System.nanoTime() - quitNanos > TimeUnit.SECONDS.toNanos(ANSWER_TICKS / 20);
                return ticksPassed && clockPassed
                        ? Outcome.fail("no answer " + ANSWER_TICKS + " ticks and " + ANSWER_TICKS / 20 + " seconds after the owner quit")
                        : null;
            }
            LoopHttp.Answer answer = waitCall.join();
            Map<String, Object> tool = answer.status() == 200 ? LoopHttp.toolAnswer(answer) : Map.of();
            return Map.of("session_ended", true).equals(tool)
                    ? Outcome.pass("the owner quit at tick " + quitAt + "; the open wait answered " + tool + " by tick " + tick)
                    : Outcome.fail("after the owner quit the wait answered HTTP " + answer.status() + " " + answer.body());
        }
    }

    // ---- criterion 4 ----

    private static final class EndpointOnLoopbackOnly implements Check {
        private CompletableFuture<Outcome> result;

        @Override
        public String id() {
            return "loop_endpoint_on_loopback_only";
        }

        @Override
        public String claim() {
            return "The endpoint answers on 127.0.0.1 at its port; a connection to [::1] or to any other address of the "
                    + "machine at that port is not taken";
        }

        @Override
        public int timeoutTicks() {
            return 1200;
        }

        @Override
        public void start(Arena arena) {
            AiLoop loop = pluginsLoop();
            if (loop != null) {
                int port = loop.settings().port();
                result = LoopHttp.inTheBackground(() -> probe(port));
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (result == null) {
                return Outcome.fail("the plugin's AI loop did not start");
            }
            return result.isDone() ? result.join() : null;
        }

        private static Outcome probe(int port) {
            LoopHttp.Answer ping = LoopHttp.sendNow(port, LoopHttp.post(port, LoopHttp.ping()));
            if (ping.status() != 200) {
                return Outcome.fail("127.0.0.1:" + port + " did not answer a ping: " + ping.status() + " " + ping.body());
            }
            List<String> taken = new ArrayList<>();
            List<String> notShown = new ArrayList<>();
            sort("[::1]", LoopHttp.connect(LoopHttp.address("::1"), port), taken, notShown);
            List<InetAddress> others;
            try {
                others = nonLoopbackAddresses();
            } catch (SocketException unreadable) {
                return Outcome.fail("the machine's addresses could not be read: " + unreadable);
            }
            if (others.isEmpty()) {
                return Outcome.fail("this machine has no address but the loopback, so binding to no other cannot be shown");
            }
            others.forEach(address -> sort(address.getHostAddress(), LoopHttp.connect(address, port), taken, notShown));
            if (!notShown.isEmpty()) {
                // Only a refusal shows that nothing takes a connection there; silence may be a firewall dropping it.
                return Outcome.fail("it could not be shown that no connection is taken at " + notShown
                        + (taken.isEmpty() ? "" : "; a connection was taken at " + taken));
            }
            return taken.isEmpty()
                    ? Outcome.pass("127.0.0.1:" + port + " answered a ping; [::1] and " + others.size()
                            + " other addresses of this machine took no connection")
                    : Outcome.fail("a connection was taken at " + taken);
        }

        /** A taken connection is a fault; one not refused is not shown; a refusal is what the claim needs. */
        private static void sort(String where, LoopHttp.Attempt attempt, List<String> taken, List<String> notShown) {
            if (attempt.taken()) {
                taken.add(where);
            } else if (!attempt.refused()) {
                notShown.add(where + " (" + attempt.detail() + ")");
            }
        }

        private static List<InetAddress> nonLoopbackAddresses() throws SocketException {
            List<InetAddress> found = new ArrayList<>();
            for (NetworkInterface face : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (face.isUp() && !face.isLoopback()) {
                    Collections.list(face.getInetAddresses()).stream()
                            .filter(address -> !address.isLoopbackAddress())
                            .forEach(found::add);
                }
            }
            return found;
        }
    }

    // ---- criterion 6 ----

    private static final class EndpointRefusesForeignOriginAndHost implements Check {
        private CompletableFuture<Outcome> result;

        @Override
        public String id() {
            return "loop_endpoint_refuses_foreign_origin";
        }

        @Override
        public String claim() {
            return "A foreign Origin is refused with 403 and no body; no Origin and a localhost Origin are answered; a wrong "
                    + "Host is refused with 403, a body over 64 KiB with 413, and a GET with 405";
        }

        @Override
        public int timeoutTicks() {
            return 1200;
        }

        @Override
        public void start(Arena arena) {
            AiLoop loop = pluginsLoop();
            if (loop != null) {
                int port = loop.settings().port();
                result = LoopHttp.inTheBackground(() -> probe(port));
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (result == null) {
                return Outcome.fail("the plugin's AI loop did not start");
            }
            return result.isDone() ? result.join() : null;
        }

        private static Outcome probe(int port) {
            byte[] ping = LoopHttp.ping().getBytes(StandardCharsets.UTF_8);
            String host = "127.0.0.1:" + port;
            List<String> wrong = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            expect(port, "evil Origin", new LoopHttp.Request("POST", host, "http://evil.example", ping, true), 403, true, wrong, seen);
            expect(port, "no Origin", new LoopHttp.Request("POST", host, null, ping, true), 200, false, wrong, seen);
            expect(port, "localhost Origin", new LoopHttp.Request("POST", host, "http://localhost:" + port, ping, true), 200,
                    false, wrong, seen);
            expect(port, "wrong Host", new LoopHttp.Request("POST", "evil.example:" + port, null, ping, true), 403, true, wrong, seen);
            byte[] tooLarge = new byte[64 * 1024 + 1];
            expect(port, "64 KiB + 1 body", new LoopHttp.Request("POST", host, null, tooLarge, false), 413, true, wrong, seen);
            LoopHttp.Answer get = LoopHttp.sendNow(port, new LoopHttp.Request("GET", host, null, new byte[0], false));
            seen.add("GET " + get.status());
            if (get.status() != 405 || !"POST".equals(get.headers().get("allow"))) {
                wrong.add("GET answered " + get.status() + " with Allow " + get.headers().get("allow"));
            }
            return wrong.isEmpty() ? Outcome.pass(String.join(", ", seen)) : Outcome.fail("wrong: " + wrong + "; " + seen);
        }

        private static void expect(int port, String what, LoopHttp.Request request, int status, boolean noBody,
                                   List<String> wrong, List<String> seen) {
            LoopHttp.Answer answer = LoopHttp.sendNow(port, request);
            seen.add(what + " " + answer.status());
            if (answer.status() != status || (noBody && !answer.body().isEmpty())) {
                wrong.add(what + " answered " + answer.status() + " with body \"" + answer.body() + "\"");
            }
        }
    }

    // ---- criterion 7 ----

    private static final class SettingOutOfRangeLogged implements Check {
        /** One value out of range, one nested where a number goes, and one unknown key (Epic 0 design, S0.2.1, criterion 7). */
        private static final String YAML = "ai-loop:\n  wait-seconds: 90\n  port:\n    a: 1\n  colour: blue\n";
        /** A section that is not a mapping at all. */
        private static final String NOT_A_MAPPING = "ai-loop: 5\n";
        private Outcome outcome;

        @Override
        public String id() {
            return "loop_setting_out_of_range_logged";
        }

        @Override
        public String claim() {
            return "A settings file with wait-seconds 90, a mapping for the port and an unknown key gives a wait of 45 seconds "
                    + "and port 25580, with one line for each, the mapping shown as a mapping; an ai-loop that is not a "
                    + "mapping gives every default and one line";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            List<String> wrong = new ArrayList<>();
            Logger plugins = JavaPlugin.getPlugin(SpikePlugin.class).getLogger();
            LoopLog log = LoopLog.listen();
            LoopSettings settings = LoopSettingsFile.read(yaml(YAML), plugins);
            List<String> lines = log.stop();
            List<String> expected = List.of(
                    "HALLONIA|ai-loop|setting|port|a mapping is not accepted (a whole number from 1024 to 65535); using 25580",
                    "HALLONIA|ai-loop|setting|wait-seconds|90 is not accepted (a whole number from 5 to 45); using 45",
                    "HALLONIA|ai-loop|setting|colour|unknown key, ignored");
            if (settings.waitSeconds() != 45 || settings.port() != 25580 || !lines.equals(expected)) {
                wrong.add("wait " + settings.waitSeconds() + " seconds, port " + settings.port() + ", lines " + lines);
            }
            log = LoopLog.listen();
            LoopSettings fromFive = LoopSettingsFile.read(yaml(NOT_A_MAPPING), plugins);
            List<String> fiveLines = log.stop();
            List<String> fiveExpected = List.of(
                    "HALLONIA|ai-loop|setting|ai-loop|5 is not accepted (a mapping of settings); using every default");
            if (!fromFive.equals(LoopSettings.DEFAULTS) || !fiveLines.equals(fiveExpected)) {
                wrong.add("ai-loop: 5 gave " + fromFive + ", lines " + fiveLines);
            }
            outcome = wrong.isEmpty()
                    ? Outcome.pass("wait " + settings.waitSeconds() + " seconds, port " + settings.port() + "; lines " + lines
                            + "; ai-loop: 5 gave the defaults and " + fiveLines)
                    : Outcome.fail("wrong: " + wrong);
        }

        private static YamlConfiguration yaml(String text) {
            YamlConfiguration file = new YamlConfiguration();
            try {
                file.loadFromString(text);
            } catch (InvalidConfigurationException unreadable) {
                throw new IllegalStateException("the YAML text did not load", unreadable);
            }
            return file;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return outcome;
        }
    }

    // ---- the owner's rulings of 2026-12-06: the design's criteria 10 and 11 ----

    /**
     * A start of the loop through the one method the plugin's own start-up calls ({@link AiLoop#start}), with a settings
     * file the check writes, then a demo given what that start returned, as the plugin gives it, and a stand-in player
     * who joins and types two orders. The owner would see: the plugin starts, the server's own endpoint answers on, one
     * line is in the log, and the companion obeys typed orders. How the set-up came to be: the settings file is written
     * by the check; the companion is made by the demo's own join handler; the orders go through the typed command.
     */
    private abstract static class StartAttemptCheck implements Check {
        final List<String> wrong = new ArrayList<>();
        /** The demo and the port it made are ended with it, on every exit; it takes no turn. */
        private final CheckEnd ending = new CheckEnd(this);
        private CompletableFuture<String> probe;
        private DemoMode demo;
        private StandInPlayer player;
        private String started = "";
        private int ordersTyped;
        private TasksLeft tasks;
        private int startedAt = -1;

        /** The settings file's text for this attempt, on the port given. */
        abstract String settingsFile(int port);

        /** The port the attempt is made on, asked once, as the check starts; {@link #release} lets it go at the end. */
        abstract int port();

        void release() {
        }

        /** True if nothing may listen on the port afterwards; false where the check itself holds it. */
        abstract boolean portStaysShut();

        /** The mode the start is made in, as the plugin's own start-up names it: the demo's, unless a check says. */
        StartMode mode() {
            return StartMode.DEMO;
        }

        /** Starts the probe's line when nothing refused the connection to the port, so that nothing listening was not shown. */
        private static final String NOT_SHOWN = "COULD NOT BE SHOWN that nothing listened: ";

        /** Wrong lines are added to {@link #wrong}. */
        abstract void judgeLines(int port, List<String> lines);

        @Override
        public int timeoutTicks() {
            return 1200;
        }

        @Override
        public void start(Arena arena) {
            ending.onEnd(this::release);
            ending.guardedStart(() -> startAttempt(arena));
        }

        private void startAttempt(Arena arena) {
            AiLoop own = pluginsLoop();
            if (own == null) {
                wrong.add("the plugin's own AI loop did not start");
                return;
            }
            int port = port();
            YamlConfiguration file = new YamlConfiguration();
            try {
                file.loadFromString(settingsFile(port));
            } catch (InvalidConfigurationException unreadable) {
                wrong.add("the check's settings text did not load: " + unreadable);
                return;
            }
            LoopLog log = LoopLog.listen();
            AiLoop.Started[] attempt = new AiLoop.Started[1];
            try {
                Path logFolder = CheckRecordFolders.fresh();
                tasks = TasksLeft.by(() ->
                        attempt[0] = CompanionPlugin.startLoop(JavaPlugin.getPlugin(SpikePlugin.class), file,
                                mode(), logFolder));
            } catch (RuntimeException thrown) {
                log.stop();
                wrong.add("the plugin's start-up of the loop threw " + thrown);
                return;
            }
            List<String> lines = log.stop();
            attempt[0].running().ifPresent(made -> {
                made.stop();
                wrong.add("an endpoint was made");
            });
            judgeLines(port, lines);
            started = "port " + port + ", lines " + lines;
            demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                    attempt[0].companions(),
                    CheckRecordFolders.fresh(), CheckDemoRecord.DEFAULT);
            ending.onEnd(demo::removeAll);
            ending.onEnd(attempt[0]::stop);
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            int ownPort = own.settings().port();
            probe = LoopHttp.inTheBackground(() -> {
                String listened = "";
                if (portStaysShut()) {
                    LoopHttp.Attempt knock = LoopHttp.connect(LoopHttp.address("127.0.0.1"), port);
                    if (knock.taken()) {
                        listened = "LISTENED ";
                    } else if (!knock.refused()) {
                        // No refusal, no proof: silence is not "nothing listened".
                        listened = NOT_SHOWN + knock.detail() + " ";
                    }
                }
                LoopHttp.Answer ping = LoopHttp.sendNow(ownPort, LoopHttp.post(ownPort, LoopHttp.ping()));
                return listened + "the server's own endpoint answered " + ping.status();
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> step(tick));
        }

        private Outcome step(int tick) {
            if (demo == null) {
                return Outcome.fail("wrong: " + wrong);
            }
            if (startedAt < 0) {
                startedAt = tick;
            }
            demo.tick();
            DemoCompanion companion = demo.of(player.id());
            if (ordersTyped < 2) {
                if (companion != null && companion.body() != null) {
                    typeAnOrder(companion);
                }
                return null;
            }
            if (!probe.isDone() || tick < startedAt + TICKS_FOR_TASKS_TO_RUN) {
                return null;
            }
            String found = probe.join();
            if (found.startsWith("LISTENED") || found.startsWith(NOT_SHOWN) || !found.endsWith(" 200")) {
                wrong.add(found);
            }
            // The Epic 0 design, S0.2.3, criterion 6: no timer of the loop runs, so the start left no task on the scheduler.
            Set<Integer> running = tasks.stillRunning();
            if (!running.isEmpty()) {
                wrong.add("the start left tasks running on the scheduler: " + running);
            }
            return wrong.isEmpty()
                    ? Outcome.pass(started + (portStaysShut() ? "; nothing listened there; " : "; ") + found
                            + "; no task of the loop left running; the companion obeyed hold, then follow")
                    : Outcome.fail("wrong: " + wrong + "; " + started);
        }

        /** {@code /companion hold}, then {@code /companion follow}, through the command a player types. */
        private void typeAnOrder(DemoCompanion companion) {
            boolean first = ordersTyped == 0;
            String word = first ? "hold" : "follow";
            demo.command().onCommand(player.asPlayer(), null, "companion", new String[] {word});
            Stance.Order expected = first ? Stance.Order.HOLD : Stance.Order.FOLLOW;
            if (companion.order() != expected) {
                wrong.add("after /companion " + word + " its order was " + companion.order());
            }
            ordersTyped++;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out after " + ordersTyped + " orders; wrong: " + wrong);
        }
    }

    /** Ticks after a start before a task it left is judged: work handed over from a thread has run by then. */
    private static final int TICKS_FOR_TASKS_TO_RUN = 3;

    /**
     * Owner decision of 2026-12-29 (relayed): in a normal start nothing listens for an AI until the settings file
     * switches it on. The settings file here names a port and no {@code enabled}; the start is the normal start's
     * ({@link LoopSettings#NORMAL_START}), as the plugin's own start-up gives it. The port is then refused, and the one
     * line says the port is not opened and how to switch it on.
     */
    private static final class NormalStartWithNoSettingOpensNoPort extends StartAttemptCheck {
        @Override
        public String id() {
            return "loop_normal_start_with_no_setting_opens_no_port";
        }

        @Override
        public String claim() {
            return "In a normal start with no ai-loop.enabled setting, nothing listens on the AI port, the one off line "
                    + "says how to switch it on, no task of the loop is left running, and the companion still obeys "
                    + "typed orders";
        }

        @Override
        String settingsFile(int port) {
            return "ai-loop:\n  port: " + port + "\n";
        }

        @Override
        int port() {
            return freeLoopbackPort();
        }

        @Override
        boolean portStaysShut() {
            return true;
        }

        @Override
        StartMode mode() {
            return StartMode.NORMAL;
        }

        @Override
        void judgeLines(int port, List<String> lines) {
            if (!lines.equals(List.of(LoopLines.off(port)))) {
                wrong.add("lines " + lines);
            }
        }
    }

    private static final class OffOpensNoPort extends StartAttemptCheck {
        @Override
        public String id() {
            return "loop_off_opens_no_port";
        }

        @Override
        public String claim() {
            return "With the AI endpoint turned off, the plugin starts, nothing listens on its port, the off line naming the "
                    + "port is logged, no task of the loop is left running on the scheduler, and the companion still obeys typed"
                    + " orders";
        }

        @Override
        String settingsFile(int port) {
            return "ai-loop:\n  enabled: false\n  port: " + port + "\n";
        }

        /**
         * Picked as the check starts, just before it is probed. Picked when the checks are built, seconds earlier, another
         * program could take it in between, and the check would hear that program listen.
         */
        @Override
        int port() {
            return freeLoopbackPort();
        }

        @Override
        boolean portStaysShut() {
            return true;
        }

        @Override
        void judgeLines(int port, List<String> lines) {
            List<String> expected = List.of(LoopLines.off(port));
            if (!lines.equals(expected)) {
                wrong.add("lines " + lines);
            }
        }
    }

    private static final class PortTakenServerRunsOn extends StartAttemptCheck {
        private ServerSocket holder;

        @Override
        public String id() {
            return "loop_port_taken_server_runs_on";
        }

        @Override
        public String claim() {
            return "With the AI endpoint's port already taken, the plugin starts without it, one line names the port and the "
                    + "reason, the server's own endpoint answers on, no task of the loop is left running on the scheduler, and the"
                    + " companion still obeys typed orders";
        }

        @Override
        String settingsFile(int port) {
            return "ai-loop:\n  port: " + port + "\n";
        }

        /** A port this check takes first, as another program on the machine would. */
        @Override
        int port() {
            try {
                holder = new ServerSocket(0, 1, LoopHttp.address("127.0.0.1"));
            } catch (IOException e) {
                throw new IllegalStateException("could not take a port", e);
            }
            return holder.getLocalPort();
        }

        @Override
        void release() {
            if (holder != null) {
                try {
                    holder.close();
                } catch (IOException ignored) {
                    // The port goes back when the server stops in any case.
                }
            }
        }

        @Override
        boolean portStaysShut() {
            return false;
        }

        /** The listener is never opened: only the holder holds the port. */
        @Override
        void judgeLines(int port, List<String> lines) {
            String prefix = "HALLONIA|ai-loop|not started|port " + port + ": ";
            if (lines.size() != 1 || !lines.getFirst().startsWith(prefix) || lines.getFirst().length() == prefix.length()) {
                wrong.add("lines " + lines);
            }
        }
    }

    /**
     * The other side of the loop-off check: with the loop on, its start leaves exactly one task running on the scheduler,
     * the clock that asks E-06 row 13's question once a second (the Epic 0 design, S0.2.3), and stopping the loop cancels
     * it. So the loop-off check's "no task left" is not a count that can never see one. How the set-up came to be: the
     * settings file is written by the check, on a free loopback port; the loop is started through the one method the
     * plugin's start-up calls ({@link AiLoop#start}), and stopped as the plugin stops it.
     */
    private static final class ClockRunsWithTheLoop implements Check {
        private final List<String> wrong = new ArrayList<>();
        private TasksLeft tasks;
        private AiLoop started;
        private int startedAt;
        private int stoppedAt = -1;
        private Set<Integer> runningWhileOn = Set.of();

        @Override
        public String id() {
            return "loop_clock_runs_with_the_loop";
        }

        @Override
        public String claim() {
            return "With the AI loop on, its start leaves exactly one task running on the scheduler, its clock, and stopping the "
                    + "loop cancels it";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            YamlConfiguration file = new YamlConfiguration();
            try {
                file.loadFromString("ai-loop:\n  port: " + freeLoopbackPort() + "\n  wait-seconds: 5\n");
            } catch (InvalidConfigurationException unreadable) {
                throw new IllegalStateException("the check's settings text did not load", unreadable);
            }
            AiLoop.Started[] attempt = new AiLoop.Started[1];
            Path logFolder = CheckRecordFolders.fresh();
            tasks = TasksLeft.by(() ->
                    attempt[0] = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class), file, logFolder));
            started = attempt[0].running().orElse(null);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (started == null) {
                return Outcome.fail("the loop did not start");
            }
            if (tick < TICKS_FOR_TASKS_TO_RUN) {
                return null;
            }
            if (stoppedAt < 0) {
                runningWhileOn = tasks.stillRunning();
                if (runningWhileOn.size() != 1) {
                    wrong.add("tasks left running while on: " + runningWhileOn);
                }
                started.stop();
                stoppedAt = tick;
                return null;
            }
            if (tick < stoppedAt + TICKS_FOR_TASKS_TO_RUN) {
                return null;
            }
            Set<Integer> runningAfter = tasks.stillRunning();
            if (!runningAfter.isEmpty()) {
                wrong.add("tasks still running after the stop: " + runningAfter);
            }
            String found = "while on, the start's tasks still running: " + runningWhileOn + "; after the stop: " + runningAfter;
            return wrong.isEmpty() ? Outcome.pass(found) : Outcome.fail("wrong: " + wrong + "; " + found);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            if (started != null && stoppedAt < 0) {
                started.stop();
            }
            return Outcome.fail("timed out; wrong " + wrong);
        }
    }

    /**
     * TD-8 (#136): the server's scheduler running the loop's own clock task, started by {@link AiLoop#start}, through
     * to a {@code timer} event. A loop built from settings cannot have an interval under a minute, so this takes the
     * least the settings give (1 minute of wall time) and is the slow one of the loop checks. It passes when an AI
     * that keeps waiting is given a {@code timer} at least 60 seconds after its first wait call; nothing in the check
     * asks row 13's question. How to see it fail: the README row.
     */
    private static final class ClockTaskRunsToATimerEvent implements Check {
        /** The least {@code nudge-minutes} takes, in wall time. */
        private static final long INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(1);
        /** The interval in ticks, doubled: room for a server that ticks slower than 20 a second. */
        private static final int LIMIT_TICKS = 2 * 60 * GameTime.TICKS_PER_SECOND;
        private final CheckEnd ending = new CheckEnd(this);
        private AiLoop started;
        private StandInCompanion standIn;
        private CompletableFuture<Reply> waiting;
        private boolean firstWaitTaken;
        private long firstWaitAt;
        private int nothingYet;

        /**
         * A wait call's answer with the clock read in the worker thread just before the call and just after it
         * returned; handed to the tick thread through the future, which publishes it safely.
         */
        private record Reply(Map<String, Object> answer, long before, long after) {
        }

        @Override
        public String id() {
            return "loop_clock_task_runs_to_a_timer_event";
        }

        @Override
        public String claim() {
            return "With the loop started as the plugin starts it and an AI waiting, the scheduler's own clock task gives "
                    + "the open wait call a timer event once the interval (1 minute, the least the settings give) has "
                    + "run out, and not before";
        }

        @Override
        public int timeoutTicks() {
            return LIMIT_TICKS;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                YamlConfiguration file = new YamlConfiguration();
                try {
                    file.loadFromString("ai-loop:\n  port: " + freeLoopbackPort()
                            + "\n  wait-seconds: 5\n  nudge-minutes: 1\n");
                } catch (InvalidConfigurationException unreadable) {
                    throw new IllegalStateException("the check's settings text did not load", unreadable);
                }
                // A folder of the check's own, so its decision-log lines do not mix with the plugin's day file (TD-16).
                started = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class), file, CheckRecordFolders.fresh())
                        .running().orElse(null);
                if (started == null) {
                    return;
                }
                try {
                    standIn = StandInCompanion.beside(arena);
                    standIn.registerWith(started, ending);
                } catch (RuntimeException | Error thrown) {
                    // The cleanups below do not know the loop yet: stop it here, so its clock and listener do not stay.
                    try {
                        started.stop();
                    } catch (RuntimeException | Error stopFailed) {
                        thrown.addSuppressed(stopFailed);
                    }
                    throw thrown;
                }
                // Cleanups run in the order given, so this one is last: the loop's log closes after the companion's
                // end line, as the plugin's does.
                ending.onEnd(started::stop);
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> step(arena));
        }

        private Outcome step(Arena arena) {
            if (started == null) {
                return Outcome.fail("the loop did not start");
            }
            standIn.tick(arena);
            if (waiting == null) {
                if (standIn.companion().body() != null) {
                    waiting = timedWait();
                }
                return null;
            }
            if (!waiting.isDone()) {
                return null;
            }
            Reply reply = waiting.join();
            if (!firstWaitTaken) {
                firstWaitTaken = true;
                firstWaitAt = reply.before();
            }
            Map<String, Object> answer = reply.answer();
            if (Boolean.TRUE.equals(answer.get("nothing_yet"))) {
                nothingYet++;
                waiting = timedWait();
                return null;
            }
            // The observed reply timing (first call issued to this reply returned), not the moment the event was made.
            long elapsedNanos = reply.after() - firstWaitAt;
            boolean timer = answer.get("event") instanceof Map<?, ?> event && "timer".equals(event.get("kind"));
            String found = "a wait call answered " + answer + " after " + elapsedNanos / 1_000_000_000L + " seconds and "
                    + nothingYet + " answers of nothing yet";
            if (!timer) {
                return Outcome.fail(found);
            }
            return elapsedNanos >= INTERVAL_NANOS
                    ? Outcome.pass(found)
                    : Outcome.fail("a timer before the interval had run out: " + found);
        }

        private CompletableFuture<Reply> timedWait() {
            Loop loop = started.loop();
            return LoopHttp.inTheBackground(() -> {
                long before = System.nanoTime();
                Map<String, Object> answer = loop.waitForEvent();
                return new Reply(answer, before, System.nanoTime());
            });
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out with no timer: " + nothingYet + " wait calls answered nothing yet");
        }
    }
}
