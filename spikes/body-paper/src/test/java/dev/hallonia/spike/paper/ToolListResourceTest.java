package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.hallonia.spike.core.loop.Effect;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.LogLine;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopGame;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.McpProtocol;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.core.loop.Tool;
import dev.hallonia.spike.core.loop.ToolEntries;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/**
 * The served {@code tools/list} against the repository's tool list file ({@code ai/loop-tools.json}, the source of the
 * words): the file's entries for the tools that exist, unchanged and in the file's order. The file is parsed with the
 * adapter's Gson and handed to the core as the plugin hands it.
 */
class ToolListResourceTest {
    /** The four tools of the loop contract's section 1; {@code stop}, the last, since S0.2.4. */
    private static final List<String> TOOLS_OF_THIS_STORY =
            List.of("wait_for_event", "give_order", "get_status", "stop");

    /** A game with no companion; tools/list touches none. */
    private static final LoopGame NO_GAME = new LoopGame() {
        @Override
        public List<String> candidates() {
            return List.of();
        }

        @Override
        public Optional<Snapshot> snapshot(String companionKey) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public OrderResult applyOrder(String companionKey, OrderWord word, Map<String, Object> arguments) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public String tellOwner(String companionKey, OwnerLine line) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public boolean leave(String companionKey) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public void askOwner(String companionKey, Escalation.Asked.TheOwner asked) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public <T> Future<T> onMainThread(Callable<T> work) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public boolean isMainServerThread() {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public Instant now() {
            return Instant.EPOCH;
        }

        @Override
        public void log(LogLine line) {
            throw new IllegalStateException("not asked in this test");
        }
    };

    private static List<?> fileEntries() throws IOException {
        Path file = Path.of(System.getProperty("hallonia.loopTools"));
        return ToolListResource.entries(new GsonJson().parse(Files.readString(file)));
    }

    @Test
    void toolsListServesTheFilesEntriesForTheToolsThatExistUnchangedAndInTheFilesOrder() throws IOException {
        List<?> file = fileEntries();
        List<Tool> tools = Tool.of(Loop.of(NO_GAME, LoopSettings.DEFAULTS));
        McpProtocol protocol = new McpProtocol(tools, ToolEntries.served(file, tools), "test", new GsonJson(), line -> { });
        Map<String, Object> reply = protocol.handle(Map.of("jsonrpc", "2.0", "id", 1L, "method", "tools/list")).body();
        List<?> expected = file.stream()
                .filter(entry -> TOOLS_OF_THIS_STORY.contains(((Map<?, ?>) entry).get("name")))
                .toList();
        assertEquals(Map.of("tools", expected), reply.get("result"));
        assertEquals(TOOLS_OF_THIS_STORY, expected.stream().map(entry -> ((Map<?, ?>) entry).get("name")).toList());
    }

    /**
     * The codes {@code give_order}'s description names are exactly the outcomes and effects the game answers with, no
     * more and no fewer: the outcomes between "outcome is one code:" and ". effects lists", the effects between "any of"
     * and ". said_to_owner". Every word there must be a code, so prose slipped into the list fails too.
     */
    @Test
    void giveOrdersDescriptionNamesExactlyTheOutcomesAndEffects() throws IOException {
        String description = (String) fileEntries().stream()
                .map(entry -> (Map<?, ?>) entry)
                .filter(entry -> "give_order".equals(entry.get("name")))
                .findFirst()
                .orElseThrow()
                .get("description");
        List<String> outcomes = codesIn(between(description, "outcome is one code: ", ". effects lists")
                .replace("; or a refusal that applies nothing: ", ", "));
        List<String> effects = codesIn(between(description, "effects lists, in the order they happened, any of ", ". said_to_owner"));
        assertEquals(wires(Arrays.stream(Outcome.values()).map(Outcome::wire).toList()), wires(outcomes), "outcomes");
        assertEquals(wires(Arrays.stream(Effect.values()).map(Effect::wire).toList()), wires(effects), "effects");
    }

    private static String between(String text, String start, String end) {
        int from = text.indexOf(start);
        int to = text.indexOf(end, from + start.length());
        assertTrue(from >= 0 && to > from, "the description has no \"" + start + "\" ... \"" + end + "\": " + text);
        return text.substring(from + start.length(), to);
    }

    /** A list written "a, b or c": each item, which must be a code, lower case with underscores. */
    private static List<String> codesIn(String list) {
        List<String> codes = Arrays.stream(list.replace(" or ", ", ").split(", ")).map(String::trim).toList();
        codes.forEach(code -> assertTrue(code.matches("[a-z]+(_[a-z]+)*"), "not a code: \"" + code + "\" in " + list));
        return codes;
    }

    /** As a set, after checking that no name is given twice. */
    private static Set<String> wires(List<String> names) {
        Set<String> once = new HashSet<>(names);
        assertEquals(names.size(), once.size(), "a name given twice: " + names);
        return once;
    }

    /**
     * The text the endpoint writes, against the raw file text: each parsed on its own into Gson's tree, so the endpoint's
     * own reading and writing are not on both sides of the comparison.
     */
    @Test
    void theServedTextEqualsTheFilesEntriesReadSeparately() throws IOException {
        List<Tool> tools = Tool.of(Loop.of(NO_GAME, LoopSettings.DEFAULTS));
        GsonJson json = new GsonJson();
        McpProtocol protocol = new McpProtocol(tools, ToolEntries.served(fileEntries(), tools), "test", json, line -> { });
        String servedText = json.write(protocol.handle(Map.of("jsonrpc", "2.0", "id", 1L, "method", "tools/list")).body());
        JsonElement served = JsonParser.parseString(servedText).getAsJsonObject().getAsJsonObject("result").get("tools");
        JsonArray expected = new JsonArray();
        String raw = Files.readString(Path.of(System.getProperty("hallonia.loopTools")));
        JsonParser.parseString(raw).getAsJsonObject().getAsJsonArray("tools").forEach(entry -> {
            if (TOOLS_OF_THIS_STORY.contains(entry.getAsJsonObject().get("name").getAsString())) {
                expected.add(entry);
            }
        });
        assertEquals(expected, served);
    }
}
