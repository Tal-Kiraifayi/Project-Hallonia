package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

/** Expectations: issue 478, and the two readers' high finding: a throw never leaves a wrong record to be handed on. */
class SameRecordAgainTest {
    private final SameRecordAgain<Object> again = new SameRecordAgain<>();

    private static SameRecordAgain.Signs signs(boolean slots, boolean beside, List<Integer> failed, int food,
            double saturation, OptionalDouble health) {
        return new SameRecordAgain.Signs(slots, beside, failed, List.of(), food, saturation, health,
                OwnerPages.BLANK);
    }

    private static SameRecordAgain.Signs idle() {
        return signs(false, false, List.of(), 20, 5.0, OptionalDouble.of(20.0));
    }

    private Object look(SameRecordAgain.Signs signs) {
        return again.look(() -> signs, made -> new Object());
    }

    @Test
    void oneHundredIdleLooksMakeTheRecordOnce() {
        Object first = look(idle());
        for (int tick = 0; tick < 100; tick++) {
            assertSame(first, look(idle()));
        }
        assertEquals(1, again.built());
    }

    /** Fails if a changed slot is not a sign: {@code !slotsChanged} removed from sameAs. */
    @Test
    void aChangedSlotMakesANewRecord() {
        Object first = look(idle());
        assertNotSame(first, look(signs(true, false, List.of(), 20, 5.0, OptionalDouble.of(20.0))));
    }

    @Test
    void aChangedPieceBesideThePackMakesANewRecord() {
        Object first = look(idle());
        assertNotSame(first, look(signs(false, true, List.of(), 20, 5.0, OptionalDouble.of(20.0))));
    }

    @Test
    void foodSaturationAndHealthEachMakeANewRecord() {
        Object first = look(idle());
        Object byFood = look(signs(false, false, List.of(), 19, 5.0, OptionalDouble.of(20.0)));
        assertNotSame(first, byFood);
        Object bySaturation = look(signs(false, false, List.of(), 19, 4.0, OptionalDouble.of(20.0)));
        assertNotSame(byFood, bySaturation);
        Object byHealth = look(signs(false, false, List.of(), 19, 4.0, OptionalDouble.of(10.0)));
        assertNotSame(bySaturation, byHealth);
        assertNotSame(byHealth, look(signs(false, false, List.of(), 19, 4.0, OptionalDouble.empty())));
    }

    @Test
    void aSlotThatFailedMakesANewRecordWhenItAppearsAndWhenItGoes() {
        Object first = look(idle());
        Object failing = look(signs(false, false, List.of(3), 20, 5.0, OptionalDouble.of(20.0)));
        assertNotSame(first, failing);
        assertSame(failing, look(signs(false, false, List.of(3), 20, 5.0, OptionalDouble.of(20.0))));
        assertNotSame(failing, look(idle()));
    }

    /** Fails if what the owner wrote in the book is left out of the signs: it would wait for another change. */
    @Test
    void aPageTheOwnerWroteMakesANewRecord() {
        Object first = look(idle());
        SameRecordAgain.Signs written = new SameRecordAgain.Signs(false, false, List.of(), List.of(), 20, 5.0,
                OptionalDouble.of(20.0), OwnerPages.in(List.of("", "", "", "Hello")));
        Object second = look(written);
        assertNotSame(first, second);
        assertSame(second, look(written));
    }

    /** Fails if the pieces beside the pack that could not be made into bytes are left out of the signs. */
    @Test
    void aPieceBesideThePackThatFailedMakesANewRecordWhenItAppearsAndWhenItGoes() {
        Object first = look(idle());
        SameRecordAgain.Signs failing = new SameRecordAgain.Signs(false, false, List.of(), List.of(2), 20, 5.0,
                OptionalDouble.of(20.0), OwnerPages.BLANK);
        Object second = look(failing);
        assertNotSame(first, second);
        assertSame(second, look(failing));
        assertNotSame(second, look(idle()));
    }

    /** Fails if the last record is kept when a look throws after taking a change in. */
    @Test
    void aThrowInTheMiddleThenAnUnchangedLookMakesANewRecord() {
        Object first = look(idle());
        assertThrows(IllegalStateException.class, () -> again.look(() -> {
            throw new IllegalStateException("health could not be read");
        }, made -> new Object()));
        Object after = look(idle()); // what the throw took in is already compared with: nothing differs now
        assertNotSame(first, after);
        assertSame(after, look(idle()));
    }

    @Test
    void aThrowWhileMakingTheRecordThenTheQuitMakesANewRecord() {
        Object first = look(idle());
        assertThrows(OutOfMemoryError.class, () -> again.look(
                () -> signs(true, false, List.of(), 20, 5.0, OptionalDouble.of(20.0)), made -> {
                    throw new OutOfMemoryError();
                }));
        assertNotSame(first, look(idle()), "the quit's look");
    }

    @Test
    void aForgottenRecordIsMadeAgain() {
        Object first = look(idle());
        again.forget();
        assertNotSame(first, look(idle()));
    }
}
