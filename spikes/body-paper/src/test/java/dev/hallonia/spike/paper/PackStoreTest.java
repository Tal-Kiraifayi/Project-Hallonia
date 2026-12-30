package dev.hallonia.spike.paper;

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
}
