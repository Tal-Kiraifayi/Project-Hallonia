package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dev.hallonia.spike.core.PartTrouble;
import dev.hallonia.spike.core.loop.EventDetail;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
     * "is added to original as suppressed and the stop goes on. Its ending is never asked". Catches a stop that quits
     * at the first throw, leaves the errand in hand, loses a throw, or asks for the ending.
     */
    @Test
    void aStopForGoodTakesTheErrandOutOfHandAndKeepsEveryThrowAsSuppressed() {
        CurrentErrand current = new CurrentErrand(told -> {
        });
        FakeErrand broken = FakeErrand.thatThrowsWhenAsked("gather wood");
        current.start(broken, WORKER);
        RuntimeException original = new IllegalStateException("original");

        current.stopForGood(WORKER, original);

        assertTrue(current.isEmpty());
        assertArrayEquals(broken.thrown.toArray(), original.getSuppressed());
        assertEquals(1, broken.pauses);
    }

    /**
     * CurrentErrand.java:45, "Any errand still in hand ends early": starting another pauses the one in hand once, and
     * new one is then in hand. Catches a start that leaves the old errand running, or pauses the new one.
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

    private static void countThrows(CurrentErrand current, int times) {
        for (int throwCount = 0; throwCount < times; throwCount++) {
            assertFalse(current.threw(), "the limit was reached early, at throw " + (throwCount + 1));
        }
    }

    /**
     * A stand-in errand. By default it works, ends with a count-reached ending and counts its pauses. One made with
     * {@link #thatThrowsWhenAsked} throws from everything a stop asks of it, keeps what it threw, and fails the test if
     * its ending is asked.
     */
    private static final class FakeErrand implements Errand {
        private final String name;
        private final boolean throwsWhenAsked;
        private final List<RuntimeException> thrown = new ArrayList<>();
        private boolean working = true;
        private ErrandEnding ending = new ErrandEnding(EventDetail.ReasonCode.COUNT_REACHED, "", "");
        private int pauses;

        FakeErrand(String name) {
            this(name, false);
        }

        private FakeErrand(String name, boolean throwsWhenAsked) {
            this.name = name;
            this.throwsWhenAsked = throwsWhenAsked;
        }

        static FakeErrand thatThrowsWhenAsked(String name) {
            return new FakeErrand(name, true);
        }

        private RuntimeException throwing(String what) {
            RuntimeException failure = new IllegalStateException(what);
            thrown.add(failure);
            return failure;
        }

        @Override
        public String name() {
            if (throwsWhenAsked) {
                throw throwing("name");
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
                throw throwing("doing");
            }
            return name;
        }

        @Override
        public Optional<Errand.PartDone> partDone() {
            if (throwsWhenAsked) {
                throw throwing("partDone");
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
                throw throwing("pause");
            }
        }
    }
}
