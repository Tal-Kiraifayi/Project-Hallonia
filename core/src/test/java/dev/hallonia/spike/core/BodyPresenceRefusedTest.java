package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A body the world refuses as it is made, as when a plugin cancels its spawn (HAL-DEF-34): what the log and the owner
 * hear, when the next body is tried, and that the companion comes as soon as a try is let through. The waits are
 * decision 10's, from the first refusal on: 20 ticks doubling to at most 400.
 */
class BodyPresenceRefusedTest {
    private static final String WORLD = "world";
    private static final String NAME = "Wren";
    private static final String OWNERS_LINE = JoinLines.bodyRefused(NAME);
    private static final String SPAWNED = "body spawned";
    private static final Standing HOME = new Standing(new Position(WORLD, -2.5, 1.0, -2.5), new Facing(0.0F, 0.0F));

    private final List<String> log = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    /** The ticks on which the maker was asked for a body, refused or not. */
    private final List<Integer> askedOn = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position(WORLD, 0.5, 1.0, 0.5), new Facing(0.0F, 0.0F));
    private final FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 5, 5));
    private boolean worldRefuses;
    private int tick;

    private final BodyMaker<FakeBody> maker = at -> {
        askedOn.add(tick);
        if (worldRefuses) {
            return Optional.empty();
        }
        FakeBody body = new FakeBody("body " + (made.size() + 1), at, new ArrayList<>());
        made.add(body);
        return Optional.of(body);
    };

    private static final class NoChanges implements BodyPresence.BodyChanges<FakeBody> {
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
    }

    /** A return paced by the core's own rule, at {@link #HOME}, with no monster near. */
    private static final class PacedReturn implements BodyPresence.DeathReturn {
        private final BodyPresence<FakeBody> presence;
        private final Resurrection resurrection = new Resurrection(line -> {
        });
        private final List<DeathLines> told = new ArrayList<>();

        PacedReturn(BodyPresence<FakeBody> presence) {
            this.presence = presence;
        }

        @Override
        public void tick() {
            if (!resurrection.hasBegun()) {
                resurrection.begin();
                presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(HOME)));
                return;
            }
            resurrection.tick(() -> false, presence::spawnBodyAsAsked).ifPresent(told::add);
        }

        @Override
        public boolean isUnderway() {
            return resurrection.hasBegun();
        }

        @Override
        public String comeLine() {
            return "dead";
        }
    }

    private PacedReturn deathReturn;

    private BodyPresence<FakeBody> presence() {
        return new BodyPresence<>(NAME, owner, ground, maker, log::add, new NoChanges(), self -> {
            deathReturn = new PacedReturn(self);
            return deathReturn;
        });
    }

    /** A presence that arrived on tick 0, refused or not as the test has set it. */
    private BodyPresence<FakeBody> arrived() {
        BodyPresence<FakeBody> presence = presence();
        presence.arrive(Arrival::aimBesideOwner);
        return presence;
    }

    private BodyPresence<FakeBody> arrivedRefused() {
        worldRefuses = true;
        return arrived();
    }

    /** Its own ticks up to and with this one. */
    private void runTo(BodyPresence<FakeBody> presence, int last) {
        while (tick < last) {
            tick++;
            presence.tick();
        }
    }

    private long logged(String line) {
        return log.stream().filter(line::equals).count();
    }

    @Test
    void aRefusedBodyIsLoggedAsRefusedAndNeitherAsSpawnedNorAsUnloaded() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        runTo(presence, 1500);
        assertEquals(List.of(RefusedBody.LOG_LINE), log);
        assertEquals(List.of(OWNERS_LINE), owner.told(), "told once, and nothing else");
        assertEquals(Optional.empty(), presence.body());
        assertEquals(Presence.NOT_ARRIVED, presence.presence());
    }

    @Test
    void theTriesWaitFromTheFirstRefusalOnAndNeverStop() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        runTo(presence, 1500);
        assertEquals(List.of(0, 20, 60, 140, 300, 620, 1020, 1420), askedOn);
    }

    @Test
    void theBodyStandsAtTheFirstTryThatIsLetThrough() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        runTo(presence, 100);
        worldRefuses = false;
        runTo(presence, 139);
        assertEquals(Optional.of(OWNERS_LINE), presence.refusedLine(), "until a body stands");
        runTo(presence, 400);
        assertEquals(List.of(0, 20, 60, 140), askedOn);
        assertEquals(List.of(RefusedBody.LOG_LINE, SPAWNED), log, "and no line for a slowed run that ended");
        assertEquals(List.of(OWNERS_LINE), owner.told());
        assertEquals(Optional.empty(), presence.refusedLine());
        assertEquals(Presence.HERE, presence.presence());
    }

    @Test
    void onceABodyHasStayedALaterRefusalIsToldAgainAndWaitsFromTheStart() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        worldRefuses = false;
        runTo(presence, 20 + RemakeBackoff.STAYED_TICKS);
        askedOn.clear();
        worldRefuses = true;
        made.getFirst().goneWithItsChunk();
        runTo(presence, 190);
        assertEquals(List.of(121, 141, 181), askedOn);
        assertEquals(2, logged(RefusedBody.LOG_LINE));
        assertEquals(List.of(OWNERS_LINE, OWNERS_LINE), owner.told());
    }

    @Test
    void aBodyThatDoesNotStayDoesNotMakeTheNextRefusalNews() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        worldRefuses = false;
        runTo(presence, 60);
        worldRefuses = true;
        made.getFirst().goneWithItsChunk();
        runTo(presence, 200);
        assertEquals(1, logged(RefusedBody.LOG_LINE));
        assertEquals(List.of(OWNERS_LINE), owner.told());
    }

    /** Each body's stay counts by itself: two of 60 ticks are not one that stayed 100. */
    @Test
    void twoShortStaysDoNotMakeTheNextRefusalNews() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        worldRefuses = false;
        runTo(presence, 80);
        made.getFirst().goneWithItsChunk();
        while (made.size() < 2 && tick < 1000) {
            runTo(presence, tick + 1);
        }
        assertEquals(2, made.size(), "the scene: a second body");
        runTo(presence, tick + 60);
        askedOn.clear();
        worldRefuses = true;
        made.getLast().goneWithItsChunk();
        while (askedOn.isEmpty() && tick < 2000) {
            runTo(presence, tick + 1);
        }
        assertEquals(1, askedOn.size(), "the scene: one refused try");
        assertEquals(1, logged(RefusedBody.LOG_LINE));
        assertEquals(List.of(OWNERS_LINE), owner.told());
    }

    /** A real unload ends the run of waits, but the body that comes after it has not stayed yet. */
    @Test
    void aRealUnloadDoesNotMakeTheNextRefusalNews() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        worldRefuses = false;
        runTo(presence, 30);
        FakeBody first = made.getFirst();
        Cell stood = first.standing().at().cell();
        ground.notLoaded(WORLD, stood.x() >> 4, stood.z() >> 4);
        first.goneWithItsChunk();
        runTo(presence, 31);
        ground.loadedMeanwhile(WORLD, stood.x() >> 4, stood.z() >> 4);
        while (made.size() < 2 && tick < 100) {
            runTo(presence, tick + 1);
        }
        assertEquals(2, made.size(), "the scene: a second body once the chunk is loaded again");
        refuseAfterFiveTicksMore(presence);
        assertEquals(1, logged(RefusedBody.LOG_LINE));
        assertEquals(List.of(OWNERS_LINE), owner.told());
    }

    /** A death ends the run of waits too, and again the new body has not stayed yet. */
    @Test
    void aDeathDoesNotMakeTheNextRefusalNews() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        worldRefuses = false;
        runTo(presence, 30);
        made.getFirst().killed();
        runTo(presence, 30 + Resurrection.COUNTDOWN_TICKS + 1);
        assertEquals(2, made.size(), "the scene: back from the death");
        refuseAfterFiveTicksMore(presence);
        assertEquals(1, logged(RefusedBody.LOG_LINE));
        assertEquals(List.of(OWNERS_LINE), owner.told());
    }

    private void refuseAfterFiveTicksMore(BodyPresence<FakeBody> presence) {
        runTo(presence, tick + 5);
        askedOn.clear();
        worldRefuses = true;
        made.getLast().goneWithItsChunk();
        runTo(presence, tick + 5);
        assertEquals(1, askedOn.size(), "the scene: one refused try");
    }

    /** Away to the presence, as its last body went with its chunk, but not for being far: that is not told. */
    @Test
    void refusedAfterAnUnloadItIsNotToldTooFarAway() {
        BodyPresence<FakeBody> presence = arrived();
        worldRefuses = true;
        made.getFirst().hurtTo(12.0);
        made.getFirst().goneWithItsChunk();
        runTo(presence, 2 * TimeAway.TOO_FAR_AWAY_TICKS + 10);
        assertEquals(Presence.AWAY, presence.presence());
        assertEquals(List.of(OWNERS_LINE), owner.told());
        assertEquals(Optional.of(OWNERS_LINE), presence.refusedLine());
        worldRefuses = false;
        runTo(presence, 700);
        assertEquals(12.0, made.getLast().health(), "the health kept from the unload was not used up by a refusal");
    }

    /** Why there is no body comes before where it is: neither "waiting for ground" nor "too far away". */
    @Test
    void anOrderGivenWhileTheBodyIsRefusedIsAnsweredWithThat() {
        assertEquals(Optional.of(OWNERS_LINE), arrivedRefused().whyNoOrderIsTaken(), "it never came");
        worldRefuses = false;
        made.clear();
        BodyPresence<FakeBody> presence = arrived();
        worldRefuses = true;
        made.getFirst().goneWithItsChunk();
        runTo(presence, tick + 5);
        assertEquals(Presence.AWAY, presence.presence(), "the scene");
        assertEquals(Optional.of(OWNERS_LINE), presence.whyNoOrderIsTaken(), "its body went, and the next is refused");
    }

    /** From then on it is the chunk that keeps the companion away, and that is what their owner hears. */
    @Test
    void itsChunkUnloadingWhileRefusedMakesItTooFarAway() {
        BodyPresence<FakeBody> presence = arrived();
        worldRefuses = true;
        made.getFirst().goneWithItsChunk();
        runTo(presence, 10);
        ground.notLoaded(WORLD, 0, 0);
        runTo(presence, 300);
        assertEquals(Optional.empty(), presence.refusedLine());
        assertEquals(List.of(OWNERS_LINE, DeathLines.tooFarAwayLine(NAME)), owner.told());
    }

    @Test
    void aRefusedComeIsAnsweredEachTimeAndLoggedOnce() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        assertFalse(presence.comeToOwner(place -> true));
        assertFalse(presence.comeToOwner(place -> true));
        assertEquals(List.of(OWNERS_LINE, OWNERS_LINE, OWNERS_LINE), owner.told());
        assertEquals(List.of(RefusedBody.LOG_LINE), log);
        worldRefuses = false;
        assertTrue(presence.comeToOwner(place -> true), "a come waits for nothing");
        assertEquals(Presence.HERE, presence.presence());
    }

    @Test
    void aComeThatIsTheFirstToBeRefusedIsToldOnce() {
        BodyPresence<FakeBody> presence = presence();
        worldRefuses = true;
        assertFalse(presence.comeToOwner(place -> true));
        assertEquals(List.of(OWNERS_LINE), owner.told());
        assertEquals(List.of(RefusedBody.LOG_LINE), log);
    }

    @Test
    void aRefusedReturnStaysDeadWaitsTheSameAndThenComesBack() {
        BodyPresence<FakeBody> presence = arrived();
        FakeBody dead = made.getFirst();
        worldRefuses = true;
        dead.killed();
        askedOn.clear();
        int firstTry = Resurrection.COUNTDOWN_TICKS + 1;
        runTo(presence, firstTry + 100);
        assertEquals(List.of(firstTry, firstTry + 20, firstTry + 60), askedOn);
        assertSame(dead, presence.body().orElseThrow());
        assertEquals(Presence.DEAD, presence.presence());
        assertEquals(List.of(OWNERS_LINE), owner.told());
        assertEquals(List.of(DeathLines.noValidLocation), deathReturn.told, "held, and not resurrected");
        worldRefuses = false;
        runTo(presence, firstTry + 140);
        assertEquals(Presence.HERE, presence.presence());
        assertEquals(List.of(DeathLines.noValidLocation, DeathLines.resurrectedStatus), deathReturn.told);
        assertEquals(List.of(SPAWNED, RefusedBody.LOG_LINE, SPAWNED), log);
    }

    @Test
    void aComeWhileARefusedReturnWaitsNamesTheCause() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        runTo(presence, 10);
        assertFalse(presence.comeToOwner(place -> true));
        assertEquals(List.of("dead"), owner.told(), "in the countdown, the return's own line");
        worldRefuses = true;
        runTo(presence, Resurrection.COUNTDOWN_TICKS + 11);
        assertFalse(presence.comeToOwner(place -> true));
        assertEquals(List.of("dead", OWNERS_LINE, "Wren is dead. " + OWNERS_LINE), owner.told());
    }

    @Test
    void aRefusedRemakeLeavesTheCompanionTheBodyTheyHad() {
        BodyPresence<FakeBody> presence = arrived();
        worldRefuses = true;
        assertFalse(presence.remakeInPlace());
        assertSame(made.getFirst(), presence.body().orElseThrow());
        assertTrue(made.getFirst().isInTheWorld());
        assertEquals(List.of(SPAWNED), log, "the line of the first body only");
    }

    @Test
    void aRefusedTakingOfAPlaceLeavesTheOldOneItsBody() {
        BodyPresence<FakeBody> old = arrived();
        worldRefuses = true;
        BodyPresence<FakeBody> next = presence();
        assertFalse(next.takeThePlaceOf(old, () -> log.add("handed over")));
        assertSame(made.getFirst(), old.body().orElseThrow());
        assertTrue(made.getFirst().isInTheWorld());
        assertEquals(Optional.empty(), next.body());
        assertEquals(List.of(SPAWNED), log);
    }

    @Test
    void aPuttingAwayEndsTheWaitAndTheNextRefusalIsToldAgain() {
        BodyPresence<FakeBody> presence = arrivedRefused();
        runTo(presence, 70);
        assertTrue(presence.putAway());
        assertEquals(Optional.empty(), presence.refusedLine());
        askedOn.clear();
        runTo(presence, 71);
        assertEquals(List.of(71), askedOn);
        assertEquals(List.of(OWNERS_LINE, OWNERS_LINE), owner.told());
    }
}
