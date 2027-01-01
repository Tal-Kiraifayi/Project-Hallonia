package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Decision log values the contract's section 5 fixes ("as the app sent them", "as it was sent"), on a fake game, with
 * the fixture of {@link DecisionLogTest}: one loop, one fake game, one companion for the owner key.
 */
class DecisionLogValuesTest {
    private static final Duration WAIT = Duration.ofMillis(50);
    private static final Duration HAND_OFF = Duration.ofMillis(20);
    private static final String KEY = "owner-a";

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, WAIT, HAND_OFF);

    private static Map<String, Object> client(String name, String version) {
        Map<String, Object> client = new LinkedHashMap<>();
        client.put("name", name);
        client.put("version", version);
        return client;
    }

    private void companionHere() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    private Map<String, Object> order(Object eventId, Object word) {
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("event_id", eventId);
        inputs.put("word", word);
        return loop.giveOrder(inputs);
    }

    private Map<String, Object> onlyLineOf(String kind) {
        List<Map<String, Object>> found = game.logged.stream().map(LogLine::toMap)
                .filter(line -> kind.equals(line.get("line"))).toList();
        assertEquals(1, found.size(), kind + " lines: " + found);
        return found.getFirst();
    }

    /**
     * Contract section 5, "client" (line 206): "{@code name} and {@code version} ... each {@code null} if not sent as
     * text". A version that is a number is null, and the name beside it stays; turning the number into text, or
     * dropping the whole client, fails.
     */
    @Test
    void aVersionThatIsNotTextIsNullAndTheNameStays() {
        loop.clientConnected(Map.of("name", "App", "version", 7L));
        assertEquals(client("App", null), onlyLineOf("client_connected").get("client"));
    }

    /** Contract section 5, "client" (line 206), as above: a name that is not text is null and the version stays. */
    @Test
    void aNameThatIsNotTextIsNullAndTheVersionStays() {
        loop.clientConnected(Map.of("name", false, "version", "1"));
        assertEquals(client(null, "1"), onlyLineOf("client_connected").get("client"));
    }

    /**
     * Contract section 5 (line 210): "{@code word} ... as given ... a value that is not text is written as it was sent"
     * (GiveOrderCall.java:18-19, givenWord). A word dropped, turned into text or logged only when it is a known word
     * fails.
     */
    @Test
    void aWordThatIsNotTextIsWrittenAsSent_onTheOrderReceivedLine() {
        companionHere();
        order("1-9", 42L);
        assertEquals(42L, onlyLineOf("order_received").get("word"));
    }
}
