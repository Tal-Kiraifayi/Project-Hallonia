package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Where a body is put, when it waits, and the lines its owner is told and the log is given meanwhile. */
class ArrivalTest {
    private static final String WORLD = "world";
    private static final String WAITING = "Wren is waiting: there is no ground under you they can stand on.";
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    private static final Facing FACING_THEM = new Facing(180.0F, 0.0F);
    private static final List<JoinRule.Place> KEPT_THEN_NEAR = JoinRule.Aim.AT_THE_KEPT_PLACE.tries();
    private static final List<JoinRule.Place> NEAR_THE_OWNER = JoinRule.Aim.NO_KEPT_PLACE.tries();

    private final List<String> said = new ArrayList<>();

    private static Position at(double x, double y, double z) {
        return new Position(WORLD, x, y, z);
    }

    private static Standing standing(double x, double y, double z, Facing facing) {
        return new Standing(at(x, y, z), facing);
    }

    private Arrival arrival(FakeOwner owner, FakeGround ground) {
        return new Arrival("Wren", owner, ground, said::add);
    }

    /** Calls place() {@code times} times and gives what each gave. */
    private static List<Optional<Standing>> place(Arrival arrival, int times) {
        List<Optional<Standing>> given = new ArrayList<>();
        for (int call = 0; call < times; call++) {
            given.add(arrival.place());
        }
        return given;
    }

    /** The waiting line beside the owner names the companion by the name it is given, whatever it is. */
    @Test
    void theWaitingLineCarriesTheNameGiven() {
        assertEquals("Wren is waiting: there is no ground under you they can stand on.", Arrival.waitingLine("Wren"));
    }

    /** A caller that paces its own tries gets a try on each call, whatever wait the last failed try began. */
    @Test
    void aTryAsAskedIsMadeOnEveryCallNotAfterTheRetryWait() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().lowest(-3));
        Arrival arrival = arrival(owner, ground);
        assertEquals(Optional.empty(), arrival.placeAsAsked());
        int askedAtTheFirstTry = ground.asked().size();
        assertEquals(Optional.empty(), arrival.placeAsAsked());
        assertTrue(ground.asked().size() > askedAtTheFirstTry, "the second call asks at once");
        assertEquals(List.of(WAITING), owner.told(), "and tells nothing new");
    }

    @Test
    void aPlaceFoundIsGivenAtOnce() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        Arrival arrival = arrival(owner, new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 5, 5)));
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, FACING_THEM)), arrival.place());
        assertEquals(List.of(), owner.told());
        assertEquals(List.of(), said);
    }

    @Test
    void withNoPlaceTheOwnerIsToldOnceAndItTriesAgainAfter20Ticks() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().lowest(-3));
        Arrival arrival = arrival(owner, ground);
        assertEquals(Optional.empty(), arrival.place());
        assertEquals(List.of(WAITING), owner.told());
        assertEquals(List.of("waiting: no ground beside its owner to stand on"), said);
        int askedAtTheFirstTry = ground.asked().size();
        assertTrue(place(arrival, 19).stream().allMatch(Optional::isEmpty));
        assertEquals(askedAtTheFirstTry, ground.asked().size(), "calls 2 to 20 ask nothing");
        assertEquals(Optional.empty(), arrival.place());
        assertTrue(ground.asked().size() > askedAtTheFirstTry, "call 21 asks again");
        assertEquals(List.of(WAITING), owner.told(), "and tells nothing new");
        assertEquals(20, Arrival.RETRY_TICKS);
    }

    @Test
    void joiningLogsTheWaitWithin16Blocks() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        Arrival arrival = arrival(owner, new FakeGround().with(WORLD, new BlockWorld().lowest(-3)));
        arrival.aimOnJoining(NEAR_THE_OWNER, Optional.empty());
        assertEquals(Optional.empty(), arrival.place());
        assertEquals(List.of(WAITING), owner.told());
        assertEquals(List.of("waiting: no ground beside their owner or within 16 blocks of them"), said);
    }

    @Test
    void beingPlacedEndsTheWaitSoALaterWaitIsToldAgain() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        BlockWorld blocks = new BlockWorld().lowest(-3);
        Arrival arrival = arrival(owner, new FakeGround().with(WORLD, blocks));
        arrival.place();
        blocks.floor(-5, -5, 5, 5);
        List<Optional<Standing>> given = place(arrival, 20);
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, FACING_THEM)), given.get(19), "placed at call 21");
        owner.moveTo(at(100.5, 1.0, 0.5), NORTH);
        assertEquals(Optional.empty(), arrival.place(), "over nothing again, tried at once");
        assertEquals(List.of(WAITING, WAITING), owner.told());
    }

    /** A return aimed at the owner's side as they are now: the place beside them, or their waiting line and its log. */
    @Test
    void aTryBesideTheOwnerGivesThePlaceBesideThemOrTheirWaitingLines() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        BlockWorld blocks = new BlockWorld().lowest(-3);
        FakeGround ground = new FakeGround().with(WORLD, blocks);
        Arrival.Attempt over = Arrival.besideOwnerTry("Wren", ground, owner);
        assertEquals(Optional.empty(), over.place());
        assertEquals(Optional.of(WAITING), over.toldWhileWaiting());
        assertEquals(Optional.of("waiting: no ground beside its owner to stand on"), over.loggedWhileWaiting());
        blocks.floor(-5, -5, 5, 5);
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, FACING_THEM)),
                Arrival.besideOwnerTry("Wren", ground, owner).place());
    }

    @Test
    void aimingAfreshTriesAtOnce() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        BlockWorld blocks = new BlockWorld().lowest(-3);
        Arrival arrival = arrival(owner, new FakeGround().with(WORLD, blocks));
        assertEquals(Optional.empty(), arrival.place());
        blocks.floor(-5, -5, 5, 5);
        arrival.aimBesideOwner();
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, FACING_THEM)), arrival.place());
    }

    @Test
    void placeNowTellsEachTimeAndLeavesTheWaitAsItWas() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        BlockWorld blocks = new BlockWorld().lowest(-3);
        Arrival arrival = arrival(owner, new FakeGround().with(WORLD, blocks));
        arrival.place();
        assertEquals(Optional.empty(), arrival.placeNow());
        assertEquals(Optional.empty(), arrival.placeNow());
        assertEquals(List.of(WAITING, WAITING, WAITING), owner.told());
        assertEquals(3, said.size());
        blocks.floor(-5, -5, 5, 5);
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, FACING_THEM)), arrival.placeNow(), "at once, whatever the wait");
        List<Optional<Standing>> given = place(arrival, 18);
        assertTrue(given.stream().allMatch(Optional::isEmpty), "the wait's retries are its own: calls 2 to 19 of it");
        assertEquals(Optional.empty(), arrival.place(), "call 20 of it");
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, FACING_THEM)), arrival.place(), "call 21 of it");
    }

    @Test
    void joiningTriesThePlacesInTheRulesOrder() {
        Facing ownerLooks = new Facing(-60.0F, 30.0F);
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), ownerLooks);
        Standing kept = standing(11.5, 1.0, 0.5, new Facing(37.0F, 20.0F));
        FakeGround farFloor = new FakeGround().with(WORLD, new BlockWorld().floor(10, -2, 12, 2).lowest(-3));
        Arrival arrival = arrival(owner, farFloor);
        arrival.aimOnJoining(KEPT_THEN_NEAR, Optional.of(kept));
        assertEquals(Optional.of(kept), arrival.place(), "the kept place first");
        arrival.aimOnJoining(KEPT_THEN_NEAR, Optional.empty());
        assertEquals(Optional.of(standing(10.5, 1.0, 0.5, ownerLooks)), arrival.place(),
                "nothing beside them: within 16 blocks, facing as they do");
        Arrival withFloorUnderThem = arrival(owner,
                new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 12, 5)));
        withFloorUnderThem.aimOnJoining(NEAR_THE_OWNER, Optional.empty());
        assertEquals(Optional.of(standing(2.5, 1.0, 1.5, new Facing(120.0F, 0.0F))), withFloorUnderThem.place(),
                "beside them before within 16 blocks: the usual spot, 2 blocks along yaw -60, facing them");
    }

    @Test
    void aPlaceMoreThan16BlocksFromTheOwnerNowIsNotTaken() {
        FakeOwner owner = new FakeOwner(at(0.0, 1.0, 0.5), NORTH);
        Arrival arrival = arrival(owner, new FakeGround().with(WORLD, new BlockWorld().floor(-20, -5, 30, 5)));
        arrival.aimOnJoining(KEPT_THEN_NEAR, Optional.of(standing(16.5, 1.0, 0.5, NORTH)));
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, FACING_THEM)), arrival.place(),
                "its ground 16.5 across: beside them instead");
    }

    @Test
    void theOwnerIsMeasuredWhereTheyAreAtEachTry() {
        FakeOwner owner = new FakeOwner(at(30.5, 1.0, 0.5), NORTH);
        Standing kept = standing(10.5, 1.0, 0.5, NORTH);
        Arrival arrival = arrival(owner, new FakeGround().with(WORLD, new BlockWorld().floor(9, -1, 11, 1).lowest(-3)));
        arrival.aimOnJoining(KEPT_THEN_NEAR, Optional.of(kept));
        assertEquals(Optional.empty(), arrival.place(), "20 across: not taken");
        owner.moveTo(at(0.5, 1.0, 0.5), NORTH);
        List<Optional<Standing>> given = place(arrival, 20);
        assertEquals(Optional.of(kept), given.get(19), "10 across at the next try: taken");
    }

    @Test
    void whereItStoodWaitsForItsChunkAndSaysNothing() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 5, 5)).notLoaded(WORLD, 0, 0);
        Standing stood = standing(3.5, 1.0, 2.5, new Facing(37.0F, 20.0F));
        Arrival arrival = arrival(owner, ground);
        arrival.aimWhereItStood(stood);
        assertEquals(Optional.empty(), arrival.place());
        assertEquals(List.of(), owner.told());
        assertEquals(List.of(), said);
        assertEquals(List.of(), ground.asked(), "no terrain asked, nothing loaded");
        ground.loadedMeanwhile(WORLD, 0, 0);
        assertEquals(Optional.of(stood), place(arrival, 20).get(19));
    }

    @Test
    void whereItStoodInAWorldNotLoadedWaits() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 5, 5));
        Arrival arrival = arrival(owner, ground);
        arrival.aimWhereItStood(new Standing(new Position("gone", 3.5, 1.0, 2.5), NORTH));
        assertTrue(place(arrival, 41).stream().allMatch(Optional::isEmpty));
        assertEquals(List.of(), ground.asked());
        assertEquals(List.of(), owner.told());
    }

    @Test
    void aWaitAtANamedPlaceIsToldAndLoggedInTheCoresWordsAndToldAgainWhenItMoves() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), NORTH);
        Arrival arrival = arrival(owner, new FakeGround());
        List<String> where = new ArrayList<>(List.of("your bed"));
        arrival.aimAt(() -> Arrival.waitingAt("Wren", where.get(0), Optional.empty()));
        place(arrival, 21);
        where.set(0, "the world's spawn");
        place(arrival, 20);
        assertEquals(List.of("Wren is waiting: there is no ground they can stand on at your bed.",
                "Wren is waiting: there is no ground they can stand on at the world's spawn."), owner.told());
        assertEquals(List.of("waiting: no ground at your bed", "waiting: no ground at the world's spawn"), said);
    }

    @Test
    void anUnspokenTryHasNeitherLine() {
        Arrival.Attempt tried = Arrival.Attempt.unspoken(Optional.empty());
        assertEquals(Optional.empty(), tried.toldWhileWaiting());
        assertEquals(Optional.empty(), tried.loggedWhileWaiting());
    }
}
