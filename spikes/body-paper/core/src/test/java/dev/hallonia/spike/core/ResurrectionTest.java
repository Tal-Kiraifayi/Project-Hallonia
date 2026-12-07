package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Resurrection.Hold;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the return's rules in the Resurrection Javadoc, from the owner's ruling of 2026-12-07 ("So why not
 * resurrect the companions while I am dead? That is fine as long as I am still logged into the server") and the loop
 * contract's row W3 (Proposed): a 100-tick countdown; held by a monster near the place or no ground there, each hold told
 * once when it begins; the return told once; on {@code come}, that it is dead and then the time left or what holds it.
 */
class ResurrectionTest {
    private static final BooleanSupplier NO_MONSTER = () -> false;
    private static final BooleanSupplier MONSTER = () -> true;
    private static final BooleanSupplier GROUND = () -> true;
    private static final BooleanSupplier NO_GROUND = () -> false;

    private final Resurrection resurrection = new Resurrection();

    /** Ticks the countdown down to its last tick, every tick telling nothing. */
    private void countDown() {
        resurrection.begin();
        for (int tick = 1; tick < Resurrection.COUNTDOWN_TICKS; tick++) {
            assertEquals(Optional.empty(), resurrection.tick(MONSTER, NO_GROUND), "tick " + tick + " of the countdown");
        }
    }

    @Test
    void notBegunUntilItIsDead() {
        assertFalse(resurrection.hasBegun());
        resurrection.begin();
        assertTrue(resurrection.hasBegun());
    }

    @Test
    void itComesBackWhenItsCountdownEnds() {
        countDown();
        assertEquals(1, resurrection.ticksLeft());
        assertEquals(Optional.of(DeathLines.resurrectedStatus), resurrection.tick(NO_MONSTER, GROUND));
        assertFalse(resurrection.hasBegun());
    }

    @Test
    void theCountdownIsAskedNothingBeforeItEnds() {
        resurrection.begin();
        List<String> asked = new ArrayList<>();
        resurrection.tick(() -> asked.add("monster"), () -> asked.add("ground"));
        assertEquals(List.of(), asked);
        assertEquals(Resurrection.COUNTDOWN_TICKS - 1, resurrection.ticksLeft());
    }

    @Test
    void aMonsterHoldsItAndIsToldOnceWhenTheHoldBegins() {
        countDown();
        assertEquals(Optional.of(DeathLines.monsterNearby), resurrection.tick(MONSTER, GROUND));
        assertEquals(Optional.empty(), resurrection.tick(MONSTER, GROUND));
        assertEquals(Optional.of(Hold.MONSTERS), resurrection.hold());
        assertEquals(Optional.of(DeathLines.resurrectedStatus), resurrection.tick(NO_MONSTER, GROUND));
    }

    @Test
    void noGroundHoldsItAndIsToldOnceWhenTheHoldBegins() {
        countDown();
        assertEquals(Optional.of(DeathLines.noValidLocation), resurrection.tick(NO_MONSTER, NO_GROUND));
        assertEquals(Optional.empty(), resurrection.tick(NO_MONSTER, NO_GROUND));
        assertEquals(Optional.of(Hold.NO_GROUND), resurrection.hold());
        assertEquals(Optional.of(DeathLines.resurrectedStatus), resurrection.tick(NO_MONSTER, GROUND));
    }

    @Test
    void aMonsterIsAskedBeforeTheGroundIsTried() {
        countDown();
        List<String> asked = new ArrayList<>();
        resurrection.tick(() -> asked.add("monster"), () -> asked.add("ground"));
        assertEquals(List.of("monster"), asked);
    }

    @Test
    void aHoldThatSwitchesTellsEachKindOnceAndComeNamesTheHoldInForce() {
        countDown();
        assertEquals(Optional.of(DeathLines.monsterNearby), resurrection.tick(MONSTER, GROUND));
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.monsterNearby), resurrection.heardOnCome());
        assertEquals(Optional.of(DeathLines.noValidLocation), resurrection.tick(NO_MONSTER, NO_GROUND));
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.noValidLocation), resurrection.heardOnCome());
        assertEquals(Optional.empty(), resurrection.tick(MONSTER, GROUND));
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.monsterNearby), resurrection.heardOnCome());
    }

    @Test
    void eachDeathTellsItsHoldsAgain() {
        countDown();
        resurrection.tick(MONSTER, GROUND);
        resurrection.tick(NO_MONSTER, GROUND);
        countDown();
        assertEquals(Optional.of(DeathLines.monsterNearby), resurrection.tick(MONSTER, GROUND));
    }

    @Test
    void comeWhileItCountsDownGivesTheTimeLeft() {
        resurrection.begin();
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.resurrectTimer), resurrection.heardOnCome());
        assertEquals(Resurrection.COUNTDOWN_TICKS, resurrection.ticksLeft());
    }

    @Test
    void comeWhileAMonsterHoldsItSaysSo() {
        countDown();
        resurrection.tick(MONSTER, GROUND);
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.monsterNearby), resurrection.heardOnCome());
    }

    @Test
    void comeWhileNoGroundHoldsItSaysSo() {
        countDown();
        resurrection.tick(NO_MONSTER, NO_GROUND);
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.noValidLocation), resurrection.heardOnCome());
    }

    @Test
    void beforeItHasBegunTheWholeCountdownIsLeft() {
        assertEquals(Resurrection.COUNTDOWN_TICKS, resurrection.ticksLeft());
    }
}
