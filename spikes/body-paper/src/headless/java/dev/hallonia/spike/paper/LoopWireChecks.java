package dev.hallonia.spike.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.PersonText;
import dev.hallonia.spike.core.loop.QueueChange;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Two things an AI app meets that the first seven checks did not prove on a server (review F3): the tool list's words
 * as the endpoint serves them, against the repository's own file; and a queued request delivered after an order from
 * the AI, refreshed through the real main-thread hand-off.
 */
final class LoopWireChecks {
    /** The repository's tool list file, passed to the server by the Gradle task; never the copy in the plugin jar. */
    static final String TOOL_FILE_PROPERTY = "hallonia.loopTools";
    private static final Set<String> SERVED_TOOLS = Set.of("wait_for_event", "get_status");

    private LoopWireChecks() {
    }

    static List<Check> all() {
        return List.of(new ToolsListMatchesTheFile(), new RefreshedRequestAfterAnAiOrder());
    }

    private static final class ToolsListMatchesTheFile implements Check {
        private CompletableFuture<Check.Outcome> result;
        private String problem;

        @Override
        public String id() {
            return "loop_tools_list_matches_the_file";
        }

        @Override
        public String claim() {
            return "tools/list over HTTP serves wait_for_event and get_status word for word as ai/loop-tools.json in the "
                    + "repository has them, in the file's order";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            AiLoop loop = LoopChecks.pluginsLoop();
            String file = System.getProperty(TOOL_FILE_PROPERTY);
            if (loop == null) {
                problem = "the plugin's AI loop did not start";
            } else if (file == null) {
                problem = "the repository's tool list file was not given (-D" + TOOL_FILE_PROPERTY + ")";
            } else {
                int port = loop.settings().port();
                result = LoopHttp.inTheBackground(() -> compare(port, Path.of(file)));
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (problem != null) {
                return Outcome.fail(problem);
            }
            return result.isDone() ? result.join() : null;
        }

        /** Both sides parsed separately into Gson's own tree, which compares every word and number exactly. */
        private static Outcome compare(int port, Path file) {
            JsonArray expected = new JsonArray();
            try {
                JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonArray("tools").forEach(entry -> {
                    if (SERVED_TOOLS.contains(entry.getAsJsonObject().get("name").getAsString())) {
                        expected.add(entry);
                    }
                });
            } catch (IOException | RuntimeException unreadable) {
                return Outcome.fail("the repository's file could not be read: " + unreadable);
            }
            LoopHttp.Answer answer = LoopHttp.sendNow(port,
                    LoopHttp.post(port, "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}"));
            if (answer.status() != 200) {
                return Outcome.fail("tools/list answered HTTP " + answer.status() + " " + answer.body());
            }
            JsonElement served = JsonParser.parseString(answer.body()).getAsJsonObject().getAsJsonObject("result").get("tools");
            List<String> names = new ArrayList<>();
            served.getAsJsonArray().forEach(entry -> names.add(entry.getAsJsonObject().get("name").getAsString()));
            return expected.equals(served)
                    ? Outcome.pass("served " + names + ", equal to the file's entries, " + expected.toString().length()
                            + " characters of JSON")
                    : Outcome.fail("served " + served + " / the file's " + expected);
        }
    }

    private static final class RefreshedRequestAfterAnAiOrder extends ScriptedCompanionCheck {
        /** Unhurt at 17 food it does not eat (hunger_eats_bread), so the level holds until the snapshot is taken. */
        private static final int FOOD_AFTER_THE_ORDER = 17;
        private AiLoop loop;
        private boolean registered;
        private String raisedId;
        private Object raisedAt;
        private Object raisedFood;
        private CompletableFuture<LoopHttp.Answer> waitCall;

        @Override
        public String id() {
            return "loop_refreshed_request_after_ai_order";
        }

        @Override
        public String claim() {
            return "A request queued before an order from the AI comes back from wait_for_event with the new version, a "
                    + "snapshot taken at delivery through the main-thread hand-off, and the time it was made unchanged";
        }

        @Override
        public int timeoutTicks() {
            return 1600;
        }

        @Override
        public void start(Arena arena) {
            loop = LoopChecks.pluginsLoop();
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (loop == null) {
                return Outcome.fail("the plugin's AI loop did not start");
            }
            if (!registered) {
                if (!LoopChecks.Turn.take(this)) {
                    return null;
                }
                loop.companions().made(owner.id(), "stand-in", companion, owner);
                registered = true;
            }
            if (waitCall == null) {
                if (body() == null || tick < 10) {
                    return null;
                }
                return raiseThenOrderThenWait();
            }
            if (!waitCall.isDone()) {
                return null;
            }
            Outcome outcome = judge(waitCall.join());
            end();
            return outcome;
        }

        @SuppressWarnings("unchecked")
        private Outcome raiseThenOrderThenWait() {
            Optional<QueueChange> raised = loop.loop().raise(owner.id().toString(),
                    new EventDetail.Request(PersonText.byOwner("come and look at this")));
            if (raised.isEmpty()) {
                end();
                return Outcome.fail("the request was not raised");
            }
            Map<String, Object> made = raised.get().event().toMap();
            raisedId = (String) made.get("event_id");
            raisedAt = made.get("made_at");
            raisedFood = ((Map<String, Object>) ((Map<String, Object>) made.get("snapshot")).get("companion")).get("food");
            companion.hunger().set(FOOD_AFTER_THE_ORDER, 0.0F);
            loop.loop().aiOrderRaisedVersion(owner.id().toString());
            int port = loop.settings().port();
            waitCall = LoopHttp.send(port, LoopHttp.post(port, LoopHttp.toolCall("wait_for_event")));
            return null;
        }

        @SuppressWarnings("unchecked")
        private Outcome judge(LoopHttp.Answer answer) {
            if (answer.status() != 200) {
                return Outcome.fail("wait_for_event answered HTTP " + answer.status() + " " + answer.body());
            }
            Map<String, Object> tool = LoopHttp.toolAnswer(answer);
            if (!(tool.get("event") instanceof Map<?, ?> eventMap)) {
                return Outcome.fail("no event: " + tool);
            }
            Map<String, Object> event = (Map<String, Object>) eventMap;
            Object food = ((Map<String, Object>) ((Map<String, Object>) event.get("snapshot")).get("companion")).get("food");
            List<String> wrong = new ArrayList<>();
            if (!raisedId.equals(event.get("event_id"))) {
                wrong.add("event_id " + event.get("event_id") + ", raised as " + raisedId);
            }
            if (!(event.get("version") instanceof Long version && version == 1L)) {
                wrong.add("version " + event.get("version"));
            }
            if (!raisedAt.equals(event.get("made_at"))) {
                wrong.add("made_at " + event.get("made_at") + ", made at " + raisedAt);
            }
            if (!(food instanceof Long level && level == FOOD_AFTER_THE_ORDER)) {
                wrong.add("snapshot food " + food + ", not the " + FOOD_AFTER_THE_ORDER + " set after the order");
            }
            String found = "event " + raisedId + " made " + raisedAt + " with food " + raisedFood + "; delivered with version "
                    + event.get("version") + ", made_at " + event.get("made_at") + ", food " + food;
            return wrong.isEmpty() ? Outcome.pass(found) : Outcome.fail("wrong: " + wrong + " / " + found);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            end();
            return Outcome.fail("timed out");
        }

        private void end() {
            if (registered) {
                loop.companions().ended(owner.id());
                registered = false;
            }
            companion.remove();
            LoopChecks.Turn.release(this);
        }
    }
}
