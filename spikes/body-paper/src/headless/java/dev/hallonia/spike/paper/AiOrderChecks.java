package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.core.loop.DecisionLogFile;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.LogLine;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopClock;
import dev.hallonia.spike.core.loop.LoopGame;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.McpEndpoint;
import dev.hallonia.spike.core.loop.McpProtocol;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.PersonText;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.core.loop.Tool;
import dev.hallonia.spike.core.loop.ToolEntries;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.settings.LoopSettingsFile;
import dev.hallonia.spike.paper.transport.GsonJson;
import dev.hallonia.spike.paper.transport.LoopListener;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.Workplaces;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.view.MerchantView;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Story S0.2.2 of the Epic 0 design, "A request becomes an order", as the owner and an AI app would meet it: the typed
 * {@code /companion ask}, and the AI's {@code give_order} through the typed command's entry point (loop contract,
 * section 3).
 *
 * <p>How each set-up came to be: each check starts a loop of its own through the one method the plugin's start-up calls
 * ({@link AiLoop#start}), on a free loopback port, with a settings file the check writes (the wait timer at its least,
 * 5 seconds); a demo is told of it as the plugin tells its own. The companions are made by that demo's join handler, for
 * stand-in players who join. Orders and requests are typed through the command a player types; the AI's calls go over
 * HTTP to 127.0.0.1, as an app sends them, from a thread of the check's own, which does what a player does on the main
 * server thread through the scheduler and never blocks that thread. Errands put in hand before an order are stand-ins,
 * put there directly; so are events no typed command can raise, and a body moved, each said where it is done. Nothing a
 * player built is touched.
 */
final class AiOrderChecks {
    private static final String SECOND_NAME = "stand-in-two";
    private static final String A2_LINE = "No AI is attached to Ranger.";
    private static final String N_LINE = "Ranger heard you and carries on as before.";
    /** The loop contract's section 3, outcome {@code nothing_waiting}, word for word. */
    private static final String NOTHING_WAITS = "Nothing waits: Ranger has no jobs set aside.";
    /**
     * The loop contract's section 3, outcome {@code refused_backlog_full}: its words, given in full under the effect
     * {@code waiting_errand_dropped}, which has the same line.
     */
    private static final String BACKLOG_FULL = "Ranger already has 8 jobs waiting, so they will not take on another."
            + " /companion backlog lists them, /companion drop forgets them.";
    /*
     * The typed gather's lines, word for word as GatherCommand said them before S0.2.2 moved them to the entry point
     * (its usage(), and the lines it built for wood and crops), with each check's own count filled in. Written out here,
     * not read from the code that now says them.
     */
    /** The usage line for a bad argument. */
    private static final String GATHER_USAGE_LINE = "/companion gather <wood|crops> [count]: a count from 1 to 256, 8 if you"
            + " give none.";
    /** {@code gather wood} with no count, so 8. */
    private static final String WILL_GATHER_8_LOGS = "Ranger will gather 8 logs from trees within 16 blocks of you. They take"
            + " only a tree they can take whole, and replant it. /companion follow brings them back to you and sets the job aside"
            + " until /companion resume.";
    /** {@code gather crops 4}. */
    private static final String WILL_HARVEST_4_PLANTS = "Ranger will harvest 4 ripe plants within 16 blocks of you. They plant"
            + " each one again. /companion follow brings them back to you and sets the job aside until /companion resume.";

    /** {@code server_busy} as {@code give_order} and {@code get_status} answer it (loop contract, section 3). */
    private static final Map<String, Object> BUSY = Map.of("refused", "server_busy");
    /** The tools whose work is handed to the main server thread within the 2-second limit (loop contract, section 6). */
    private static final Set<String> MADE_AGAIN_WHEN_BUSY = Set.of("give_order", "get_status");

    private AiOrderChecks() {
    }

    static List<Check> all() {
        return List.of(
                new OrderWhileDeadInReturn(),
                new AskReachesTheWaitingAi(),
                new AskWithNoAiAttached(),
                new AskWithTheLoopOff(),
                new AiOrderSameAsTyped(),
                new AiOrderOutcomesNamed(),
                new AiOrderRefusalsTellNothing(),
                new AiOrderToACompanionNotArrived(),
                new TypedHoldWhileTheAiWaits(),
                new TwoPlayersAndNoOwnerSetting(),
                new TwoPlayersAndNoOwnerSettingAfterServerBusy(),
                new OwnerSettingNamesOne(),
                new NoChangeAnswers(),
                new TypedOrderDropsRequestAndStalesAiOrder(),
                new TypedWordThatComesToNothingKeepsRequest(),
                new RequestScreenOrderAsTyped(),
                new RequestScreenAfterAReload(),
                new RequestScreenWithAFullBacklog(),
                new TypedComeWhileDeadKeepsRequest());
    }

    // ---- the harness ----

    /**
     * One tool call over HTTP to the loop on this port, as an app makes it, and the JSON object the tool answered with.
     * Loop contract, section 6: a {@code give_order} or {@code get_status} answered {@code server_busy} applied nothing,
     * and the same call may be made again. So such a call is made again once, after one turn of the main server thread
     * ({@link #oneMainThreadTurn}), and each busy answer is counted in {@code busyAnswers} for the check's detail. A second
     * {@code server_busy} fails the check, naming the tool and both answers. A {@code wait_for_event} is never made
     * again: its {@code server_busy} is its timer's, not the hand-off's. Only ever from a thread of the check's own.
     */
    static Map<String, Object> callTool(int port, String tool, Map<String, ?> arguments, AtomicInteger busyAnswers) {
        Map<String, Object> first = sentOnce(port, tool, arguments);
        if (!MADE_AGAIN_WHEN_BUSY.contains(tool) || !BUSY.equals(first)) {
            return first;
        }
        busyAnswers.incrementAndGet();
        oneMainThreadTurn(tool + " answered " + first);
        Map<String, Object> again = sentOnce(port, tool, arguments);
        if (BUSY.equals(again)) {
            busyAnswers.incrementAndGet();
            throw new IllegalStateException(tool + " answered " + first + ", and " + again + " when made again after one"
                    + " turn of the main server thread");
        }
        return again;
    }

    /**
     * One turn of the main server thread: a task that does nothing, handed to it for its next tick and waited for, so
     * whatever tick was running when it was asked for has ended. For the next tick, not at once: a task handed over with
     * no delay can still run in the tick that is running. Waited for at most
     * {@link AiPlayCheck#MAIN_THREAD_LIMIT_SECONDS}, the checks' guard for one task on the main thread; past it the check
     * fails, naming {@code since}, what came before. Only ever from a thread of the check's own.
     *
     * @platform.paper scheduler-same-tick: A task handed over with no delay while another task of the scheduler runs is
     *     run in that same tick, right after it (CraftScheduler#mainThreadHeartbeat takes in new tasks after each one). Read
     *     with javap on 26.3; no check shows it.
     * @platform.neoforge scheduler-same-tick: Work handed over goes through the server's own task queue; in which tick it
     *     runs is not read. Not built.
     */
    private static void oneMainThreadTurn(String since) {
        if (Bukkit.isPrimaryThread()) {
            throw new IllegalStateException(since + " on the main server thread, which cannot wait for a turn of its own");
        }
        CompletableFuture<Void> turn = new CompletableFuture<>();
        Bukkit.getScheduler().runTaskLater(JavaPlugin.getPlugin(SpikePlugin.class), () -> turn.complete(null), 1L);
        try {
            turn.get(AiPlayCheck.MAIN_THREAD_LIMIT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException late) {
            throw new IllegalStateException("no turn of the main server thread within "
                    + AiPlayCheck.MAIN_THREAD_LIMIT_SECONDS + " seconds after " + since, late);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("stopped while waiting for a turn of the main server thread", stopping);
        } catch (ExecutionException notRun) {
            throw new IllegalStateException("the main server thread did not run its turn after " + since, notRun);
        }
    }

    /** One tool call over HTTP, sent once, and the JSON object the tool answered with. */
    static Map<String, Object> sentOnce(int port, String tool, Map<String, ?> arguments) {
        LoopHttp.Answer answer = LoopHttp.sendNow(port, LoopHttp.post(port, LoopHttp.toolCall(tool, arguments)));
        if (answer.status() != 200 || !(LoopHttp.JSON.parse(answer.body()) instanceof Map<?, ?> reply)
                || !reply.containsKey("result")) {
            throw new IllegalStateException(tool + " answered HTTP " + answer.status() + " " + answer.body());
        }
        return LoopHttp.toolAnswer(answer);
    }

    /**
     * A stand-in for the open trade screen: it answers only whose it is, as the request screens' listener asks nothing
     * else. With it a check hands the listener the event the game raises when a player picks a line.
     */
    static MerchantView screenOf(StandInPlayer player) {
        return (MerchantView) Proxy.newProxyInstance(MerchantView.class.getClassLoader(), new Class<?>[] {MerchantView.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getPlayer" -> player.asPlayer();
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "a stand-in trade screen";
                    default -> method.getReturnType() == boolean.class ? Boolean.FALSE
                            : method.getReturnType() == int.class ? Integer.valueOf(0) : null;
                });
    }

    /**
     * A stand-in for the open trade screen: whose it is, and its top inventory, which stands in for the trade slots: the
     * check's own price slots, with the line {@code selected} as the selected one. Every other question gets an empty
     * answer.
     */
    static MerchantView screenWith(StandInPlayer player, Inventory slots, MerchantRecipe selected) {
        MerchantInventory tradeSlots = (MerchantInventory) Proxy.newProxyInstance(MerchantInventory.class.getClassLoader(),
                new Class<?>[] {MerchantInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getSelectedRecipe" -> selected;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "the stand-in trade slots";
                    default -> slotsAnswer(slots, method, args);
                });
        return (MerchantView) Proxy.newProxyInstance(MerchantView.class.getClassLoader(), new Class<?>[] {MerchantView.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getPlayer" -> player.asPlayer();
                    case "getTopInventory" -> tradeSlots;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "a stand-in trade screen";
                    default -> method.getReturnType() == boolean.class ? Boolean.FALSE
                            : method.getReturnType() == int.class ? Integer.valueOf(0) : null;
                });
    }

    /** An inventory question asked of the stand-in trade slots, answered by the check's own price slots. */
    private static Object slotsAnswer(Inventory slots, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(slots, args);
        } catch (InvocationTargetException thrown) {
            throw thrown.getCause();
        }
    }

    /** A demo with one stand-in player who has joined it. */
    static final class TypedScene {
        final DemoMode demo;
        final StandInPlayer player;

        TypedScene(DemoMode demo, StandInPlayer player) {
            this.demo = demo;
            this.player = player;
        }

        /** The stand-in joins at the owner's place in the arena, {@code dz} to the side, its bed beside it. */
        static TypedScene joined(Arena arena, DemoMode demo, String name, int dz) {
            StandInPlayer player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, dz, Arena.FACING_PLUS_X), name);
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, dz, 90.0F);
            player.sleptIn(bedSide, bedSide);
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            return new TypedScene(demo, player);
        }

        static TypedScene joined(Arena arena, DemoMode demo, String name) {
            return joined(arena, demo, name, 0);
        }

        DemoCompanion companion() {
            return demo.of(player.id());
        }

        String key() {
            return player.id().toString();
        }

        /** {@code /companion <words>}, through the command a player types. */
        void type(String... words) {
            demo.command().onCommand(player.asPlayer(), null, "companion", words);
        }

        StandInPlayer.Arrival arrivalOf(int line) {
            return player.arrivalOf(line);
        }

        /** The lines the owner heard from index {@code from} on. */
        List<String> heardSince(int from) {
            return List.copyOf(player.heard().subList(from, player.heard().size()));
        }

        void quit() {
            demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));
        }
    }

    /** A loop of the check's own, started as the plugin starts its own, and a demo told of it. */
    static final class OwnLoop {
        final AiLoop.Started started;
        final DemoMode demo;

        private OwnLoop(AiLoop.Started started, DemoMode demo) {
            this.started = started;
            this.demo = demo;
        }

        /**
         * {@code settings} are lines under {@code ai-loop:}, each indented two spaces; the wait timer is 5 seconds unless they
         * set it. The loop ends with the check.
         */
        static OwnLoop start(String settings, LoopChecks.CheckEnd ending) {
            return start(settings, ending, java.time.InstantSource.system(), LoopClock.system());
        }

        /** As above, with the clocks the loop reads the game's time by and counts on: a check's own, which it moves. */
        static OwnLoop start(String settings, LoopChecks.CheckEnd ending, java.time.InstantSource clock,
                             LoopClock loopClock) {
            int port = LoopChecks.freeLoopbackPort();
            YamlConfiguration file = new YamlConfiguration();
            String waitTimer = settings.contains("wait-seconds:") ? "" : "  wait-seconds: 5\n";
            try {
                file.loadFromString("ai-loop:\n  port: " + port + "\n" + waitTimer + settings);
            } catch (InvalidConfigurationException unreadable) {
                throw new IllegalStateException("the check's settings text did not load", unreadable);
            }
            // The folder first: if it cannot be had, no loop has been started, so no listener is left open.
            Path recordFolder = CheckRecordFolders.fresh();
            AiLoop.Started started =
                    AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class), file, CheckRecordFolders.fresh(), clock,
                            loopClock);
            SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
            DemoMode demo = new DemoMode(plugin, plugin.heldBodies(), plugin.bedMarks(), started.companions(),
                    recordFolder, CheckDemoRecord.DEFAULT);
            ending.onEnd(() -> {
                demo.removeAll();
                started.stop();
            });
            return new OwnLoop(started, demo);
        }

        AiLoop loop() {
            return started.running().orElseThrow(() -> new IllegalStateException("the check's own loop did not start"));
        }

        int port() {
            return loop().settings().port();
        }
    }

    /**
     * A check that plays the AI from a thread of its own, over HTTP, while the main server thread runs the game. The
     * set-up is made in {@link #setUp} on the main thread; {@link #play} runs in the background and reaches the game only
     * through {@link #onMain}. {@link AwayOrderChecks} builds on it too.
     *
     * <p>A wave of checks starts in one main-thread tick, which can last for seconds, while a wait call's timer runs
     * by the clock, for 5 seconds at its least. A wait call opened in that tick could run out before the check's first
     * task on the main thread had its turn. So {@link #play} begins only once that tick has ended: one turn of the main
     * server thread comes first ({@link #oneMainThreadTurn}).
     */
    abstract static class AiPlayCheck implements Check {
        private static final long MAIN_THREAD_LIMIT_SECONDS = 10;
        private static final long WAIT_OPEN_LIMIT_SECONDS = 15;
        final List<String> wrong = Collections.synchronizedList(new ArrayList<>());
        final List<String> seen = Collections.synchronizedList(new ArrayList<>());
        /** The {@code server_busy} answers {@link #callTool} met for this check, told in its detail. */
        final AtomicInteger busy = new AtomicInteger();
        /** Ends what the check made, on every exit; a set-up adds its own clean-ups. */
        final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        private CompletableFuture<Throwable> script;
        OwnLoop own;

        /** Settings under {@code ai-loop:} beyond the port and the wait timer, each line indented two spaces. */
        String settings() {
            return "";
        }

        abstract void setUp(Arena arena);

        abstract void play() throws Exception;

        /** Runs on the main thread each tick while the AI plays. */
        void everyTick(int tick) {
        }

        /** The time the loop reads the game's time by; a check that moves time gives its own. */
        java.time.InstantSource clock() {
            return java.time.InstantSource.system();
        }

        /**
         * The clock the loop's waits and its count of leaving run on; a check that moves time moves this with
         * {@link #clock}. One that does not run with real time must let time pass in {@link LoopClock#waitSlice}, or
         * no wait on it ends.
         */
        LoopClock loopClock() {
            return LoopClock.system();
        }

        @Override
        public int timeoutTicks() {
            return 1200;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                own = OwnLoop.start(settings(), ending, clock(), loopClock());
                setUp(arena);
                script = LoopHttp.inTheBackground(() -> {
                    try {
                        oneMainThreadTurn("the check was started");
                        play();
                        return null;
                    } catch (Exception | Error failed) {
                        return failed;
                    }
                });
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                everyTick(tick);
                if (!script.isDone()) {
                    return null;
                }
                Throwable failed = script.join();
                if (failed != null) {
                    return Outcome.fail("the AI's side threw " + failed + "; wrong " + wrong + "; seen " + seen + "; busy "
                            + busy);
                }
                return wrong.isEmpty() ? Outcome.pass(String.join("; ", seenAndBusy()))
                        : Outcome.fail("wrong: " + wrong + " / seen: " + String.join("; ", seenAndBusy()));
            });
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; wrong " + wrong + "; seen " + seen + "; busy " + busy);
        }

        /** What was seen, then how many {@code server_busy} answers the calls met: "busy 0" when none. */
        private List<String> seenAndBusy() {
            List<String> detail = new ArrayList<>(seen);
            detail.add("busy " + busy);
            return detail;
        }

        // ---- what the AI's side does ----

        /** Work on the main server thread, waited for here; never called from the main thread. */
        <T> T onMain(Callable<T> work) throws Exception {
            // Clock time for one task handed to the main thread and run on its next tick: 10 seconds is generous unless
            // the server runs below 0.1 ticks a second.
            return Bukkit.getScheduler().callSyncMethod(JavaPlugin.getPlugin(SpikePlugin.class), work)
                    .get(MAIN_THREAD_LIMIT_SECONDS, TimeUnit.SECONDS);
        }

        void onMain(Runnable work) throws Exception {
            onMain(() -> {
                work.run();
                return null;
            });
        }

        /** One tool call over HTTP, as an app sends it, and the JSON object the tool answered with. */
        Map<String, Object> call(String tool, Map<String, ?> arguments) {
            return callTool(own.port(), tool, arguments, busy);
        }

        CompletableFuture<Map<String, Object>> callInTheBackground(String tool) {
            return LoopHttp.inTheBackground(() -> call(tool, Map.of()));
        }

        /** The AI's {@code give_order}; {@code arguments} are name, value pairs beyond the event and the word. */
        Map<String, Object> order(String eventId, String word, Object... arguments) {
            Map<String, Object> inputs = new HashMap<>();
            inputs.put("event_id", eventId);
            inputs.put("word", word);
            for (int i = 0; i < arguments.length; i += 2) {
                inputs.put((String) arguments[i], arguments[i + 1]);
            }
            return call("give_order", inputs);
        }

        /**
         * Until a wait call is open at the loop, or {@value #WAIT_OPEN_LIMIT_SECONDS} seconds. Clock time, not ticks: what
         * is waited for is an HTTP {@code wait_for_event} call reaching the loop, counted open on the listener's thread
         * ({@code Loop.waitForEvent}), and a stalled machine slows that too, so the limit is generous.
         */
        void untilAWaitIsOpen() throws InterruptedException {
            until(() -> own.loop().loop().hasOpenWait(), WAIT_OPEN_LIMIT_SECONDS,
                    "no wait call was open within " + WAIT_OPEN_LIMIT_SECONDS + " seconds");
        }

        static void until(BooleanSupplier holds, long limitSeconds, String otherwise) throws InterruptedException {
            long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(limitSeconds);
            while (!holds.getAsBoolean()) {
                if (System.nanoTime() > giveUp) {
                    throw new IllegalStateException(otherwise);
                }
                Thread.sleep(10);
            }
        }

        /**
         * The owner asks with these words while the AI waits, as the loop runs: a wait call is opened, then the request is
         * typed. Returns the event the wait call answered with, or fails the check.
         */
        @SuppressWarnings("unchecked")
        Map<String, Object> askedWhileWaiting(TypedScene scene, String... words) throws Exception {
            CompletableFuture<Map<String, Object>> waiting = callInTheBackground("wait_for_event");
            untilAWaitIsOpen();
            String[] typed = new String[words.length + 1];
            typed[0] = "ask";
            System.arraycopy(words, 0, typed, 1, words.length);
            onMain(() -> scene.type(typed));
            // Clock time: what is waited for is the endpoint's HTTP answer to the open wait call, not a game tick.
            Map<String, Object> answer = waiting.get(10, TimeUnit.SECONDS);
            if (!(answer.get("event") instanceof Map<?, ?> event)) {
                throw new IllegalStateException("the wait call answered " + answer + " to a request");
            }
            return (Map<String, Object>) event;
        }

        /** The wait call answers an event put on the queue meanwhile, or fails the check. */
        @SuppressWarnings("unchecked")
        Map<String, Object> nextEvent() {
            Map<String, Object> answer = call("wait_for_event", Map.of());
            if (!(answer.get("event") instanceof Map<?, ?> event)) {
                throw new IllegalStateException("the wait call answered " + answer + ", not an event");
            }
            return (Map<String, Object>) event;
        }

        int heardCount(TypedScene scene) throws Exception {
            return onMain(() -> scene.player.heard().size());
        }

        List<String> heardSince(TypedScene scene, int from) throws Exception {
            return onMain(() -> scene.heardSince(from));
        }

        void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        void expectEqual(Object expected, Object found, String what) {
            expect(expected.equals(found), what + ": " + found + ", not " + expected);
        }

        /** The answer the contract gives an order (section 1). */
        static Map<String, Object> answer(String outcome, List<String> effects, List<String> said, long version) {
            Map<String, Object> answer = new HashMap<>();
            answer.put("outcome", outcome);
            answer.put("effects", effects);
            answer.put("said_to_owner", said);
            answer.put("version", version);
            return answer;
        }
    }

    // ---- contract N4, checked first ----

    /**
     * Contract N4: an order to a companion that is dead in its 5-second return passes the checks, as a typed command does,
     * since its body is not null; {@code follow} and {@code hold} set the order; a {@code gather} starts an errand that
     * runs after the return; the work done before death was already forgotten on its first dead tick. The check kills the
     * body directly; the errands it had before are stand-ins put in hand directly; the orders are typed, and one
     * {@code hold} is the AI's: a loop of the check's own, started as the plugin starts its own, gets the owner's typed
     * request while the body is dead, and the AI's side answers it over HTTP from a thread of its own.
     */
    private static final class OrderWhileDeadInReturn implements Check {
        private static final int KILL_AT = 10;
        private final List<String> wrong = new ArrayList<>();
        private final List<String> seen = new ArrayList<>();
        /** The {@code server_busy} answers {@link #callTool} met for this check, told in its detail. */
        private final AtomicInteger busy = new AtomicInteger();
        private final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        private OwnLoop own;
        private TypedScene scene;
        private Mannequin deadBody;
        private CompletableFuture<Map<String, Object>> waiting;
        /** When the wait call was started, by the clock; main thread only. */
        private long waitAskedAt;
        private CompletableFuture<Map<String, Object>> aiHold;
        private long requestVersion;
        private int ordersTypedAt = -1;
        private int heardBeforeReturn;
        private boolean returned;

        @Override
        public String id() {
            return "loop_order_while_dead_in_return";
        }

        @Override
        public String claim() {
            return "Killed and in its 5-second return, the companion has its errand put by with the backlog, takes the AI's "
                    + "give_order hold as done with the version one higher, obeys a typed follow, hold and follow at once, takes a typed "
                    + "gather as started, and works that errand once it is back";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                own = OwnLoop.start("", ending);
                scene = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                scene.demo.tick();
                return step(tick);
            });
        }

        private Outcome step(int tick) {
            DemoCompanion companion = scene.companion();
            if (deadBody == null) {
                if (tick < KILL_AT || companion.body() == null) {
                    return null;
                }
                // The AI's wait call is opened first and the body killed once it is open, so whether it is open does not
                // depend on how many ticks a thread's connection took.
                if (waiting == null) {
                    int waitPort = own.port();
                    waiting = LoopHttp.inTheBackground(() -> callTool(waitPort, "wait_for_event", Map.of(), busy));
                    waitAskedAt = System.nanoTime();
                }
                if (!own.loop().loop().hasOpenWait()) {
                    long limit = AiPlayCheck.WAIT_OPEN_LIMIT_SECONDS;
                    return System.nanoTime() - waitAskedAt > TimeUnit.SECONDS.toNanos(limit)
                            ? end(Outcome.fail("no wait call was open within " + limit + " seconds"))
                            : null;
                }
                companion.start(new LoopChecks.Chores("chores set aside"));
                companion.order(Stance.Order.FOLLOW);
                companion.start(new LoopChecks.Chores("chores in hand"));
                deadBody = companion.body();
                deadBody.setHealth(0.0);
                return null;
            }
            if (aiHold == null) {
                return askWhileDead(companion, tick);
            }
            if (ordersTypedAt < 0) {
                return aiHold.isDone() ? typeWhileDead(companion, tick) : null;
            }
            if (!returned) {
                if (companion.body() == deadBody || companion.body() == null || companion.body().isDead()) {
                    return tick - ordersTypedAt > 200 ? end(Outcome.fail("it did not come back; seen " + seen)) : null;
                }
                returned = true;
                heardBeforeReturn = scene.player.heard().size();
                seen.add("back by tick " + tick);
                return null;
            }
            boolean stoppedAfterReturn = scene.heardSince(heardBeforeReturn).stream()
                    .anyMatch(line -> line.startsWith("Ranger has stopped gathering wood"));
            if (!stoppedAfterReturn) {
                return tick - ordersTypedAt > 300 ? end(Outcome.fail("the gather did not run after the return; seen " + seen)) : null;
            }
            seen.add("the gather ran after the return and stopped with no tree in reach, by tick " + tick);
            seen.add("busy " + busy);
            return end(wrong.isEmpty() ? Outcome.pass(String.join("; ", seen))
                    : Outcome.fail("wrong: " + wrong + " / " + String.join("; ", seen)));
        }

        /**
         * On the first tick its body is dead, its return has begun. Once the AI's wait call is open, the owner asks, and the
         * AI's side answers the request with {@code hold}, applied on the main server thread on a tick to come.
         */
        private Outcome askWhileDead(DemoCompanion companion, int tick) {
            if (!deadBody.isDead()) {
                return end(Outcome.fail("the body was not dead after it was killed"));
            }
            expect(own.loop().loop().hasOpenWait(), "the AI's wait call was no longer open once the body was dead");
            expectEqual(List.of("chores in hand", "chores set aside"),
                    companion.workload().waiting().stream().map(job -> job.errand().name()).toList(),
                    "the jobs waiting after its first dead tick");
            expect(!companion.workload().hasErrand(), "after its first dead tick it still had an errand in hand");
            scene.type("ask", "hold", "on");
            int port = own.port();
            // Async: were the wait call already answered, a plain thenApply would send give_order from this, the main
            // server thread, which would then wait on itself for the order.
            aiHold = waiting.thenApplyAsync(answer -> {
                if (!(answer.get("event") instanceof Map<?, ?> event)) {
                    throw new IllegalStateException("the wait call answered " + answer + " to a request");
                }
                requestVersion = (Long) event.get("version");
                return callTool(port, "give_order", Map.of("event_id", event.get("event_id"), "word", "hold"), busy);
            });
            seen.add("dead at tick " + (KILL_AT + 1) + "; asked at tick " + tick);
            return null;
        }

        /** Once the AI's hold is answered, still dead: the outcome N4 gives, then the orders are typed. */
        private Outcome typeWhileDead(DemoCompanion companion, int tick) {
            Map<String, Object> answer = aiHold.join();
            // Contract N4 and section 3: a hold passes the checks while dead, and is done; nothing was in hand to set aside.
            expectEqual(Map.of("outcome", "done", "effects", List.of(), "said_to_owner", List.of(), "version", requestVersion + 1),
                    answer, "the AI's hold while dead");
            expect(companion.order() == Stance.Order.HOLD,
                    "the AI's hold while dead left the order " + companion.order());
            expect(companion.body() == deadBody && deadBody.isDead(), "the AI's hold was not answered while it was dead");
            seen.add("the AI's hold at tick " + tick + ": " + answer.get("outcome") + ", version " + answer.get("version"));
            int heard = scene.player.heard().size();
            // From the AI's HOLD to FOLLOW first, so the typed hold has an order to change.
            scene.type("follow");
            expect(companion.order() == Stance.Order.FOLLOW,
                    "a typed follow while dead left the order " + companion.order());
            scene.type("hold");
            expect(companion.order() == Stance.Order.HOLD,
                    "a typed hold while dead left the order " + companion.order());
            scene.type("follow");
            expect(companion.order() == Stance.Order.FOLLOW,
                    "a typed follow while dead left the order " + companion.order());
            scene.type("gather", "wood");
            expect(companion.workload().hasErrand(), "a typed gather while dead started no errand");
            List<String> lines = scene.heardSince(heard);
            expectEqual(List.of(WILL_GATHER_8_LOGS), lines, "while dead the owner heard");
            expect(companion.body() == deadBody && deadBody.isDead(), "the orders were not all typed while it was dead");
            seen.add("follow, hold, follow and gather wood typed at tick " + tick + ", heard " + lines);
            ordersTypedAt = tick;
            return null;
        }

        private void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        private void expectEqual(Object expected, Object found, String what) {
            expect(expected.equals(found), what + ": " + found + ", not " + expected);
        }

        /** The outcome, returned to the harness, which ends the loop and the demo with it ({@link #ending}). */
        private Outcome end(Outcome outcome) {
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; wrong " + wrong + "; seen " + seen);
        }
    }

    // ---- criterion 1 ----

    private static final class AskReachesTheWaitingAi extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_ask_reaches_the_waiting_ai";
        }

        @Override
        public String claim() {
            return "A typed /companion ask reaches the waiting AI as a request event with the owner's words trimmed, as an owner's "
                    + "text, the version and a snapshot of the companion; the owner is told nothing; words over 256 characters "
                    + "come cut at 256 and marked cut; /companion ask with no words gets the usage line \"/companion ask <words>\" "
                    + "and nothing reaches the AI";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        @SuppressWarnings("unchecked")
        void play() throws Exception {
            CompletableFuture<Map<String, Object>> waiting = callInTheBackground("wait_for_event");
            untilAWaitIsOpen();
            int heard = heardCount(owner);
            onMain(() -> owner.type("ask"));
            // Contract N9: no words, the usage line in the form the other commands use, and no event.
            expectEqual(List.of("/companion ask <words>"), heardSince(owner, heard), "lines for /companion ask with no words");
            expectEqual(0, onMain(() -> own.loop().loop().queued(owner.key()).size()), "events queued for no words");
            expect(!waiting.isDone(), "the open wait call was answered after /companion ask with no words");
            heard = heardCount(owner);
            onMain(() -> owner.type("ask", "", "stay", "here", "while", "I", "look", "around", ""));
            // Clock time: what is waited for is the endpoint's HTTP answer to the open wait call, not a game tick.
            Map<String, Object> answered = waiting.get(10, TimeUnit.SECONDS);
            if (!(answered.get("event") instanceof Map<?, ?> found)) {
                throw new IllegalStateException("the wait call answered " + answered + " to a request");
            }
            Map<String, Object> event = (Map<String, Object>) found;
            seen.add("no words: the usage line, nothing queued, the wait call still open");
            expectEqual("request", event.get("kind"), "kind");
            expectEqual(Map.of("text", "stay here while I look around", "from", "owner", "cut", false), event.get("words"), "words");
            expectEqual(0L, event.get("version"), "version");
            expect(event.get("event_id") instanceof String && event.get("made_at") instanceof String,
                    "event_id " + event.get("event_id") + ", made_at " + event.get("made_at"));
            Map<String, Object> snapshot = (Map<String, Object>) event.get("snapshot");
            Map<String, Object> companion = snapshot == null ? Map.of() : (Map<String, Object>) snapshot.get("companion");
            expect(companion != null && "Ranger".equals(companion.get("name")) && "alive".equals(companion.get("state"))
                    && snapshot.get("owner") instanceof Map, "snapshot " + snapshot);
            expectEqual(List.of(), heardSince(owner, heard), "lines the owner was told for a request taken");
            seen.add("event " + event.get("event_id") + " kind " + event.get("kind") + " words " + event.get("words"));
            Map<String, Object> long300 = askedWhileWaiting(owner, "w".repeat(300));
            expectEqual(Map.of("text", "w".repeat(256), "from", "owner", "cut", true), long300.get("words"), "300 characters");
            seen.add("300 characters came as 256, cut " + ((Map<String, Object>) long300.get("words")).get("cut"));
        }
    }

    // ---- criterion 10, open point a2 ----

    private static final class AskWithNoAiAttached extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_ask_with_no_ai_attached";
        }

        @Override
        public String claim() {
            return "With no AI ever attached, /companion ask tells the owner \"No AI is attached to Ranger.\" and keeps nothing, so "
                    + "the first wait call gets nothing yet; once a wait call has come, the next request reaches the AI";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            expect(!own.loop().loop().isAttached(), "attached before any wait call");
            int heard = heardCount(owner);
            onMain(() -> owner.type("ask", "come", "here"));
            expectEqual(List.of(A2_LINE), heardSince(owner, heard), "lines for a request with no AI attached");
            expectEqual(0, onMain(() -> own.loop().loop().queued(owner.key()).size()), "events queued");
            Map<String, Object> first = call("wait_for_event", Map.of());
            expectEqual(Map.of("nothing_yet", true, "companion", "here"), first, "the first wait call");
            seen.add("told " + A2_LINE + "; the first wait answered " + first);
            Map<String, Object> event = askedWhileWaiting(owner, "come", "here");
            expectEqual("request", event.get("kind"), "kind once attached");
            seen.add("attached by that wait; the next request came as event " + event.get("event_id"));
        }
    }

    // ---- S0.2.1, criterion 10: the loop off ----

    /** The settings file turns the loop off; the check starts it through {@link AiLoop#start}, as the plugin does. */
    private static final class AskWithTheLoopOff extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_off_ask_says_no_ai_attached";
        }

        @Override
        public String claim() {
            return "With ai-loop.enabled false, /companion ask tells the owner \"No AI is attached to Ranger.\", no loop exists "
                    + "to queue it, and the plugin's own loop holds nothing for that player";
        }

        @Override
        String settings() {
            return "  enabled: false\n";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            expect(own.started.running().isEmpty(), "a loop was started with enabled false");
            int heard = heardCount(owner);
            onMain(() -> owner.type("ask", "come", "here"));
            expectEqual(List.of(A2_LINE), heardSince(owner, heard), "lines for a request with the loop off");
            AiLoop plugins = LoopChecks.pluginsLoop();
            expect(plugins != null, "the plugin's own loop did not start");
            if (plugins != null) {
                expectEqual(0, onMain(() -> plugins.loop().queued(owner.key()).size()), "events queued in the plugin's loop");
            }
            seen.add("no loop started; the owner heard " + heardSince(owner, heard));
        }
    }

    // ---- criteria 2 and 9 ----

    /**
     * The same scene twice: one companion given orders typed by its owner, one given the same orders by the AI's
     * {@code give_order}. Each starts with a stand-in errand in hand and one set aside, put there directly. Neither
     * companion is ticked meanwhile, so nothing but the orders changes either.
     */
    private static final class AiOrderSameAsTyped extends AiPlayCheck {
        private TypedScene typed;
        private TypedScene byAi;

        @Override
        public String id() {
            return "loop_ai_order_same_as_typed";
        }

        @Override
        public String claim() {
            return "gather crops 4, hold, resume and follow given by the AI's give_order end, after each, in the same order, the "
                    + "same errand in hand, the same backlog and the same lines to the owner as the same orders typed, the answer's "
                    + "said_to_owner being those lines, each told on the main server thread";
        }

        @Override
        void setUp(Arena arena) {
            DemoMode typedDemo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                    CheckRecordFolders.fresh(), CheckDemoRecord.DEFAULT);
            ending.onEnd(typedDemo::removeAll);
            typed = TypedScene.joined(arena, typedDemo, StandInPlayer.NAME, 0);
            byAi = TypedScene.joined(arena, own.demo, SECOND_NAME, 4);
            for (TypedScene scene : List.of(typed, byAi)) {
                DemoCompanion companion = scene.companion();
                companion.start(new LoopChecks.Chores("chores set aside"));
                companion.order(Stance.Order.FOLLOW);
                companion.start(new LoopChecks.Chores("chores in hand"));
            }
        }

        @Override
        void play() throws Exception {
            List<String> gatherLines =
                    same("gather", List.of("gather", "crops", "4"), "started", List.of("job_set_aside"), "kind", "crops", "count", 4L);
            expectEqual(WILL_HARVEST_4_PLANTS, gatherLines.isEmpty() ? "no line" : gatherLines.getLast(), "gather crops 4 last line");
            same("hold", List.of("hold"), "done", List.of("job_set_aside"));
            same("resume", List.of("resume"), "resumed", List.of());
            same("follow", List.of("follow"), "done", List.of("job_set_aside"));
            expectEqual(List.of(), onMain(() -> List.copyOf(byAi.player.heardOffTheMainThread())), "lines told off the main thread");
        }

        /** Returns the lines the typed order told its owner. */
        private List<String> same(String word, List<String> typedWords, String outcome, List<String> effects,
                                  Object... arguments) throws Exception {
            int typedFrom = heardCount(typed);
            onMain(() -> typed.type(typedWords.toArray(String[]::new)));
            List<String> typedLines = heardSince(typed, typedFrom);
            Map<String, Object> event = askedWhileWaiting(byAi, "do", "it");
            int aiFrom = heardCount(byAi);
            Map<String, Object> answer = order((String) event.get("event_id"), word, arguments);
            List<String> aiLines = heardSince(byAi, aiFrom);
            expectEqual(outcome, answer.get("outcome"), word + " outcome");
            expectEqual(effects, answer.get("effects"), word + " effects");
            expectEqual(aiLines, answer.get("said_to_owner"), word + " said_to_owner against the lines heard");
            expectEqual(typedLines, aiLines, word + " lines, the AI's against the typed");
            expectEqual(onMain(() -> state(typed)), onMain(() -> state(byAi)), word + " state, the AI's against the typed");
            seen.add(word + ": " + answer.get("outcome") + " " + answer.get("effects") + ", " + aiLines.size() + " lines, state "
                    + onMain(() -> state(byAi)));
            return typedLines;
        }

        private static String state(TypedScene scene) {
            DemoCompanion companion = scene.companion();
            return companion.order() + ", in hand " + companion.workload().inHand().map(Errand::name).orElse("nothing")
                    + ", waiting " + companion.workload().waiting().stream().map(job -> job.errand().name()).toList();
        }
    }

    // ---- criterion 7, open point c2, and every effect ----

    /** An errand put in hand directly, in the middle of a unit it must finish: as a tree cut into is. */
    private record HalfDone(Location place) implements Errand {
        @Override
        public String name() {
            return "fell the test tree";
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
        public Optional<PartDone> partDone() {
            return Optional.of(new PartDone("the test tree", "is part cut", place));
        }

        @Override
        public boolean tick(Worker worker) {
            return true;
        }
    }

    /**
     * Each outcome and effect of the contract's section 3 that the scene can reach, from the AI's {@code give_order}, with
     * the lines the owner hears. The errands in hand and on the backlog are stand-ins put there directly; for the jobs out
     * of range the owner is moved, and once the body, directly.
     */
    private static final class AiOrderOutcomesNamed extends AiPlayCheck {
        /** The outcomes of an order taken on, which raise the version (contract, section 6; Proposed). */
        private static final Set<String> RAISING_OUTCOMES =
                Set.of("done", "started", "starts_after_unit", "resumed", "busy", "waiting_out_of_range");
        private TypedScene owner;
        private Arena arena;

        @Override
        public String id() {
            return "loop_ai_order_outcomes_named";
        }

        @Override
        public String claim() {
            return "give_order answers nothing_waiting, busy, refused_backlog_full, done with job_stopped, starts_after_unit, "
                    + "waiting_errand_set_aside, done with job_set_aside and waiting_errand_dropped, waiting_out_of_range, and "
                    + "resumed with told_out_of_range, each with the typed command's lines in said_to_owner, and the version "
                    + "one higher for each but nothing_waiting and refused_backlog_full";
        }

        @Override
        void setUp(Arena where) {
            arena = where;
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            DemoCompanion companion = onMain(() -> owner.companion());
            step("resume", "nothing_waiting", List.of(), List.of(NOTHING_WAITS));
            onMain(() -> {
                companion.start(new LoopChecks.Chores("chores x"));
                companion.order(Stance.Order.FOLLOW);
                companion.start(new LoopChecks.Chores("chores y"));
            });
            step("resume", "busy", List.of(), List.of("Ranger is busy chores y. They go back to their waiting jobs when that is done."));
            onMain(() -> {
                for (int i = 0; i < 7; i++) {
                    companion.start(new LoopChecks.Chores("chores " + i));
                }
            });
            expectEqual(8, onMain(companion.workload()::waitingJobs), "waiting jobs before the full-backlog steps");
            step("gather", "refused_backlog_full", List.of(), List.of(BACKLOG_FULL), "kind", "wood");
            step("follow", "done", List.of("job_stopped"), null);
            onMain(() -> {
                companion.workload().drop();
                companion.start(new HalfDone(arena.at(0, 0, 0.0F)));
            });
            step("gather", "starts_after_unit", List.of(), List.of(
                    "Ranger will finish the test tree first, then gather wood.",
                    WILL_GATHER_8_LOGS),
                    "kind", "wood");
            step("gather", "starts_after_unit", List.of("waiting_errand_set_aside"), null, "kind", "crops", "count", 2L);
            onMain(() -> {
                for (int i = 0; i < 6; i++) {
                    companion.start(new LoopChecks.Chores("more chores " + i));
                }
            });
            expectEqual(7, onMain(companion.workload()::waitingJobs),
                    "waiting jobs, with one errand waiting for the unit");
            step("hold", "done", List.of("job_set_aside", "waiting_errand_dropped"), null);
            outOfRange(companion);
        }

        /** One job set aside where the body stands, then the owner walks 20 blocks off, and the body is put beside them. */
        private void outOfRange(DemoCompanion companion) throws Exception {
            onMain(() -> {
                companion.workload().drop();
                companion.order(Stance.Order.FOLLOW);
                companion.start(new LoopChecks.Chores("far chores"));
                companion.order(Stance.Order.FOLLOW);
                owner.player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX + 20, 0, Arena.FACING_PLUS_X));
            });
            step("resume", "waiting_out_of_range", List.of(), null);
            onMain(() -> {
                companion.body().teleport(arena.at(ScriptedCompanionCheck.OWNER_DX + 19, 0, Arena.FACING_PLUS_X));
                companion.start(new LoopChecks.Chores("near chores"));
                companion.order(Stance.Order.FOLLOW);
            });
            step("resume", "resumed", List.of("told_out_of_range"), null);
        }

        /** One request and one order; {@code lines}, when given, are the lines the owner must hear, in order. */
        private void step(String word, String outcome, List<String> effects, List<String> lines, Object... arguments)
                throws Exception {
            Map<String, Object> event = askedWhileWaiting(owner, "please");
            int from = heardCount(owner);
            Map<String, Object> answer = order((String) event.get("event_id"), word, arguments);
            List<String> heard = heardSince(owner, from);
            expectEqual(outcome, answer.get("outcome"), word + " outcome");
            long raisedBy = RAISING_OUTCOMES.contains(outcome) ? 1L : 0L;
            expectEqual((Long) event.get("version") + raisedBy, answer.get("version"), word + " " + outcome + " version");
            expectEqual(effects, answer.get("effects"), word + " effects");
            expectEqual(heard, answer.get("said_to_owner"), word + " said_to_owner against the lines heard");
            expect(!heard.isEmpty(), word + " " + outcome + " told the owner nothing");
            if (lines != null) {
                expectEqual(lines, heard, word + " lines");
            }
            seen.add(word + ": " + answer.get("outcome") + " " + answer.get("effects") + " with " + heard.size() + " lines");
        }
    }

    // ---- criterion 4, open point c; contract N8 ----

    private static final class AiOrderRefusalsTellNothing extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_ai_order_refusals_tell_nothing";
        }

        @Override
        public String claim() {
            return "give_order with a word outside the list, a bad argument or a second order for an event is refused in the "
                    + "answer, the order and the errand unchanged and the owner told nothing; the same bad argument typed gets "
                    + "the usage line";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            refused("come", "refused_unknown_word");
            refused("craft", "refused_unknown_word");
            refused("gather", "refused_bad_argument", "kind", "wood", "count", 0L);
            refused("gather", "refused_bad_argument", "kind", "stone");
            refused("follow", "refused_bad_argument", "kind", "wood");
            Map<String, Object> event = askedWhileWaiting(owner, "hold", "on");
            String id = (String) event.get("event_id");
            order(id, "hold");
            int from = heardCount(owner);
            Map<String, Object> second = order(id, "follow");
            expectEqual(answer("refused_second_order", List.of(), List.of(), 1L), second, "a second order");
            expectEqual(List.of(), heardSince(owner, from), "lines for a second order");
            expectEqual(Stance.Order.HOLD, onMain(() -> owner.companion().order()), "order after a second order");
            from = heardCount(owner);
            onMain(() -> owner.type("gather", "wood", "0"));
            expectEqual(List.of(GATHER_USAGE_LINE), heardSince(owner, from), "lines for the same bad argument typed");
            seen.add("typed gather wood 0 got the usage line");
        }

        private void refused(String word, String outcome, Object... arguments) throws Exception {
            Map<String, Object> event = askedWhileWaiting(owner, "something");
            long version = (Long) event.get("version");
            int from = heardCount(owner);
            Map<String, Object> answer = order((String) event.get("event_id"), word, arguments);
            expectEqual(answer(outcome, List.of(), List.of(), version), answer, word + " " + List.of(arguments));
            expectEqual(List.of(), heardSince(owner, from), "lines for " + word);
            expectEqual(Stance.Order.FOLLOW, onMain(() -> owner.companion().order()), "order after " + word);
            expect(!onMain(() -> owner.companion().workload().hasErrand()), "an errand in hand after " + word);
            seen.add(word + " " + List.of(arguments) + ": " + answer.get("outcome"));
        }
    }

    /**
     * Contract N8 for a companion not arrived: their owner stands 30 blocks up over a pit of lava beyond the arena's
     * edge, conjured by command and cleared at the end, with no ground beside them, under them or within 16 blocks (as
     * the arrival checks have it), so the companion waits for ground when the owner joins (the Epic 0 design, decision
     * 38). The game raises no request for them (N9), so the events are put on the queue through the core, directly.
     */
    private static final class AiOrderToACompanionNotArrived extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_ai_order_to_a_companion_not_arrived";
        }

        @Override
        public String claim() {
            return "To a companion that has not arrived, /companion ask gets the waiting line and raises nothing; give_order "
                    + "follow and NO_CHANGE for a request are refused_not_arrived and tell the owner nothing";
        }

        @Override
        void setUp(Arena arena) {
            List<Block> pit = ArrivalChecks.WaitsForGround.lavaPit(arena);
            ending.onEnd(() -> pit.forEach(block -> block.setType(Material.AIR)));
            Location inTheAir = ArrivalChecks.WaitsForGround.highOverThePit(arena);
            StandInPlayer player = new StandInPlayer(inTheAir, StandInPlayer.NAME);
            player.sleptIn(inTheAir, inTheAir);
            own.demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            owner = new TypedScene(own.demo, player);
        }

        @Override
        void play() throws Exception {
            expect(onMain(() -> owner.companion().presence() == Presence.NOT_ARRIVED),
                    "the companion arrived, so this proves nothing");
            call("wait_for_event", Map.of());
            int from = heardCount(owner);
            onMain(() -> owner.type("ask", "come", "here"));
            expectEqual(List.of("Ranger is waiting: there is no ground under you they can stand on."), heardSince(owner, from),
                    "lines for a request before arrival");
            expectEqual(0, onMain(() -> own.loop().loop().queued(owner.key()).size()), "events queued before arrival");
            for (String word : List.of("follow", "NO_CHANGE")) {
                onMain(() -> own.loop().loop().raise(owner.key(), new EventDetail.Request(PersonText.byOwner("come here"))));
                Map<String, Object> event = nextEvent();
                from = heardCount(owner);
                Map<String, Object> answer = order((String) event.get("event_id"), word);
                expectEqual(answer("refused_not_arrived", List.of(), List.of(), 0L), answer, word);
                expectEqual(List.of(), heardSince(owner, from), "lines for " + word);
                seen.add(word + ": " + answer.get("outcome"));
            }
            expectEqual(Stance.Order.FOLLOW, onMain(() -> owner.companion().order()), "order");
        }
    }

    // ---- criterion 8 ----

    /**
     * The companion is ticked by the check here, as the demo ticks it. Its owner walks 8 blocks off once the order is
     * typed: a companion that follows would walk after them.
     *
     * <p>The wait call must still be open 20 ticks after the order, but its timer runs by the clock, not by ticks. So this
     * check's loop has the longest wait timer the setting takes, 45 seconds: 20 ticks are 1 second at the game's 20 ticks a
     * second, and run past 45 seconds only on a server more than 45 times slower than that. The owner then leaves, which
     * ends the companion and answers the open wait call {@code session_ended} at once, so the check does not wait out the
     * timer.
     */
    private static final class TypedHoldWhileTheAiWaits extends AiPlayCheck {
        /** The game's normal rate, vanilla {@code SharedConstants.TICKS_PER_SECOND}. */
        private static final int GAME_TICKS_PER_SECOND = 20;
        private static final long OBSERVED_AFTER_TICKS = 20;
        private TypedScene owner;
        private Arena arena;
        private volatile Location stoodAtTheOrder;

        @Override
        public String id() {
            return "loop_typed_hold_while_the_ai_waits";
        }

        @Override
        public String claim() {
            return "With a wait call open, a typed hold is the companion's order in the same tick, with no tool call; it stays "
                    + "put for the next 20 ticks while its owner walks 8 blocks off, and the wait call is not answered meanwhile";
        }

        /** The longest wait timer {@code ai-loop.wait-seconds} takes (loop contract, section 8). */
        @Override
        String settings() {
            return "  wait-seconds: 45\n";
        }

        @Override
        void setUp(Arena where) {
            arena = where;
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void everyTick(int tick) {
            own.demo.tick();
        }

        @Override
        void play() throws Exception {
            CompletableFuture<Map<String, Object>> waiting = callInTheBackground("wait_for_event");
            untilAWaitIsOpen();
            CompletableFuture<TwentyTicksOn> twentyTicksOn = new CompletableFuture<>();
            onMain(() -> {
                owner.type("hold");
                expectEqual(Stance.Order.HOLD, owner.companion().order(), "order in the tick hold was typed");
                stoodAtTheOrder = owner.companion().body().getLocation();
                owner.player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX - 8, 0, Arena.FACING_PLUS_X));
                // Scheduled in the tick hold was typed, so the server's scheduler runs it on that tick + 20 at any tick
                // rate: game time is counted in ticks, never by the clock.
                Bukkit.getScheduler().runTaskLater(JavaPlugin.getPlugin(SpikePlugin.class),
                        () -> observe(waiting, twentyTicksOn), OBSERVED_AFTER_TICKS);
            });
            // Clock time for a tick-scheduled observation, so the limit only guards against a server that stopped: the
            // check's whole allowance of 1200 ticks at the game's normal rate, 60 seconds, to see 20 ticks pass. It runs
            // out only below a third of a tick a second.
            TwentyTicksOn then = twentyTicksOn.get(timeoutTicks() / GAME_TICKS_PER_SECOND, TimeUnit.SECONDS);
            expect(then.moved() < 0.5, "it moved " + then.moved() + " blocks in 20 ticks on hold");
            expect(!then.answered(), "the wait call was answered: " + then.answer());
            expect(then.waitOpen(), "no wait call open 20 ticks after the order");
            seen.add("hold in the tick it was typed; moved " + String.format(Locale.ROOT, "%.2f", then.moved())
                    + " blocks in 20 ticks; the wait call still open");
            onMain(owner::quit);
            // Clock time: what is waited for is the endpoint's HTTP answer to the open wait call, not a game tick.
            expectEqual(Map.of("session_ended", true), waiting.get(10, TimeUnit.SECONDS), "the wait call once the owner left");
        }

        /** Run by the server's scheduler on the main thread, on the tick it was scheduled for. */
        private void observe(CompletableFuture<Map<String, Object>> waiting, CompletableFuture<TwentyTicksOn> into) {
            try {
                boolean answered = waiting.isDone();
                into.complete(new TwentyTicksOn(owner.companion().body().getLocation().distance(stoodAtTheOrder), answered,
                        answered ? waiting.join() : "", own.loop().loop().hasOpenWait()));
            } catch (RuntimeException | Error failed) {
                into.completeExceptionally(failed);
            }
        }

        /** What was seen 20 ticks after the order: how far the body moved, the wait call's state, the loop's. */
        private record TwentyTicksOn(double moved, boolean answered, Object answer, boolean waitOpen) {
        }
    }

    // ---- criteria 11 and 14: no owner named, two players online ----

    /**
     * The scene runs on the loop {@link AiPlayCheck} starts for it. {@link TwoPlayersAndNoOwnerSettingAfterServerBusy}
     * stages the same scene on a loop it builds by hand, so the scene reaches its loop, the loop's port and the demo
     * through {@link #loop}, {@link #port} and {@link #demo}.
     */
    private static class TwoPlayersAndNoOwnerSetting extends AiPlayCheck {
        private TypedScene first;
        private TypedScene second;

        @Override
        public String id() {
            return "loop_two_players_no_owner_setting";
        }

        @Override
        public String claim() {
            return "With the owner setting empty and two players online, each with a companion, give_order, get_status and "
                    + "wait_for_event are refused as more_than_one_companion, neither companion's order changes, and each "
                    + "player's /companion ask gets \"No AI is attached to Ranger.\" and is not kept";
        }

        /** Where the scene's calls go. */
        int port() {
            return own.port();
        }

        /** The loop whose queues the scene reads. */
        Loop loop() {
            return own.loop().loop();
        }

        /** The demo the scene's players join. */
        DemoMode demo() {
            return own.demo;
        }

        @Override
        void setUp(Arena arena) {
            first = TypedScene.joined(arena, demo(), StandInPlayer.NAME, 0);
            second = TypedScene.joined(arena, demo(), SECOND_NAME, 4);
        }

        @Override
        void play() throws Exception {
            Map<String, Object> refused = answer("refused_more_than_one_companion", List.of(), List.of(), 0L);
            refused.remove("version");
            expectEqual(refused, callTool(port(), "give_order", Map.of("event_id", "1-1", "word", "hold"), busy),
                    "give_order");
            expectEqual(Map.of("refused", "more_than_one_companion"), callTool(port(), "get_status", Map.of(), busy),
                    "get_status");
            expectEqual(Map.of("refused", "more_than_one_companion"), callTool(port(), "wait_for_event", Map.of(), busy),
                    "wait_for_event");
            for (TypedScene player : List.of(first, second)) {
                int from = heardCount(player);
                onMain(() -> player.type("ask", "come", "here"));
                expectEqual(List.of(A2_LINE), heardSince(player, from), player.player.asPlayer().getName() + "'s request");
                expectEqual(0, onMain(() -> loop().queued(player.key()).size()), "events queued");
                expectEqual(Stance.Order.FOLLOW, onMain(() -> player.companion().order()), "order");
            }
            seen.add("all three tools refused as more_than_one_companion; both requests got the a2 line");
        }
    }

    /**
     * The scene of {@code loop_two_players_no_owner_setting}, with the main server thread's first hand-off refused, as
     * the loop meets a server too busy to take its work up within the hand-off's limit: {@code give_order} is answered
     * {@code server_busy} and nothing is applied (loop contract, section 6). The plain scene's first {@code give_order}
     * once met that answer in the long tick all checks start in (HAL-CHK-12), and any long tick can give it; here it
     * meets it every time, with no clock.
     *
     * <p>How the set-up came to be: the check builds its loop by hand ({@link StagedLoop}), on the Paper side of the
     * loop's interface with {@link FirstHandOffsRefused} put between them; the players and companions are made as in the
     * scene. The loop {@link AiPlayCheck} starts for every scene is left idle: no call goes to it.
     */
    private static final class TwoPlayersAndNoOwnerSettingAfterServerBusy extends TwoPlayersAndNoOwnerSetting {
        /** Hand-offs refused before the first one let through: the first {@code give_order} is busy, the next is not. */
        private static final int REFUSED = 1;
        private StagedLoop staged;

        @Override
        public String id() {
            return "loop_two_players_no_owner_setting_after_server_busy";
        }

        @Override
        public String claim() {
            return super.claim() + ", when the main server thread refuses the first hand-off, so that the first give_order "
                    + "is answered server_busy";
        }

        @Override
        int port() {
            return staged.port();
        }

        @Override
        Loop loop() {
            return staged.loop();
        }

        @Override
        DemoMode demo() {
            return staged.demo();
        }

        @Override
        void setUp(Arena arena) {
            staged = StagedLoop.open(REFUSED, ending);
            super.setUp(arena);
        }

        /**
         * The scene, then that its calls met exactly one busy answer: so the staging took place. The 1 is written out, not
         * read from {@link #REFUSED}, so a staging that refuses nothing fails here whatever the constant says.
         */
        @Override
        void play() throws Exception {
            super.play();
            expectEqual(1, busy.get(), "server_busy answers met");
        }
    }

    /**
     * A loop built by hand as the plugin's start builds its own ({@code AiLoop.open}): the settings text the check's own
     * loops have, read the same way, on a free loopback port; the Paper side of the loop's interface; the loop with its
     * hand-off limit as in play ({@link Loop#of}); the tools and the listener; a demo told of it. Between the loop and
     * the Paper side is {@link FirstHandOffsRefused}. Unlike the plugin's, it has no once-a-second clock task: the
     * scene asks nothing of it. Everything is ended with the check.
     */
    private record StagedLoop(int port, Loop loop, DemoMode demo) {
        static StagedLoop open(int refused, LoopChecks.CheckEnd ending) {
            SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
            int port = LoopChecks.freeLoopbackPort();
            YamlConfiguration file = new YamlConfiguration();
            try {
                file.loadFromString("ai-loop:\n  port: " + port + "\n  wait-seconds: 5\n");
            } catch (InvalidConfigurationException unreadable) {
                throw new IllegalStateException("the check's settings text did not load", unreadable);
            }
            LoopSettings settings = LoopSettingsFile.read(file, plugin.getLogger());
            Path recordFolder = CheckRecordFolders.fresh();
            GsonJson json = new GsonJson();
            // The decision log's file is opened only by a line written, and a late line is still written after close.
            DecisionLogFile logFile = DecisionLogFile.in(CheckRecordFolders.fresh(), json, plugin.getLogger()::warning);
            PaperLoopGame game = new PaperLoopGame(plugin, settings, logFile, java.time.InstantSource.system());
            Loop loop = Loop.of(new FirstHandOffsRefused(game, refused), settings);
            game.tell(loop);
            // Ended in the order the plugin ends its own: the companions, then the listener, then the log.
            DemoMode demo = new DemoMode(plugin, plugin.heldBodies(), plugin.bedMarks(), game, recordFolder,
                    CheckDemoRecord.DEFAULT);
            ending.onEnd(demo::removeAll);
            try {
                List<Tool> tools = Tool.of(loop);
                List<Map<String, Object>> entries = ToolEntries.served(ToolListResource.read(plugin), tools);
                McpProtocol protocol = new McpProtocol(tools, entries, plugin.getPluginMeta().getVersion(), json,
                        plugin.getLogger()::warning, loop::clientConnected);
                LoopListener listener = LoopListener.open(new McpEndpoint(settings.port(), protocol));
                ending.onEnd(listener::close);
            } catch (IOException cannotOpen) {
                throw new UncheckedIOException("the staged loop's listener did not open", cannotOpen);
            } finally {
                ending.onEnd(logFile::close);
            }
            return new StagedLoop(settings.port(), loop, demo);
        }
    }

    /**
     * Decorator (GoF) over the Paper side of the loop's interface: its first {@code refused} hand-offs to the main server
     * thread are refused, as Paper's scheduler refuses work it will not take, and the loop answers {@code server_busy}
     * for each with nothing applied; every hand-off after them, and everything else, goes to the Paper side as it is.
     * Counted, not timed: no clock decides which hand-off is refused.
     */
    private static final class FirstHandOffsRefused implements LoopGame {
        private final LoopGame game;
        private final AtomicInteger stillToRefuse;

        FirstHandOffsRefused(LoopGame game, int refused) {
            this.game = game;
            this.stillToRefuse = new AtomicInteger(refused);
        }

        @Override
        public <T> Future<T> onMainThread(Callable<T> work) {
            if (stillToRefuse.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
                throw new RejectedExecutionException("refused by the check, to stage a server too busy for the hand-off");
            }
            return game.onMainThread(work);
        }

        @Override
        public List<String> candidates() {
            return game.candidates();
        }

        @Override
        public Optional<Snapshot> snapshot(String companionKey) {
            return game.snapshot(companionKey);
        }

        @Override
        public OrderResult applyOrder(String companionKey, OrderWord word, Map<String, Object> arguments) {
            return game.applyOrder(companionKey, word, arguments);
        }

        @Override
        public String tellOwner(String companionKey, OwnerLine line) {
            return game.tellOwner(companionKey, line);
        }

        @Override
        public boolean leave(String companionKey) {
            return game.leave(companionKey);
        }

        @Override
        public void askOwner(String companionKey, Escalation.Asked.TheOwner asked) {
            game.askOwner(companionKey, asked);
        }

        @Override
        public boolean isMainServerThread() {
            return game.isMainServerThread();
        }

        @Override
        public Instant now() {
            return game.now();
        }

        @Override
        public void log(LogLine line) {
            game.log(line);
        }
    }

    // ---- criteria 12 and 14: the owner setting names one ----

    private static final class OwnerSettingNamesOne extends AiPlayCheck {
        private TypedScene named;
        private TypedScene other;

        @Override
        public String id() {
            return "loop_owner_setting_names_one";
        }

        @Override
        public String claim() {
            return "With the owner setting naming one of two players online, every call acts on that player's companion only "
                    + "and the other's /companion ask gets \"No AI is attached to Ranger.\"; with the named player offline, the "
                    + "calls answer as with no companion";
        }

        @Override
        String settings() {
            return "  owner: Stand-In-Two\n";
        }

        @Override
        void setUp(Arena arena) {
            other = TypedScene.joined(arena, own.demo, StandInPlayer.NAME, 0);
            named = TypedScene.joined(arena, own.demo, SECOND_NAME, 4);
        }

        @Override
        void play() throws Exception {
            Map<String, Object> event = askedWhileWaiting(named, "hold", "there");
            Map<String, Object> held = order((String) event.get("event_id"), "hold");
            expectEqual("done", held.get("outcome"), "the named player's order");
            expectEqual(Stance.Order.HOLD, onMain(() -> named.companion().order()), "the named player's companion");
            expectEqual(Stance.Order.FOLLOW, onMain(() -> other.companion().order()), "the other player's companion");
            // The named player's companion is on hold, the other's on follow: the snapshot says whose it is.
            Map<String, Object> status = call("get_status", Map.of());
            expect(status.get("snapshot") instanceof Map<?, ?> snapshot && snapshot.get("companion") instanceof Map<?, ?> companion
                    && "hold".equals(companion.get("order")), "get_status gave no snapshot of the named player's companion,"
                    + " on hold: " + status);
            int from = heardCount(other);
            onMain(() -> other.type("ask", "come", "here"));
            expectEqual(List.of(A2_LINE), heardSince(other, from), "the other player's request");
            expectEqual(0, onMain(() -> own.loop().loop().queued(other.key()).size()), "events queued for the other");
            onMain(named::quit);
            Map<String, Object> none = answer("refused_no_companion", List.of(), List.of(), 0L);
            none.remove("version");
            expectEqual(none, order((String) event.get("event_id"), "follow"), "give_order with the named player gone");
            expectEqual(Map.of("refused", "no_companion"), call("get_status", Map.of()), "get_status with the named player gone");
            expectEqual(Map.of("nothing_yet", true, "companion", "none"), call("wait_for_event", Map.of()),
                    "wait_for_event with the named player gone");
            expectEqual(Stance.Order.FOLLOW, onMain(() -> other.companion().order()),
                    "the other player's companion at the end");
            seen.add("the named player's hold applied, the other's request got the a2 line; with the named player gone, no companion");
        }
    }

    // ---- criterion 13, open point n ----

    private static final class NoChangeAnswers extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_no_change_answers";
        }

        @Override
        public String claim() {
            return "NO_CHANGE to a request tells the owner one line, \"Ranger heard you and carries on as before.\", which the "
                    + "answer carries in said_to_owner, and changes no order and no version; a second NO_CHANGE for it, and a "
                    + "NO_CHANGE to an event that is not a request, tell nothing";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            onMain(() -> owner.type("hold"));
            Map<String, Object> event = askedWhileWaiting(owner, "just", "watch");
            String id = (String) event.get("event_id");
            long version = (Long) event.get("version");
            int from = heardCount(owner);
            expectEqual(answer("no_change", List.of(), List.of(N_LINE), version), order(id, "NO_CHANGE"), "NO_CHANGE");
            expectEqual(List.of(N_LINE), heardSince(owner, from), "lines for NO_CHANGE to a request");
            expectEqual(Stance.Order.HOLD, onMain(() -> owner.companion().order()), "order after NO_CHANGE");
            from = heardCount(owner);
            expectEqual(answer("refused_second_order", List.of(), List.of(), version), order(id, "NO_CHANGE"), "a second NO_CHANGE");
            onMain(() -> own.loop().loop().raise(owner.key(),
                    new EventDetail.NoRowMatches("check_made")));
            Map<String, Object> notARequest = nextEvent();
            expectEqual(answer("no_change", List.of(), List.of(), version),
                    order((String) notARequest.get("event_id"), "no_change"), "NO_CHANGE to " + notARequest.get("kind"));
            expectEqual(List.of(), heardSince(owner, from), "lines after the second NO_CHANGE and the one to " + notARequest.get("kind"));
            seen.add("one line for the request's NO_CHANGE; none for the second, none for " + notARequest.get("kind")
                    + " (put on the queue through the core, directly)");
        }
    }

    // ---- contract N11, and criterion 5 on a server ----

    private static final class TypedOrderDropsRequestAndStalesAiOrder extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_typed_order_drops_request_and_stales_ai_order";
        }

        @Override
        public String claim() {
            return "A typed hold drops a request still queued, so the next wait call gets nothing yet; an AI order for a request "
                    + "delivered before a typed follow is refused_stale with the new version, and the order stays follow";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            onMain(() -> owner.type("ask", "fetch", "wood"));
            expectEqual(1, onMain(() -> own.loop().loop().queued(owner.key()).size()), "requests queued before the typed hold");
            onMain(() -> owner.type("hold"));
            expectEqual(0, onMain(() -> own.loop().loop().queued(owner.key()).size()), "requests queued after the typed hold");
            expectEqual(Map.of("nothing_yet", true, "companion", "here"), call("wait_for_event", Map.of()), "the next wait");
            Map<String, Object> event = askedWhileWaiting(owner, "hold", "here");
            onMain(() -> owner.type("follow"));
            int from = heardCount(owner);
            Map<String, Object> answer = order((String) event.get("event_id"), "hold");
            expectEqual(answer("refused_stale", List.of(), List.of(), (Long) event.get("version") + 1), answer, "the late order");
            expectEqual(List.of(), heardSince(owner, from), "lines for the late order");
            expectEqual(Stance.Order.FOLLOW, onMain(() -> owner.companion().order()), "order after the late order");
            seen.add("the queued request dropped by a typed hold; the AI's hold after a typed follow: " + answer.get("outcome")
                    + " at version " + answer.get("version"));
        }
    }

    /**
     * Contract N11 and section 6 (Proposed): only an order taken on raises the version and drops
     * a queued request. A typed {@code drop} and {@code resume} with nothing waiting, a {@code gather} with a bad count and
     * a {@code come} with no ground beside the owner come to nothing and leave the request. For {@code come} the owner is
     * moved over a pit of lava the check builds, as the arrival checks build it, and back; the job forgotten by the last
     * {@code drop} is a stand-in put on the backlog directly.
     */
    private static final class TypedWordThatComesToNothingKeepsRequest extends AiPlayCheck {
        private TypedScene owner;
        private Arena arena;

        @Override
        public String id() {
            return "loop_typed_word_that_comes_to_nothing_keeps_request";
        }

        @Override
        public String claim() {
            return "A typed drop or resume with nothing waiting, gather wood 0, and come with no ground beside the owner leave a "
                    + "queued request, which then comes with the version it was made with; a drop that forgets a job and a come "
                    + "that brings the companion each drop a queued request and raise the version by one";
        }

        @Override
        void setUp(Arena where) {
            arena = where;
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            onMain(() -> owner.type("ask", "fetch", "wood"));
            for (String[] typed : List.of(new String[] {"drop"}, new String[] {"resume"}, new String[] {"gather", "wood", "0"})) {
                onMain(() -> owner.type(typed));
                expectEqual(1, queued(), "requests queued after /companion " + String.join(" ", typed));
            }
            onMain(() -> {
                // Conjured by command for this check: cleared when it ends, done or timed out, as the arrival checks clear theirs.
                List<Block> pit = ArrivalChecks.WaitsForGround.lavaPit(arena);
                ending.onEnd(() -> pit.forEach(block -> block.setType(Material.AIR)));
                owner.player.moveTo(ArrivalChecks.WaitsForGround.overThePit(arena));
                owner.type("come");
                owner.player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            });
            expectEqual(1, queued(), "requests queued after /companion come with no ground");
            Map<String, Object> kept = nextEvent();
            expectEqual(Map.of("text", "fetch wood", "from", "owner", "cut", false), kept.get("words"), "the request kept");
            expectEqual(0L, kept.get("version"), "the kept request's version");
            onMain(() -> {
                owner.companion().start(new LoopChecks.Chores("chores to forget"));
                owner.companion().order(Stance.Order.FOLLOW);
                owner.type("ask", "fetch", "wood");
                owner.type("drop");
            });
            expectEqual(0, queued(), "requests queued after a drop that forgot a job");
            onMain(() -> {
                owner.type("ask", "fetch", "wood");
                owner.type("come");
            });
            expectEqual(0, queued(), "requests queued after a come that brought the companion");
            Map<String, Object> after = askedWhileWaiting(owner, "fetch", "wood");
            expectEqual(2L, after.get("version"), "the version after the drop and the come that were taken on");
            seen.add("drop, resume, gather wood 0 and come with no ground left the request at version 0; a drop that forgot "
                    + "a job and a come that brought it dropped requests, version now " + after.get("version"));
        }

        private int queued() throws Exception {
            return onMain(() -> own.loop().loop().queued(owner.key()).size());
        }
    }

    // ---- the request screen: an order given there counts as the typed word it stands for ----

    /**
     * A craft chosen on the request screen is the typed {@code craft} it stands for (loop contract, section 6, "Versions";
     * N11): taken on, it raises the version and drops a queued request, as the same word typed does. The screen is opened
     * by the typed {@code /companion trade}; the line is chosen by handing the demo's own request-screen listener the event
     * the game raises when a player picks a line, with a stand-in for the screen. The logs in the pack are stand-ins put
     * there directly. The companion is not ticked, so the errands stay in hand.
     */
    private static final class RequestScreenOrderAsTyped extends AiPlayCheck {
        private TypedScene owner;

        @Override
        public String id() {
            return "loop_request_screen_order_as_typed";
        }

        @Override
        public String claim() {
            return "A craft chosen on the request screen is taken on, raises the version by one and drops a queued request, as "
                    + "the same craft typed does";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
            PackStore.of(owner.companion().pack()).add(Material.OAK_LOG, 2);
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            onMain(() -> owner.type("ask", "fetch", "wood"));
            expectEqual(1, queued(), "requests queued before the screen's order");
            expectEqual(0, onMain(owner.player::screensClosed), "screens closed before the screen's order");
            boolean chosen = onMain(this::chooseACraftOnTheScreen);
            expect(chosen, "the screen took no line: no craft from the pack alone was on it");
            expect(onMain(() -> owner.companion().workload().hasErrand()), "the screen's craft was not taken on");
            expectEqual(0, queued(), "requests queued after the screen's order");
            Map<String, Object> afterScreen = askedWhileWaiting(owner, "fetch", "wood");
            expectEqual(1L, afterScreen.get("version"), "the version after the screen's order");
            expectEqual(1, onMain(owner.player::screensClosed), "screens closed after the screen's order");
            onMain(() -> owner.type("ask", "fetch", "wood"));
            onMain(() -> owner.type("craft", "oak_planks"));
            expectEqual(0, queued(), "requests queued after the same craft typed");
            Map<String, Object> afterTyped = askedWhileWaiting(owner, "fetch", "wood");
            expectEqual(2L, afterTyped.get("version"), "the version after the same craft typed");
            expectEqual(1, onMain(owner.player::screensClosed), "screens closed: by the screen's order only");
            seen.add("the screen's craft: request dropped, version " + afterScreen.get("version") + "; the same craft typed: "
                    + "request dropped, version " + afterTyped.get("version"));
        }

        /** {@code /companion trade}, then the first line the pack can fill alone with a craft, picked as a player picks it. */
        private boolean chooseACraftOnTheScreen() {
            owner.type("trade");
            DemoCompanion companion = owner.companion();
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(owner.player.asPlayer().getInventory().getStorageContents()), RecipeBook.ofServer()).offers();
            for (int line = 0; line < offers.size(); line++) {
                if (!offers.get(line).needsOwnersItems() && !offers.get(line).smelted()) {
                    TradeSelectEvent picked = new TradeSelectEvent(screenOf(owner.player), line);
                    own.demo.requests().onLineChosen(picked);
                    seen.add("picked line " + line + ", " + offers.get(line).makes());
                    return picked.isCancelled();
                }
            }
            return false;
        }

        private int queued() throws Exception {
            return onMain(() -> own.loop().loop().queued(owner.key()).size());
        }
    }

    /**
     * With a full backlog (8 waiting and one in hand) a craft handed over on the request screen and a smelt line
     * picked on it are refused, and the refusal leaves everything as it was: the owner's items stay in the price
     * slots and in their inventory, the pack is the same, the furnace's screen is not opened, and the owner hears
     * the full-backlog line once for each. Before the mend the items went into the pack first and the refusal came
     * after, and a refused smelt opened the furnace. The pack holds 2 oak logs and the stand-in carries 1 coal and
     * 1 stick, put there directly, so that the torch line, which needs the owner's items, and a smelt from the
     * pack alone are on the screen; a furnace stands in reach of the companion's body. The companion is not ticked,
     * so the nine stand-in jobs stay as they are.
     */
    private static final class RequestScreenWithAFullBacklog extends AiPlayCheck {
        private static final int RESULT_SLOT = 2;
        private static final int TICKS_TO_WATCH = 4;
        private TypedScene owner;
        private Inventory priceSlots;
        /** Written on the server thread each tick, read by the check's own thread. */
        private volatile int lastTick;

        @Override
        public String id() {
            return "loop_request_screen_full_backlog_refusal_moves_nothing";
        }

        @Override
        public String claim() {
            return "With 8 jobs waiting and one in hand, a craft handed over on the request screen and a smelt line "
                    + "picked on it are refused with the full-backlog line, once each: the owner's items stay where "
                    + "they were, the pack is unchanged and the furnace's screen is not opened";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
            PackStore.of(owner.companion().pack()).add(Material.OAK_LOG, 2);
            owner.player.carry(new ItemStack(Material.COAL, 1), new ItemStack(Material.STICK, 1));
            arena.block((int) ScriptedCompanionCheck.OWNER_DX + 2, 1, 2, Material.FURNACE);
            priceSlots = Bukkit.createInventory(null, 9);
            priceSlots.setItem(0, new ItemStack(Material.COAL, 1));
            priceSlots.setItem(1, new ItemStack(Material.STICK, 1));
        }

        @Override
        void everyTick(int tick) {
            lastTick = tick;
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            DemoCompanion companion = onMain(() -> owner.companion());
            int smeltLine = onMain(() -> {
                owner.type("trade");
                for (int i = 0; i < Backlog.MOST_WAITING + 1; i++) {
                    companion.start(new LoopChecks.Chores("chores " + i));
                }
                return lineOfFirst(true);
            });
            expect(smeltLine >= 0, "no smelt from the pack alone was on the screen");
            expectEqual(Backlog.MOST_WAITING, onMain(companion.workload()::waitingJobs),
                    "jobs waiting before the screen's orders");
            expect(onMain(() -> companion.body() != null
                    && Workplaces.nearest(companion.body().getLocation(), Material.FURNACE) != null),
                    "no furnace in reach of the body, so the furnace's screen would prove nothing");
            String packBefore = onMain(this::pack);
            String carriedBefore = onMain(this::carried);
            int openedBefore = onMain(() -> owner.player.opened().size());

            int closedBefore = onMain(owner.player::screensClosed);
            boolean[] craftCancelled = new boolean[1];
            List<String> heardCraft = onMain(() -> {
                int from = owner.player.heard().size();
                InventoryClickEvent click = new InventoryClickEvent(screenWith(owner.player, priceSlots,
                        new MerchantRecipe(new ItemStack(Material.TORCH, 4), 1)), InventoryType.SlotType.RESULT,
                        RESULT_SLOT, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                own.demo.requests().onResultClicked(click);
                craftCancelled[0] = click.isCancelled();
                return owner.heardSince(from);
            });
            expect(craftCancelled[0], "the click on the torch's result was not cancelled");
            expectEqual(List.of(BACKLOG_FULL), heardCraft, "lines for the torch handed over");
            expectEqual("1 coal, 1 stick", onMain(() -> CompanionPack.stockOf(priceSlots.getContents()).toString()),
                    "the price slots after the refused hand-over");
            expectEqual(packBefore, onMain(this::pack), "the pack after the refused hand-over");
            expectEqual(carriedBefore, onMain(this::carried), "what the owner carries after the refused hand-over");

            int turnAt = lastTick;
            until(() -> lastTick >= turnAt + 1, 30, "the scene did not run a tick after the refused hand-over");
            expectEqual(closedBefore, onMain(owner.player::screensClosed),
                    "screens closed after the refused hand-over and a turn of the scheduler");
            List<String> heardSmelt = onMain(() -> {
                int from = owner.player.heard().size();
                own.demo.requests().onLineChosen(new TradeSelectEvent(screenOf(owner.player), smeltLine));
                return owner.heardSince(from);
            });
            int pickedAt = lastTick;
            until(() -> lastTick >= pickedAt + TICKS_TO_WATCH, 30, "the scene did not run on for the ticks to watch");
            expectEqual(List.of(BACKLOG_FULL), heardSmelt, "lines for the smelt line picked");
            expectEqual(packBefore, onMain(this::pack), "the pack after the refused smelt");
            expectEqual(openedBefore, onMain(() -> owner.player.opened().size()),
                    "screens opened by inventory after the refusals");
            expectEqual(Backlog.MOST_WAITING, onMain(companion.workload()::waitingJobs),
                    "jobs waiting after the refusals");
            seen.add("torch handed over and smelt line " + smeltLine + " picked with 8 waiting and one in hand: heard "
                    + heardCraft + " and " + heardSmelt + "; items, pack and furnace screen unchanged");
        }

        /** The first line that needs nothing from the owner and is a smelt ({@code smelted}) or a craft. */
        private int lineOfFirst(boolean smelted) {
            DemoCompanion companion = owner.companion();
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(owner.player.asPlayer().getInventory().getStorageContents()),
                    RecipeBook.ofServer()).offers();
            for (int line = 0; line < offers.size(); line++) {
                if (!offers.get(line).needsOwnersItems() && offers.get(line).smelted() == smelted) {
                    return line;
                }
            }
            return -1;
        }

        private String pack() {
            return CompanionPack.stockOf(owner.companion().pack().storage()).toString();
        }

        private String carried() {
            return CompanionPack.stockOf(owner.player.asPlayer().getInventory().getStorageContents()).toString();
        }
    }

    /**
     * A request screen open while the server's data is reloaded lists what the old recipes could make (known issue
     * HAL-DEF-17), so the reload ends it: a line picked on it, or a click on its result with the owner's items in the
     * price slots, does nothing more. A screen opened after it takes both. The pack holds 2 oak logs and the stand-in
     * carries 1 coal and 1 stick, all put there directly, so that a craft from the pack alone and the torch line, which
     * needs the owner's items, are on it. Nothing is reloaded: the demo's own listener is handed the event the server
     * raises after a reload, as it is handed the picks and the clicks. That the game closes the screen for a real
     * player and gives the items back is not seen here: the server knows no player by the stand-in's id.
     */
    private static final class RequestScreenAfterAReload extends AiPlayCheck {
        private static final int RESULT_SLOT = 2;
        private TypedScene owner;
        private Inventory priceSlots;

        @Override
        public String id() {
            return "loop_request_screen_open_at_a_reload_takes_nothing_more";
        }

        @Override
        public String claim() {
            return "On a request screen that was open when the server's data was reloaded, a line picked and a "
                    + "hand-over clicked start no errand and move nothing; on screens opened after it both are taken: "
                    + "an order closes its screen, so the line is picked on one opened anew";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
            PackStore.of(owner.companion().pack()).add(Material.OAK_LOG, 2);
            owner.player.carry(new ItemStack(Material.COAL, 1), new ItemStack(Material.STICK, 1));
            priceSlots = Bukkit.createInventory(null, 9);
            priceSlots.setItem(0, new ItemStack(Material.COAL, 1));
            priceSlots.setItem(1, new ItemStack(Material.STICK, 1));
        }

        @Override
        void play() throws Exception {
            int line = onMain(() -> {
                owner.type("trade");
                return firstCraftFromThePackAlone();
            });
            expect(owner.player.tradeScreensOpened() == 1 && line >= 0,
                    "no request screen with a craft from the pack alone was opened, so this proves nothing");
            String packBefore = onMain(this::pack);
            onMain(() -> own.demo.requests().onServerReloaded(
                    new ServerResourcesReloadedEvent(ServerResourcesReloadedEvent.Cause.PLUGIN)));
            boolean oldLine = onMain(() -> isLineTaken(line));
            boolean oldHandOver = onMain(this::isHandOverTaken);
            expect(!oldLine && !oldHandOver,
                    "the old screen took the line: " + oldLine + ", the hand-over: " + oldHandOver);
            expect(!onMain(() -> owner.companion().workload().hasErrand()),
                    "an errand was started from the old screen");
            expectEqual("1 coal, 1 stick", onMain(this::inPriceSlots),
                    "the price slots after the clicks on the old screen");
            expectEqual(packBefore, onMain(this::pack), "the pack after the clicks on the old screen");
            onMain(() -> owner.type("trade"));
            expectEqual(2, owner.player.tradeScreensOpened(), "request screens opened, the one after the reload included");
            boolean newHandOver = onMain(this::isHandOverTaken);
            String slotsAfter = onMain(this::inPriceSlots);
            // An accepted order closes its screen a tick later, as in the game: the line is picked on a screen opened
            // anew, in the same call that opens it, so that no tick comes between.
            int[] jobsAroundTheLine = new int[2];
            boolean newLine = onMain(() -> {
                owner.type("trade");
                jobsAroundTheLine[0] = jobsOf(owner.companion());
                boolean taken = isLineTaken(firstCraftFromThePackAlone());
                jobsAroundTheLine[1] = jobsOf(owner.companion());
                return taken;
            });
            expectEqual(3, owner.player.tradeScreensOpened(), "request screens opened, the one for the line included");
            expect(newHandOver && newLine,
                    "the new screen took the hand-over: " + newHandOver + ", the line: " + newLine);
            // The hand-over before it may have started an errand: only a rise across the line's own pick shows that the
            // pick itself was taken on (it fails if the pick is cancelled and nothing more).
            expect(jobsAroundTheLine[1] > jobsAroundTheLine[0], "the line picked on the new screen added no job: "
                    + jobsAroundTheLine[0] + " before, " + jobsAroundTheLine[1] + " after");
            expect(!slotsAfter.contains("coal") && !slotsAfter.contains("stick"),
                    "the price slots still held " + slotsAfter);
            seen.add("the screen open at the reload took neither line " + line
                    + " nor the torch's result; the screens after it both");
        }

        /** The errand in hand and the jobs set aside. */
        private static int jobsOf(DemoCompanion companion) {
            return (companion.workload().hasErrand() ? 1 : 0) + companion.workload().waitingJobs();
        }

        private int firstCraftFromThePackAlone() {
            DemoCompanion companion = owner.companion();
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(owner.player.asPlayer().getInventory().getStorageContents()), RecipeBook.ofServer()).offers();
            for (int line = 0; line < offers.size(); line++) {
                if (!offers.get(line).needsOwnersItems() && !offers.get(line).smelted()) {
                    return line;
                }
            }
            return -1;
        }

        /** The listener cancels the event of a line it takes. */
        private boolean isLineTaken(int line) {
            TradeSelectEvent picked = new TradeSelectEvent(screenOf(owner.player), line);
            own.demo.requests().onLineChosen(picked);
            return picked.isCancelled();
        }

        private boolean isHandOverTaken() {
            InventoryClickEvent click = new InventoryClickEvent(screenWith(owner.player, priceSlots,
                    new MerchantRecipe(new ItemStack(Material.TORCH, 4), 1)), InventoryType.SlotType.RESULT, RESULT_SLOT,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
            own.demo.requests().onResultClicked(click);
            return click.isCancelled();
        }

        private String inPriceSlots() {
            return CompanionPack.stockOf(priceSlots.getContents()).toString();
        }

        private String pack() {
            return CompanionPack.stockOf(owner.companion().pack().storage()).toString();
        }
    }

    // ---- a typed come that does not bring the companion is not taken on ----

    /**
     * S0.2.2, section 6 of the loop contract: a typed word raises the version, and drops a waiting request (N11), only
     * when it is taken on; {@code come} is taken on when the companion is brought. Dead, in its 5-second return, its body
     * cannot be moved, so a typed {@code come} brings nothing and must leave the request and the version as they were. The
     * body is killed directly; the request and the {@code come} are typed; the demo ticks the companion, as it does.
     *
     * <p>The owner hears the typed {@code come} answered once with the owner's parts of 2026-12-07, deathNotice and
     * resurrectTimer. The time in it is fixed by the tick the {@code come} is typed on: the body is killed between two
     * ticks of the check, after tick {@code k}; the companion's tick {@code k + 1} starts its countdown at 100, so after
     * its tick {@code k + 41} 60 ticks are left, 3 seconds, "00:03". The {@code come} is typed on the main thread right
     * after that tick, once the scene before it is done. The companion's ticks are counted, not the server's: after its
     * first dead tick the check holds them (the demo is not ticked) until the scene is done, so a scene that is late, by a
     * stall or a slow machine, makes the check wait and never moves the time.
     * The stand-in's respawn point has no bed or anchor block, so it is called "your respawn point".
     */
    private static final class TypedComeWhileDeadKeepsRequest extends AiPlayCheck {
        /** Ticks of the companion from the kill to the typed come: the first starts the countdown, 40 more take it to 60. */
        private static final int COME_TICKS_AFTER_KILL = 41;
        private static final String HEARD_ON_COME = "Ranger is dead. Resurrection at your respawn point in 00:03";
        private final CompletableFuture<List<String>> heardOnCome = new CompletableFuture<>();
        private TypedScene owner;
        /** The check's last tick; read and written on the main thread only. */
        private int lastTick;
        /** The tick after which the body was killed, or -1; main thread only. */
        private int killedAfter = -1;
        /** The companion's ticks run since the kill; main thread only. */
        private int companionTicksSinceKill;
        /** True once everything before the come is done; main thread only. */
        private boolean readyToCome;

        @Override
        public String id() {
            return "loop_typed_come_while_dead_keeps_request";
        }

        @Override
        public String claim() {
            return "A typed /companion come while the companion is dead in its 5-second return does not move the body, leaves a "
                    + "waiting request queued, and the request then comes with the version it was made with; its owner hears once "
                    + "that it is dead and the time left to its return";
        }

        @Override
        void setUp(Arena arena) {
            owner = TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        void everyTick(int tick) {
            lastTick = tick;
            // After its first dead tick the companion is held until the scene is done: the time the come tells is fixed by
            // the companion's ticks since the kill, not by how many server ticks the thread's scene took.
            boolean heldForTheScene = killedAfter >= 0 && companionTicksSinceKill >= 1 && !readyToCome;
            if (!heldForTheScene) {
                own.demo.tick();
                if (killedAfter >= 0) {
                    companionTicksSinceKill++;
                }
            }
            if (killedAfter >= 0 && companionTicksSinceKill == COME_TICKS_AFTER_KILL && !heardOnCome.isDone()) {
                int heard = owner.player.heard().size();
                owner.type("come");
                heardOnCome.complete(owner.heardSince(heard));
            }
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            Mannequin deadBody = onMain(() -> {
                Mannequin body = owner.companion().body();
                body.setHealth(0.0);
                killedAfter = lastTick;
                return body;
            });
            onMain(() -> owner.type("ask", "fetch", "wood"));
            expectEqual(1, queued(), "requests queued before the typed come");
            Location before = onMain(() -> deadBody.getLocation());
            onMain(() -> {
                readyToCome = true;
            });
            // Clock time for a come typed on a count of the companion's ticks, so the limit only guards against a server that
            // stopped: the check's whole allowance of 1200 ticks at the game's normal rate, 60 seconds, for 40 ticks to run.
            List<String> lines = heardOnCome.get(timeoutTicks() / 20, TimeUnit.SECONDS);
            expect(onMain(() -> owner.companion().body() == deadBody && deadBody.isDead()),
                    "the body was not still dead when come was typed, so this proves nothing");
            expect(onMain(() -> deadBody.getLocation()).equals(before), "the dead body moved");
            expectEqual(List.of(HEARD_ON_COME), lines, "what the owner heard on the typed come");
            expectEqual(1, queued(), "requests queued after the typed come");
            Map<String, Object> kept = nextEvent();
            expectEqual(Map.of("text", "fetch wood", "from", "owner", "cut", false), kept.get("words"), "the request kept");
            expectEqual(0L, kept.get("version"), "the kept request's version");
            seen.add("come typed while dead: the body stayed, the request was kept at version " + kept.get("version")
                    + "; the owner heard " + lines);
        }

        private int queued() throws Exception {
            return onMain(() -> own.loop().loop().queued(owner.key()).size());
        }
    }
}
