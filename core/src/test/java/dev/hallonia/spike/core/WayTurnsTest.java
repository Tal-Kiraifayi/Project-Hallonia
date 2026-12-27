package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * {@link WayTurns}, from the owner's ruling of 2026-12-27 (docs/search-cost-design.md, section 6): five or fewer all
 * start on the tick; above five, five a tick in the order of asking, nobody passed over. Expected values come from
 * that ruling, not from running the class. A test that says "catches" names the broken copy that would fail it.
 */
class WayTurnsTest {
    private final AtomicInteger tick = new AtomicInteger(100);
    private final WayTurns turns = new WayTurns(tick::get);

    private static List<Object> bodies(int count) {
        List<Object> all = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            all.add(new Object());
        }
        return all;
    }

    /** Every body in the list that is still waiting asks once, in order; the ones let in are returned. */
    private List<Object> askAll(List<Object> waiting) {
        List<Object> started = new ArrayList<>();
        for (Object body : waiting) {
            if (turns.take(body)) {
                started.add(body);
            }
        }
        return started;
    }

    @Test
    void oneAloneStartsAtOnceOnEveryTick() {
        Object body = new Object();
        for (int i = 0; i < 10; i++, tick.incrementAndGet()) {
            assertTrue(turns.take(body));
        }
        assertEquals(0, turns.waiting());
    }

    @Test
    void fiveAllStartOnTheTick() {
        assertEquals(5, askAll(bodies(5)).size()); // catches a limit under five
        assertEquals(0, turns.waiting());
    }

    @Test
    void sixLetFiveInAndTheSixthStartsOnTheNextTick() {
        List<Object> six = bodies(6);
        assertEquals(six.subList(0, 5), askAll(six)); // catches six let in, or the wrong five
        assertEquals(1, turns.waiting());
        tick.incrementAndGet();
        assertEquals(List.of(six.get(5)), askAll(six.subList(5, 6)));
        assertEquals(0, turns.waiting());
    }

    @Test
    void twentyFiveAreThroughInFiveTicksFiveATickInTheOrderTheyAsked() {
        List<Object> all = bodies(25);
        List<Object> waiting = new ArrayList<>(all);
        List<Object> order = new ArrayList<>();
        for (int t = 0; t < 5; t++, tick.incrementAndGet()) {
            List<Object> started = askAll(waiting);
            assertEquals(5, started.size()); // catches no limit, or a limit of one
            order.addAll(started);
            waiting.removeAll(started);
        }
        assertEquals(all, order); // catches a body passed over
        assertTrue(waiting.isEmpty());
    }

    @Test
    void twentySixTakeSixTicks() {
        List<Object> waiting = bodies(26);
        int ticks = 0;
        while (!waiting.isEmpty()) {
            waiting.removeAll(askAll(waiting));
            tick.incrementAndGet();
            ticks++;
        }
        assertEquals(6, ticks);
    }

    @Test
    void theOrderOfAskingWithinATickDoesNotLetALaterOneJumpTheQueue() {
        List<Object> eight = bodies(8);
        askAll(eight); // the first five start; 5, 6, 7 wait
        tick.incrementAndGet();
        List<Object> reversed = new ArrayList<>(eight.subList(5, 8));
        List<Object> fresh = bodies(4);
        List<Object> asking = new ArrayList<>(fresh);
        asking.addAll(reversed.reversed());
        askAll(asking);
        // The three that waited have started, and two of the four new ones fit in the five.
        assertEquals(2, turns.waiting()); // catches new ones served before the ones waiting
    }

    @Test
    void oneThatAsksTwiceOnATickKeepsOnePlace() {
        List<Object> six = bodies(6);
        askAll(six);
        assertFalse(turns.take(six.get(5)));
        assertFalse(turns.take(six.get(5)));
        assertEquals(1, turns.waiting()); // catches a second ticket
    }

    @Test
    void oneThatLeavesFreesItsPlaceAtOnce() {
        List<Object> seven = bodies(7);
        askAll(seven);
        turns.leave(seven.get(5));
        assertEquals(1, turns.waiting());
        tick.incrementAndGet();
        assertTrue(turns.take(seven.get(6)));
    }

    @Test
    void oneThatStopsAskingHoldsItsPlaceForOneTickAndNoLonger() {
        List<Object> seven = bodies(7);
        askAll(seven);
        tick.incrementAndGet();
        assertTrue(turns.take(seven.get(6))); // 5 is absent: its place counts for this tick
        assertEquals(1, turns.waiting());
        tick.incrementAndGet();
        assertTrue(turns.take(new Object()));
        assertEquals(0, turns.waiting()); // catches a ticket that never lapses
    }

    @Test
    void newOnesThatKeepComingDoNotStarveTheOneWaiting() {
        List<Object> waiting = bodies(6);
        askAll(waiting); // the sixth waits
        Object last = waiting.get(5);
        boolean started = false;
        for (int t = 0; t < 3 && !started; t++) {
            tick.incrementAndGet();
            askAll(bodies(5)); // five new ones every tick
            started = turns.take(last);
        }
        assertTrue(started); // catches a queue where the new ones go first
    }

    @Test
    void theServersTickCountsNotAnyWorldsTime() {
        List<Object> six = bodies(6);
        askAll(six);
        assertFalse(turns.take(six.get(5))); // the same tick again, however it was reached
        tick.incrementAndGet();
        assertTrue(turns.take(six.get(5)));
    }

    @Test
    void placesLapseAcrossTheWrapOfTheTickCounterToo() {
        tick.set(Integer.MAX_VALUE);
        askAll(bodies(10)); // five start, five wait and never ask again
        tick.incrementAndGet(); // the counter wraps to its lowest number; the five places are still good here
        tick.incrementAndGet();
        assertTrue(turns.take(new Object())); // catches "older than" on the number: the five would block for ever
        assertEquals(0, turns.waiting());
    }

    @Test
    void unlimitedLetsEveryoneIn() {
        WayTurns none = WayTurns.unlimited();
        for (Object body : bodies(100)) {
            assertTrue(none.take(body));
        }
    }
}
