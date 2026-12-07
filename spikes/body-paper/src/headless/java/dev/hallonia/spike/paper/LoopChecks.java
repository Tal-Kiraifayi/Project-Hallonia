package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.PersonText;
import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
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
                new PortTakenServerRunsOn());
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
            int start = message == null ? -1 : message.indexOf("SPIKE|ai-loop|");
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

    static int freeLoopbackPort() {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("no free loopback port", e);
        }
    }

    // ---- criterion 1 ----

    /** A stand-in for an errand the owner gave: weighed as one (important, not urgent), never finished. */
    private static final class Chores implements Errand {
        private final String name;

        Chores(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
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

    private static final class WaitReturnsQueuedRequest extends ScriptedCompanionCheck {
        private static final String WORDS = "stay here while I look around";
        private final List<String> wrong = new ArrayList<>();
        private AiLoop loop;
        private String key;
        private boolean registered;
        private boolean raised;
        private CompletableFuture<LoopHttp.Answer> waitCall;
        private CompletableFuture<LoopHttp.Answer> statusCall;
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
            startCompanion(arena, OWNER_DX, 0);
            key = owner.id().toString();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (loop == null) {
                return Outcome.fail("the plugin's AI loop did not start; see SPIKE|ai-loop| lines in the server log");
            }
            if (!registered) {
                if (!Turn.take(this)) {
                    return null;
                }
                loop.companions().made(owner.id(), STAND_IN_NAME, companion, owner);
                registered = true;
            }
            if (!raised) {
                if (body() == null || tick < 10) {
                    return null;
                }
                giveItAJobAndAWaitingOne();
                loop.loop().raise(key, new EventDetail.Request(PersonText.byOwner(WORDS)));
                raised = true;
                waitCall = LoopHttp.send(port(), LoopHttp.post(port(), LoopHttp.toolCall("wait_for_event")));
                return null;
            }
            if (statusCall == null) {
                if (!waitCall.isDone()) {
                    return null;
                }
                judgeEvent(waitCall.join());
                statusCall = LoopHttp.send(port(), LoopHttp.post(port(), LoopHttp.toolCall("get_status")));
                return null;
            }
            if (!statusCall.isDone()) {
                return null;
            }
            judgeStatus(statusCall.join());
            end();
            return verdict(wrong.isEmpty(), wrong.isEmpty() ? found : "wrong: " + String.join("; ", wrong) + " / " + found);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            end();
            return Outcome.fail("timed out; wrong so far: " + wrong);
        }

        private int port() {
            return loop.settings().port();
        }

        /** One errand set aside by a follow order, then another in hand: so {@code job} and {@code waiting_jobs} show. */
        private void giveItAJobAndAWaitingOne() {
            companion.start(new Chores("chores set aside"));
            companion.order(DemoCompanion.Order.FOLLOW);
            companion.start(new Chores("chores in hand"));
        }

        private void end() {
            if (registered) {
                loop.companions().ended(owner.id());
            }
            companion.remove();
            Turn.release(this);
        }

        @SuppressWarnings("unchecked")
        private void judgeEvent(LoopHttp.Answer answer) {
            if (answer.status() != 200) {
                wrong.add("wait_for_event answered HTTP " + answer.status() + " " + answer.body());
                return;
            }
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
            Map<String, Object> snapshot = (Map<String, Object>) event.get("snapshot");
            List<String> absent = new SnapshotForm(wrong).judge(snapshot, true);
            found = "event " + event.get("event_id") + " made " + event.get("made_at") + "; every snapshot field present"
                    + (absent.isEmpty() ? "" : " except " + absent + ", which the contract lets be absent here");
        }

        @SuppressWarnings("unchecked")
        private void judgeStatus(LoopHttp.Answer answer) {
            if (answer.status() != 200) {
                wrong.add("get_status answered HTTP " + answer.status());
                return;
            }
            Map<String, Object> tool = LoopHttp.toolAnswer(answer);
            if (!(tool.get("snapshot") instanceof Map<?, ?> snapshot)) {
                wrong.add("get_status gave no snapshot: " + tool);
                return;
            }
            new SnapshotForm(wrong).judge((Map<String, Object>) snapshot, true);
            found += "; get_status then answered a snapshot through the main thread";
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

        /** Returns the fields the contract lets be absent that were absent. */
        List<String> judge(Map<String, Object> snapshot, boolean withAJobAndAWaitingOne) {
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
            if (withAJobAndAWaitingOne) {
                Map<String, Object> job = (Map<String, Object>) companion.get("job");
                expect(job != null && "chores in hand".equals(job.get("name")) && job.get("doing") instanceof String
                        && job.get("progress") instanceof String, "companion.job " + job);
                List<Object> waiting = (List<Object>) companion.get("waiting_jobs");
                expect(waiting != null && waiting.size() == 1
                        && waiting.getFirst() instanceof Map<?, ?> first && "chores set aside".equals(first.get("name"))
                        && first.get("blocks_from_owner") instanceof Number, "companion.waiting_jobs " + waiting);
            }
            Map<String, Object> pack = (Map<String, Object>) companion.get("pack");
            expect(pack != null && !pack.isEmpty() && pack.values().stream().allMatch(Long.class::isInstance)
                    && Long.valueOf(8L).equals(pack.get("bread")), "companion.pack " + pack);
            expect(companion.get("held") instanceof String held && held.endsWith("_sword"), "companion.held " + companion.get("held"));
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
        private AiLoop loop;
        private DemoMode demo;
        private StandInPlayer player;
        private boolean joined;
        private CompletableFuture<LoopHttp.Answer> waitCall;
        private int quitAt = -1;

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
            if (loop == null) {
                return Outcome.fail("the plugin's AI loop did not start; see SPIKE|ai-loop| lines in the server log");
            }
            if (!joined) {
                if (!Turn.take(this)) {
                    return null;
                }
                demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), loop.companions());
                demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
                joined = true;
                int port = loop.settings().port();
                waitCall = LoopHttp.send(port, LoopHttp.post(port, LoopHttp.toolCall("wait_for_event")));
                return null;
            }
            demo.tick();
            if (quitAt < 0) {
                if (waitCall.isDone()) {
                    return finish(Outcome.fail("the wait call answered before the owner quit: " + waitCall.join().body()));
                }
                if (!loop.loop().hasOpenWait()) {
                    return null;
                }
                demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));
                quitAt = tick;
                return null;
            }
            if (!waitCall.isDone()) {
                return tick - quitAt > 40 ? finish(Outcome.fail("no answer 40 ticks after the owner quit")) : null;
            }
            LoopHttp.Answer answer = waitCall.join();
            Map<String, Object> tool = answer.status() == 200 ? LoopHttp.toolAnswer(answer) : Map.of();
            boolean ended = Map.of("session_ended", true).equals(tool);
            return finish(ended
                    ? Outcome.pass("the owner quit at tick " + quitAt + "; the open wait answered " + tool + " by tick " + tick)
                    : Outcome.fail("after the owner quit the wait answered HTTP " + answer.status() + " " + answer.body()));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out"));
        }

        private Outcome finish(Outcome outcome) {
            if (demo != null) {
                demo.removeAll();
            }
            Turn.release(this);
            return outcome;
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
            if (LoopHttp.connects(LoopHttp.address("::1"), port)) {
                taken.add("[::1]");
            }
            List<InetAddress> others;
            try {
                others = nonLoopbackAddresses();
            } catch (SocketException unreadable) {
                return Outcome.fail("the machine's addresses could not be read: " + unreadable);
            }
            if (others.isEmpty()) {
                return Outcome.fail("this machine has no address but the loopback, so binding to no other cannot be shown");
            }
            others.stream().filter(address -> LoopHttp.connects(address, port))
                    .forEach(address -> taken.add(address.getHostAddress()));
            return taken.isEmpty()
                    ? Outcome.pass("127.0.0.1:" + port + " answered a ping; [::1] and " + others.size()
                            + " other addresses of this machine took no connection")
                    : Outcome.fail("a connection was taken at " + taken);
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
        /** One value out of range, one nested where a number goes (review F6), and one unknown key (TPM ruling). */
        private static final String YAML = "ai-loop:\n  wait-seconds: 90\n  port:\n    a: 1\n  colour: blue\n";
        /** A section that is not a mapping at all (review F6). */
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
                    "SPIKE|ai-loop|setting|port|a mapping is not accepted (a whole number from 1024 to 65535); using 25580",
                    "SPIKE|ai-loop|setting|wait-seconds|90 is not accepted (a whole number from 5 to 45); using 45",
                    "SPIKE|ai-loop|setting|colour|unknown key, ignored");
            if (settings.waitSeconds() != 45 || settings.port() != 25580 || !lines.equals(expected)) {
                wrong.add("wait " + settings.waitSeconds() + " seconds, port " + settings.port() + ", lines " + lines);
            }
            log = LoopLog.listen();
            LoopSettings fromFive = LoopSettingsFile.read(yaml(NOT_A_MAPPING), plugins);
            List<String> fiveLines = log.stop();
            List<String> fiveExpected = List.of(
                    "SPIKE|ai-loop|setting|ai-loop|5 is not accepted (a mapping of settings); using every default");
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
        private CompletableFuture<String> probe;
        private DemoMode demo;
        private StandInPlayer player;
        private String started = "";
        private int ordersTyped;

        /** The settings file's text for this attempt, on the port given. */
        abstract String settingsFile(int port);

        /** The port the attempt is made on; {@link #release} lets it go at the end. */
        abstract int port();

        void release() {
        }

        /** True if nothing may listen on the port afterwards; false where the check itself holds it. */
        abstract boolean portStaysShut();

        /** Wrong lines are added to {@link #wrong}. */
        abstract void judgeLines(int port, List<String> lines);

        @Override
        public int timeoutTicks() {
            return 1200;
        }

        @Override
        public void start(Arena arena) {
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
            AiLoop.Started attempt;
            try {
                attempt = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class), file);
            } catch (RuntimeException thrown) {
                log.stop();
                wrong.add("the plugin's start-up of the loop threw " + thrown);
                return;
            }
            List<String> lines = log.stop();
            attempt.running().ifPresent(made -> {
                made.stop();
                wrong.add("an endpoint was made");
            });
            judgeLines(port, lines);
            started = "port " + port + ", lines " + lines;
            demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), attempt.companions());
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            int ownPort = own.settings().port();
            probe = LoopHttp.inTheBackground(() -> {
                boolean listened = portStaysShut() && LoopHttp.connects(LoopHttp.address("127.0.0.1"), port);
                LoopHttp.Answer ping = LoopHttp.sendNow(ownPort, LoopHttp.post(ownPort, LoopHttp.ping()));
                return (listened ? "LISTENED " : "") + "the server's own endpoint answered " + ping.status();
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (demo == null) {
                return finish(Outcome.fail("wrong: " + wrong));
            }
            demo.tick();
            DemoCompanion companion = demo.of(player.id());
            if (ordersTyped < 2) {
                if (companion != null && companion.body() != null) {
                    typeAnOrder(companion);
                }
                return null;
            }
            if (!probe.isDone()) {
                return null;
            }
            String found = probe.join();
            if (found.startsWith("LISTENED") || !found.endsWith(" 200")) {
                wrong.add(found);
            }
            return finish(wrong.isEmpty()
                    ? Outcome.pass(started + (portStaysShut() ? "; nothing listened there; " : "; ") + found + "; the companion obeyed hold, then follow")
                    : Outcome.fail("wrong: " + wrong + "; " + started));
        }

        /** {@code /companion hold}, then {@code /companion follow}, through the command a player types. */
        private void typeAnOrder(DemoCompanion companion) {
            boolean first = ordersTyped == 0;
            String word = first ? "hold" : "follow";
            demo.command().onCommand(player.asPlayer(), null, "companion", new String[] {word});
            DemoCompanion.Order expected = first ? DemoCompanion.Order.HOLD : DemoCompanion.Order.FOLLOW;
            if (companion.order() != expected) {
                wrong.add("after /companion " + word + " its order was " + companion.order());
            }
            ordersTyped++;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out after " + ordersTyped + " orders; wrong: " + wrong));
        }

        private Outcome finish(Outcome outcome) {
            if (demo != null) {
                demo.removeAll();
            }
            release();
            return outcome;
        }
    }

    private static final class OffOpensNoPort extends StartAttemptCheck {
        private final int port = freeLoopbackPort();

        @Override
        public String id() {
            return "loop_off_opens_no_port";
        }

        @Override
        public String claim() {
            return "With the AI endpoint turned off, the plugin starts, nothing listens on its port, the off line naming the "
                    + "port is logged, and the companion still obeys typed orders";
        }

        @Override
        String settingsFile(int port) {
            return "ai-loop:\n  enabled: false\n  port: " + port + "\n";
        }

        @Override
        int port() {
            return port;
        }

        @Override
        boolean portStaysShut() {
            return true;
        }

        @Override
        void judgeLines(int port, List<String> lines) {
            List<String> expected = List.of("SPIKE|ai-loop|off|ai-loop.enabled is false; port " + port + " not opened");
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
                    + "reason, the server's own endpoint answers on, and the companion still obeys typed orders";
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
            String prefix = "SPIKE|ai-loop|not started|port " + port + ": ";
            if (lines.size() != 1 || !lines.getFirst().startsWith(prefix) || lines.getFirst().length() == prefix.length()) {
                wrong.add("lines " + lines);
            }
        }
    }
}
