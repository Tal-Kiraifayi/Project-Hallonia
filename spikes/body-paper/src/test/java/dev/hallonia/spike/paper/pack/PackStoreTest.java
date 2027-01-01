package dev.hallonia.spike.paper.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Another plugin can put more in a slot than a stack holds: nothing is added there, and nothing taken away. */
class PackStoreTest {
    @Test
    void anOverfullStackHasNoRoomAndNotLessThanNone() {
        assertEquals(0, PackStore.roomOn(65, 64));
        assertEquals(0, PackStore.roomOn(64, 64));
        assertEquals(4, PackStore.roomOn(60, 64));
    }

    /** A stack with no room takes nothing, so nothing is written to its slot: no write for an add of 0. */
    @Test
    void aStackWithNoRoomIsAddedNothingAndSoNotWritten() {
        assertEquals(0, PackStore.addedTo(65, 64, 5));
        assertEquals(0, PackStore.addedTo(64, 64, 5));
        assertEquals(4, PackStore.addedTo(60, 64, 10));
        assertEquals(3, PackStore.addedTo(10, 64, 3));
    }
}
