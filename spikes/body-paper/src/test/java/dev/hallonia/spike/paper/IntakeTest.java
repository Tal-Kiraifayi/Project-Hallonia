package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class IntakeTest {
    @Test
    void admitsInListOrderUpToTheLimitAndNoMoreUntilOneIsLetGo() {
        Intake intake = new Intake(3, 5);

        assertEquals(List.of(0, 1, 2), intake.admit());
        assertTrue(intake.admit().isEmpty());
        intake.released();
        assertEquals(List.of(3), intake.admit());
    }

    @Test
    void admitsEveryArenaOnceAndThenNone() {
        Intake intake = new Intake(10, 4);

        assertEquals(List.of(0, 1, 2, 3), intake.admit());
        intake.released();
        assertTrue(intake.admit().isEmpty());
    }

    @Test
    void refusesALimitBelowOneAndARelease_withNoneInHand() {
        assertThrows(IllegalArgumentException.class, () -> new Intake(0, 3));
        assertThrows(IllegalStateException.class, () -> new Intake(2, 3).released());
    }

    @Test
    void severalReleasesAtOnceMakeRoomForSeveral() {
        Intake intake = new Intake(2, 6);
        intake.admit();
        intake.released();
        intake.released();

        assertEquals(List.of(2, 3), intake.admit());
    }

    @Test
    void aTakeInThatThrowsIsReturnedAndTheRestOfTheBatchIsStillOffered() {
        Intake intake = new Intake(3, 5);
        List<Integer> offered = new java.util.ArrayList<>();
        IllegalStateException force = new IllegalStateException("force");

        var thrown = intake.takeIn(index -> {
            offered.add(index);
            if (index == 0) {
                throw force;
            }
        });

        assertEquals(List.of(0, 1, 2), offered);
        assertEquals(java.util.Map.of(0, force), thrown);
        intake.released();
        assertEquals(List.of(3), intake.admit());
    }
}
