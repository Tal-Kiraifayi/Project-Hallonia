package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations from the rules written in {@link Route}: what a route says of itself, apart from any search. */
class RouteTest {
    /**
     * Route.java:47: "True only for a way to the destination itself; a route towards it is not one." So of the four
     * outcomes only FOUND is found; a search that stopped at its budget, found no way or came to a leg towards
     * the destination is not. It catches an isFound that also counts OUT_OF_BUDGET (or any outcome but FOUND) as found.
     */
    @Test
    void onlyARouteFoundIsFound() {
        for (Route.Outcome outcome : Route.Outcome.values()) {
            Route route = new Route(outcome, List.of(), 1);
            assertEquals(outcome == Route.Outcome.FOUND, route.isFound(), outcome.toString());
        }
    }
}
