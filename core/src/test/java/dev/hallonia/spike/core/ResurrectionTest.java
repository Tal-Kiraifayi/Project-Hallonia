package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    private final List<String> logged = new ArrayList<>();
    private final Resurrection resurrection = new Resurrection(logged::add);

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
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 2);
        assertEquals(Optional.of(Hold.MONSTERS), resurrection.hold());
        assertEquals(Optional.of(DeathLines.resurrectedStatus), resurrection.tick(NO_MONSTER, GROUND));
    }

    @Test
    void noGroundHoldsItAndIsToldOnceWhenTheHoldBegins() {
        countDown();
        assertEquals(Optional.of(DeathLines.noValidLocation), resurrection.tick(NO_MONSTER, NO_GROUND));
        assertEquals(Optional.empty(), resurrection.tick(NO_MONSTER, NO_GROUND));
        assertEquals(Optional.of(Hold.NO_GROUND), resurrection.hold());
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 2);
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
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
        assertEquals(Optional.of(DeathLines.noValidLocation), resurrection.tick(NO_MONSTER, NO_GROUND));
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.noValidLocation), resurrection.heardOnCome());
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
        assertEquals(Optional.empty(), resurrection.tick(MONSTER, GROUND));
        assertEquals(List.of(DeathLines.deathNotice, DeathLines.monsterNearby), resurrection.heardOnCome());
    }

    @Test
    void eachDeathTellsItsHoldsAgain() {
        countDown();
        resurrection.tick(MONSTER, GROUND);
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
        resurrection.tick(NO_MONSTER, GROUND);
        countDown();
        assertEquals(Optional.of(DeathLines.monsterNearby), resurrection.tick(MONSTER, GROUND));
    }

    /** Issue 432: a throw is reported once for a death, not at each try, and the return is not given up. */
    @Test
    void aTryThatThrowsIsRaisedOnceInADeathAndTriedAgain() {
        BooleanSupplier throwing = () -> {
            throw new IllegalStateException("staged: no body can be made");
        };
        for (int death = 1; death <= 2; death++) {
            countDown();
            assertThrows(IllegalStateException.class, () -> resurrection.tick(NO_MONSTER, throwing), "death " + death);
            for (int attempt = 2; attempt <= 4; attempt++) {
                waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
                assertEquals(Optional.empty(), resurrection.tick(NO_MONSTER, throwing), "try " + attempt);
                assertTrue(resurrection.hasBegun(), "still dead after try " + attempt);
            }
            waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
            assertEquals(Optional.of(DeathLines.resurrectedStatus), resurrection.tick(NO_MONSTER, GROUND));
        }
        assertEquals(List.of(), logged, "the same cause again is not logged");
    }

    /** A try that puts the body back throws for this cause; the next one asks 20 ticks later. */
    private Optional<DeathLines> laterTryThrowing(String cause) {
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
        return resurrection.tick(NO_MONSTER, () -> {
            throw new IllegalStateException(cause);
        });
    }

    /** Only the first throw of a death is raised; another cause after it must still leave a line, and only one. */
    @Test
    void aLaterTryThatThrowsForAnotherCauseIsLoggedOnceForEachCause() {
        countDown();
        assertThrows(IllegalStateException.class, () -> resurrection.tick(NO_MONSTER, () -> {
            throw new IllegalStateException("one");
        }));
        for (String cause : List.of("one", "two", "two", "one", "three", "two")) {
            assertEquals(Optional.empty(), laterTryThrowing(cause), cause);
        }
        assertEquals(List.of("the return threw again, for another cause: java.lang.IllegalStateException: two",
                "the return threw again, for another cause: java.lang.IllegalStateException: three"), logged);
    }

    /** The monster has left and putting the body back throws: no monster holds it now, and come must not say so. */
    @Test
    void aTryThatThrowsAfterTheMonsterHasLeftIsNotHeldByIt() {
        countDown();
        assertEquals(Optional.of(DeathLines.monsterNearby), resurrection.tick(MONSTER, GROUND));
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
        assertThrows(IllegalStateException.class, () -> resurrection.tick(NO_MONSTER, () -> {
            throw new IllegalStateException("staged: the new body can not be taken on");
        }));
        for (int attempt = 2; attempt <= 3; attempt++) {
            assertEquals(Optional.empty(), resurrection.hold());
            assertEquals(List.of(DeathLines.deathNotice, DeathLines.resurrectTimer), resurrection.heardOnCome());
            laterTryThrowing("staged: the new body can not be taken on");
        }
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

    /** The ticks between two tries: neither the monster nor the ground is asked. */
    private void waitBetweenTries(int ticks) {
        BooleanSupplier notAsked = () -> {
            throw new AssertionError("asked between two tries");
        };
        for (int tick = 0; tick < ticks; tick++) {
            assertEquals(Optional.empty(), resurrection.tick(notAsked, notAsked), "tick " + tick + " between tries");
        }
    }

    @Test
    void whileAMonsterHoldsItTheMonsterIsAskedOnceInATryOverALongWait() {
        countDown();
        int[] asked = {0};
        int ticks = 1000;
        for (int tick = 0; tick < ticks; tick++) {
            resurrection.tick(() -> {
                asked[0]++;
                return true;
            }, GROUND);
        }
        assertEquals(ticks / Resurrection.TRY_EVERY_TICKS, asked[0]);
    }

    @Test
    void whileNoGroundHoldsItMonsterAndGroundAreAskedTogetherOnceInATryOverALongWait() {
        countDown();
        int[] monsterAsked = {0};
        int[] groundTried = {0};
        int ticks = 1000;
        for (int tick = 0; tick < ticks; tick++) {
            resurrection.tick(() -> {
                monsterAsked[0]++;
                return false;
            }, () -> {
                groundTried[0]++;
                return false;
            });
        }
        assertEquals(ticks / Resurrection.TRY_EVERY_TICKS, monsterAsked[0]);
        assertEquals(monsterAsked[0], groundTried[0]);
    }

    @Test
    void theFirstTryAfterTheCountdownComesWithNoDelay() {
        countDown();
        List<String> asked = new ArrayList<>();
        resurrection.tick(() -> {
            asked.add("monster");
            return false;
        }, () -> asked.add("ground"));
        assertEquals(List.of("monster", "ground"), asked);
    }

    @Test
    void aMonsterThatAppearsBetweenTwoTriesStillHoldsIt() {
        countDown();
        assertEquals(Optional.of(DeathLines.noValidLocation), resurrection.tick(NO_MONSTER, NO_GROUND));
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
        BooleanSupplier groundNotTriedWithAMonsterNear = () -> {
            throw new AssertionError("the ground was tried with a monster near");
        };
        assertEquals(Optional.of(DeathLines.monsterNearby), resurrection.tick(MONSTER, groundNotTriedWithAMonsterNear));
        assertEquals(Optional.of(Hold.MONSTERS), resurrection.hold());
    }

    @Test
    void itComesBackWithinATryRhythmOnceBothHoldsAreGone() {
        countDown();
        assertEquals(Optional.of(DeathLines.monsterNearby), resurrection.tick(MONSTER, NO_GROUND));
        int ticks = 0;
        Optional<DeathLines> told = Optional.empty();
        while (told.isEmpty() && ticks < 2 * Resurrection.TRY_EVERY_TICKS) {
            ticks++;
            told = resurrection.tick(NO_MONSTER, GROUND);
        }
        assertEquals(Optional.of(DeathLines.resurrectedStatus), told);
        assertTrue(ticks <= Resurrection.TRY_EVERY_TICKS, "back after " + ticks + " ticks");
    }
}
