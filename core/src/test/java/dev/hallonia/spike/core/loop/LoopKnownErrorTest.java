package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.KnownError;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * What the AI app is told of a companion that did not come, or whose body a known error keeps out: the error's code and
 * what to do, under "error", beside the answer it has always had (loop contract, section 1, "Why there is no companion").
 */
class LoopKnownErrorTest {
    private static final String KEY = "owner-a";
    private static final Map<String, Object> UNKNOWN = Map.of("code", "unknown",
            "do", "the owner leaves and joins again; if it comes back, start the server again and report it with its"
                    + " stack trace");

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, Duration.ofMillis(50), Duration.ofMillis(100));

    private Map<String, Object> order(String eventId) {
        return loop.giveOrder(Map.of("event_id", eventId, "word", "hold"));
    }

    private void companionHere() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    private static Map<String, Object> with(Map<String, Object> answer, Map<String, Object> error) {
        Map<String, Object> both = new HashMap<>(answer);
        both.put("error", error);
        return both;
    }

    @Test
    void eachAnswerThatThereIsNoCompanionSaysWhy() {
        Map<String, Object> status = loop.getStatus();
        Map<String, Object> order = order("1-1");
        Map<String, Object> wait = loop.waitForEvent();
        loop.didNotCome(KEY, KnownError.UNKNOWN);
        assertAll(
                () -> assertEquals(Map.of("refused", "no_companion"), status),
                () -> assertEquals(with(status, UNKNOWN), loop.getStatus()),
                () -> assertEquals(with(order, UNKNOWN), order("1-1")),
                () -> assertEquals(with(wait, UNKNOWN), loop.waitForEvent()));
    }

    @Test
    void theReasonIsGoneOnceTheOwnerLeavesOrACompanionIsMade() {
        loop.didNotCome(KEY, KnownError.UNKNOWN);
        loop.leftWithNobody(KEY);
        assertEquals(Map.of("refused", "no_companion"), loop.getStatus());

        loop.didNotCome(KEY, KnownError.UNKNOWN);
        companionHere();
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(Map.of("refused", "no_companion"), loop.getStatus());
    }

    @Test
    void ofTwoOwnersWithNobodyTheLatestToldIsTheReason() {
        loop.didNotCome(KEY, KnownError.UNKNOWN);
        loop.didNotCome("owner-b", KnownError.UNKNOWN);
        loop.didNotCome(KEY, KnownError.EARLIER_BODY);
        assertEquals("earlier-body", ((Map<?, ?>) loop.getStatus().get("error")).get("code"));
    }

    /** One companion is there to act on: another owner's trouble is not its reason. */
    @Test
    void withACompanionThereAnotherOwnersErrorIsNotTold() {
        companionHere();
        loop.didNotCome("owner-b", KnownError.UNKNOWN);
        assertEquals(List.of("snapshot"), List.copyOf(loop.getStatus().keySet()));
    }

    @Test
    void aRefusedBodyIsToldWithTheSnapshotAndWithAnOrderRefusedForIt() {
        companionHere();
        game.error = KnownError.BODY_REFUSED;
        game.entryPoint = word -> new OrderResult(Outcome.REFUSED_NOT_ARRIVED, List.of(), List.of());
        Map<String, Object> error = Map.of("code", "body-refused", "do", KnownError.BODY_REFUSED.action());
        assertEquals(error, loop.getStatus().get("error"));

        Map<String, Object> order = order(requestDelivered());
        assertEquals("refused_not_arrived", order.get("outcome"));
        assertEquals(error, order.get("error"));
    }

    @Test
    void anOrderThatIsTakenOnSaysNothingOfAnError() {
        companionHere();
        game.error = KnownError.BODY_REFUSED;
        assertEquals(List.of("outcome", "effects", "said_to_owner", "version"),
                List.copyOf(order(requestDelivered()).keySet()));
    }

    private String requestDelivered() {
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("words")));
        return (String) ((Map<?, ?>) loop.waitForEvent().get("event")).get("event_id");
    }
}
