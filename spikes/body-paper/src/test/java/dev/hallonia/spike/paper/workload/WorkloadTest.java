package dev.hallonia.spike.paper.workload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.RespawnPoint;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/**
 * A follow or hold that waits for the seed of a harvested plot, and what is asked after it (heuristic F2): carried out
 * once the seed is back, in the order given, each as if nothing had waited. And the companion events table's rows for a
 * far owner (3 and 3a) and for an errand that ended with jobs waiting (5 and 5a): the workload does what its table
 * answers, the core's or one of the test's own. Places have no world.
 */
class WorkloadTest {
    private final Listener owner = new Listener();
    private final Job crops = new Job("gather crops");
    private final List<String> said = new ArrayList<>();
    private final List<CompanionEvents.Event> eventsAsked = new ArrayList<>();
    private String order = "none yet";
    private boolean askingThrows;
    /** The core's own table, unless the test gives another before it goes on. */
    private CompanionEvents.Table table = CompanionEvents.TABLE;
    private final NotLogged logged = new NotLogged();
    private final Workload work = workload();

    @Test
    void theOrderWaitsForTheSeedAndThenSetsTheJobAside() {
        harvestAPlot();
        assertEquals(Outcome.STARTS_AFTER_UNIT, obey("follow"));
        work.work();
        assertEquals("none yet", order);
        assertEquals(List.of("gather crops"), inHand());

        plantItBack();
        assertEquals("follow", order);
        assertEquals(List.of(), inHand());
        assertEquals(List.of("gather crops"), waiting());
    }

    @Test
    void resumeAfterTheOrderTakesTheOldestJobAndNotTheOneInHand() {
        work.schedule(new Job("older job"));
        harvestAPlot();
        obey("follow");
        assertEquals(Outcome.STARTS_AFTER_UNIT, work.resume().outcome());

        plantItBack();
        assertEquals("follow", order);
        assertEquals(List.of("older job"), inHand());
        assertEquals(List.of("gather crops"), waiting());
    }

    @Test
    void workAfterTheOrderIsTakenOnWithAFullBacklogSinceTheOrderEndsTheJobInHand() {
        for (int job = 1; job <= Backlog.MOST_WAITING; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        obey("follow");
        assertEquals(Outcome.STARTS_AFTER_UNIT, work.schedule(new Job("new job")).orElseThrow().outcome());

        plantItBack();
        assertEquals(List.of("new job"), inHand());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        assertFalse(waiting().contains("gather crops"));
    }

    /** The request screen asks this before it moves the owner's items: the same rule as the refusal, told once. */
    @Test
    void roomBeforeMovingForIsAskedWithTheRuleThatRefusesItAndTellsOnceWhenThereIsNone() {
        for (int job = 1; job <= Backlog.MOST_WAITING + 1; job++) {
            work.schedule(new Job("job " + job));
        }
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        assertEquals(1, inHand().size());
        owner.told.clear();
        logged.triaged.clear();

        assertFalse(work.roomBeforeMovingFor("gather"));
        assertEquals(1, owner.told.size());
        assertEquals(1, logged.triaged.size());
        assertTrue(owner.told.getFirst().contains("already has 8 jobs"), owner.told.getFirst());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());

        owner.told.clear();
        assertEquals(Outcome.REFUSED_BACKLOG_FULL, work.schedule(new Job("one too many")).orElseThrow().outcome());
        assertEquals(1, owner.told.size());
        assertEquals(2, logged.triaged.size());
        assertEquals(logged.triaged.get(0), logged.triaged.get(1));
        assertEquals(logged.triaged, logged.refused);
    }

    /** Side by side: 8 waiting, a plot in hand, a follow waiting for it. A hand-over is put off, a job goes on. */
    @Test
    void withAFullBacklogAndAnOrderWaitingForThePlotAHandOverIsPutOffAndAJobWithoutItemsIsQueued() {
        for (int job = 1; job <= Backlog.MOST_WAITING; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        obey("follow");
        owner.told.clear();

        assertFalse(work.roomBeforeMovingFor("gather"));
        assertEquals(1, owner.told.size());
        assertTrue(owner.told.getFirst().contains("is finishing"), owner.told.getFirst());
        assertFalse(owner.told.getFirst().contains("jobs waiting"), owner.told.getFirst());

        assertEquals(Outcome.STARTS_AFTER_UNIT, work.schedule(new Job("new job")).orElseThrow().outcome());
        assertEquals(List.of(), logged.refused);
        plantItBack();
        assertEquals(List.of("new job"), inHand());
    }

    @Test
    void roomBeforeMovingForIsThereWith8WaitingAndTheHandEmpty() {
        for (int job = 1; job <= Backlog.MOST_WAITING + 1; job++) {
            work.schedule(new Job("job " + job));
        }
        obey("hold");
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        assertEquals(List.of(), inHand());
        owner.told.clear();

        assertTrue(work.roomBeforeMovingFor("gather"));
        assertEquals(List.of(), owner.told);
    }

    @Test
    void roomBeforeMovingForRefusesWith7WaitingOneInHandAndOneWaitingForIt() {
        for (int job = 1; job <= Backlog.MOST_WAITING - 1; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        assertEquals(Outcome.STARTS_AFTER_UNIT, work.schedule(new Job("next job")).orElseThrow().outcome());
        assertEquals(Backlog.MOST_WAITING - 1, work.waitingJobs());
        owner.told.clear();

        assertFalse(work.roomBeforeMovingFor("gather"));
        assertEquals(1, owner.told.size());
        assertTrue(owner.told.getFirst().contains("already has 8 jobs"), owner.told.getFirst());
    }

    @Test
    void roomBeforeMovingForIsThereWithNothingInHandAndTellsNothing() {
        assertTrue(work.roomBeforeMovingFor("gather"));
        assertEquals(List.of(), owner.told);
    }

    @Test
    void theJobInHandIsSetAsideBeforeTheOneThatWaitedForIt() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        work.schedule(new Job("new job"));

        plantItBack();
        assertEquals(List.of("new job"), inHand());
        assertEquals(List.of("gather crops", "next job"), waiting());
    }

    @Test
    void theLastOfTwoOrdersHolds() {
        harvestAPlot();
        obey("follow");
        work.schedule(new Job("new job"));
        obey("hold");

        plantItBack();
        assertEquals("hold", order);
        assertEquals(List.of(), inHand());
        assertEquals(List.of("gather crops", "new job"), waiting());
    }

    @Test
    void dropForgetsNothingUntilTheOrderIsObeyed() {
        work.schedule(new Job("older job"));
        harvestAPlot();
        obey("follow");
        assertFalse(work.drop());

        plantItBack();
        assertEquals(List.of("older job", "gather crops"), waiting());
        assertTrue(work.drop());
        assertFalse(work.drop());
        assertEquals(List.of(), waiting());
    }

    @Test
    void anOwnerWhoCannotBeToldChangesNothingButTheLog() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        obey("hold");
        work.schedule(new Job("new job"));
        owner.throwsAt = "Ranger has put";

        plantItBack();
        assertEquals("hold", order);
        assertEquals(List.of("gather crops", "next job"), waiting());
        assertEquals(List.of("new job"), inHand());
        assertEquals(2, failedTellings());

        obey("follow");
        work.idle();
        assertEquals("follow", order);
    }

    @Test
    void theJobInHandEndsWithAFullBacklogAlsoWhenTheOwnerCannotBeTold() {
        for (int job = 1; job <= Backlog.MOST_WAITING; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        obey("follow");
        owner.throwsAt = "Ranger already has";

        plantItBack();
        assertEquals(List.of(), inHand());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
    }

    @Test
    void aJobThatWillNotBePutDownDoesNotKeepALaterOrderFromBeingObeyed() {
        harvestAPlot();
        obey("follow");
        obey("hold");
        crops.pauseThrows = true;
        crops.seedToPlant = false;
        assertThrows(IllegalStateException.class, work::work);
        assertEquals("hold", order);

        crops.pauseThrows = false;
        obey("follow");
        work.idle();
        assertEquals("follow", order);
        assertEquals(List.of("gather crops"), waiting());
    }

    @Test
    void anErrandThatEndsInTheWaitIsStillAskedAboutAfterTheOrder() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        work.schedule(new Job("new job"));
        owner.throwsAt = "Ranger has put";
        crops.ends = true;
        eventsAsked.clear();

        work.work();
        assertEquals(List.of(CompanionEvents.Event.ERRAND_ENDED), eventsAsked);
        assertEquals("follow", order);
        assertEquals(List.of("next job"), waiting());
        assertEquals(List.of("new job"), inHand());
    }

    @Test
    void anEventThatThrowsDoesNotKeepALaterOrderFromBeingObeyed() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        obey("hold");
        crops.ends = true;
        askingThrows = true;
        assertThrows(IllegalStateException.class, work::work);
        assertEquals("hold", order);
        assertEquals(List.of("next job"), waiting());

        askingThrows = false;
        obey("follow");
        work.carryOutWhatWaits();
        assertEquals("follow", order);
    }

    @Test
    void anOwnerWhoCouldNotBeToldWhereAJobWaitsIsToldWhenTheyAskAndNotBefore() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        crops.ends = true;
        work.work();
        owner.at = new Location(null, 100.0, 64.0, 0.0);
        owner.told.clear();
        owner.throwsAt = "Ranger has";
        work.idle();
        work.idle();
        assertEquals(1, failedTellings());

        owner.throwsAt = null;
        work.idle();
        assertEquals(List.of(), owner.told);
        work.resume();
        assertEquals(1, owner.told.size());
    }

    @Test
    void anOrderThatWaitedIsForgottenAlsoWhenTheJobInHandWillNotBePutDown() {
        harvestAPlot();
        obey("hold");
        crops.pauseThrows = true;
        assertThrows(IllegalStateException.class, work::forgetAll);
        work.carryOutWhatWaits();
        assertEquals("none yet", order);
    }

    /** Put away as such a job is in hand: reported as dropped, so neither it nor the one that waits may go on later. */
    @Test
    void aJobThatWillNotBePutDownIsForgottenAllTheSameWithTheOneThatWaits() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        assertEquals(List.of("gather crops"), inHand());
        assertEquals(List.of("older job"), waiting());
        crops.pauseThrows = true;
        assertThrows(IllegalStateException.class, work::forgetAll);
        assertEquals(List.of(), inHand());
        assertEquals(List.of(), waiting());
        assertTrue(said.contains("backlog cleared: 1 waiting"), said.toString());

        crops.pauseThrows = false;
        work.idle();
        assertEquals(Outcome.NOTHING_WAITING, work.resume().outcome());
        assertEquals(List.of(), inHand());
    }

    @Test
    void aCompanionWhoseWorkIsForgottenForgetsTheOrderThatWaited() {
        harvestAPlot();
        obey("hold");
        work.forgetAll();
        work.idle();
        assertEquals("none yet", order);
        assertEquals(List.of(), inHand());
    }

    /**
     * The owner, 2027-01-01, on a stop after several deaths: "No. What you can do is it will keep going". After every
     * death the job in hand goes on by itself, before older ones that wait, as the same errand, and no job has ended.
     */
    @Test
    void afterEveryDeathTheJobInHandGoesOnByItselfAndFirst() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        for (int death = 1; death <= 5; death++) {
            work.died();
            assertEquals(List.of(), inHand());
            assertEquals(List.of("gather crops", "older job"), waiting());
            work.idle();
            assertSame(crops, work.inHand().orElseThrow());
        }
        assertEquals(List.of(), logged.ended);
    }

    /** The owner: "a note of their current task": each death has the job, also one before it has gone on with it. */
    @Test
    void everyDeathCanNameTheJobThatGoesOn() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        assertEquals(Optional.of(crops), work.inHandOrKeptOverADeath());
        work.died();
        assertEquals(Optional.of(crops), work.inHandOrKeptOverADeath());
        work.died();
        assertEquals(Optional.of(crops), work.inHandOrKeptOverADeath());
    }

    /** What only an order of its owner's takes up again is not what it is at, kept over a death or not. */
    @Test
    void aDeathNamesNoJobThatWaitsForItsOwnersWord() {
        work.schedule(crops);
        obey("follow");
        assertEquals(Optional.empty(), work.inHandOrKeptOverADeath());
        work.resume();
        work.died();
        obey("hold");
        assertEquals(Optional.empty(), work.inHandOrKeptOverADeath());
    }

    /** On hold, then a job, then a death: it has a job to go on with, so it goes to its owner first. */
    @Test
    void onTheWayBackItWalksToItsOwnerIfItHasWorkAndOnlyThen() {
        work.schedule(crops);
        ownerWalksOff();
        assertFalse(work.walksBackToItsOwner());
        work.died();
        assertTrue(work.walksBackToItsOwner());
        obey("hold");
        assertFalse(work.walksBackToItsOwner());
        work.schedule(new Job("new job"));
        assertTrue(work.walksBackToItsOwner());
        owner.at = here();
        assertFalse(work.isOnTheWayBack());
        assertFalse(work.walksBackToItsOwner());
    }

    /** On hold, then a job, then a death: once that job is dropped nothing is left that overrides the hold. */
    @Test
    void onTheWayBackItStaysOnHoldOnceItsJobIsDropped() {
        obey("hold");
        work.schedule(crops);
        ownerWalksOff();
        work.died();
        assertTrue(work.walksBackToItsOwner());
        assertTrue(work.drop());
        assertTrue(work.isOnTheWayBack());
        assertFalse(work.walksBackToItsOwner());
    }

    /** Nine wait after a death with a full backlog: a new job would be a tenth after the next death. */
    @Test
    void aNewJobIsRefusedWithTheHandEmptyWhileTheKeptJobIsOverAFullBacklog() {
        fillTheBacklog();
        harvestAPlot();
        work.died();
        assertEquals(Backlog.MOST_WAITING + 1, work.waitingJobs());
        owner.told.clear();

        assertFalse(work.roomBeforeMovingFor("gather"));
        assertEquals(Outcome.REFUSED_BACKLOG_FULL, work.schedule(new Job("new job")).orElseThrow().outcome());
        assertEquals(2, owner.told.size());
        assertTrue(owner.told.stream().allMatch(line -> line.contains("already has 8 jobs")), owner.told.toString());
        assertEquals(List.of(), inHand());
        work.idle();
        assertEquals(List.of("gather crops"), inHand());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
    }

    /** Issue 579: a new job asked for after every death, before the kept one goes on, makes the backlog no longer. */
    @Test
    void theBacklogIsNeverLongerThanItsMostAndTheKeptJobHoweverOftenItDies() {
        fillTheBacklog();
        harvestAPlot();
        for (int death = 1; death <= 5; death++) {
            work.died();
            assertEquals(Backlog.MOST_WAITING + 1, work.waitingJobs());
            assertEquals("gather crops", waiting().getFirst());
            work.schedule(new Job("new job " + death));
        }
    }

    /** Killed again before it was back at its job: that job still goes on first. */
    @Test
    void aSecondDeathBeforeTheJobIsTakenUpChangesNothing() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        work.died();
        work.died();
        assertEquals(List.of("gather crops", "older job"), waiting());
        work.idle();
        assertEquals(List.of("gather crops"), inHand());
    }

    /** A job set aside for an order is not one they were at: only the owner sends them back to it. */
    @Test
    void aDeathTakesUpNothingThatWasSetAsideForAnOrder() {
        work.schedule(crops);
        obey("follow");
        work.died();
        work.idle();
        assertEquals(List.of(), inHand());
        assertEquals(List.of("gather crops"), waiting());
    }

    /** The order given last stands: the follow that waited for the seed is obeyed, and the plot waits for a resume. */
    @Test
    void anOrderThatWaitedForTheSeedIsObeyedAtTheDeath() {
        harvestAPlot();
        obey("follow");
        work.died();
        work.idle();
        assertEquals("follow", order);
        assertEquals(List.of(), inHand());
        assertEquals(List.of("gather crops"), waiting());
    }

    /** As when the unit in hand is done: the newer job comes first, and the one it was to replace after it. */
    @Test
    void anErrandThatWaitedForTheUnitInHandGoesBeforeIt() {
        work.schedule(new Job("older job"));
        harvestAPlot();
        work.schedule(new Job("next job"));
        work.died();
        assertEquals(List.of("next job", "gather crops", "older job"), waiting());
        work.idle();
        assertEquals(List.of("next job"), inHand());
    }

    @Test
    void aDeathTurnsNoJobAwayWithAFullBacklog() {
        fillTheBacklog();
        harvestAPlot();
        work.died();
        assertEquals(Backlog.MOST_WAITING + 1, work.waitingJobs());
        assertEquals("gather crops", waiting().getFirst());
        assertEquals(List.of(), logged.ended);
    }

    /** An order given while it is dead is the newer one: a hold leaves the job waiting, a new job comes before it. */
    @Test
    void anOrderGivenWhileDeadStandsAfterTheReturn() {
        work.schedule(crops);
        work.died();
        assertEquals(Outcome.DONE, obey("hold"));
        work.idle();
        assertEquals(List.of(), inHand());
        assertEquals(List.of("gather crops"), waiting());

        assertEquals(Outcome.STARTED, work.schedule(new Job("new job")).orElseThrow().outcome());
        work.idle();
        assertEquals(List.of("new job"), inHand());
    }

    /** Dropped while it is dead, as at any other time: nothing goes on. */
    @Test
    void aJobDroppedWhileDeadIsGone() {
        work.schedule(crops);
        work.died();
        assertTrue(work.drop());
        work.idle();
        assertEquals(List.of(), inHand());
    }

    @Test
    void aJobThatWillNotBePutDownIsKeptOverADeathAllTheSame() {
        work.schedule(crops);
        crops.pauseThrows = true;
        assertThrows(IllegalStateException.class, work::died);
        crops.pauseThrows = false;
        work.idle();
        assertEquals(List.of("gather crops"), inHand());
    }

    /** Back at home, far from its owner, it only follows; near them once, a far owner is row 2's again. */
    @Test
    void itIsOnTheWayBackFromADeathUntilItIsNearItsOwnerOnce() {
        assertFalse(work.isOnTheWayBack());
        ownerWalksOff();
        assertFalse(work.isOnTheWayBack());
        work.died();
        assertTrue(work.isOnTheWayBack());
        owner.at = here();
        assertFalse(work.isOnTheWayBack());
        ownerWalksOff();
        assertFalse(work.isOnTheWayBack());
    }

    /** Made fresh or left by its owner while it is dead: nothing of it goes on. */
    @Test
    void whatWasKeptOverADeathIsForgottenWithAllElse() {
        work.schedule(crops);
        work.died();
        ownerWalksOff();
        work.forgetAll();
        assertFalse(work.isOnTheWayBack());
        work.idle();
        assertEquals(List.of(), inHand());
        assertEquals(List.of(), waiting());
    }

    /** E-06 row 3: mid-unit with a full backlog, the errand is told to stop and its own tick does not run. */
    @Test
    void row3StopsTheJobByItsOwnStopAndNotByItsTick() {
        fillTheBacklog();
        harvestAPlot();
        crops.ownStop = Errand.OwnerFarStop.STOPPED;
        ownerWalksOff();
        work.work();
        assertEquals(0, crops.ticks);
        assertEquals(List.of(), inHand());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        assertTrue(said.contains("errand finished: gather crops"), said.toString());
    }

    /** An errand that could not stop on this tick, as a listener took it, is still in hand and is asked on the next. */
    @Test
    void row3AsksAgainOnTheNextTickIfTheErrandCouldNotStopOnThisOne() {
        fillTheBacklog();
        harvestAPlot();
        crops.ownStop = Errand.OwnerFarStop.NOT_NOW;
        ownerWalksOff();
        work.work();
        assertEquals(List.of("gather crops"), inHand());

        crops.ownStop = Errand.OwnerFarStop.STOPPED;
        work.work();
        assertEquals(List.of(), inHand());
        assertEquals(0, crops.ticks);
    }

    /** The same state as row 3, and a table that answers "carry on": the errand gets its tick and is not stopped. */
    @Test
    void row3AnsweredWithCarryOnGivesTheErrandItsTick() {
        fillTheBacklog();
        harvestAPlot();
        crops.ownStop = Errand.OwnerFarStop.STOPPED;
        table = answering(CompanionEvents.Decision.STOP_JOB_FOR_GOOD, CompanionEvents.Decision.CARRY_ON);
        ownerWalksOff();
        work.work();
        assertEquals(1, crops.ticks);
        assertEquals(List.of("gather crops"), inHand());
    }

    /** E-06 row 3a: with a tidy job the errand's own rule decides, in its tick. */
    @Test
    void row3aGivesTheErrandItsTick() {
        work.schedule(crops);
        crops.ownStop = Errand.OwnerFarStop.STOPPED;
        ownerWalksOff();
        work.work();
        assertEquals(1, crops.ticks);
        assertEquals(List.of("gather crops"), inHand());
    }

    /** Row 3a's state, and a table that answers "stop": stopped for good, also an errand with no stop of its own. */
    @Test
    void row3aAnsweredWithStopEndsAlsoAnErrandWithNoStopOfItsOwn() {
        work.schedule(crops);
        table = answering(CompanionEvents.Decision.CARRY_ON, CompanionEvents.Decision.STOP_JOB_FOR_GOOD);
        ownerWalksOff();
        eventsAsked.clear();
        work.work();
        assertEquals(0, crops.ticks);
        assertEquals(List.of(), inHand());
        assertEquals(List.of(), waiting());
        assertEquals(List.of("Ranger has stopped gather crops for good: you are more than 16 blocks away."),
                owner.told);
        assertEquals(List.of(CompanionEvents.Event.OWNER_FAR, CompanionEvents.Event.ERRAND_ENDED), eventsAsked);
    }

    /** E-06 row 5: the job near the owner is taken up on the idle tick after the errand ended. */
    @Test
    void row5TakesUpTheJobNearTheOwner() {
        anErrandEndsWithAJobWaiting();
        work.idle();
        assertEquals(List.of("older job"), inHand());
    }

    /** Row 5's state, and a table that answers "wait for the owner": nothing is taken up, however near the job is. */
    @Test
    void row5AnsweredWithWaitTakesNothingUp() {
        table = answering(CompanionEvents.Decision.TAKE_UP_OLDEST_NEAR, CompanionEvents.Decision.WAIT_FOR_OWNER_NEAR);
        anErrandEndsWithAJobWaiting();
        work.idle();
        work.idle();
        assertEquals(List.of(), inHand());
        assertEquals(List.of("older job"), waiting());
    }

    /** E-06 row 5a: the owner hears once where the job waits, and it is taken up when they are back. */
    @Test
    void row5aTellsOnceWhereTheJobWaitsUntilTheOwnerIsBack() {
        anErrandEndsWithAJobWaiting();
        ownerWalksOff();
        work.idle();
        work.idle();
        assertEquals(1, owner.told.size(), owner.told.toString());
        assertEquals(List.of("older job"), waiting());

        owner.at = here();
        work.idle();
        assertEquals(List.of("older job"), inHand());
    }

    /** Row 5a's state, and a table with no such row: the owner hears nothing, and the job is left to wait. */
    @Test
    void row5aAnsweredWithNoRowTellsNothingAndStopsWorkingOffTheBacklog() {
        table = answering(CompanionEvents.Decision.WAIT_FOR_OWNER_NEAR, CompanionEvents.Decision.NO_ROW);
        anErrandEndsWithAJobWaiting();
        ownerWalksOff();
        work.idle();
        work.idle();
        assertEquals(List.of(), owner.told);
        assertEquals(1, said.stream().filter("no row matches: errand ended"::equals).count(), said.toString());

        owner.at = here();
        work.idle();
        assertEquals(List.of("older job"), waiting());
    }

    /** The core's table, but with this answer wherever it gives that one. */
    private static CompanionEvents.Table answering(CompanionEvents.Decision instead, CompanionEvents.Decision answer) {
        return (event, state) -> {
            CompanionEvents.Decision decided = CompanionEvents.TABLE.decide(event, state);
            return decided == instead ? answer : decided;
        };
    }

    private void fillTheBacklog() {
        for (int job = 1; job <= Backlog.MOST_WAITING; job++) {
            work.schedule(new Job("job " + job));
        }
    }

    /** With "older job" waiting beside the owner, who has been told nothing since. */
    private void anErrandEndsWithAJobWaiting() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        crops.ends = true;
        work.work();
        owner.told.clear();
    }

    private void ownerWalksOff() {
        owner.at = new Location(null, 100.0, 64.0, 0.0);
    }

    private long failedTellings() {
        return said.stream().filter(line -> line.startsWith("telling their owner threw: ")).count();
    }

    private void harvestAPlot() {
        work.schedule(crops);
        crops.seedToPlant = true;
    }

    private void plantItBack() {
        crops.seedToPlant = false;
        work.work();
    }

    private Outcome obey(String word) {
        return work.obey(word, () -> order = word).orElseThrow().outcome();
    }

    /** The loop contract, section 5, {@code job_ended}: once for a job that ended by itself, with what it ended as. */
    @Test
    void aJobThatEndsByItselfIsToldOnceForTheLog() {
        Job job = new Job("gather crops");
        work.schedule(job);
        work.work();
        assertEquals(List.of(), logged.ended);
        job.ends = true;
        work.work();
        work.idle();
        assertEquals(List.of(new EventDetail.GoalFinished("gather crops", EventDetail.ReasonCode.OTHER, "", "")),
                logged.ended);
    }

    /** As above: one with no place left to wait ends there. One that is set aside, or dropped with all, does not. */
    @Test
    void aJobStoppedForAFullBacklogIsToldForTheLogAndOneSetAsideIsNot() {
        for (int job = 1; job <= Backlog.MOST_WAITING + 1; job++) {
            work.schedule(new Job("job " + job));
        }
        assertEquals(List.of(), logged.ended);
        obey("follow");
        assertEquals(List.of("job " + (Backlog.MOST_WAITING + 1)),
                logged.ended.stream().map(EventDetail.GoalFinished::errand).toList());
        work.forgetAll();
        assertEquals(1, logged.ended.size());
    }

    private List<String> inHand() {
        return work.inHand().map(Errand::name).stream().toList();
    }

    private List<String> waiting() {
        return work.waiting().stream().map(job -> job.errand().name()).toList();
    }

    private Workload workload() {
        Mannequin body = (Mannequin) Proxy.newProxyInstance(Mannequin.class.getClassLoader(),
                new Class<?>[] {Mannequin.class},
                (proxy, method, args) -> method.getName().equals("getLocation") ? here() : null);
        Worker worker = new Worker("Ranger", body, null, null, null, owner, line -> {
        }, null);
        CompanionEvents.Table asked = (event, state) -> {
            eventsAsked.add(event);
            if (askingThrows && event == CompanionEvents.Event.ERRAND_ENDED) {
                throw new IllegalStateException("the table cannot be asked");
            }
            return table.decide(event, state);
        };
        return new Workload(new TriageLines("Ranger"), owner, said::add, (decision, raised) -> {
        }, logged, asked, () -> worker);
    }

    private static Location here() {
        return new Location(null, 0.0, 64.0, 0.0);
    }

    /** A job with a harvested plot in it or not, that ends or throws as it is put down only if the test says so. */
    private static final class Job implements Errand {
        private final String name;
        private boolean seedToPlant;
        private boolean ends;
        private boolean pauseThrows;
        private OwnerFarStop ownStop = OwnerFarStop.NONE_OF_ITS_OWN;
        private int ticks;

        Job(String name) {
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
        public Optional<PartDone> partDone() {
            return Optional.of(new PartDone("the plot", "is not planted", here(), true)).filter(plot -> seedToPlant);
        }

        @Override
        public boolean tick(Worker worker) {
            ticks++;
            return !ends;
        }

        @Override
        public OwnerFarStop stopForOwnerFar(Worker worker) {
            return ownStop;
        }

        @Override
        public void pause(Worker worker) {
            if (pauseThrows) {
                throw new IllegalStateException("it will not be put down");
            }
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }
    }

    /** An owner, awake, beside the companion unless the test moves them, whom one line can fail to reach. */
    private static final class Listener implements Owner {
        private final List<String> told = new ArrayList<>();
        private Location at = here();
        private String throwsAt;

        @Override
        public Location location() {
            return at.clone();
        }

        @Override
        public void tell(String line) {
            if (throwsAt != null && line.startsWith(throwsAt)) {
                throw new IllegalStateException("the owner cannot be told");
            }
            told.add(line);
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public boolean isSleeping() {
            return false;
        }

        @Override
        public boolean isDead() {
            return false;
        }

        @Override
        public Optional<RespawnPoint> respawnPoint() {
            return Optional.empty();
        }

        @Override
        public boolean hasId(UUID entityId) {
            return false;
        }

        @Override
        public boolean isTargetOf(Mob mob) {
            return false;
        }

        @Override
        public dev.hallonia.spike.paper.owner.ProtectedPlaces protectedPlaces() {
            return dev.hallonia.spike.paper.ScriptedPlaces.OPEN;
        }
    }

    private static final class NotLogged implements TableAnswers {
        @Override
        public void answered(CompanionEvents.Decision answer) {
        }

        private final List<Triage.Decision> triaged = new ArrayList<>();

        @Override
        public void triaged(Triage.Decision answer) {
            triaged.add(answer);
        }

        /** Those of {@link #triaged} that were refused. */
        private final List<Triage.Decision> refused = new ArrayList<>();

        @Override
        public void triagedAndRefused(Triage.Decision answer) {
            triaged.add(answer);
            refused.add(answer);
        }

        private final List<EventDetail.GoalFinished> ended = new ArrayList<>();

        @Override
        public void jobEnded(EventDetail.GoalFinished how) {
            ended.add(how);
        }
    }
}
