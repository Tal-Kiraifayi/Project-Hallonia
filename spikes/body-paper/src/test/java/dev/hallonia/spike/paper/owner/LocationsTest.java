package dev.hallonia.spike.paper.owner;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.Facing;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

/** The game's place as the core's values, where no world is asked for: which way a place faces. */
class LocationsTest {
    /**
     * Locations.java:26, "Which way this place faces: its yaw and pitch, as the game holds them". Catches the two
     * swapped, and a yaw to the left of zero brought into the range from 0 to 360.
     */
    @Test
    void facingIsThePlacesYawAndPitchAsTheGameHoldsThem() {
        assertEquals(new Facing(-123.5F, 29.25F), Locations.facing(new Location(null, 1.0, 2.0, 3.0, -123.5F, 29.25F)));
    }
}
