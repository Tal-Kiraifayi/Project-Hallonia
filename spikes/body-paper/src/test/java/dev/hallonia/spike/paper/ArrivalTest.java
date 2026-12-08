package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The waiting line, written out in full. */
class ArrivalTest {
    /** The waiting line beside the owner names the companion by the name it is given, whatever it is. */
    @Test
    void theWaitingLineCarriesTheNameGiven() {
        assertEquals("Wren is waiting: there is no ground under you they can stand on.", Arrival.waitingLine("Wren"));
    }
}
