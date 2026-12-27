package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Presence;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Story S0.2.2 in the core, on a fake game: {@code give_order}'s checks in the loop contract's order (section 3), its
 * answer, versions and what an order does to queued events (section 6), the request a player types (criteria 10 and 14)
 * and "attached" (section 4). Expected values are read from the contract and the Epic 0 design, never from a run.
 */
class LoopOrderTest {
    private static final Duration WAIT = Duration.ofMillis(200);
    private static final Duration HAND_OFF = Duration.ofMillis(100);
    private static final String KEY = "owner-a";
    private static final String HEARD_YOU = "Ranger heard you and carries on as before.";

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, WAIT, HAND_OFF);
    private ExecutorService mainThread;

    @AfterEach
    void stopTheMainThread() {
        if (mainThread != null) {
            mainThread.shutdownNow();
        }
    }

    private String companionHere(String key) {
        game.candidates.add(key);
        return loop.companionMade(key, DecisionLines.Made.JOINED);
    }

    /** A request put on the queue directly, then delivered by a wait call; returns its event id. */
    private String deliveredRequest() {
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("words")));
        return delivered();
    }

    @SuppressWarnings("unchecked")
    private String delivered() {
        return (String) ((Map<String, Object>) loop.waitForEvent().get("event")).get("event_id");
    }

    private Map<String, Object> order(String eventId, String word, Object... arguments) {
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("event_id", eventId);
        inputs.put("word", word);
        for (int i = 0; i < arguments.length; i += 2) {
            inputs.put((String) arguments[i], arguments[i + 1]);
        }
        return loop.giveOrder(inputs);
    }

    private static Map<String, Object> answer(String outcome, long version) {
        return answer(outcome, List.of(), List.of(), version);
    }

    private static Map<String, Object> answer(String outcome, List<String> effects, List<String> said, long version) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("outcome", outcome);
        answer.put("effects", effects);
        answer.put("said_to_owner", said);
        answer.put("version", version);
        return answer;
    }

    /** Contract, section 1: version is left out for the two refusals that select no companion. */
    private static Map<String, Object> withNoVersion(String outcome) {
        Map<String, Object> answer = answer(outcome, 0L);
        answer.remove("version");
        return answer;
    }

    // ---- the checks every order meets, in their order (section 3) ----

    @Test
    void withNoCandidateTheOrderIsRefusedWithNoVersion() {
        assertEquals(withNoVersion("refused_no_companion"), order("1-1", "hold"));
        assertEquals(List.of(), game.applied);
    }

    @Test
    void withMoreThanOneCandidateTheOrderIsRefusedWithNoVersion() {
        companionHere("owner-a");
        companionHere("owner-b");
        assertEquals(withNoVersion("refused_more_than_one_companion"), order("1-1", "hold"));
        assertEquals(List.of(), game.applied);
    }

    @Test
    void anEventNeverDeliveredToThisCompanionIsUnknown() {
        String id = companionHere(KEY);
        assertEquals(answer("refused_unknown_event", 0L), order(id + "-9", "hold"));
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("queued, not delivered")));
        assertEquals(answer("refused_unknown_event", 0L), order(id + "-1", "hold"), "a queued event is not delivered");
        assertEquals(answer("refused_unknown_event", 0L), loop.giveOrder(Map.of("word", "hold")), "no event_id");
        assertEquals(List.of(), game.applied);
    }

    /** Section 6: an event of an earlier companion is unknown, though the new one's version is back at 0. */
    @Test
    void anEventOfAnEarlierCompanionIsUnknown() {
        companionHere(KEY);
        String old = deliveredRequest();
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        assertEquals(answer("refused_unknown_event", 0L), order(old, "hold"));
    }

    /** Open point d: one order per event; a second is refused, and not applied. */
    @Test
    void aSecondOrderForTheSameEventIsRefused() {
        companionHere(KEY);
        String id = deliveredRequest();
        assertEquals(answer("done", 1L), order(id, "hold"));
        assertEquals(answer("refused_second_order", 1L), order(id, "follow"));
        assertEquals(1, game.applied.size());
    }

    /** Open point d: "a refused order waits for the next event", so a refused order is the event's one order too. */
    @Test
    void anOrderAfterARefusedOneForTheSameEventIsASecondOrder() {
        companionHere(KEY);
        String id = deliveredRequest();
        assertEquals(answer("refused_unknown_word", 0L), order(id, "come"));
        assertEquals(answer("refused_second_order", 0L), order(id, "hold"));
        assertEquals(List.of(), game.applied);
    }

    /** Open point d: a stale refusal is the event's one order too, so the next order for it is a second order. */
    @Test
    void anOrderAfterAStaleRefusalIsASecondOrder() {
        companionHere(KEY);
        String id = deliveredRequest();
        loop.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
        assertEquals(answer("refused_stale", 1L), order(id, "hold"));
        assertEquals(answer("refused_second_order", 1L), order(id, "follow"));
        assertEquals(List.of(), game.applied);
    }

    /** The same after a refusal at the entry point: a bad argument, and the backlog full. */
    @Test
    void anOrderAfterARefusalAtTheEntryPointIsASecondOrder() {
        companionHere(KEY);
        for (Outcome refusal : List.of(Outcome.REFUSED_BAD_ARGUMENT, Outcome.REFUSED_BACKLOG_FULL,
                Outcome.REFUSED_ITEMS_IN_DOUBT)) {
            game.entryPoint = word -> new OrderResult(refusal, List.of(), List.of());
            String id = deliveredRequest();
            assertEquals(answer(refusal.wire(), 0L), order(id, "gather", "kind", "wood"));
            game.entryPoint = FakeGame::passing;
            assertEquals(answer("refused_second_order", 0L), order(id, "hold"), "after " + refusal.wire());
        }
        assertEquals(List.of(OrderWord.GATHER, OrderWord.GATHER, OrderWord.GATHER),
                game.applied.stream().map(FakeGame.Applied::word).toList());
    }

    /** E-05: an order whose event is older than the companion's version is discarded. */
    @Test
    void anOrderWhoseEventIsOlderThanTheVersionIsStale() {
        companionHere(KEY);
        String id = deliveredRequest();
        loop.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
        assertEquals(answer("refused_stale", 1L), order(id, "follow"));
        assertEquals(List.of(), game.applied);
    }

    @Test
    void theChecksComeInTheContractsOrder() {
        String companion = companionHere(KEY);
        assertEquals(answer("refused_unknown_event", 0L), order(companion + "-9", "come"), "unknown event before word");
        String first = deliveredRequest();
        order(first, "hold");
        assertEquals(answer("refused_second_order", 1L), order(first, "come"), "second order before word");
        String second = deliveredRequest();
        loop.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
        assertEquals(answer("refused_stale", 2L), order(second, "come"), "stale before word");
        String third = deliveredRequest();
        assertEquals(answer("refused_unknown_word", 2L), order(third, "come", "kind", 7L), "word before argument");
        assertEquals(1, game.applied.size());
    }

    /** Open point c: refused in the answer, the active order unchanged (nothing applied), the owner not told. */
    @Test
    void aWordOutsideTheListIsRefusedAndNothingIsApplied() {
        companionHere(KEY);
        for (String word : List.of("come", "craft", "fresh", "stop", "")) {
            String id = deliveredRequest();
            assertEquals(answer("refused_unknown_word", 0L), order(id, word), word);
        }
        assertEquals(List.of(), game.applied);
        assertEquals(List.of(), game.told);
    }

    /** The last two checks are the entry point's; their refusals pass through, and raise no version. */
    @Test
    void theEntryPointsRefusalsPassThroughAndRaiseNoVersion() {
        companionHere(KEY);
        for (Outcome refusal : List.of(Outcome.REFUSED_BAD_ARGUMENT, Outcome.REFUSED_UNLOADED, Outcome.REFUSED_NOT_ARRIVED,
                Outcome.REFUSED_BACKLOG_FULL, Outcome.REFUSED_ITEMS_IN_DOUBT)) {
            game.entryPoint = word -> new OrderResult(refusal, List.of(), List.of());
            String id = deliveredRequest();
            assertEquals(answer(refusal.wire(), 0L), order(id, "gather", "kind", "wood"));
        }
    }

    @Test
    void theWordAndItsOwnArgumentsReachTheEntryPoint() {
        companionHere(KEY);
        String id = deliveredRequest();
        order(id, "GATHER", "kind", "Crops", "count", 4L, "model", "a-model");
        assertEquals(List.of(new FakeGame.Applied(KEY, OrderWord.GATHER, Map.of("kind", "Crops", "count", 4L),
                game.applied.getFirst().thread())), game.applied);
    }

    // ---- the answer (section 1) and criterion 7 ----

    @Test
    void theAnswerNamesTheEntryPointsOutcomeEffectsAndLinesWithTheVersionAfter() {
        companionHere(KEY);
        game.entryPoint = word -> new OrderResult(Outcome.DONE,
                List.of(Effect.JOB_SET_ASIDE, Effect.WAITING_ERRAND_SET_ASIDE), List.of("first line", "second line"));
        String id = deliveredRequest();
        assertEquals(answer("done", List.of("job_set_aside", "waiting_errand_set_aside"), List.of("first line", "second line"), 1L),
                order(id, "follow"));
    }

    @Test
    void eachOutcomeAndEffectIsNamedByItsCode() {
        companionHere(KEY);
        game.entryPoint = word -> new OrderResult(Outcome.STARTS_AFTER_UNIT, List.of(Effect.WAITING_ERRAND_SET_ASIDE), List.of());
        assertEquals("starts_after_unit", order(deliveredRequest(), "gather", "kind", "wood").get("outcome"));
        game.entryPoint = word -> new OrderResult(Outcome.RESUMED, List.of(Effect.TOLD_OUT_OF_RANGE, Effect.TOLD_OUT_OF_RANGE),
                List.of());
        assertEquals(List.of("told_out_of_range", "told_out_of_range"), order(deliveredRequest(), "resume").get("effects"));
    }

    @Test
    void theModelNeverRefusesAnOrder() {
        companionHere(KEY);
        assertEquals("done", order(deliveredRequest(), "hold", "model", "m".repeat(80)).get("outcome"));
        assertEquals("done", order(deliveredRequest(), "follow", "model", 42L).get("outcome"));
    }

    // ---- versions (section 6) and criterion 5 ----

    @Test
    void everyOrderAppliedRaisesTheVersionByOne() {
        companionHere(KEY);
        assertEquals(1L, order(deliveredRequest(), "follow").get("version"));
        assertEquals(2L, order(deliveredRequest(), "hold").get("version"));
        assertEquals(3L, order(deliveredRequest(), "gather", "kind", "wood").get("version"));
        assertEquals(4L, order(deliveredRequest(), "resume").get("version"));
        loop.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
        assertEquals(5L, loop.version(KEY), "a typed order raises it too");
    }

    /** Contract, section 6 (Proposed): the version rises when the order is taken on, by outcome. */
    @Test
    void busyAndWaitingOutOfRangeRaiseTheVersionAndNothingWaitingDoesNot() {
        companionHere(KEY);
        game.entryPoint = word -> new OrderResult(Outcome.BUSY, List.of(), List.of("busy line"));
        assertEquals(1L, order(deliveredRequest(), "resume").get("version"));
        game.entryPoint = word -> new OrderResult(Outcome.WAITING_OUT_OF_RANGE, List.of(), List.of("far line"));
        assertEquals(2L, order(deliveredRequest(), "resume").get("version"));
        game.entryPoint = word -> new OrderResult(Outcome.NOTHING_WAITING, List.of(), List.of("nothing line"));
        assertEquals(2L, order(deliveredRequest(), "resume").get("version"));
        assertEquals(2L, loop.version(KEY));
    }

    /** N11 goes by the same rule: an order from the AI that comes to nothing leaves a queued request as it was. */
    @Test
    void anOrderThatComesToNothingLeavesQueuedEventsAsTheyWere() {
        companionHere(KEY);
        String id = deliveredRequest();
        loop.raise(KEY, new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.PACK_FULL, "pack full", "3 logs"));
        game.entryPoint = word -> new OrderResult(Outcome.NOTHING_WAITING, List.of(), List.of());
        order(id, "resume");
        assertEquals(List.of(EventKind.GOAL_FINISHED), loop.queued(KEY).stream().map(QueuedEvent::kind).toList());
    }

    @SuppressWarnings("unchecked")
    @Test
    void anEventCarriesTheVersionCurrentWhenItWasMade() {
        companionHere(KEY);
        order(deliveredRequest(), "hold");
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("after the order")));
        assertEquals(1L, ((Map<String, Object>) loop.waitForEvent().get("event")).get("version"));
    }

    /**
     * Section 6: a request queued when the AI's order raised the version is delivered with the new version and a fresh
     * snapshot, so the order for it is applied, not refused as stale.
     */
    @SuppressWarnings("unchecked")
    @Test
    void aRequestDeliveredRefreshedAfterAnAiOrderTakesItsOrder() {
        companionHere(KEY);
        String first = deliveredRequest();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("still waiting")));
        assertEquals(answer("done", 1L), order(first, "hold"));
        Map<String, Object> refreshed = (Map<String, Object>) loop.waitForEvent().get("event");
        assertEquals(1L, refreshed.get("version"));
        assertEquals(answer("done", 2L), order((String) refreshed.get("event_id"), "follow"));
    }

    // ---- criterion 3: NO_CHANGE ----

    @Test
    void noChangeRaisesNoVersionAndLeavesQueuedEventsAsTheyAre() {
        companionHere(KEY);
        String id = deliveredRequest();
        loop.raise(KEY, new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.COUNT_REACHED, "count reached", "8 logs"));
        assertEquals("no_change", order(id, "NO_CHANGE").get("outcome"));
        assertEquals(0L, loop.version(KEY));
        assertEquals(List.of(EventKind.GOAL_FINISHED), loop.queued(KEY).stream().map(QueuedEvent::kind).toList());
        assertEquals(List.of(OrderWord.NO_CHANGE), game.applied.stream().map(FakeGame.Applied::word).toList());
    }

    // ---- criterion 13: the line of open point n ----

    @Test
    void noChangeToARequestTellsTheOwnerOneLineAndTheAnswerCarriesIt() {
        companionHere(KEY);
        assertEquals(answer("no_change", List.of(), List.of(HEARD_YOU), 0L), order(deliveredRequest(), "no_change"));
        assertEquals(List.of(HEARD_YOU), game.told);
    }

    @Test
    void noChangeToAnyOtherEventSaysNothing() {
        companionHere(KEY);
        loop.raise(KEY, new EventDetail.NoRowMatches("unknown_word"));
        assertEquals(answer("no_change", 0L), order(delivered(), "NO_CHANGE"));
        loop.raise(KEY, new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.PACK_FULL, "pack full", "3 logs"));
        assertEquals(answer("no_change", 0L), order(delivered(), "NO_CHANGE"));
        loop.raise(KEY, new EventDetail.Timer());
        assertEquals(answer("no_change", 0L), order(delivered(), "NO_CHANGE"));
        assertEquals(List.of(), game.told);
    }

    /** Contract N8: a NO_CHANGE that fails a check is a refusal and says nothing. */
    @Test
    void aRefusedNoChangeSaysNothing() {
        String companion = companionHere(KEY);
        order(companion + "-9", "NO_CHANGE");
        String answered = deliveredRequest();
        order(answered, "hold");
        assertEquals("refused_second_order", order(answered, "NO_CHANGE").get("outcome"));
        String stale = deliveredRequest();
        loop.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
        assertEquals("refused_stale", order(stale, "NO_CHANGE").get("outcome"));
        game.entryPoint = word -> new OrderResult(Outcome.REFUSED_NOT_ARRIVED, List.of(), List.of());
        assertEquals("refused_not_arrived", order(deliveredRequest(), "NO_CHANGE").get("outcome"));
        assertEquals(List.of(), game.told);
    }

    // ---- what an order from the AI does to queued events (section 6; N5) ----

    @SuppressWarnings("unchecked")
    @Test
    void anOrderFromTheAiDropsAQueuedGoalFinishedAndRefreshesAQueuedRequest() {
        companionHere(KEY);
        String id = deliveredRequest();
        loop.raise(KEY, new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.OWNER_FAR, "owner far", "2 logs"));
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("still waiting")));
        order(id, "hold");
        assertEquals(List.of(EventKind.REQUEST), loop.queued(KEY).stream().map(QueuedEvent::kind).toList());
        Map<String, Object> event = (Map<String, Object>) loop.waitForEvent().get("event");
        assertEquals(1L, event.get("version"));
    }

    // ---- threads (G-08) and server_busy (section 6) ----

    @Test
    void theOrderIsAppliedOnTheMainServerThread() {
        mainThread = Executors.newSingleThreadExecutor(work -> new Thread(work, "the-main-thread"));
        game.mainThread = mainThread;
        companionHere(KEY);
        order(deliveredRequest(), "hold");
        assertEquals("the-main-thread", game.applied.getFirst().thread());
    }

    /**
     * Criterion 9 as a guard: work handed over that runs off the main server thread fails loudly, with an exception naming
     * the rule, and applies nothing; the event is not used up, so the same order may come again.
     */
    @Test
    void anOrderOffTheMainServerThreadFailsLoudlyAndAppliesNothing() {
        companionHere(KEY);
        String id = deliveredRequest();
        game.handOffRunsOffTheMainThread = true;
        IllegalStateException failed = assertThrows(IllegalStateException.class, () -> order(id, "hold"));
        assertTrue(failed.toString().contains("an order may be applied only on the main server thread"),
                "the text the listener logs for the call: " + failed);
        assertEquals(List.of(), game.applied);
        assertEquals(0L, loop.version(KEY));
        game.handOffRunsOffTheMainThread = false;
        assertEquals(answer("done", 1L), order(id, "hold"), "the event was not used up");
    }

    @Test
    void aBusyMainThreadAnswersServerBusyAppliesNothingAndTheSameOrderMayComeAgain() {
        companionHere(KEY);
        String id = deliveredRequest();
        game.mainThreadBusy = true;
        assertEquals(Map.of("refused", "server_busy"), order(id, "hold"));
        assertEquals(List.of(), game.applied);
        assertEquals(0L, loop.version(KEY));
        game.mainThreadBusy = false;
        assertEquals(answer("done", 1L), order(id, "hold"));
    }

    /** The main thread takes the work up only after the 2-second limit: it must not then apply it. */
    @Test
    void anOrderTheMainThreadReachesAfterTheLimitIsNotApplied() throws Exception {
        mainThread = Executors.newSingleThreadExecutor();
        game.mainThread = mainThread;
        companionHere(KEY);
        String id = deliveredRequest();
        game.onTheMainThreadFirst.set(() -> sleep(HAND_OFF.toMillis() * 3));
        assertEquals(Map.of("refused", "server_busy"), order(id, "hold"));
        mainThread.submit(() -> { }).get(5, TimeUnit.SECONDS);
        assertEquals(List.of(), game.applied, "applied after the answer said server_busy");
        assertEquals(answer("done", 1L), order(id, "hold"));
    }

    /**
     * The main thread begins the order within the limit, and the order itself outlasts it: the call waits for its end and
     * answers its real outcome and version, never {@code server_busy}, since the order was applied.
     */
    @Test
    void anOrderBegunInTimeThatOutlastsTheLimitAnswersItsRealOutcome() {
        mainThread = Executors.newSingleThreadExecutor();
        game.mainThread = mainThread;
        companionHere(KEY);
        String id = deliveredRequest();
        game.entryPoint = word -> {
            sleep(HAND_OFF.toMillis() * 3);
            return FakeGame.passing(word);
        };
        assertEquals(answer("done", 1L), order(id, "hold"));
        assertEquals(1, game.applied.size());
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- attached (section 4) ----

    @Test
    void attachedFromTheFirstWaitCallTheEndpointReceives() {
        assertFalse(loop.isAttached());
        assertEquals(Map.of("nothing_yet", true, "companion", "none"), loop.waitForEvent());
        assertTrue(loop.isAttached());
    }

    /** Settled for S0.2.2: endpoint-wide, it belongs to no companion; a fresh companion or the owner rejoining keeps it. */
    @Test
    void attachedSurvivesTheCompanionEndingAndANewOneBeingMade() {
        companionHere(KEY);
        loop.waitForEvent();
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        assertTrue(loop.isAttached());
    }

    // ---- the request (criteria 1, 10 and 14) ----

    /** A companion dead in the return goes on to the checks after presence as one here does ({@link AskRule#answer}). */
    static Stream<Presence> hereOrDead() {
        return Stream.of(Presence.HERE, Presence.DEAD);
    }

    @SuppressWarnings("unchecked")
    @ParameterizedTest
    @MethodSource("hereOrDead")
    void aRequestFromTheOneDrivenWithAnAiAttachedIsRaisedWithTheWordsTrimmed(Presence hereOrDead) {
        companionHere(KEY);
        loop.waitForEvent();
        loop.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
        assertEquals(AskRule.Answer.RAISED, loop.request(KEY, "  stay here while I look around ", hereOrDead));
        Map<String, Object> event = (Map<String, Object>) loop.waitForEvent().get("event");
        assertEquals("request", event.get("kind"));
        assertEquals(Map.of("text", "stay here while I look around", "from", "owner", "cut", false), event.get("words"));
        assertEquals(1L, event.get("version"));
    }

    /** Contract, section 2: the words are cut at 256 characters and marked cut. */
    @SuppressWarnings("unchecked")
    @ParameterizedTest
    @MethodSource("hereOrDead")
    void wordsLongerThan256CharactersAreCutAndMarked(Presence hereOrDead) {
        companionHere(KEY);
        loop.waitForEvent();
        loop.request(KEY, "w".repeat(300), hereOrDead);
        Map<String, Object> event = (Map<String, Object>) loop.waitForEvent().get("event");
        assertEquals(Map.of("text", "w".repeat(256), "from", "owner", "cut", true), event.get("words"));
    }

    /** Criterion 10, open point a2: with no AI attached nothing is kept, so an AI that attaches later gets nothing. */
    @ParameterizedTest
    @MethodSource("hereOrDead")
    void aRequestWithNoAiAttachedIsNotKept(Presence hereOrDead) {
        companionHere(KEY);
        assertEquals(AskRule.Answer.NO_AI_ATTACHED, loop.request(KEY, "come here", hereOrDead));
        assertEquals(List.of(), loop.queued(KEY));
        assertEquals(Map.of("nothing_yet", true, "companion", "here"), loop.waitForEvent());
    }

    /** Criterion 14: with the owner setting empty and two players online, neither companion is driven. */
    @ParameterizedTest
    @MethodSource("hereOrDead")
    void aRequestWithTwoCandidatesIsNotDrivenAndNotKept(Presence hereOrDead) {
        companionHere("owner-a");
        companionHere("owner-b");
        loop.waitForEvent();
        assertEquals(AskRule.Answer.NOT_DRIVEN, loop.request("owner-a", "come here", hereOrDead));
        assertEquals(List.of(), loop.queued("owner-a"));
    }

    /** Criterion 14: the owner setting names someone else, so this player's companion is no candidate. */
    @ParameterizedTest
    @MethodSource("hereOrDead")
    void aRequestFromACompanionThatIsNoCandidateIsNotDrivenAndNotKept(Presence hereOrDead) {
        companionHere("owner-b");
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        loop.waitForEvent();
        assertEquals(AskRule.Answer.NOT_DRIVEN, loop.request(KEY, "come here", hereOrDead));
        assertEquals(List.of(), loop.queued(KEY));
    }

    /** No silent failure: with no snapshot to be had, the request is not raised, nothing is queued, and the owner is told. */
    @ParameterizedTest
    @MethodSource("hereOrDead")
    void aRequestWithNoSnapshotToBeHadIsNotRaisedAndNothingIsQueued(Presence hereOrDead) {
        companionHere(KEY);
        loop.waitForEvent();
        game.noSnapshotOf.add(KEY);
        assertEquals(AskRule.Answer.NOT_RAISED, loop.request(KEY, "come here", hereOrDead));
        assertEquals(List.of(), loop.queued(KEY));
    }

    /** The same when the companion ends in the instant the request is raised, while its snapshot is taken. */
    @ParameterizedTest
    @MethodSource("hereOrDead")
    void aRequestForACompanionThatEndsAsItIsRaisedIsNotRaised(Presence hereOrDead) {
        companionHere(KEY);
        loop.waitForEvent();
        game.beforeEachSnapshot = () -> loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(AskRule.Answer.NOT_RAISED, loop.request(KEY, "come here", hereOrDead));
        assertEquals(List.of(), loop.queued(KEY));
    }

    @Test
    void noWordsOrNotArrivedRaiseNothing() {
        companionHere(KEY);
        loop.waitForEvent();
        assertEquals(AskRule.Answer.USAGE_LINE, loop.request(KEY, "   ", Presence.HERE));
        assertEquals(AskRule.Answer.WAITING_LINE, loop.request(KEY, "come here", Presence.NOT_ARRIVED));
        assertEquals(List.of(), loop.queued(KEY));
    }

    /** A companion away: "too far away" and nothing raised, with an AI attached and the companion the one driven. */
    @Test
    void awayRaisesNothing() {
        companionHere(KEY);
        loop.waitForEvent();
        assertEquals(AskRule.Answer.TOO_FAR_AWAY, loop.request(KEY, "come here", Presence.AWAY));
        assertEquals(List.of(), loop.queued(KEY));
    }
}
