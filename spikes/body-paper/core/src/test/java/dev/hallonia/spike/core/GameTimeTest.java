package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GameTimeTest {
    @Test
    void ticksAreSecondsRoundedUp() {
        assertEquals(5, GameTime.secondsRoundedUp(100));
        assertEquals(5, GameTime.secondsRoundedUp(81));
        assertEquals(4, GameTime.secondsRoundedUp(80));
        assertEquals(1, GameTime.secondsRoundedUp(1));
        assertEquals(1, GameTime.secondsRoundedUp(20));
        assertEquals(2, GameTime.secondsRoundedUp(21));
    }
}
