package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopGame;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.McpProtocol;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.core.loop.Tool;
import dev.hallonia.spike.core.loop.ToolEntries;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/**
 * The served {@code tools/list} against the repository's tool list file ({@code ai/loop-tools.json}, the source of the
 * words): the file's entries for the tools that exist, unchanged and in the file's order. The file is parsed with the
 * adapter's Gson and handed to the core as the plugin hands it.
 */
class ToolListResourceTest {
    private static final List<String> TOOLS_OF_THIS_STORY = List.of("wait_for_event", "give_order", "get_status");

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
