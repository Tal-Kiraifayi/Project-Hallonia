package dev.hallonia.spike.paper.workload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dev.hallonia.spike.core.PartTrouble;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/**
 * The written rules of {@link CurrentErrand} that no other test reaches: the count of throws belongs to the errand in
 * hand, a stop for good never asks for the ending, and an errand in hand ends early when another starts. Nothing here
 * needs a world: the worker the errands are given is never read.
 */
class CurrentErrandTest {
    /** Never read by the stand-in errands, so nothing of it is built. */
    private static final Worker WORKER = new Worker(null, null, null, null, null, null, null, null);
    private static final int ALMOST_THE_LIMIT = PartTrouble.ERRAND_TRIES - 1;

    /**
     * CurrentErrand.java:14, "the count belongs to the errand in hand": the same throws with nothing changed do reach
     * the limit, so the tests below are about the change and not about a count that never reaches it.
     */
    @Test
    void theThrowThatReachesTheLimitIsTheOneToBeStopped() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        current.start(new FakeErrand("gather wood"), WORKER);
        countThrows(current, ALMOST_THE_LIMIT);
        assertTrue(current.threw());
    }

    /**
     * CurrentErrand.java:14, "every change of what is in hand forgets it". Catches a start that leaves the old one's
     * count behind.
     */
    @Test
    void startingAnErrandForgetsTheCountOfThrows() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        current.start(new FakeErrand("gather wood"), WORKER);
        countThrows(current, ALMOST_THE_LIMIT);
        current.start(new FakeErrand("gather crops"), WORKER);
        assertFalse(current.threw());
    }

    /**
     * CurrentErrand.java:14, "every change of what is in hand forgets it". Catches a taking up that carries the
     * count of the errand it replaces over to the one taken up.
     */
    @Test
    void takingUpAnErrandForgetsTheCountOfThrows() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        current.start(new FakeErrand("gather wood"), WORKER);
        countThrows(current, ALMOST_THE_LIMIT);
        current.takeUp(new FakeErrand("gather crops"), WORKER);
        assertFalse(current.threw());
    }

    /**
     * CurrentErrand.java:110 to 114: the errand is "taken out of hand first"; each throw of the errand while stopping
     * "is added to original as suppressed and the stop goes on. Its ending is never asked". What it is asked is its
     * name, what it is doing, what it left unfinished, and to put down what it holds; the rule gives them no order, so
     * none is expected. Catches a stop that asks anything of the errand while it is still in hand, quits at the first
     * throw, loses a throw, or asks for the ending. The errand begins to throw only once it is in hand: starting it
     * asks its name too.
     */
    @Test
    void aStopForGoodTakesTheErrandOutOfHandAndKeepsEveryThrowAsSuppressed() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        FakeErrand broken = new FakeErrand("gather wood");
        current.start(broken, WORKER);
        broken.throwsWhenAsked = true;
        broken.outOfHand = current::isEmpty;
        RuntimeException original = new IllegalStateException("original");

        current.stopForGood(WORKER, original);

        assertTrue(current.isEmpty());
        assertEquals(List.of("doing", "name", "partDone", "pause"),
                Arrays.stream(original.getSuppressed()).map(Throwable::getMessage).sorted().toList());
        assertEquals(1, broken.pauses);
    }

    /**
     * CurrentErrand, endEarly: "Taken out of hand first … whatever throws after that, it is not in hand still". The
     * errand fails the test if it is asked anything while still in hand.
     */
    @Test
    void anErrandThatEndsEarlyIsOutOfHandBeforeItIsPutDownAndAlsoIfThatThrows() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        FakeErrand broken = new FakeErrand("gather wood");
        current.start(broken, WORKER);
        broken.throwsWhenAsked = true;
        broken.outOfHand = current::isEmpty;

        assertEquals("pause", assertThrows(IllegalStateException.class, () -> current.endEarly(WORKER)).getMessage());

        assertTrue(current.isEmpty());
        assertEquals(1, broken.pauses);
    }

    /**
     * CurrentErrand.java:45, "Any errand still in hand ends early": starting another pauses the one in hand once, and
     * the new one is then in hand. Catches a start that leaves the old errand running, or pauses the new one.
     */
    @Test
    void startingAnErrandPausesTheOneStillInHand() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        FakeErrand first = new FakeErrand("gather wood");
        FakeErrand second = new FakeErrand("gather crops");
        current.start(first, WORKER);

        current.start(second, WORKER);

        assertEquals(1, first.pauses);
        assertEquals(0, second.pauses);
        assertSame(second, current.inHand().orElseThrow());
    }

    /**
     * CurrentErrand.java:60 to 63, "Once it says it is finished it is dropped", handed back with "its name as the owner
     * hears it, and its ending". Catches an errand kept in hand after it finished, or a finish naming another errand
     * or another ending.
     */
    @Test
    void anErrandThatSaysItIsFinishedIsDroppedAndHandsBackItsNameAndEnding() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        FakeErrand done = new FakeErrand("gather wood");
        done.working = false;
        done.ending = new ErrandEnding(EventDetail.ReasonCode.PACK_FULL, "pack full", "4 logs");
        current.start(done, WORKER);

        Optional<EventDetail.GoalFinished> finished = current.work(WORKER);

        assertEquals(Optional.of(new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.PACK_FULL,
                "pack full", "4 logs")), finished);
        assertTrue(current.isEmpty());
    }

    /**
     * CurrentErrand.java:60, "Empty while the errand is still in hand". Catches a tick that drops an errand
     * that has not said it is finished.
     */
    @Test
    void anErrandThatIsStillWorkingGivesAnEmptyAnswerAndStaysInHand() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        FakeErrand working = new FakeErrand("gather wood");
        current.start(working, WORKER);

        assertEquals(Optional.empty(), current.work(WORKER));
        assertSame(working, current.inHand().orElseThrow());
    }

    /**
     * CurrentErrand.java:99, "The errand in hand ran its tick without throwing: its count starts again", and :104,
     * "True if that was the throw that reaches the limit". Catches no reset, a partial reset, or counting switched off
     * for good.
     */
    @Test
    void aCleanTickMakesTheCountOfThrowsStartAgain() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        current.start(new FakeErrand("gather wood"), WORKER);
        countThrows(current, ALMOST_THE_LIMIT);
        current.ranClean();
        countThrows(current, ALMOST_THE_LIMIT);
        assertTrue(current.threw());
    }

    /**
     * CurrentErrand.java:81, "Puts the errand in hand down, as it is, and hands it over to wait", and :52, taking up
     * "carries on from where it was"; Errand.java:73, pause is "Called when the errand is paused, set aside or ended
     * early". Catches a missing pause, an errand kept in hand, or a waiting errand replaced by another.
     */
    @Test
    void anErrandSetAsideIsPausedHandedOverAsItIsAndTakenUpAgain() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        FakeErrand errand = new FakeErrand("gather wood");
        current.start(errand, WORKER);

        Errand aside = current.setAside(WORKER);

        assertSame(errand, aside);
        assertEquals(1, errand.pauses);
        assertTrue(current.isEmpty());
        current.takeUp(aside, WORKER);
        assertSame(errand, current.inHand().orElseThrow());
    }

    /**
     * CurrentErrand.java:37, "What is in hand, as the triage table sees it", with core Triage.java:35-41: TIDY "can
     * be put down now without leaving a mess", MID_UNIT is a job whose putting down "would leave something the house
     * rules say must be finished" (Errand.java:54-55, a piece of work in the middle of which setting it aside would
     * leave it half done). Catches the three states mixed up: nothing in hand read as a job, a job with a piece half
     * done read as tidy, and one with none read as mid-unit.
     */
    @Test
    void whatIsInHandIsNoneTidyOrMidUnitByWhetherAPieceIsHalfDone() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        assertEquals(Triage.JobInHand.NONE, current.jobInHand());

        current.start(new HalfDoneErrand(false), WORKER);
        assertEquals(Triage.JobInHand.TIDY, current.jobInHand());

        current.start(new HalfDoneErrand(true), WORKER);
        assertEquals(Triage.JobInHand.MID_UNIT, current.jobInHand());

        current.endEarly(WORKER);
        assertEquals(Triage.JobInHand.NONE, current.jobInHand());
    }

    /** A plot harvested whose seed is not yet back is its own job in hand; a tree stays mid-unit (issue 60). */
    @Test
    void aPlotWhoseSeedIsNotBackIsHarvestedNotPlantedAndATreeStaysMidUnit() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        current.start(new HalfDoneErrand(true, true), WORKER);
        assertEquals(Triage.JobInHand.HARVESTED_NOT_PLANTED, current.jobInHand());

        current.start(new HalfDoneErrand(true, false), WORKER);
        assertEquals(Triage.JobInHand.MID_UNIT, current.jobInHand());
    }

    private static void countThrows(CurrentErrand current, int times) {
        for (int throwCount = 0; throwCount < times; throwCount++) {
            assertFalse(current.threw(), "the limit was reached early, at throw " + (throwCount + 1));
        }
    }

    /** A stand-in errand that is in the middle of a piece of work, or not; it asks nothing of any worker. */
    private static final class HalfDoneErrand implements Errand {
        private final boolean halfDone;
        private final boolean seedToPlant;

        HalfDoneErrand(boolean halfDone) {
            this(halfDone, false);
        }

        HalfDoneErrand(boolean halfDone, boolean seedToPlant) {
            this.halfDone = halfDone;
            this.seedToPlant = seedToPlant;
        }

        @Override
        public String name() {
            return "gather wood";
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public Optional<PartDone> partDone() {
            return halfDone ? Optional.of(new PartDone("an oak", "is part cut", null, seedToPlant))
                    : Optional.empty();
        }

        @Override
        public boolean tick(Worker worker) {
            return true;
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.COUNT_REACHED, "", "");
        }
    }

    /**
     * A stand-in errand. It works, ends with a count-reached ending and counts its pauses. Once
     * {@code throwsWhenAsked} is set it throws from everything a stop asks of it, each throw's message being what was
     * asked, and fails the test if it is asked while {@code outOfHand} says it is still in hand, or if its ending is
     * asked.
     */
    private static final class FakeErrand implements Errand {
        private final String name;
        private boolean throwsWhenAsked;
        private BooleanSupplier outOfHand = () -> true;
        private boolean working = true;
        private ErrandEnding ending = new ErrandEnding(EventDetail.ReasonCode.COUNT_REACHED, "", "");
        private int pauses;

        FakeErrand(String name) {
            this.name = name;
        }

        /** What a broken errand throws when asked this; the test fails if it is asked while still in hand. */
        private RuntimeException thrownWhenAsked(String what) {
            assertTrue(outOfHand.getAsBoolean(), "the errand was asked \"" + what + "\" while still in hand");
            return new IllegalStateException(what);
        }

        @Override
        public String name() {
            if (throwsWhenAsked) {
                throw thrownWhenAsked("name");
            }
            return name;
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public String doing() {
            if (throwsWhenAsked) {
                throw thrownWhenAsked("doing");
            }
            return name;
        }

        @Override
        public Optional<Errand.PartDone> partDone() {
            if (throwsWhenAsked) {
                throw thrownWhenAsked("partDone");
            }
            return Optional.empty();
        }

        @Override
        public boolean tick(Worker worker) {
            return working;
        }

        @Override
        public ErrandEnding ending() {
            if (throwsWhenAsked) {
                return fail("the ending of a stopped errand was asked");
            }
            return ending;
        }

        @Override
        public void pause(Worker worker) {
            pauses++;
            if (throwsWhenAsked) {
                throw thrownWhenAsked("pause");
            }
        }
    }
}
