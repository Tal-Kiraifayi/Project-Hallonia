package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The reset of a companion whose tick keeps failing: 100 throws in a row give a new body where it stands, once for one
 * trouble, and 1200 clean ticks end the trouble. Expected values are the rules written in {@link BodyReset} and
 * {@link BodyTrouble}: the limits 100 and 1200, the owner's one line {@link JoinLines#reset}, and the three log lines.
 */
class BodyResetTest {
    private static final String WORLD = "world";
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    private static final String NAME = "Wren";
    private static final String OWNER_LINE = NAME + " kept running into a problem and was reset on the spot."
            + " They still have everything they carry.";
    private static final String RESET = "its tick kept throwing: it was given a new body where it stood";
    private static final String NOT_RESET = "its tick kept throwing: giving it a new body where it stands did not work";
    private static final String STILL = "its tick still throws with its new body: nothing more is done about it";
    private static final int TRIES = 100;
    private static final int CLEAN = 1200;

    private final List<String> log = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position(WORLD, 0.5, 1.0, 0.5), NORTH);
    private final FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 5, 5));
    /** While true each body made reads gone from the world at once: the world did not take it. */
    private boolean madeGone;
    /** While true the maker throws. */
    private boolean makerThrows;
    private final BodyMaker<FakeBody> maker = at -> {
        if (makerThrows) {
            throw new IllegalStateException("staged: no body can be made");
        }
        FakeBody body = new FakeBody("body " + (made.size() + 1), at, new ArrayList<>());
        made.add(body);
        if (madeGone) {
            body.goneWithItsChunk();
        }
        return body;
    };
    private final BodyPresence<FakeBody> presence = new BodyPresence<>(NAME, owner, ground, maker, log::add,
            new BodyPresence.BodyChanges<>() {
                @Override
                public void bodyMade(FakeBody body) {
                }

                @Override
                public void remaking(FakeBody body) {
                }

                @Override
                public void leavingWithItsArea(Standing stood, FakeBody body) {
                }

                @Override
                public void lettingGo(FakeBody body) {
                }
            }, made -> new NoReturn());
    private final BodyReset<FakeBody> reset = new BodyReset<>(NAME, presence, owner, log::add);

    /** The presence's own lines ("body spawned") are not the reset's: only these lines are judged. */
    private long logged(String line) {
        return log.stream().filter(line::equals).count();
    }

    private long told() {
        return owner.told().stream().filter(OWNER_LINE::equals).count();
    }

    private FakeBody arrived() {
        presence.arrive(Arrival::aimBesideOwner);
        return presence.body().orElseThrow();
    }

    private void throwTimes(int times) {
        for (int i = 0; i < times; i++) {
            reset.count(true);
        }
    }

    private void cleanTimes(int times) {
        for (int i = 0; i < times; i++) {
            reset.count(false);
        }
    }

    @Test
    void ninetyNineThrowsKeepTheBody() {
        FakeBody first = arrived();
        throwTimes(TRIES - 1);
        assertSame(first, presence.body().orElseThrow(), "the body after 99 throws");
        assertEquals(1, made.size(), "bodies made");
        assertEquals(0, told(), "the owner told");
        assertEquals(0, logged(RESET), "the reset line logged");
    }

    @Test
    void theHundredthThrowGivesAnotherBodyAtTheSameStandingAndHealthAndTheOwnerIsToldOnce() {
        FakeBody first = arrived();
        first.hurtTo(7.5);
        throwTimes(TRIES);
        FakeBody now = presence.body().orElseThrow();
        assertNotSame(first, now, "the body after 100 throws");
        assertEquals(first.standing(), now.standing(), "where it stands");
        assertEquals(7.5, now.health(), "its health");
        assertFalse(first.isInTheWorld(), "the old body in the world");
        assertTrue(now.isInTheWorld(), "the new body in the world");
        assertEquals(List.of(OWNER_LINE), owner.told(), "the lines the owner was told");
        assertEquals(1, logged(RESET), "the reset line logged");
        assertEquals(0, logged(NOT_RESET), "the line that it did not work");
    }

    @Test
    void aSecondRunOfHundredThrowsLogsStillThrowingOnceAndKeepsTheBody() {
        arrived();
        throwTimes(TRIES);
        FakeBody afterTheReset = presence.body().orElseThrow();
        throwTimes(TRIES - 1);
        assertEquals(0, logged(STILL), "still throwing logged after 99 more");
        throwTimes(1);
        assertSame(afterTheReset, presence.body().orElseThrow(), "the body after 100 more throws");
        assertEquals(1, logged(STILL), "still throwing logged after 100 more");
        assertEquals(1, told(), "the owner told in all");
        throwTimes(3 * TRIES);
        assertEquals(1, logged(STILL), "still throwing logged after 300 more");
        assertEquals(2, made.size(), "bodies made in all");
    }

    /** A reset for a companion that can be replaced, with a count of how often it asked. */
    private int asked;
    private final BodyReset<FakeBody> replaceable = new BodyReset<>(NAME, presence, owner, log::add,
            new BodyTrouble(), () -> asked++);

    @Test
    void forACompanionThatCanBeReplacedTheSecondHundredThrowsAskOnceAndLogNothing() {
        arrived();
        for (int i = 0; i < TRIES; i++) {
            replaceable.count(true);
        }
        assertEquals(0, asked, "asked after the reset");
        for (int i = 0; i < TRIES - 1; i++) {
            replaceable.count(true);
        }
        assertEquals(0, asked, "asked after 99 more");
        replaceable.count(true);
        assertEquals(1, asked, "asked after 100 more");
        assertEquals(0, logged(STILL), "still throwing logged at the second limit");
        assertEquals(2, made.size(), "bodies made: the replacement is not this class's doing");
    }

    @Test
    void forACompanionThatCanBeReplacedTheThirdHundredThrowsLogStillThrowingOnceAndAskNothing() {
        arrived();
        for (int i = 0; i < 3 * TRIES - 1; i++) {
            replaceable.count(true);
        }
        assertEquals(0, logged(STILL), "still throwing logged after 299");
        replaceable.count(true);
        assertEquals(1, logged(STILL), "still throwing logged after 300");
        for (int i = 0; i < 5 * TRIES; i++) {
            replaceable.count(true);
        }
        assertEquals(1, logged(STILL), "still throwing logged after 800");
        assertEquals(1, asked, "asked in all");
    }

    @Test
    void forACompanionThatCanBeReplacedAskingStartsAgainAfterTwelveHundredCleanTicks() {
        arrived();
        for (int i = 0; i < 2 * TRIES; i++) {
            replaceable.count(true);
        }
        for (int i = 0; i < CLEAN; i++) {
            replaceable.count(false);
        }
        for (int i = 0; i < 2 * TRIES; i++) {
            replaceable.count(true);
        }
        assertEquals(2, asked, "asked in all");
    }

    @Test
    void forACompanionThatCanBeReplacedStartOverAtEachStageStartsTheLadderAgain() {
        arrived();
        for (int i = 0; i < TRIES + TRIES / 2; i++) {
            replaceable.count(true);
        }
        replaceable.startOver();
        for (int i = 0; i < TRIES; i++) {
            replaceable.count(true);
        }
        assertEquals(0, asked, "asked after a start over in the first stage and 100 throws");
        assertEquals(3, made.size(), "bodies made: one reset in each run of 100");
        for (int i = 0; i < 2 * TRIES; i++) {
            replaceable.count(true);
        }
        assertEquals(1, asked, "asked after the second limit");
        replaceable.startOver();
        for (int i = 0; i < TRIES; i++) {
            replaceable.count(true);
        }
        assertEquals(1, asked, "asked after a start over in the second stage and 100 throws");
        assertEquals(4, made.size(), "bodies made");
    }

    @Test
    void aCleanTickInBetweenStartsTheCountOfThrowsAgainButNotTheTrouble() {
        arrived();
        throwTimes(TRIES - 1);
        cleanTimes(1);
        throwTimes(TRIES - 1);
        assertEquals(1, made.size(), "bodies made after 99, a clean tick and 99");
        throwTimes(1);
        assertEquals(2, made.size(), "bodies made after the 100th in a row");
    }

    @Test
    void twelveHundredCleanTicksEndTheTroubleSoTheNextLimitResetsAgain() {
        arrived();
        throwTimes(TRIES);
        cleanTimes(CLEAN);
        throwTimes(TRIES);
        assertEquals(3, made.size(), "bodies made in all");
        assertEquals(2, told(), "the owner told in all");
        assertEquals(2, logged(RESET), "the reset line logged");
        assertEquals(0, logged(STILL), "still throwing logged");
    }

    @Test
    void elevenHundredNinetyNineCleanTicksDoNotEndTheTrouble() {
        arrived();
        throwTimes(TRIES);
        cleanTimes(CLEAN - 1);
        throwTimes(TRIES);
        assertEquals(2, made.size(), "bodies made in all");
        assertEquals(1, logged(STILL), "still throwing logged");
    }

    @Test
    void aThrowBreaksTheRunOfCleanTicks() {
        arrived();
        throwTimes(TRIES);
        cleanTimes(CLEAN - 1);
        throwTimes(1);
        cleanTimes(1);
        throwTimes(TRIES);
        assertEquals(2, made.size(), "bodies made in all");
    }

    @Test
    void startOverForgetsTheTroubleSoTheNextLimitResetsAgain() {
        arrived();
        throwTimes(TRIES);
        throwTimes(TRIES / 2);
        reset.startOver();
        throwTimes(TRIES);
        assertEquals(3, made.size(), "bodies made in all");
        assertEquals(0, logged(STILL), "still throwing logged");
    }

    @Test
    void aDeadBodyIsNotCounted() {
        FakeBody first = arrived();
        throwTimes(TRIES - 1);
        first.killed();
        throwTimes(5 * TRIES);
        cleanTimes(5 * CLEAN);
        assertEquals(1, made.size(), "bodies made");
        assertEquals(List.of(), owner.told(), "the owner told");
        assertEquals(0, logged(RESET) + logged(NOT_RESET) + logged(STILL), "any line about a new body");
    }

    @Test
    void aBodyGoneFromTheWorldIsNotCounted() {
        FakeBody first = arrived();
        throwTimes(TRIES - 1);
        first.goneWithItsChunk();
        throwTimes(5 * TRIES);
        assertEquals(1, made.size(), "bodies made");
        assertEquals(List.of(), owner.told(), "the owner told");
        assertEquals(0, logged(RESET) + logged(NOT_RESET) + logged(STILL), "any line about a new body");
    }

    @Test
    void noBodyIsNotCounted() {
        throwTimes(5 * TRIES);
        assertEquals(0, made.size(), "bodies made");
        assertEquals(List.of(), log, "the log");
        assertEquals(List.of(), owner.told(), "the owner told");
    }

    @Test
    void aTickThatEndsWithNoBodyDoesNotUseUpTheOneNewBodyOfATrouble() {
        FakeBody first = arrived();
        first.goneWithItsChunk();
        throwTimes(TRIES);
        assertEquals(0, logged(RESET) + logged(NOT_RESET) + logged(STILL), "any line while the body was gone");
        FakeBody next = arrived();
        throwTimes(TRIES);
        assertNotSame(next, presence.body().orElseThrow(), "the body after 100 throws with a body in the world");
        assertEquals(1, logged(RESET), "the reset line logged");
        assertEquals(1, told(), "the owner told");
    }

    @Test
    void aNewBodyTheWorldDidNotTakeTellsTheOwnerNothingAndLogsThatItDidNotWork() {
        FakeBody first = arrived();
        madeGone = true;
        throwTimes(TRIES);
        assertSame(first, presence.body().orElseThrow(), "the body after the refused remake");
        assertTrue(first.isInTheWorld(), "the old body in the world");
        assertEquals(List.of(), owner.told(), "the owner told");
        assertEquals(1, logged(NOT_RESET), "the line that it did not work");
        assertEquals(0, logged(RESET), "the reset line logged");
    }

    @Test
    void aNewBodyThatThrowsTellsTheOwnerNothingLogsThatItDidNotWorkAndThrowsAgain() {
        FakeBody first = arrived();
        throwTimes(TRIES - 1);
        makerThrows = true;
        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> reset.count(true));
        assertEquals("staged: no body can be made", thrown.getMessage(), "what was thrown");
        assertSame(first, presence.body().orElseThrow(), "the body after the failed remake");
        assertEquals(List.of(), owner.told(), "the owner told");
        assertEquals(1, logged(NOT_RESET + ": java.lang.IllegalStateException: staged: no body can be made"),
                "the line that it did not work, with what threw");
        assertEquals(0, logged(RESET), "the reset line logged");
    }

    /** No death return: a presence that is never dead and waiting. */
    private static final class NoReturn implements BodyPresence.DeathReturn {
        @Override
        public void tick() {
        }

        @Override
        public boolean isUnderway() {
            return false;
        }

        @Override
        public String comeLine() {
            throw new IllegalStateException("nothing asks for the come line");
        }
    }
}
