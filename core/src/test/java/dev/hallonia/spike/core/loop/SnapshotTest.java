package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Presence;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The snapshot's wire form and the cuts of the loop contract's section 2. */
class SnapshotTest {
    private static final String LONG = "x".repeat(300);

    private static Snapshot.Companion companion(Presence presence, Snapshot.Job job, List<Snapshot.WaitingJob> waiting) {
        return new Snapshot.Companion("Ranger", presence, new Snapshot.Place("world", 1, 64, -2), 19.96, 20.0, 18,
                Snapshot.HungerState.FAST_HEALING, Snapshot.Order.HOLD, Snapshot.Walking.GOING_ROUND, job, waiting,
                Map.of("oak_log", 3), "iron_sword", "zombie");
    }

    private static Snapshot.Owner owner() {
        return new Snapshot.Owner(new Snapshot.Place("world", 4, 64, -2), 3.04, false, true);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> companionMap(Snapshot snapshot) {
        return (Map<String, Object>) snapshot.toMap().get("companion");
    }

    @Test
    void everyFieldIsInTheContractsFormWithNumbersToOneDecimal() {
        Snapshot snapshot = new Snapshot(companion(Presence.HERE, new Snapshot.Job("gather wood", "gathering wood", "3 of 8 logs"),
                List.of(new Snapshot.WaitingJob("gather crops", 12.345))), owner());
        Map<String, Object> companion = companionMap(snapshot);
        assertEquals("Ranger", companion.get("name"));
        assertEquals("alive", companion.get("state"));
        assertEquals(Map.of("world", "world", "x", 1, "y", 64, "z", -2), companion.get("at"));
        assertEquals(20.0, companion.get("health"));
        assertEquals(20.0, companion.get("max_health"));
        assertEquals(18, companion.get("food"));
        assertEquals("fast_healing", companion.get("hunger_state"));
        assertEquals("hold", companion.get("order"));
        assertEquals("going_round", companion.get("walking"));
        assertEquals(Map.of("name", "gather wood", "doing", "gathering wood", "progress", "3 of 8 logs"), companion.get("job"));
        assertEquals(List.of(Map.of("name", "gather crops", "blocks_from_owner", 12.3)), companion.get("waiting_jobs"));
        assertEquals(Map.of("oak_log", 3), companion.get("pack"));
        assertEquals("iron_sword", companion.get("held"));
        assertEquals("zombie", companion.get("fighting"));
        assertEquals(Map.of("at", Map.of("world", "world", "x", 4, "y", 64, "z", -2), "blocks_away", 3.0, "dead", false,
                "asleep", true), snapshot.toMap().get("owner"));
    }

    // ---- the companion's state on the wire: one word per presence (loop contract, section 2) ----

    @Test
    void notArrivedIsArriving() {
        assertEquals("arriving", Snapshot.stateWord(Presence.NOT_ARRIVED));
    }

    @Test
    void hereIsAlive() {
        assertEquals("alive", Snapshot.stateWord(Presence.HERE));
    }

    @Test
    void deadIsDead() {
        assertEquals("dead", Snapshot.stateWord(Presence.DEAD));
    }

    @Test
    void awayIsUnloaded() {
        assertEquals("unloaded", Snapshot.stateWord(Presence.AWAY));
    }

    /** The record's part is named for the one presence; the wire's key keeps the contract's name. */
    @Test
    void theWordIsWrittenUnderTheKeyState() {
        Map<String, Object> companion = companionMap(new Snapshot(companion(Presence.AWAY, null, List.of()), owner()));
        assertEquals("unloaded", companion.get("state"));
        assertFalse(companion.containsKey("presence"));
    }

    /** A null part is absent, as the record says, not a failure. */
    @Test
    void aNullPartIsLeftOut() {
        Snapshot noOwner = new Snapshot(companion(Presence.HERE, null, List.of()), null);
        assertEquals(Set.of("companion"), noOwner.toMap().keySet());
        Snapshot noCompanion = new Snapshot(null, owner());
        assertEquals(Set.of("owner"), noCompanion.toMap().keySet());
    }

    /** A waiting job in another world than its owner's has no distance, as owner.blocks_away has none then. */
    @Test
    void aWaitingJobWithNoDistanceHasNoBlocksFromOwner() {
        Snapshot snapshot = new Snapshot(companion(Presence.HERE, null,
                List.of(new Snapshot.WaitingJob("gather crops", (Double) null))), owner());
        assertEquals(List.of(Map.of("name", "gather crops")), companionMap(snapshot).get("waiting_jobs"));
    }

    @Test
    void atIsAbsentUnlessAlive() {
        for (Presence presence : List.of(Presence.NOT_ARRIVED, Presence.DEAD, Presence.AWAY)) {
            assertFalse(companionMap(new Snapshot(companion(presence, null, List.of()), owner())).containsKey("at"), presence.name());
        }
    }

    @Test
    void absentPartsAreLeftOutNotWrittenAsNull() {
        Snapshot.Companion bare = new Snapshot.Companion("Ranger", Presence.NOT_ARRIVED, null, null, null, 20,
                Snapshot.HungerState.STEADY, Snapshot.Order.FOLLOW, null, null, List.of(), Map.of(), null, null);
        Snapshot snapshot = new Snapshot(bare, new Snapshot.Owner(new Snapshot.Place("world", 0, 64, 0), null, false, false));
        Map<String, Object> companion = companionMap(snapshot);
        for (String absent : List.of("at", "health", "max_health", "walking", "job", "held", "fighting")) {
            assertFalse(companion.containsKey(absent), absent);
        }
        assertFalse(((Map<?, ?>) snapshot.toMap().get("owner")).containsKey("blocks_away"));
    }

    @Test
    void gameTextsLongerThan200EndInDotsInsideTheLimit() {
        Snapshot snapshot = new Snapshot(companion(Presence.HERE, new Snapshot.Job("gather wood", LONG, LONG), List.of()), owner());
        @SuppressWarnings("unchecked")
        Map<String, Object> job = (Map<String, Object>) companionMap(snapshot).get("job");
        String doing = (String) job.get("doing");
        assertEquals(200, doing.length());
        assertTrue(doing.endsWith("..."));
        assertEquals("x".repeat(197) + "...", job.get("progress"));
    }

    @Test
    void namesLongerThan64EndInDotsInsideTheLimit() {
        Snapshot.Companion named = new Snapshot.Companion(LONG, Presence.HERE, new Snapshot.Place(LONG, 0, 0, 0), 20.0,
                20.0, 20, Snapshot.HungerState.STEADY, Snapshot.Order.FOLLOW, null, null,
                List.of(new Snapshot.WaitingJob(LONG, 1.0)), Map.of(LONG, 1), LONG, LONG);
        Map<String, Object> companion = companionMap(new Snapshot(named, owner()));
        String cut = "x".repeat(61) + "...";
        assertEquals(cut, companion.get("name"));
        assertEquals(cut, ((Map<?, ?>) companion.get("at")).get("world"));
        assertEquals(cut, ((Map<?, ?>) ((List<?>) companion.get("waiting_jobs")).getFirst()).get("name"));
        assertEquals(Map.of(cut, 1), companion.get("pack"));
        assertEquals(cut, companion.get("held"));
        assertEquals(cut, companion.get("fighting"));
    }

    @Test
    void aGameTextAtItsLimitIsNotCut() {
        assertEquals("y".repeat(200), TextCut.game("y".repeat(200), TextCut.GAME_TEXT));
    }

    @Test
    void atMostNineWaitingJobsAreGiven_aFullBacklogAndTheOneKeptOverADeath() {
        List<Snapshot.WaitingJob> ten = Collections.nCopies(10, new Snapshot.WaitingJob("chores", 2.0));
        assertEquals(9, ((List<?>) companionMap(new Snapshot(companion(Presence.HERE, null, ten), owner()))
                .get("waiting_jobs")).size());
    }

    @Test
    void theOwnersWordsAreCutAt256AndMarkedCut() {
        PersonText words = PersonText.byOwner("w".repeat(300));
        assertEquals(256, words.text().length());
        assertTrue(words.cut());
        assertEquals(Map.of("text", "w".repeat(256), "from", "owner", "cut", true), words.toMap());
    }

    @Test
    void theOwnersWordsAt256AreNotCut() {
        PersonText words = PersonText.byOwner("w".repeat(256));
        assertFalse(words.cut());
        assertEquals(256, words.text().length());
    }

    @Test
    void aCutNeverSplitsACharacterWrittenAsTwo() {
        String text = "w".repeat(255) + "😀";
        PersonText words = PersonText.byOwner(text);
        assertEquals("w".repeat(255), words.text());
        assertTrue(words.cut());
    }

    @Test
    void anEventsGameTextsAreCutWhenItIsMade() {
        EventDetail.GoalFinished goal = new EventDetail.GoalFinished(LONG, EventDetail.ReasonCode.OWNER_FAR, LONG, LONG);
        assertEquals(64, goal.errand().length());
        assertEquals(200, goal.reason().length());
        assertEquals(200, goal.tally().length());
        assertEquals("owner_far", goal.fields().get("reason_code"));
        EventDetail noRow = new EventDetail.NoRowMatches(LONG);
        assertEquals(64, ((String) noRow.fields().get("what")).length());
    }
}
