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
        assertEquals(2, logged.size(), "one line a death, and the same cause again is not logged: " + logged);
        assertTrue(logged.stream().allMatch(line -> line.startsWith("HALLONIA|error|unknown|coming back|")),
                logged.toString());
    }

    /** A try that puts the body back throws for this cause; the next one asks 20 ticks later. */
    private Optional<DeathLines> laterTryThrowing(String cause) {
        return laterTryThrowing(new IllegalStateException(cause));
    }

    private Optional<DeathLines> laterTryThrowing(RuntimeException threw) {
        waitBetweenTries(Resurrection.TRY_EVERY_TICKS - 1);
        return resurrection.tick(NO_MONSTER, () -> {
            throw threw;
        });
    }

    /** As thrown at this line of the maker. */
    private static RuntimeException thrownAt(int line, String message) {
        RuntimeException threw = new IllegalStateException(message);
        threw.setStackTrace(new StackTraceElement[] {new StackTraceElement("Maker", "make", "Maker.java", line)});
        return threw;
    }

    /** The first try of this death throws, and that is raised. */
    private void firstTryThrowing(RuntimeException threw) {
        countDown();
        assertThrows(RuntimeException.class, () -> resurrection.tick(NO_MONSTER, () -> {
            throw threw;
        }));
    }

    /** Only the first throw of a death is raised; another cause after it must still leave a line, and only one. */
    @Test
    void aLaterTryThatThrowsForAnotherCauseIsLoggedOnceForEachCause() {
        firstTryThrowing(thrownAt(1, "one"));
        RuntimeException another = new IllegalArgumentException("three");
        another.setStackTrace(thrownAt(1, "").getStackTrace());
        for (RuntimeException threw : List.of(thrownAt(1, "one"), thrownAt(2, "two"), thrownAt(2, "two"),
                thrownAt(1, "one"), another, thrownAt(2, "two"), another)) {
            assertEquals(Optional.empty(), laterTryThrowing(threw), threw.toString());
        }
        assertEquals(List.of(KnownError.unknownLine("coming back", thrownAt(1, "one")),
                KnownError.unknownLine("coming back", thrownAt(2, "two")),
                "the return threw again, for another cause: java.lang.IllegalStateException: two",
                KnownError.unknownLine("coming back", another),
                "the return threw again, for another cause: java.lang.IllegalArgumentException: three"), logged);
    }

    /** The first is logged with its stack trace by the caller; a later one has nobody else to do it. */
    @Test
    void aLaterCauseReachesTheLogAsATroubleWithWhatWasThrown() {
        List<RuntimeException> troubles = new ArrayList<>();
        Resurrection another = new Resurrection(new SessionLog() {
            @Override
            public void line(String line) {
            }

            @Override
            public void trouble(String line, RuntimeException trouble) {
                troubles.add(trouble);
            }
        });
        another.begin();
        RuntimeException first = thrownAt(1, "one");
        RuntimeException later = thrownAt(2, "two");
        List<RuntimeException> raised = new ArrayList<>();
        for (RuntimeException threw : List.of(first, later)) {
            for (int tick = 0; tick < Resurrection.COUNTDOWN_TICKS; tick++) {
                try {
                    another.tick(NO_MONSTER, () -> {
                        throw threw;
                    });
                } catch (RuntimeException reached) {
                    raised.add(reached);
                }
            }
        }
        assertEquals(List.of(first), raised, "goes on to the caller");
        assertEquals(List.of(later), troubles, "logged as troubles");
    }

    /** A message that names the new body is new at each try; the cause is not. */
    @Test
    void theSameCauseWithANewMessageAtEachTryIsNotLoggedAgain() {
        firstTryThrowing(thrownAt(1, "body 1 can not be taken on"));
        for (int body = 2; body <= 5; body++) {
            assertEquals(Optional.empty(), laterTryThrowing(thrownAt(1, "body " + body + " can not be taken on")));
        }
        assertEquals(List.of(KnownError.unknownLine("coming back", thrownAt(1, ""))), logged);
    }

    /**
     * One raised and nine logged make the ten causes a death tells apart; the next death counts anew. Each has its
     * error's line, and each of the nine the line with its message too.
     */
    @Test
    void aDeathLogsNoMoreThanItsMostCauses() {
        firstTryThrowing(thrownAt(1, "line 1"));
        for (int line = 2; line <= 30; line++) {
            assertEquals(Optional.empty(), laterTryThrowing(thrownAt(line, "line " + line)));
        }
        assertEquals(10 + 9, logged.size(), "lines: " + logged);
        firstTryThrowing(thrownAt(30, "line 30"));
        laterTryThrowing(thrownAt(29, "line 29"));
        assertEquals(10 + 9 + 2 + 1, logged.size(), "a new death");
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
