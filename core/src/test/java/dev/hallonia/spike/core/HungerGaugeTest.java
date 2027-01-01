package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expected values as Paper's check hunger_gauge has them. */
class HungerGaugeTest {
    @Test
    void fullItSaysHowMuchAndNoMore() {
        assertEquals(20, HungerGauge.pieces(20));
        assertEquals("Food 20 of 20", HungerGauge.name(20));
        assertEquals("Saturation 5.0", HungerGauge.detail(20, 5.0F, false));
    }

    @Test
    void atSixItIsTooHungryToSprintAndAtSevenNot() {
        assertEquals("Saturation 0.0, too hungry to sprint", HungerGauge.detail(6, 0.0F, false));
        assertEquals("Saturation 0.0", HungerGauge.detail(7, 0.0F, false));
        assertEquals("Saturation 0.0, too hungry to sprint, Hunger effect", HungerGauge.detail(6, 0.0F, true));
    }

    @Test
    void emptyItStillShowsOnePiece() {
        assertEquals(1, HungerGauge.pieces(0));
        assertEquals("Food 0 of 20", HungerGauge.name(0));
    }
}
