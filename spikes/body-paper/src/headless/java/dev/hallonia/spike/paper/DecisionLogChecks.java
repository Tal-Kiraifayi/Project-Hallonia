package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.DecisionLogFile;
import dev.hallonia.spike.core.loop.LogKeeping;
import dev.hallonia.spike.core.loop.LogLine;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Story S0.2.5 of the Epic 0 design, the decision log, in a real server: it is on in every start, with no endpoint too
 * (the Book of Life's design, section 3); one request answered by an order, played over HTTP on the loopback address,
 * leaves the lines the loop contract's section 5 gives, in order, in the day's file, read back and parsed (criterion 1);
 * and what one line costs on the main server thread, measured (the design's "Cost on the server's thread").
 */
final class DecisionLogChecks {
    private DecisionLogChecks() {
    }

    static List<Check> all() {
        return List.of(new OnWithoutTheEndpoint(), new RequestAnsweredByAnOrder(), new LineCostOnTheMainThread());
    }

    /**
     * Every line of every day file in the folder, in file and line order, each parsed; fails on a line that is not
     * JSON.
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> linesIn(Path folder) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (Path file : dayFiles(folder)) {
            try {
                int number = 0;
                for (String text : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    number++;
                    if (!(LoopHttp.JSON.parse(text) instanceof Map<?, ?> line)) {
                        throw new IllegalStateException(file.getFileName() + ":" + number + " is not a JSON object");
                    }
                    lines.add((Map<String, Object>) line);
                }
            } catch (IOException unreadable) {
                throw new UncheckedIOException(unreadable);
            }
        }
        return lines;
    }

    static List<Path> dayFiles(Path folder) {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".jsonl")).sorted().toList();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    /** Everything under the folder, as paths relative to it, in name order. */
    static List<String> everythingIn(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(path -> !path.equals(folder))
                    .map(path -> folder.relativize(path).toString().replace('\\', '/'))
                    .sorted().toList();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    static void deleteAll(Path folder) {
        if (folder == null || !Files.exists(folder)) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException left) {
            throw new UncheckedIOException(left);
        }
    }

    static YamlConfiguration settings(String text) {
        YamlConfiguration file = new YamlConfiguration();
        try {
            file.loadFromString(text);
        } catch (InvalidConfigurationException unreadable) {
            throw new IllegalStateException("the check's settings text did not load", unreadable);
        }
        return file;
    }

    // ---- on in every start ----

    /**
     * The Book of Life's design, section 3, point 1 ("Always on"), and decision record 16 (every file kept by default),
     * on the one method the plugin's start-up calls to start the loop ({@link AiLoop#start}), each time with a data
     * folder of the check's own in the system's temporary folder, outside the server and the repository, which holds a
     * day file 26 years old. With the endpoint off, and with its port taken by the check: no endpoint runs, the old file
     * is kept, and a stand-in owner who joins (put there by the check) and types an order leaves their lines in today's
     * file. With the endpoint off and {@code log-days} 30, the other side, the old file is deleted at the start.
     */
    private static final class OnWithoutTheEndpoint implements Check {
        private static final String OLD_FILE = "2000-01-01.jsonl";
        private static final List<String> LINES = List.of("companion_made", "table_row", "order_typed");
        private final List<String> wrong = new ArrayList<>();
        private final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        private Path temporary;
        private String found = "";

        @Override
        public String id() {
            return "decision_log_is_on_without_the_endpoint";
        }

        @Override
        public String claim() {
            return "With the AI endpoint off, and with its port taken, an owner's join and typed order are in the "
                    + "decision log's file of today, and a day file of the year 2000 is kept; with log-days 30 the "
                    + "start deletes that file, the endpoint off too";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                    temporary = Files.createTempDirectory("hallonia-decision-log-check");
                    found = "off: " + playedWithoutTheEndpoint(arena, "off", "  enabled: false\n", 0)
                            + "; port taken: " + playedWithoutTheEndpoint(arena, "taken",
                                    "  enabled: true\n  port: " + taken.getLocalPort() + "\n", 4);
                } catch (IOException cannot) {
                    throw new UncheckedIOException(cannot);
                } finally {
                    // Cleanups run in the order given: this one after the demos' last lines are written.
                    ending.onEnd(() -> deleteAll(temporary));
                }
                Path limited = folderWithAnOldFile("limited");
                AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class),
                        settings("ai-loop:\n  enabled: false\n  log-days: 30\n"), limited).stop();
                expectEqual(List.of(LogKeeping.FOLDER), everythingIn(limited), "after a start with log-days 30");
            });
        }

        private List<Object> playedWithoutTheEndpoint(Arena arena, String name, String loopSettings, int dz) {
            Path data = folderWithAnOldFile(name);
            AiLoop.Started started = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class),
                    settings("ai-loop:\n" + loopSettings), data);
            expect(started.running().isEmpty(), name + ": an endpoint runs");
            DemoMode demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                    started.companions(), CheckRecordFolders.fresh(), CheckDemoRecord.DEFAULT);
            ending.onEnd(() -> {
                demo.removeAll();
                started.stop();
            });
            AiOrderChecks.TypedScene owner = AiOrderChecks.TypedScene.joined(arena, demo, StandInPlayer.NAME, dz);
            owner.type("hold");
            String today = LogKeeping.fileName(Instant.now().truncatedTo(ChronoUnit.MILLIS));
            expectEqual(List.of(LogKeeping.FOLDER, LogKeeping.FOLDER + "/" + OLD_FILE, LogKeeping.FOLDER + "/" + today),
                    everythingIn(data), name + ": the data folder");
            List<Object> kinds = linesIn(data.resolve(LogKeeping.FOLDER)).stream()
                    .filter(line -> owner.key().equals(line.get("companion")))
                    .map(line -> line.get("line")).toList();
            expectEqual(LINES, kinds, name + ": this companion's lines");
            return kinds;
        }

        private Path folderWithAnOldFile(String name) {
            try {
                Path data = Files.createDirectory(temporary.resolve(name));
                Path folder = Files.createDirectory(data.resolve(LogKeeping.FOLDER));
                Files.writeString(folder.resolve(OLD_FILE), "{}\n", StandardCharsets.UTF_8);
                return data;
            } catch (IOException cannot) {
                throw new UncheckedIOException(cannot);
            }
        }

        private void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        private void expectEqual(Object expected, Object seen, String what) {
            expect(expected.equals(seen), what + ": " + seen + ", not " + expected);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(
                    () -> wrong.isEmpty() ? Outcome.pass(found) : Outcome.fail("wrong: " + wrong + "; " + found));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; wrong " + wrong);
        }
    }

    // ---- criterion 1, played ----

    /**
     * One request answered by an order, as an app and an owner play it: the app connects ({@code initialize}) and
     * waits, the owner types {@code /companion ask}, the wait call returns the request, and the AI answers it with
     * {@code hold}, all over HTTP on the loopback address to a loop of the check's own, started as the plugin starts
     * its own. Then the day's file is read back and every line of it parsed, and this companion's lines are, in order,
     * the contract's (section 5): {@code companion_made}, {@code client_connected}, {@code attached}, {@code
     * event_made}, {@code event_sent}, {@code table_row} (row 1, the triage table's answer) and {@code order_received},
     * each with its tier and the fields judged here. The stand-in owner was put there by the check; the request is
     * typed through the command a player types. A {@code give_order} answered {@code server_busy} is made again by
     * {@link AiOrderChecks#callTool} (contract, section 6), and each such answer leaves one {@code server_busy} line in
     * its place, before {@code order_received}; those lines are expected, one for each busy answer, and nothing else.
     */
    private static final class RequestAnsweredByAnOrder extends AiOrderChecks.AiPlayCheck {
        private static final List<String> IN_ORDER = List.of("companion_made", "client_connected", "attached",
                "event_made", "event_sent", "table_row", "order_received");
        private static final String BUSY_LINE = "server_busy";
        private static final Map<String, Object> CLIENT = Map.of("name", "hallonia-check", "version", "1");
        private AiOrderChecks.TypedScene owner;

        @Override
        public String id() {
            return "decision_log_request_answered_by_an_order";
        }

        @Override
        public String claim() {
            return "One request answered by an order over HTTP on the loopback address leaves, in the day's file, "
                    + "read back and parsed, the companion's lines of the loop contract's section 5 in order: "
                    + "companion_made, client_connected, attached, event_made, event_sent, table_row and "
                    + "order_received, with their tiers and fields";
        }

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
        }

        @Override
        @SuppressWarnings("unchecked")
        void play() throws Exception {
            int port = own.port();
            Map<String, Object> initialize = Map.of("jsonrpc", "2.0", "id", 1L, "method", "initialize", "params",
                    Map.of("protocolVersion", "2025-11-25", "capabilities", Map.of(), "clientInfo", CLIENT));
            LoopHttp.Answer connected = LoopHttp.sendNow(port, LoopHttp.post(port, LoopHttp.JSON.write(initialize)));
            expectEqual(200, connected.status(), "initialize's HTTP status");
            Map<String, Object> event = askedWhileWaiting(owner, "stay", "here");
            String eventId = (String) event.get("event_id");
            Map<String, Object> answer = order(eventId, "hold", "model", "check-model");
            expectEqual("done", answer.get("outcome"), "the order's outcome");
            Path folder = own.loop().logFile().folder();
            List<Map<String, Object>> every = linesIn(folder);
            List<Map<String, Object>> mine =
                    every.stream().filter(line -> owner.key().equals(line.get("companion"))).toList();
            List<Object> kinds = mine.stream().map(line -> line.get("line")).toList();
            List<String> expected = withBusyLines(busy.get());
            expectEqual(expected, kinds, "this companion's lines");
            if (kinds.equals(expected)) {
                judge(mine, eventId, event);
            }
            seen.add(every.size() + " lines in " + dayFiles(folder).size()
                    + " day file(s), every one parsed; this companion's: " + kinds);
        }

        /**
         * The contract's lines in order, with one {@code server_busy} line for each busy answer before the order's. Only
         * the busy answers of {@code give_order} and {@code get_status} are counted by the caller: a wait call's
         * {@code server_busy} line ({@code DecisionLines.waitBusy}) is not, so one would break this exact count and fail
         * the check loudly. It is never hidden.
         */
        private static List<String> withBusyLines(int busyAnswers) {
            List<String> lines = new ArrayList<>(IN_ORDER.subList(0, IN_ORDER.size() - 1));
            lines.addAll(Collections.nCopies(busyAnswers, BUSY_LINE));
            lines.add(IN_ORDER.getLast());
            return lines;
        }

        /**
         * {@code all} is this companion's lines, in the order {@link #withBusyLines} expects. The contract's lines are
         * judged without the {@code server_busy} lines; each of those is judged on its own; the times, on every line.
         */
        @SuppressWarnings("unchecked")
        private void judge(List<Map<String, Object>> all, String eventId, Map<String, Object> event) {
            List<Map<String, Object>> lines = all.stream().filter(line -> !BUSY_LINE.equals(line.get("line"))).toList();
            expectEqual(List.of(0L, 0L, "ai", "owner", "ai", 1L, "ai"),
                    lines.stream().map(line -> line.get("tier")).toList(), "the tiers");
            expectEqual("joined", lines.get(0).get("why"), "companion_made's why");
            expectEqual(CLIENT, lines.get(1).get("client"), "client_connected's client");
            expectEqual(CLIENT, lines.get(2).get("client"), "attached's client, the last connected");
            Map<String, Object> made = lines.get(3);
            expectEqual(List.of("t", "line", "companion", "tier", "event_id", "kind", "version", "snapshot", "words"),
                    new ArrayList<>(made.keySet()), "event_made's fields");
            expectEqual(eventId, made.get("event_id"), "event_made's event");
            expectEqual("request", made.get("kind"), "event_made's kind");
            expectEqual(Map.of("text", "stay here", "from", "owner", "cut", false), made.get("words"),
                    "event_made's words");
            expectEqual(event.get("snapshot"), made.get("snapshot"), "event_made's snapshot, the one the AI was given");
            expectEqual(List.of("t", "line", "companion", "tier", "event_id", "version", "snapshot"),
                    new ArrayList<>(lines.get(4).keySet()), "event_sent's fields");
            expectEqual(eventId, lines.get(4).get("event_id"), "event_sent's event");
            expectEqual(Map.of("row", "1", "decision", "obey_now"), Map.of("row", lines.get(5).get("row"),
                    "decision", lines.get(5).get("decision")), "the table_row line");
            Map<String, Object> received = lines.get(6);
            expectEqual(List.of("t", "line", "companion", "tier", "event_id", "word", "kind", "count", "outcome",
                    "effects", "version", "model"), new ArrayList<>(received.keySet()), "order_received's fields");
            Map<String, Object> expected = new LinkedHashMap<>();
            expected.put("event_id", eventId);
            expected.put("word", "hold");
            expected.put("kind", null);
            expected.put("count", null);
            expected.put("outcome", "done");
            expected.put("effects", List.of());
            expected.put("version", 1L);
            expected.put("model", "check-model");
            Map<String, Object> got = new LinkedHashMap<>(received);
            got.keySet().retainAll(expected.keySet());
            expectEqual(expected, got, "order_received");
            all.stream().filter(line -> BUSY_LINE.equals(line.get("line"))).forEach(busyLine -> judgeBusy(busyLine, eventId));
            List<String> times = all.stream().map(line -> (String) line.get("t")).toList();
            expectEqual(times.stream().sorted().toList(), times, "the times, never going back");
            seen.add("event " + eventId + "; times " + times.getFirst() + " to " + times.getLast());
        }

        /**
         * A {@code server_busy} line for this event's {@code give_order} (loop contract, section 5's line list: {@code
         * tool}, and for {@code give_order} the {@code event_id} and {@code word}; section 6: one line for each such
         * answer), in the fields and the order {@code DecisionLines.giveOrderBusy} gives it, at the game's tier, 0.
         */
        private void judgeBusy(Map<String, Object> busyLine, String eventId) {
            expectEqual(List.of("t", "line", "companion", "tier", "tool", "event_id", "word"),
                    new ArrayList<>(busyLine.keySet()), "server_busy's fields");
            Map<String, Object> expected = new LinkedHashMap<>();
            expected.put("line", BUSY_LINE);
            expected.put("companion", owner.key());
            expected.put("tier", 0L);
            expected.put("tool", "give_order");
            expected.put("event_id", eventId);
            expected.put("word", "hold");
            Map<String, Object> got = new LinkedHashMap<>(busyLine);
            got.keySet().retainAll(expected.keySet());
            expectEqual(expected, got, "server_busy");
        }
    }

    // ---- the cost of a line on the main server thread ----

    /**
     * The design's "Cost on the server's thread": a hundred lines, each with a whole snapshot of a companion with a
     * live body (the stand-in companion and owner are put there by the check), made and written one after another on
     * the main server thread to a decision log of the check's own, in the system's temporary folder; each timed from
     * making its fields to its being in the file. The median and the worst are reported; the check passes when every
     * line is in the file, whole, in order. The first line makes the folder and opens the file, and is counted.
     */
    private static final class LineCostOnTheMainThread implements Check {
        private static final int LINES = 100;
        private final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        private LoopChecks.StandInCompanion standIn;
        private Path temporary;

        @Override
        public String id() {
            return "decision_log_line_cost_on_the_main_thread";
        }

        @Override
        public String claim() {
            return "A hundred decision-log lines, each with a whole snapshot, made and written on the main server "
                    + "thread, are each whole in the day's file in order; the median and the worst cost of one "
                    + "line are reported";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                try {
                    temporary = Files.createTempDirectory("hallonia-decision-log-cost");
                } catch (IOException cannot) {
                    throw new UncheckedIOException(cannot);
                }
                ending.onEnd(() -> deleteAll(temporary));
                standIn = LoopChecks.StandInCompanion.beside(arena);
                ending.onEnd(standIn.companion()::remove);
            });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                standIn.tick(arena);
                if (standIn.companion().presence() != Presence.HERE) {
                    return null;
                }
                return measure();
            });
        }

        private Outcome measure() {
            JavaPlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
            DecisionLogFile file = DecisionLogFile.in(temporary, new GsonJson(), plugin.getLogger()::warning);
            Snapshot snapshot = CompanionSnapshot.of(standIn.companion(), standIn.owner());
            long[] took = new long[LINES];
            for (int i = 0; i < LINES; i++) {
                long began = System.nanoTime();
                Map<String, Object> fields = new LinkedHashMap<>();
                fields.put("event_id", "1-" + (i + 1));
                fields.put("kind", "request");
                fields.put("version", 0L);
                fields.put("snapshot", snapshot.toMap());
                fields.put("words", Map.of("text", "come and look at this", "from", "owner", "cut", false));
                file.append(new LogLine(Instant.now().truncatedTo(ChronoUnit.MILLIS), LogLine.Kind.EVENT_MADE,
                        standIn.key(), LogLine.Tier.OWNER, fields));
                took[i] = System.nanoTime() - began;
            }
            file.close();
            List<Map<String, Object>> lines = linesIn(file.folder());
            List<Object> ids = lines.stream().map(line -> line.get("event_id")).toList();
            List<Object> expected = new ArrayList<>();
            for (int i = 1; i <= LINES; i++) {
                expected.add("1-" + i);
            }
            long[] sorted = took.clone();
            Arrays.sort(sorted);
            double median = (sorted[LINES / 2 - 1] + sorted[LINES / 2]) / 2.0 / 1000.0;
            long overAMillisecond = Arrays.stream(took).filter(nanos -> nanos > 1_000_000L).count();
            String measured = String.format(Locale.ROOT, "median %.1f us, ninetieth %.1f us, second worst %.1f us, "
                    + "worst %.1f us (the first line %.1f us); %d of %d lines over 1 ms", median, sorted[89] / 1000.0,
                    sorted[LINES - 2] / 1000.0, sorted[LINES - 1] / 1000.0, took[0] / 1000.0, overAMillisecond, LINES);
            boolean whole =
                    ids.equals(expected) && lines.stream().allMatch(line -> line.get("snapshot") instanceof Map);
            return whole ? Outcome.pass(measured) : Outcome.fail("lines in the file: " + ids + "; " + measured);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out: the stand-in companion's body never arrived");
        }
    }
}
