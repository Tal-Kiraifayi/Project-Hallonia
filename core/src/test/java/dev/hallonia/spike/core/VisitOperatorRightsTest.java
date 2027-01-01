package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the rule's table in the VisitOperatorRights Javadoc, which is the design of docs/known-issues.md
 * HAL-DEF-5, and its five settled cases. Ids are made up for the test; none is a real player's.
 */
class VisitOperatorRightsTest {
    private static final UUID A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-4000-8000-00000000000c");
    private static final Map<UUID, String> NAMES = Map.of(A, "A", B, "B", C, "C");

    private List<String> calls;
    private List<String> notes;
    private List<String> troubles;
    private FakeKeptIds record;
    private FakeOperatorRights game;
    private VisitOperatorRights rule;

    @BeforeEach
    void aRuleOnThisMachineOnly() {
        calls = new ArrayList<>();
        notes = new ArrayList<>();
        troubles = new ArrayList<>();
        record = new FakeKeptIds(calls, NAMES);
        game = new FakeOperatorRights(calls, NAMES);
        rule = newRule(true);
    }

    /** A rule over the same record and the same game, as the next start of the server makes it. */
    private VisitOperatorRights newRule(boolean onThisMachineOnly) {
        return new VisitOperatorRights(onThisMachineOnly, record, game, notes::add, troubles::add);
    }

    /** A record left by an earlier run that took nothing back: created directly, as a hard stop leaves it. */
    private void leftByAnEarlierRun(UUID... players) {
        for (UUID player : players) {
            record.onDisk.add(player);
            game.operators.add(player);
        }
    }

    // Giving the right

    @Test
    void theIdIsOnDiskBeforeTheRightIsGiven() {
        rule.joined(A, false);
        assertEquals(List.of("read", "write [A]", "give A"), calls);
        assertEquals(Set.of(A), game.operators);
    }

    @Test
    void noRightIsGivenWhenTheRecordCannotBeWritten() {
        record.failWrites();
        assertDoesNotThrow(() -> rule.joined(A, false));
        assertFalse(game.operators.contains(A));
        assertFalse(calls.contains("give A"));
        assertEquals(1, troubles.size());
    }

    @Test
    void whenGivingFailsTheIdStaysRecordedWithOneLine() {
        game.refuseGiving();
        assertDoesNotThrow(() -> rule.joined(A, false));
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void aPlayerWhoIsAlreadyAnOperatorIsLeftAlone() {
        game.operators.add(A);
        rule.joined(A, true);
        assertEquals(List.of(), calls);
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void aPlayerTheDemoGaveNothingKeepsTheirRightAtQuit() {
        game.operators.add(A);
        rule.joined(A, true);
        rule.left(A);
        assertTrue(game.operators.contains(A));
        assertFalse(calls.contains("take back A"));
    }

    @Test
    void noRightIsGivenWhenTheServerIsNotOnThisMachineOnly() {
        rule = newRule(false);
        rule.joined(A, false);
        assertEquals(List.of(), calls);
        assertTrue(game.operators.isEmpty());
    }

    @Test
    void thisRunsMemoryNeverAllowsAGrant() {
        rule.joined(A, false);
        game.operators.remove(A);
        record.failReads();
        rule.joined(A, false);
        assertFalse(game.operators.contains(A));
        assertEquals(1, troubles.size());
    }

    // Taking it back at quit

    @Test
    void theRightIsTakenBackBeforeTheIdLeavesTheRecord() {
        rule.joined(A, false);
        calls.clear();
        rule.left(A);
        assertEquals(List.of("read", "take back A", "write []"), calls);
        assertTrue(game.operators.isEmpty());
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void theIdStaysRecordedWhenTakingBackFails() {
        rule.joined(A, false);
        game.refuseTakingBack();
        rule.left(A);
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void whenTheIdCannotBeClearedItStaysWithOneLine() {
        rule.joined(A, false);
        record.failWrites();
        rule.left(A);
        assertFalse(game.operators.contains(A));
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void anUnreadableRecordAtQuitStillTakesBackARightGivenThisRun() {
        rule.joined(A, false);
        record.failReads();
        calls.clear();
        rule.left(A);
        assertFalse(game.operators.contains(A));
        assertEquals(List.of("read", "take back A"), calls);
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void anUnreadableRecordAtQuitTakesNothingBackForAnIdNotGivenThisRun() {
        leftByAnEarlierRun(A);
        record.failReads();
        rule.left(A);
        assertTrue(game.operators.contains(A));
        assertFalse(calls.contains("take back A"));
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void anIdThisRunGaveIsTakenBackAtQuitEvenIfTheRecordLostIt() {
        rule.joined(A, false);
        record.onDisk.clear();
        rule.left(A);
        assertFalse(game.operators.contains(A));
    }

    @Test
    void aRecordedPlayerWhoJoinsAsAnOperatorIsTakenBackAtQuit() {
        leftByAnEarlierRun(A);
        rule.joined(A, true);
        assertFalse(calls.contains("give A"));
        assertFalse(calls.stream().anyMatch(call -> call.startsWith("write")));
        rule.left(A);
        assertFalse(game.operators.contains(A));
        assertTrue(record.onDisk.isEmpty());
    }

    // At start, and when the plugin stops

    @Test
    void atStartEveryRecordedIdIsTakenBackAndCleared() {
        leftByAnEarlierRun(A, B);
        rule.reconcile();
        assertTrue(game.operators.isEmpty());
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void atStartAnIdWhoseRightCannotBeTakenBackStaysForTheNextStart() {
        leftByAnEarlierRun(A);
        game.refuseTakingBack();
        rule.reconcile();
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void aHardStopLeavesNoRightAfterTheNextStart() {
        rule.joined(A, false);
        assertTrue(game.operators.contains(A));
        // The server is killed: neither a quit nor the plugin's stop. The rule is thrown away.
        VisitOperatorRights afterTheStop = newRule(true);
        afterTheStop.reconcile();
        assertFalse(game.operators.contains(A));
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void anUnreadableRecordAtStartTakesNothingBackAndJoinsGiveNothing() {
        leftByAnEarlierRun(A);
        record.failReads();
        rule.reconcile();
        assertTrue(game.operators.contains(A));
        assertFalse(calls.stream().anyMatch(call -> call.startsWith("write")));
        assertEquals(1, troubles.size());
        rule.joined(B, false);
        assertFalse(game.operators.contains(B));
        assertEquals(Set.of(A), record.onDisk);
    }

    @Test
    void stoppingTakesBackEveryRecordedIdWhateverTheAddress() {
        leftByAnEarlierRun(A, B);
        rule = newRule(false);
        rule.joined(C, false);
        rule.stopping();
        assertTrue(game.operators.isEmpty());
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void stoppingWithAnUnreadableRecordTakesBackThisRunsRightsAndLeavesTheFile() {
        rule.joined(A, false);
        leftByAnEarlierRun(B);
        record.failReads();
        rule.stopping();
        assertFalse(game.operators.contains(A));
        assertTrue(game.operators.contains(B));
        assertEquals(Set.of(A, B), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void aRightRefusedForAnIdOnlyThisRunRememberedIsWrittenBackIntoTheRecord() {
        rule.joined(A, false);
        // The record lost the id some other way (created directly): only this run's memory still holds it.
        record.onDisk.clear();
        game.refuseTakingBack();
        rule.left(A);
        assertTrue(game.operators.contains(A));
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    @Test
    void reconcilingTakesBackWhenTheServerIsNotOnThisMachineOnly() {
        leftByAnEarlierRun(A);
        newRule(false).reconcile();
        assertFalse(game.operators.contains(A));
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void aQuitForAnIdNeverRecordedDoesNothingAndWritesNoLine() {
        rule.left(A);
        assertFalse(calls.contains("take back A"));
        assertFalse(calls.stream().anyMatch(call -> call.startsWith("write")));
        assertEquals(List.of(), notes);
        assertEquals(List.of(), troubles);
    }

    @Test
    void theSamePlayerJoiningTwiceIsRecordedOnceAndTakenBackOnce() {
        rule.joined(A, false);
        rule.joined(A, false);
        assertEquals(Set.of(A), record.onDisk);
        assertTrue(game.operators.contains(A));
        assertEquals(List.of(), troubles);
        rule.left(A);
        assertFalse(game.operators.contains(A));
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void aRecordUnreadableAtStartAndReadableLaterGivesAgainAndTakesTheOldIdsBackAtTheStop() {
        leftByAnEarlierRun(A);
        record.failReads();
        rule.reconcile();
        assertTrue(game.operators.contains(A));
        record.mendReads();
        rule.joined(B, false);
        assertTrue(game.operators.contains(B));
        assertEquals(Set.of(A, B), record.onDisk);
        rule.stopping();
        assertTrue(game.operators.isEmpty());
        assertTrue(record.onDisk.isEmpty());
    }

    @Test
    void anUncheckedFailureOfTheRecordAtJoinGivesNothingAndTheJoinGoesOn() {
        record.failUnchecked();
        assertDoesNotThrow(() -> rule.joined(A, false));
        assertFalse(game.operators.contains(A));
        assertFalse(calls.contains("give A"));
        assertEquals(1, troubles.size());
    }

    @Test
    void anUncheckedFailureOfTheRecordAtQuitStillTakesBackThisRunsRight() {
        rule.joined(A, false);
        record.failUnchecked();
        assertDoesNotThrow(() -> rule.left(A));
        assertFalse(game.operators.contains(A));
        assertEquals(Set.of(A), record.onDisk);
        assertEquals(1, troubles.size());
    }

    // Log lines

    @Test
    void troubleLinesNameTheKindOfFailureAndNeverItsMessage() {
        record.failWrites();
        rule.joined(A, false);
        record.failUnchecked();
        rule.joined(B, false);
        assertEquals(2, troubles.size());
        assertTrue(troubles.get(0).contains("IOException"), "no failure kind in: " + troubles.get(0));
        assertTrue(troubles.get(1).contains("IllegalStateException"), "no failure kind in: " + troubles.get(1));
        assertTrue(troubles.stream().noneMatch(line -> line.contains(FakeKeptIds.MESSAGE)), "a line carries a message");
    }

    @Test
    void aRefusalByTheGameIsNamedByItsKind() {
        game.refuseGiving();
        rule.joined(A, false);
        assertEquals(1, troubles.size());
        assertTrue(troubles.getFirst().contains("IllegalStateException"), "no failure kind in: " + troubles.getFirst());
        assertFalse(troubles.getFirst().contains("told to refuse"), "the line carries the message");
    }

    @Test
    void linesGiveCountsAndNeverAnId() {
        leftByAnEarlierRun(A);
        rule.reconcile();
        rule.joined(B, false);
        game.refuseTakingBack();
        rule.left(B);
        record.failWrites();
        rule.joined(C, false);
        record.failReads();
        rule.stopping();
        List<String> lines = new ArrayList<>(notes);
        lines.addAll(troubles);
        assertTrue(troubles.size() >= 3, "too few trouble lines to judge: " + troubles);
        for (UUID player : List.of(A, B, C)) {
            assertTrue(lines.stream().noneMatch(line -> line.contains(player.toString())), "a line names an id: " + lines);
        }
    }
}
