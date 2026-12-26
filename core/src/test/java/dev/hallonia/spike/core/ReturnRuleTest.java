package dev.hallonia.spike.core;

import static dev.hallonia.spike.core.ReturnRule.Where.BESIDE_THE_OWNER;
import static dev.hallonia.spike.core.ReturnRule.Where.HOME;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The owner's rulings of 2026-12-25 and 2026-12-26: beside a far owner, at home otherwise. */
class ReturnRuleTest {
    private static final Position HOME_AT = new Position("world", 0.0, 64.0, 0.0);

    private static ReturnRule.Where ownerAt(double x, double y, double z) {
        return ReturnRule.of(false, false, new Position("world", x, y, z), Optional.of(HOME_AT));
    }

    @Test
    void anOwnerExactly128BlocksFromHomeIsAtHome() {
        assertEquals(HOME, ownerAt(128.0, 64.0, 0.0));
    }

    @Test
    void anOwnerNearer() {
        assertEquals(HOME, ownerAt(100.0, 64.0, 0.0));
    }

    @Test
    void anOwnerJustBeyond128HasItBeside() {
        assertEquals(BESIDE_THE_OWNER, ownerAt(128.5, 64.0, 0.0));
        assertEquals(BESIDE_THE_OWNER, ownerAt(129.0, 64.0, 0.0));
    }

    @Test
    void theDistanceIsFlatSoHeightIsNotAsked() {
        assertEquals(HOME, ownerAt(0.0, 300.0, 128.0));
        assertEquals(HOME, ownerAt(90.0, -60.0, 90.0));
        assertEquals(BESIDE_THE_OWNER, ownerAt(91.0, 64.0, 91.0));
    }

    @Test
    void theNetherAndTheEndCountWhateverTheDistance() {
        assertEquals(BESIDE_THE_OWNER, ReturnRule.of(false, true, HOME_AT, Optional.of(HOME_AT)));
    }

    @Test
    void aDeadOwnerHasNoPlaceBesideThemEvenFarAwayOrInTheNether() {
        assertEquals(HOME, ReturnRule.of(true, false, new Position("world", 900.0, 64.0, 0.0), Optional.of(HOME_AT)));
        assertEquals(HOME, ReturnRule.of(true, true, HOME_AT, Optional.of(HOME_AT)));
    }

    @Test
    void aHomeInAnotherWorldThanTheOwnersIsFarther() {
        assertEquals(BESIDE_THE_OWNER, ReturnRule.of(false, false, new Position("world_two", 0.0, 64.0, 0.0),
                Optional.of(HOME_AT)));
    }

    @Test
    void aHomeThatCannotBeMeasuredStaysHome() {
        assertEquals(HOME, ReturnRule.of(false, false, new Position("world", 900.0, 64.0, 0.0), Optional.empty()));
    }

    /** The rule measures from the home it is given: a saved bed that is gone is not a home, the world's spawn is. */
    @Test
    void theSameOwnerIsAtHomeOrNotByTheHomeItIsGiven() {
        Position owner = new Position("world", 10.0, 64.0, 0.0);
        Position bedGone = new Position("world", 500.0, 64.0, 0.0);
        Position spawnNear = new Position("world", 0.0, 64.0, 0.0);
        assertEquals(HOME, ReturnRule.of(false, false, owner, Optional.of(spawnNear)));
        assertEquals(BESIDE_THE_OWNER, ReturnRule.of(false, false, owner, Optional.of(bedGone)));
        Position ownerFar = new Position("world", 500.0, 64.0, 0.0);
        assertEquals(HOME, ReturnRule.of(false, false, ownerFar, Optional.of(bedGone)));
        assertEquals(BESIDE_THE_OWNER, ReturnRule.of(false, false, ownerFar, Optional.of(spawnNear)));
    }
}
