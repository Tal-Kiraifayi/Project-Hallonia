package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.Triage.Decision;
import dev.hallonia.spike.core.Triage.JobInHand;
import dev.hallonia.spike.core.Triage.Quadrant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the decision table as the design gives it (follow and hold are Do; gather, craft and smelt are
 * Schedule; nothing is in Delegate or Delete; anything not covered asks the owner). One test per row, and the
 * cases that match no row.
 */
class TriageTest {
    @Test
    void followAndHoldAreDo() {
        assertEquals(Optional.of(Quadrant.DO), Triage.quadrantOf("follow"));
        assertEquals(Optional.of(Quadrant.DO), Triage.quadrantOf("hold"));
    }

    @Test
    void gatherCraftAndSmeltAreSchedule() {
        assertEquals(Optional.of(Quadrant.SCHEDULE), Triage.quadrantOf("gather"));
        assertEquals(Optional.of(Quadrant.SCHEDULE), Triage.quadrantOf("craft"));
        assertEquals(Optional.of(Quadrant.SCHEDULE), Triage.quadrantOf("smelt"));
    }

    @Test
    void anUnplacedWordHasNoQuadrant() {
        assertEquals(Optional.empty(), Triage.quadrantOf("dance"));
    }

    @Test
    void rowDoWithNothingInHandObeysNow() {
        assertEquals(Decision.OBEY_NOW, Triage.decide(Quadrant.DO, JobInHand.NONE));
    }

    @Test
    void rowDoWithATidyJobObeysNowAndShelvesIt() {
        assertEquals(Decision.OBEY_NOW_SHELVING_JOB, Triage.decide(Quadrant.DO, JobInHand.TIDY));
    }

    @Test
    void rowDoMidUnitObeysNowAndShelvesTheJobAsItIs() {
        assertEquals(Decision.OBEY_NOW_SHELVING_JOB, Triage.decide(Quadrant.DO, JobInHand.MID_UNIT));
    }

    @Test
    void rowDoHarvestedNotPlantedObeysAfterTheStep() {
        assertEquals(Decision.OBEY_AFTER_STEP, Triage.decide(Quadrant.DO, JobInHand.HARVESTED_NOT_PLANTED));
    }

    @Test
    void rowScheduleHarvestedNotPlantedFinishesTheUnitFirst() {
        assertEquals(Decision.FINISH_UNIT_THEN_START,
                Triage.decide(Quadrant.SCHEDULE, JobInHand.HARVESTED_NOT_PLANTED));
    }

    @Test
    void rowScheduleWithNothingInHandStartsNow() {
        assertEquals(Decision.START_NOW, Triage.decide(Quadrant.SCHEDULE, JobInHand.NONE));
    }

    @Test
    void rowScheduleWithATidyJobStartsNowAndShelvesIt() {
        assertEquals(Decision.START_NOW_SHELVING_JOB, Triage.decide(Quadrant.SCHEDULE, JobInHand.TIDY));
    }

    @Test
    void rowScheduleMidUnitFinishesTheUnitFirst() {
        assertEquals(Decision.FINISH_UNIT_THEN_START, Triage.decide(Quadrant.SCHEDULE, JobInHand.MID_UNIT));
    }

    @Test
    void noMatchDelegateAsksTheOwnerWhateverIsInHand() {
        for (JobInHand job : JobInHand.values()) {
            assertEquals(Decision.ASK_OWNER, Triage.decide(Quadrant.DELEGATE, job));
        }
    }

    @Test
    void noMatchDeleteAsksTheOwnerWhateverIsInHand() {
        for (JobInHand job : JobInHand.values()) {
            assertEquals(Decision.ASK_OWNER, Triage.decide(Quadrant.DELETE, job));
        }
    }

    @Test
    void noMatchAnUnplacedWordAsksTheOwner() {
        for (JobInHand job : JobInHand.values()) {
            assertEquals(Decision.ASK_OWNER, Triage.decide("dance", job));
        }
    }

    @Test
    void anOrderWordIsWeighedByItsQuadrant() {
        assertEquals(Decision.OBEY_NOW_SHELVING_JOB, Triage.decide("follow", JobInHand.MID_UNIT));
        assertEquals(Decision.FINISH_UNIT_THEN_START, Triage.decide("gather", JobInHand.MID_UNIT));
        assertEquals(Decision.START_NOW_SHELVING_JOB, Triage.decide("smelt", JobInHand.TIDY));
        assertEquals(Decision.OBEY_AFTER_STEP, Triage.decide("hold", JobInHand.HARVESTED_NOT_PLANTED));
        assertEquals(Decision.OBEY_AFTER_STEP, Triage.decide("follow", JobInHand.HARVESTED_NOT_PLANTED));
    }
}
