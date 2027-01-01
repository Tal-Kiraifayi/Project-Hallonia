package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Where a dead companion comes back, what is asked about it and what its owner is told ({@link Respawn}), on fakes. The
 * expected lines are the owner's words, written out; the ticks are the 5 seconds of the countdown and one try a second.
 */
class RespawnTest {
    private static final String WORLD = "world";
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    /** Ticks from the first tick dead to the first try: 5 seconds. */
    private static final int COUNTDOWN = 100;
    private static final int A_SECOND = 20;
    private static final Standing BED = new Standing(new Position(WORLD, 10.5, 1.0, 0.5), NORTH);
    private static final Standing SPAWN = new Standing(new Position(WORLD, -10.5, 1.0, 0.5), NORTH);
    private static final String ONCE_SAFE = " in 5 seconds, once no monster is within 10 blocks there.";

    private final List<String> logged = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position(WORLD, 0.5, 1.0, 0.5), NORTH);
    private final FakeReturnWorld world = new FakeReturnWorld(owner).sleptIn(BED).spawnAt(SPAWN);
    private final FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-20, -20, 20, 20));
    private Supplier<Arrival.Attempt> whereTo;
    /** Where each new body was made. */
    private final List<Standing> bodies = new ArrayList<>();
    private int cameBack;
    private final Respawn respawn = new Respawn("Wren", owner, world, ground, logged::add, tries -> whereTo = tries,
            () -> {
                Optional<Standing> place = whereTo.get().place();
                place.ifPresent(bodies::add);
                return place.isPresent();
            }, () -> cameBack++);

    private void tickTimes(int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            respawn.tick();
        }
    }

    @Test
    void itComesBackAtItsOwnersBedWhenTheCountdownEnds() {
        tickTimes(COUNTDOWN);
        assertEquals(List.of(), bodies, "bodies before the countdown ended");
        assertTrue(respawn.isUnderway(), "underway before the countdown ended");
        tickTimes(1);
        assertAll(
                () -> assertEquals(List.of(BED), bodies),
                () -> assertFalse(respawn.isUnderway(), "still underway"),
                () -> assertEquals(1, cameBack, "what coming back means, run"),
                () -> assertEquals(List.of("Wren was killed. They come back at your bed" + ONCE_SAFE,
                        "Wren is resurrected now at your bed."), owner.told()));
    }

    @Test
    void withNoBedItComesBackAtTheWorldsSpawn() {
        world.lostTheirBed();
        tickTimes(COUNTDOWN + 1);
        assertEquals(List.of(SPAWN), bodies);
        assertEquals(List.of("Wren was killed. They come back at the world's spawn" + ONCE_SAFE,
                "Wren is resurrected now at the world's spawn."), owner.told());
    }

    @Test
    void itsOwnerMoreThan128BlocksFromTheirBedHasItBesideThem() {
        ground.with(WORLD, new BlockWorld().floor(-160, -20, 20, 20));
        owner.moveTo(new Position(WORLD, -130.5, 1.0, 0.5), NORTH);
        tickTimes(COUNTDOWN + 1);
        assertEquals(1, bodies.size(), "bodies made");
        assertTrue(bodies.getFirst().at().squaredDistanceTo(owner.position()) <= 9.0, "beside them: " + bodies);
        assertEquals(List.of("Wren was killed. They come back at your side" + ONCE_SAFE,
                "Wren is resurrected now at your side."), owner.told());
    }

    /** An owner in the Nether or the End is away whatever the distance, and their home is not even looked up. */
    @Test
    void itsOwnerInTheNetherOrTheEndHasItBesideThemWithNoLookAtTheirHome() {
        world.ownerInNetherOrEnd();
        tickTimes(COUNTDOWN + 1);
        assertTrue(bodies.getFirst().at().squaredDistanceTo(owner.position()) <= 9.0, "beside them: " + bodies);
        assertEquals(List.of("monster near 0.5 1.0 0.5"), world.asked());
    }

    /** A dead owner has no side to come back at, also in the Nether: it comes back at their home. */
    @Test
    void aDeadOwnersCompanionComesBackAtTheirHome() {
        world.ownerInNetherOrEnd().ownerDead(true);
        tickTimes(COUNTDOWN + 1);
        assertEquals(List.of(BED), bodies);
    }

    @Test
    void aMonsterNearTheBedHoldsItToldOnceUntilATryFindsItGone() {
        world.monsterAt(new Position(WORLD, 15.5, 1.0, 0.5));
        tickTimes(COUNTDOWN + 1 + 2 * A_SECOND);
        assertEquals(List.of(), bodies, "bodies with the monster near");
        world.monsterGone();
        tickTimes(A_SECOND - 1);
        assertEquals(List.of(), bodies, "bodies between two tries");
        tickTimes(1);
        assertAll(
                () -> assertEquals(List.of(BED), bodies),
                () -> assertEquals(List.of("Wren was killed. They come back at your bed" + ONCE_SAFE,
                        "Wren cannot resurrect until monsters are gone", "Wren is resurrected now at your bed."),
                        owner.told()),
                () -> assertEquals(List.of("killed", "return delayed: a monster is near where it comes back"),
                        logged));
    }

    /** Beside its owner it asks for monsters there, and not at the bed. */
    @Test
    void besideItsOwnerTheMonsterAtTheBedDoesNotHoldIt() {
        ground.with(WORLD, new BlockWorld().floor(-160, -20, 20, 20));
        owner.moveTo(new Position(WORLD, -130.5, 1.0, 0.5), NORTH);
        world.monsterAt(BED.at());
        tickTimes(COUNTDOWN + 1);
        assertEquals(1, bodies.size(), "bodies made");
    }

    /** One look at the home for the line told, and one in each try: none in the ticks between. */
    @Test
    void itLooksAtTheHomeOnceInEachTryAndNeverBetween() {
        world.monsterAt(BED.at());
        tickTimes(COUNTDOWN);
        assertEquals(List.of("respawn point"), world.asked(), "asked until the countdown ended");
        tickTimes(3 * A_SECOND);
        assertEquals(List.of("respawn point", "respawn point", "monster near 10.5 1.0 0.5", "respawn point",
                "monster near 10.5 1.0 0.5", "respawn point", "monster near 10.5 1.0 0.5"), world.asked());
    }

    @Test
    void aHomeInAWorldNotLoadedHoldsItForGroundWithNoMonsterAskedAndNothingLoaded() {
        world.sleptInAWorldNotLoaded();
        tickTimes(COUNTDOWN + 1);
        assertAll(
                () -> assertEquals(List.of(), bodies),
                () -> assertEquals(List.of("respawn point", "respawn point"), world.asked()),
                () -> assertEquals(List.of(), ground.loads(), "chunks loaded"),
                () -> assertEquals("Wren cannot manifest here", owner.told().getLast()));
    }

    @Test
    void anOwnersPlaceWithNoWorldMeansTheirHome() {
        world.ownerWithoutAWorld();
        tickTimes(COUNTDOWN + 1);
        assertEquals(List.of(BED), bodies);
    }

    /** The bed is broken while it waits: the next try goes to the world's spawn, and its owner hears that. */
    @Test
    void aBedLostInTheCountdownSendsItToTheWorldsSpawn() {
        tickTimes(COUNTDOWN);
        world.lostTheirBed();
        tickTimes(1);
        assertEquals(List.of(SPAWN), bodies);
        assertEquals("Wren is resurrected now at the world's spawn.", owner.told().getLast());
    }

    /**
     * A look at the home that throws on the first tick dead leaves no line to tell, and ends nothing else: it has let
     * go, the countdown runs, and it comes back.
     */
    @Test
    void aHomeThatCannotBeReadAsItDiesDoesNotEndTheReturn() {
        world.throwWhenAskedForTheRespawnPoint(true);
        assertThrows(IllegalStateException.class, respawn::tick);
        world.throwWhenAskedForTheRespawnPoint(false);
        tickTimes(COUNTDOWN);
        assertEquals(List.of(BED), bodies);
        assertEquals(List.of("Wren is resurrected now at your bed."), owner.told());
    }
}
