package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the cell is the last one the body's middle stood in; a body moves under 0.3 blocks a tick walking or
 * sprinting (the long-walk checks measured 0.281 at most), so more than a block between two looks is a placement.
 */
class LastStandingTest {
    private static final Cell STOOD = new Cell(4, 64, -7);

    @Test
    void movedMoreThanABlockBetweenTwoLooksItWasPutThere() {
        assertEquals(1.0, LastStanding.PUT_THERE);
    }

    @Test
    void nothingIsRememberedAtFirst() {
        assertEquals(Optional.empty(), new LastStanding().cell());
    }

    @Test
    void itRemembersTheCellItsMiddleStoodIn() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        assertEquals(Optional.of(STOOD), last.cell());
    }

    @Test
    void itKeepsTheCellWhileItsMiddleIsWhereItCannotStand() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.at(4.8, -6.1);
        last.at(4.9, -5.925);
        assertEquals(Optional.of(STOOD), last.cell());
    }

    @Test
    void aCellItStandsInLaterTakesItsPlace() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.at(5.5, -6.5);
        last.standsIn(STOOD.offset(1, 0, 0));
        assertEquals(Optional.of(STOOD.offset(1, 0, 0)), last.cell());
    }

    @Test
    void aBodyPutSomewhereElseForgetsWhereItStood() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.at(11.0, 2.0);
        assertEquals(Optional.empty(), last.cell());
    }

    @Test
    void aBlockAcrossInOneLookIsStillAWalk() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.at(5.5, -6.5);
        assertEquals(Optional.of(STOOD), last.cell());
    }

    /** "Moved further than this across ... between two looks, the body was put there": a block and a quarter. */
    @Test
    void aBlockAndAQuarterAcrossInOneLookIsAPlacement() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.at(5.75, -6.5);
        assertEquals(Optional.empty(), last.cell());
    }

    @Test
    void aBodyPutOnAnotherFloorWithoutMovingAcrossForgetsWhereItStood() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.put();
        last.at(4.5, -6.5);
        assertEquals(Optional.empty(), last.cell());
    }

    @Test
    void aBodyPutSomewhereThenStandingRemembersTheNewCell() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.put();
        last.at(4.5, -6.5);
        last.standsIn(STOOD.offset(0, 3, 0));
        assertEquals(Optional.of(STOOD.offset(0, 3, 0)), last.cell());
    }

    @Test
    void aBodyPutWhereItCanStandRemembersTheNewCell() {
        LastStanding last = new LastStanding();
        last.at(4.5, -6.5);
        last.standsIn(STOOD);
        last.at(20.5, 0.5);
        last.standsIn(new Cell(20, 64, 0));
        assertEquals(Optional.of(new Cell(20, 64, 0)), last.cell());
    }
}
