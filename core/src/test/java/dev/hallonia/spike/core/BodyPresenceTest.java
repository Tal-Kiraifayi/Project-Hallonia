package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A companion's one body: when it is made and at what health, losing it with its area, its presence and last place,
 * {@code /companion come}, the too-far-away line, and taking it out. Expected values are today's: the order of what
 * happens when a body is made, the log lines, the 20 health of a new mannequin and the 200 ticks of a time away.
 */
class BodyPresenceTest {
    private static final String WORLD = "world";
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    private static final Facing FACING_THEM = new Facing(180.0F, 0.0F);
    /** Where the first body stands: the usual spot in front of an owner at 0.5 1 0.5 facing north, on the floor. */
    private static final Standing BESIDE_THE_OWNER = new Standing(new Position(WORLD, 0.5, 1.0, 2.5), FACING_THEM);
    /** A place in chunk (0, -1), whose cell is 3 64 -2. */
    private static final Standing FAR_OFF = new Standing(new Position(WORLD, 3.5, 64.0, -1.5), NORTH);
    private static final String COME_WHILE_DEAD = "Wren is dead. Resurrection at your bed in 00:04";
    /** The line of a body found gone with its chunk where the first body stands. */
    private static final String UNLOADED_HERE =
            "log: unloaded with its chunk: waits at 0 1 2 until that is loaded again";
    private static final String SLOWED = "log: " + BodyPresence.SLOWED_LINE;
    private static final String STAYS_AGAIN = "log: " + BodyPresence.STAYS_AGAIN_LINE;

    /** Everything done, in order: what is made, what the body has done to it, what the companion is told, the log. */
    private final List<String> done = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position(WORLD, 0.5, 1.0, 0.5), NORTH);
    private final FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 5, 5));
    private final FakeReturn deathReturn = new FakeReturn();
    /** While true each body is made reading gone with its chunk at once, as a platform that misreads it would. */
    private boolean madeGone;
    /** While true the maker throws, before it makes anything. */
    private boolean makerThrows;
    /** While true the companion throws when it is told of a new body, which is in the world by then. */
    private boolean tellingThrows;
    /** While true each body made throws when its health is set. */
    private boolean madeRefusingHealth;
    /** While true each body made throws when its greatest health is asked. */
    private boolean madeRefusingGreatest;
    /** While true each body made throws when it is taken out of the world, and stays. */
    private boolean madeRefusingTakeOut;
    /** While true the companion throws another kind of exception when it is to dress a new body. */
    private boolean dressingThrowsOtherwise;
    /** While true the companion throws when it is to dress a new body. */
    private boolean dressingThrows;
    /** How often a dressing was asked, also when it threw. */
    private int dressingsAsked;
    /** While true dressing would end what the companion is doing. */
    private boolean eating;
    /** While true the companion throws when it is to let go of what it was doing. */
    private boolean lettingGoThrows;
    /** The bodies dressed, in order. */
    private final List<FakeBody> dressed = new ArrayList<>();
    /** While true the log the presence is given throws. */
    private boolean sayThrows;

    private final BodyMaker<FakeBody> maker = at -> {
        if (makerThrows) {
            throw new IllegalStateException("staged: no body can be made");
        }
        FakeBody body = new FakeBody("body " + (made.size() + 1), at, done);
        made.add(body);
        body.refusesHealth = madeRefusingHealth;
        body.refusesGreatest = madeRefusingGreatest;
        body.refusesTakeOut = madeRefusingTakeOut;
        Cell cell = at.at().cell();
        done.add(String.format(Locale.ROOT, "%s made at %d %d %d", body, cell.x(), cell.y(), cell.z()));
        if (madeGone) {
            body.goneWithItsChunk();
        }
        return Optional.of(body);
    };

    private final BodyPresence.BodyChanges<FakeBody> changes = new BodyPresence.BodyChanges<>() {
        @Override
        public void bodyMade(FakeBody body) {
            if (tellingThrows) {
                throw new IllegalStateException("staged: the new body can not be taken on");
            }
            done.add("told: " + body + " made");
        }

        @Override
        public void dress(FakeBody body) {
            dressingsAsked++;
            if (dressingThrowsOtherwise) {
                throw new IllegalArgumentException("staged: another trouble as it is dressed");
            }
            if (dressingThrows) {
                throw new IllegalStateException("staged: the new body can not be dressed");
            }
            dressed.add(body);
        }

        @Override
        public boolean mayDressAgain(FakeBody body) {
            return !eating;
        }

        @Override
        public void remaking(FakeBody body) {
            done.add("told: " + body + " remaking");
        }

        @Override
        public void leavingWithItsArea(Standing stood, FakeBody body) {
            Cell cell = stood.at().cell();
            done.add(String.format(Locale.ROOT, "told: %s leaving at %d %d %d", body, cell.x(), cell.y(), cell.z()));
        }

        @Override
        public void lettingGo(FakeBody body) {
            if (lettingGoThrows) {
                throw new IllegalStateException("staged: it will not be put down");
            }
            done.add("told: letting " + body + " go");
        }
    };

    /** What happens while dead, as the test sets it: underway or not, and its ticks counted. */
    private static final class FakeReturn implements BodyPresence.DeathReturn {
        private boolean underway;
        private int ticks;

        @Override
        public void tick() {
            ticks++;
        }

        @Override
        public boolean isUnderway() {
            return underway;
        }

        @Override
        public String comeLine() {
            return COME_WHILE_DEAD;
        }
    }

    private BodyPresence<FakeBody> presence() {
        return new BodyPresence<>("Wren", owner, ground, maker, line -> done.add("log: " + line), changes,
                made -> deathReturn);
    }

    /** A presence whose first body has been made beside its owner, with what that did forgotten. */
    private BodyPresence<FakeBody> arrived() {
        BodyPresence<FakeBody> presence = presence();
        presence.arrive(Arrival::aimBesideOwner);
        done.clear();
        return presence;
    }

    @Test
    void beforeABodyItHasNotArrivedAndStoodNowhere() {
        BodyPresence<FakeBody> presence = presence();
        assertEquals(Presence.NOT_ARRIVED, presence.presence());
        assertEquals(Optional.empty(), presence.lastPlace());
        assertEquals(Optional.empty(), presence.body());
    }

    /** Follow and hold, as typed: a dead companion takes the order and keeps it over the return. */
    @Test
    void anOrderIsTakenWhileItIsHereOrDeadAndNotBeforeItCameOrWhileItIsAway() {
        BodyPresence<FakeBody> presence = presence();
        assertEquals(Optional.of("Wren is waiting: there is no ground under you they can stand on."),
                presence.whyNoOrderIsTaken(), "before its first body");
        presence.arrive(Arrival::aimBesideOwner);
        assertEquals(Optional.empty(), presence.whyNoOrderIsTaken(), "here");
        made.getFirst().killed();
        assertEquals(Optional.empty(), presence.whyNoOrderIsTaken(), "dead");
        BodyPresence<FakeBody> other = arrived();
        made.getLast().goneWithItsChunk();
        assertEquals(Optional.of(DeathLines.tooFarAwayLine("Wren")), other.whyNoOrderIsTaken(),
                "gone with its chunk, before its own tick has seen it");
    }

    @Test
    void aBodyIsMadeAtFullHealthThenTheChangeIsToldThenLogged() {
        BodyPresence<FakeBody> presence = presence();
        presence.arrive(Arrival::aimBesideOwner);
        assertEquals(List.of("body 1 made at 0 1 2", "body 1 health set to 20.0", "told: body 1 made",
                "log: body spawned"), done);
        assertEquals(Presence.HERE, presence.presence());
        assertEquals(Optional.of(BESIDE_THE_OWNER), presence.lastPlace());
    }

    /** The stored-record page, section 2: hurt as they were when their owner left; that health is used once. */
    @Test
    void theFirstBodyStartsAtAStoredHealthAndTheOneAfterADeathAtFullHealth() {
        BodyPresence<FakeBody> presence = presence();
        presence.firstBodyStartsAt(11.0);
        assertEquals(11.0, presence.keptHealth().orElseThrow(), "what a record written before there is a body holds");
        presence.arrive(Arrival::aimBesideOwner);
        assertEquals(11.0, made.getFirst().health());
        made.getFirst().killed();
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(BESIDE_THE_OWNER)));
        assertTrue(presence.spawnBodyAsAsked());
        assertTrue(done.contains("body 2 health set to 20.0"), done.toString());
    }

    @Test
    void aBodyGoneWithItsChunkWaitsWhereItStood() {
        BodyPresence<FakeBody> presence = arrived();
        ground.notLoaded(WORLD, 0, -1);
        made.getFirst().moveTo(FAR_OFF);
        made.getFirst().goneWithItsChunk();
        assertEquals(Presence.AWAY, presence.presence(), "away before its own tick has seen it");
        assertEquals(Optional.of(FAR_OFF), presence.lastPlace());
        assertFalse(presence.tick());
        assertEquals(List.of("log: unloaded with its chunk: waits at 3 64 -2 until that is loaded again",
                "told: body 1 leaving at 3 64 -2", "body 1 taken out"), done);
        assertEquals(Presence.AWAY, presence.presence());
        assertEquals(Optional.of(FAR_OFF), presence.lastPlace());
        assertEquals(Optional.empty(), presence.body());
    }

    @Test
    void theNextBodyStartsAtTheHealthKept() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(12.0);
        made.getFirst().goneWithItsChunk();
        presence.tick();
        assertEquals(List.of("log: unloaded with its chunk: waits at 0 1 2 until that is loaded again",
                "told: body 1 leaving at 0 1 2", "body 1 taken out", "body 2 made at 0 1 2", "body 2 health set to 12.0",
                "told: body 2 made", "log: body spawned"), done);
        assertEquals(12.0, made.get(1).health());
    }

    @Test
    void aBodyOutOfTheWorldWithNoHealthIsNotAway() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(0.0);
        made.getFirst().goneWithItsChunk();
        assertEquals(Presence.HERE, presence.presence());
        assertTrue(presence.tick());
        assertEquals(List.of(), done, "nothing is taken for lost with its chunk");
    }

    /**
     * Where it stood is in a world that is not loaded: it waits, as for a chunk not loaded. Over its 41 ticks nothing is
     * thrown, nothing loaded, and arrival tells nothing; it stays away. The too-far-away line after 10 seconds gone is
     * the next test's.
     */
    @Test
    void aBodyGoneWithItsChunkInAWorldNotLoadedWaitsAndTellsNothing() {
        BodyPresence<FakeBody> presence = arrived();
        Standing inAWorldGone = new Standing(new Position("gone", 3.5, 64.0, -1.5), NORTH);
        made.getFirst().moveTo(inAWorldGone);
        made.getFirst().goneWithItsChunk();
        for (int tick = 0; tick < 41; tick++) {
            assertFalse(presence.tick());
        }
        assertEquals(List.of("log: unloaded with its chunk: waits at 3 64 -2 until that is loaded again",
                "told: body 1 leaving at 3 64 -2", "body 1 taken out"), done);
        assertTrue(presence.waitsUnloaded());
        assertEquals(Optional.of(inAWorldGone), presence.lastPlace());
        assertEquals(List.of(), owner.told());
        assertEquals(List.of(), ground.loads());
    }

    /**
     * The same scene, ticked on: as for any chunk that is not loaded, its owner is told once that it is too far away
     * after 10 seconds gone, and nothing else is told.
     */
    @Test
    void aBodyGoneWithItsChunkInAWorldNotLoadedIsToldTooFarAwayOnceAfter200Ticks() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().moveTo(new Standing(new Position("gone", 3.5, 64.0, -1.5), NORTH));
        made.getFirst().goneWithItsChunk();
        for (int tick = 0; tick < 200; tick++) {
            presence.tick();
        }
        assertEquals(List.of(), owner.told(), "nothing through the 200th tick gone, counting the tick it was found");
        presence.tick();
        assertEquals(List.of("Wren is too far away"), owner.told());
        for (int tick = 0; tick < 200; tick++) {
            presence.tick();
        }
        assertEquals(List.of("Wren is too far away"), owner.told(), "told once");
        assertTrue(presence.waitsUnloaded());
        assertEquals(List.of(), ground.loads());
    }

    /** Away only: not before a body, not here, not dead; and at once when the body goes, before its own tick. */
    @Test
    void itWaitsUnloadedOnlyWhileAway() {
        BodyPresence<FakeBody> before = new BodyPresence<>("Wren", owner,
                new FakeGround().with(WORLD, new BlockWorld().lowest(-3)), maker, line -> done.add("log: " + line),
                changes, made -> deathReturn);
        before.arrive(Arrival::aimBesideOwner);
        assertFalse(before.waitsUnloaded(), "not arrived");
        BodyPresence<FakeBody> presence = arrived();
        assertFalse(presence.waitsUnloaded(), "here");
        made.getLast().goneWithItsChunk();
        assertTrue(presence.waitsUnloaded(), "gone, before its own tick");
        BodyPresence<FakeBody> dead = arrived();
        made.getLast().killed();
        assertFalse(dead.waitsUnloaded(), "dead");
    }

    @Test
    void tooFarAwayIsToldOnceAfter200TicksGone() {
        BodyPresence<FakeBody> presence = arrived();
        ground.notLoaded(WORLD, 0, -1);
        made.getFirst().moveTo(FAR_OFF);
        made.getFirst().goneWithItsChunk();
        for (int tick = 0; tick < 200; tick++) {
            presence.tick();
        }
        assertEquals(List.of(), owner.told(), "nothing on the 200th tick gone, counting the tick it was found");
        presence.tick();
        assertEquals(List.of("Wren is too far away"), owner.told());
        for (int tick = 0; tick < 200; tick++) {
            presence.tick();
        }
        assertEquals(List.of("Wren is too far away"), owner.told(), "told once");
    }

    @Test
    void whileDeadItStoodNowhere() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        assertEquals(Presence.DEAD, presence.presence());
        assertEquals(Optional.empty(), presence.lastPlace());
        assertFalse(presence.tick());
        assertEquals(1, deathReturn.ticks);
    }

    @Test
    void comeWhileDeadTellsTheReturnLineAndDoesNothing() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        assertFalse(presence.comeToOwner(place -> {
            done.add("moved");
            return true;
        }));
        assertEquals(List.of(COME_WHILE_DEAD), owner.told());
        assertEquals(List.of(), done);
    }

    /** A return that never heard that it is over, as when dressing the new body threw: the living body has the word. */
    @Test
    void comeOfALivingBodyIsNotAnsweredAsDeadByAReturnLeftUnderway() {
        BodyPresence<FakeBody> presence = arrived();
        deathReturn.underway = true;
        assertTrue(presence.comeToOwner(place -> true));
        assertEquals(List.of(), owner.told());
    }

    /** No body is made or moved; the wait is told, each time they call, by the arrival ({@link Arrival#placeNow}). */
    @Test
    void comeWithNoGroundMakesAndMovesNothingAndTellsTheWait() {
        FakeGround noGround = new FakeGround().with(WORLD, new BlockWorld().lowest(-3));
        BodyPresence<FakeBody> presence = new BodyPresence<>("Wren", owner, noGround, maker,
                line -> done.add("log: " + line), changes, made -> deathReturn);
        presence.arrive(Arrival::aimBesideOwner);
        done.clear();
        owner.told().clear();
        assertFalse(presence.comeToOwner(place -> {
            done.add("moved");
            return true;
        }));
        assertEquals(List.of("log: waiting: no ground beside its owner to stand on"), done);
        assertEquals(List.of("Wren is waiting: there is no ground under you they can stand on."), owner.told());
        assertEquals(Optional.empty(), presence.body());
    }

    @Test
    void comeWithNoBodyMakesOne() {
        BodyPresence<FakeBody> presence = arrived();
        ground.notLoaded(WORLD, 0, -1);
        made.getFirst().moveTo(FAR_OFF);
        made.getFirst().goneWithItsChunk();
        presence.tick();
        done.clear();
        assertTrue(presence.comeToOwner(place -> {
            done.add("moved");
            return true;
        }));
        assertEquals(List.of("body 2 made at 0 1 2", "body 2 health set to 20.0", "told: body 2 made",
                "log: body spawned"), done);
        assertEquals(Presence.HERE, presence.presence());
    }

    /** Called before its own tick has seen the body go: taken for gone first, then a body is made beside them. */
    @Test
    void comeStraightAfterItsChunkWentTakesTheOldBodyForGoneFirst() {
        BodyPresence<FakeBody> presence = arrived();
        ground.notLoaded(WORLD, 0, -1);
        made.getFirst().moveTo(FAR_OFF);
        made.getFirst().hurtTo(12.0);
        made.getFirst().goneWithItsChunk();
        assertTrue(presence.comeToOwner(place -> {
            done.add("moved");
            return true;
        }));
        assertEquals(List.of("log: unloaded with its chunk: waits at 3 64 -2 until that is loaded again",
                "told: body 1 leaving at 3 64 -2", "body 1 taken out", "body 2 made at 0 1 2",
                "body 2 health set to 12.0", "told: body 2 made", "log: body spawned"), done);
    }

    @Test
    void comeWithABodyMovesIt() {
        BodyPresence<FakeBody> presence = arrived();
        List<Standing> movedTo = new ArrayList<>();
        assertTrue(presence.comeToOwner(place -> movedTo.add(place)));
        assertEquals(List.of(BESIDE_THE_OWNER), movedTo);
        assertEquals(List.of(), done, "no new body");
        assertFalse(arrived().comeToOwner(place -> false), "false when it could not be moved");
    }

    @Test
    void aNewBodyTakesTheOldOneOutFirst() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(BESIDE_THE_OWNER)));
        assertTrue(presence.spawnBody());
        assertEquals(List.of("told: letting body 1 go", "body 1 taken out", "body 2 made at 0 1 2",
                "body 2 health set to 20.0", "told: body 2 made", "log: body spawned"), done);
    }

    /** Issue 432, making throws: the body is still dead, the throw goes on and the return is tried again. */
    @Test
    void aReturnWhoseMakerThrowsStaysDeadAndIsTriedAgain() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(BESIDE_THE_OWNER)));
        makerThrows = true;
        assertThrows(IllegalStateException.class, presence::spawnBodyAsAsked);
        assertTrue(presence.body().orElseThrow().isDead());
        makerThrows = false;
        assertTrue(presence.spawnBodyAsAsked());
        assertEquals(2, made.size());
    }

    /** The presence of a companion whose first body has died and who has let go, its log failing as staged. */
    private BodyPresence<FakeBody> deadAndLetGo() {
        BodyPresence<FakeBody> presence = new BodyPresence<>("Wren", owner, ground, maker, line -> {
            if (sayThrows) {
                throw new IllegalStateException("staged: the log is broken");
            }
            done.add("log: " + line);
        }, changes, made -> deathReturn);
        presence.arrive(Arrival::aimBesideOwner);
        made.getFirst().killed();
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(BESIDE_THE_OWNER)));
        done.clear();
        return presence;
    }

    /** The return is over and the companion told of its new body, whatever else of that body failed (issue 432). */
    private void assertReturnIsOverAndBound(BodyPresence<FakeBody> presence) {
        assertTrue(presence.spawnBodyAsAsked(), "a living body stands: the return is over");
        assertFalse(presence.body().orElseThrow().isDead());
        assertEquals(2, made.size());
        assertTrue(done.contains("told: body 2 made"), "the companion is bound to the new body: " + done);
        assertFalse(done.contains("body 2 taken out"));
    }

    /**
     * The body that returned is killed in its turn, and the next one is made, bound and dressed. The countdown and the
     * lines are not this class's: the server check demo_return_with_a_refused_health_steers_the_new_body
     * has them.
     */
    private void assertNextDeathGivesANewBody(BodyPresence<FakeBody> presence) {
        int before = made.size();
        made.getLast().killed();
        assertTrue(presence.isDeadOrReturning());
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(BESIDE_THE_OWNER)));
        assertTrue(presence.spawnBodyAsAsked());
        assertEquals(before + 1, made.size());
        assertEquals(Optional.of(made.getLast()), presence.body());
        assertTrue(done.contains("told: " + made.getLast() + " made"), "bound: " + done);
        assertEquals(made.getLast(), dressed.getLast());
        assertEquals(1, made.stream().filter(FakeBody::isInTheWorld).count(), "bodies in the world");
    }

    @Test
    void aReturnWhoseNewBodyRefusesItsHealthIsBoundAndOver() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        madeRefusingHealth = true;
        assertReturnIsOverAndBound(presence);
        assertEquals(made.getLast(), dressed.getLast());
        assertTrue(done.stream().anyMatch(line -> line.contains("setting its health threw")));
        madeRefusingHealth = false;
        assertNextDeathGivesANewBody(presence);
    }

    /** The issue's own case: a companion can live in a body that could not be dressed. */
    @Test
    void aReturnWhoseNewBodyCannotBeDressedIsBoundAndOver() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        dressingThrows = true;
        assertReturnIsOverAndBound(presence);
        assertTrue(done.stream().anyMatch(line -> line.contains("dressing it threw")));
        dressingThrows = false;
        assertNextDeathGivesANewBody(presence);
    }

    /** It does not stay bare: tried again on its own ticks until it is dressed, then no more, with one log line. */
    @Test
    void aBodyThatCouldNotBeDressedAtAReturnIsDressedOnALaterTick() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        dressingThrows = true;
        assertTrue(presence.spawnBodyAsAsked());
        run(presence, 3);
        dressingThrows = false;
        int dressedBefore = dressed.size();
        run(presence, 3);
        assertEquals(dressedBefore + 1, dressed.size(), "dressed once");
        assertEquals(Optional.of(dressed.getLast()), presence.body());
        assertEquals(5, dressingsAsked - dressedBefore, "at the return, on 3 ticks that threw, on one that did not");
        assertEquals(1, done.stream().filter(line -> line.contains("dressing it threw")).count(), "lines: " + done);
        assertEquals(2, made.size(), "no other body");
    }

    /** A meal is neither ended by the next try nor does it use the tries up. */
    @Test
    void aBodyThatCouldNotBeDressedIsNotTriedAgainInAMeal() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        dressingThrows = true;
        assertTrue(presence.spawnBodyAsAsked());
        run(presence, 1);
        int askedBeforeTheMeal = dressingsAsked;
        eating = true;
        run(presence, 150);
        assertEquals(askedBeforeTheMeal, dressingsAsked, "dressings asked in the meal");
        eating = false;
        dressingThrows = false;
        run(presence, 1);
        assertEquals(made.getLast(), dressed.getLast(), "dressed after the meal");
    }

    @Test
    void aBodyThatCanNeverBeDressedIsTriedForFiveSecondsAndNoMore() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        dressingThrows = true;
        assertTrue(presence.spawnBodyAsAsked());
        int askedAtTheReturn = dressingsAsked;
        run(presence, 150);
        assertEquals(100, dressingsAsked - askedAtTheReturn);
        assertEquals(1, done.stream().filter(line -> line.contains("dressing it threw")).count());
        assertEquals(Presence.HERE, presence.presence());
    }

    /** Its death goes on as ever: it is aimed at home, not where it was aimed before, and the log has a line. */
    @Test
    void aDeathWhoseLettingGoThrowsIsAimedAtHomeAllTheSame() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        lettingGoThrows = true;
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(FAR_OFF)));
        assertEquals(List.of("log: as it died, letting go threw: java.lang.IllegalStateException: staged: it will not"
                + " be put down"), done);
        assertTrue(presence.spawnBodyAsAsked());
        assertEquals(FAR_OFF, made.getLast().standing());
    }

    /** A new body the companion cannot be bound to is no return: out again, the dead body kept, tried again. */
    @Test
    void aReturnWhoseNewBodyCannotBeBoundIsRolledBackAndTriedAgain() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        tellingThrows = true;
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThrows(IllegalStateException.class, presence::spawnBodyAsAsked);
            assertEquals(Optional.of(made.getFirst()), presence.body(), "the companion keeps the dead body it had");
            assertTrue(presence.isDeadOrReturning());
            assertFalse(made.getLast().isInTheWorld(), "a body left over at try " + attempt);
        }
        assertEquals(4, made.size());
        assertTrue(done.stream().noneMatch(line -> line.startsWith("log: ")), "a body spawned in the log: " + done);
        tellingThrows = false;
        assertTrue(presence.spawnBodyAsAsked());
        assertTrue(done.contains("told: body 5 made"));
        assertNextDeathGivesANewBody(presence);
    }

    /** A dead companion whose return left over a body that it could not be bound to and that does not go out. */
    private BodyPresence<FakeBody> withABodyLeftOver() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        tellingThrows = true;
        madeRefusingTakeOut = true;
        RuntimeException unbound = assertThrows(IllegalStateException.class, presence::spawnBodyAsAsked);
        assertEquals("staged: the new body can not be taken on", unbound.getMessage());
        assertEquals(1, unbound.getSuppressed().length, "what the taking out threw goes along");
        tellingThrows = false;
        madeRefusingTakeOut = false;
        assertTrue(made.getLast().isInTheWorld(), "cannot stage: it went");
        return presence;
    }

    /** The roll-back itself fails: no second body beside the one that does not go, and it goes first. */
    @Test
    void aBodyThatCouldNotBeRolledBackGoesBeforeAnotherIsMade() {
        BodyPresence<FakeBody> presence = withABodyLeftOver();
        FakeBody leftOver = made.getLast();
        assertThrows(IllegalStateException.class, presence::spawnBodyAsAsked);
        assertThrows(IllegalStateException.class, presence::putAway);
        leftOver.refusesTakeOut = false;
        leftOver.ignoresTakeOut = true;
        assertThrows(IllegalStateException.class, presence::spawnBodyAsAsked);
        assertEquals(2, made.size(), "bodies made while it stands there");
        leftOver.ignoresTakeOut = false;
        assertTrue(presence.spawnBodyAsAsked());
        assertFalse(leftOver.isInTheWorld());
        assertNextDeathGivesANewBody(presence);
    }

    /** Issue 447, round 3: with an earlier body of the owner's standing, no road makes a body until it is out. */
    @Test
    void noRoadMakesABodyWhileTheGateForTheOwnersEarlierBodiesIsClosed() {
        boolean[] out = {false};
        BodyPresence<FakeBody> presence = presence();
        presence.gateBodiesOn(() -> out[0]);
        assertThrows(IllegalStateException.class, () -> presence.arrive(Arrival::aimBesideOwner), "the first body");
        assertEquals(0, made.size(), "none made by the first road");
        out[0] = true;
        presence.arrive(Arrival::aimBesideOwner);
        assertTrue(presence.putAway());
        out[0] = false;
        int before = made.size();
        assertThrows(IllegalStateException.class, () -> presence.comeToOwner(place -> true), "a come");
        assertThrows(IllegalStateException.class, presence::spawnBody, "a contact's return");
        assertThrows(IllegalStateException.class, presence::spawnBodyAsAsked, "a death's return");
        assertEquals(before, made.size(), "no body made by any road");
        out[0] = true;
        assertTrue(presence.comeToOwner(place -> true), "once the earlier body is out");
        assertEquals(before + 1, made.size());
    }

    @Test
    void aBodyIsNotRemadeInPlaceWhileTheGateForTheOwnersEarlierBodiesIsClosed() {
        BodyPresence<FakeBody> presence = arrived();
        presence.gateBodiesOn(() -> false);
        int before = made.size();
        assertFalse(presence.remakeInPlace());
        assertEquals(before, made.size(), "no body made");
        assertTrue(made.getLast().isInTheWorld(), "the body it has stays");
    }

    @Test
    void aBodyThatCouldNotBeRolledBackGoesWithTheCompanion() {
        BodyPresence<FakeBody> removed = withABodyLeftOver();
        made.getLast().refusesTakeOut = false;
        removed.remove(body -> {
        });
        assertFalse(made.getLast().isInTheWorld(), "left behind as the companion ended");
    }

    @Test
    void aBodyThatCouldNotBeRolledBackGoesAsTheDeadCompanionIsPutAway() {
        BodyPresence<FakeBody> presence = withABodyLeftOver();
        made.getLast().refusesTakeOut = false;
        assertTrue(presence.putAway());
        assertFalse(made.getLast().isInTheWorld(), "left behind as it was put away");
        assertTrue(presence.isDeadOrReturning());
    }

    @Test
    void aReturnWhoseLogThrowsIsBoundAndOver() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        sayThrows = true;
        assertReturnIsOverAndBound(presence);
        sayThrows = false;
        assertNextDeathGivesANewBody(presence);
    }

    /** A companion put away whose body was hurt, so that what its next body starts with can be seen (issue 442). */
    private BodyPresence<FakeBody> putAwayAndHurt() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(7.0);
        assertTrue(presence.putAway());
        done.clear();
        return presence;
    }

    /** The return by the AI app's contact, binding throws once: no body stands unbound, tried again a second on. */
    @Test
    void aContactReturnWhoseBindingThrowsIsRolledBackAndTriedAgainOnPace() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, presence::tick);
        assertEquals(Optional.empty(), presence.body(), "no body stands unbound");
        assertFalse(made.getLast().isInTheWorld(), "rolled back");
        tellingThrows = false;
        run(presence, Resurrection.TRY_EVERY_TICKS - 1);
        assertEquals(2, made.size(), "no try before the pace is over");
        assertTrue(presence.tick());
        assertEquals(Optional.of(made.getLast()), presence.body());
        assertTrue(done.contains("told: body 3 made"), "bound: " + done);
        assertEquals(1, made.stream().filter(FakeBody::isInTheWorld).count(), "bodies in the world");
        assertTrue(done.contains("body 3 health set to 7.0"), "the health kept is not lost: " + done);
    }

    /** Tries that throw for the same cause are not told again, and a new cause is told once, a few at most. */
    @Test
    void aContactReturnThatThrowsAtEveryTryIsToldOnceAndLoggedForANewCauseOnly() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, presence::tick);
        List<List<String>> each = run(presence, 5 * Resurrection.TRY_EVERY_TICKS);
        assertEquals(7, made.size(), "the first try, then a try each second: " + each.size());
        assertEquals(1, done.stream().filter(line -> line.startsWith("log: HALLONIA|error|unknown|")).count(),
                "the cause has its error's line once: " + done);
        assertEquals(1, done.stream().filter(line -> line.startsWith("log: ")).count(), "and no other: " + done);
        assertEquals(Optional.empty(), presence.body());
        assertEquals(0, made.stream().filter(FakeBody::isInTheWorld).count(), "every try was rolled back: " + made);
    }

    /** The return by the contact while the owner's earlier body stands: a known error, not an unknown one. */
    @Test
    void aContactReturnHeldByTheGateForEarlierBodiesIsLoggedAsThatKnownError() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        presence.gateBodiesOn(() -> false);
        assertThrows(IllegalStateException.class, presence::tick);
        run(presence, 2 * Resurrection.TRY_EVERY_TICKS);
        List<String> errors = done.stream().filter(line -> line.startsWith("log: HALLONIA|error|")).toList();
        assertEquals(List.of("log: " + KnownError.lineOf("making the body", new EarlierBodyStands())), errors);
        assertTrue(errors.getFirst().startsWith("log: HALLONIA|error|earlier-body|making the body|"), "" + errors);
    }

    /** The return by the contact, the health refused once: the body is bound and dressed, the cause logged once. */
    @Test
    void aContactReturnWhoseHealthIsRefusedIsBoundAndLogged() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        madeRefusingHealth = true;
        assertTrue(presence.tick());
        assertEquals(Optional.of(made.getLast()), presence.body());
        assertTrue(done.contains("told: body 2 made"), "bound: " + done);
        assertEquals(made.getLast(), dressed.getLast());
        assertEquals(1, done.stream().filter(line -> line.contains("setting its health threw")).count());
    }

    /** A health that is refused at every return of one death is logged once, not at each try of it. */
    @Test
    void aHealthRefusedAtEveryTryOfOneDeathIsLoggedOnce() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        madeRefusingHealth = true;
        tellingThrows = true;
        for (int attempt = 0; attempt < 4; attempt++) {
            assertThrows(IllegalStateException.class, presence::spawnBodyAsAsked);
        }
        assertEquals(1, done.stream().filter(line -> line.contains("setting its health threw")).count(), "" + done);
    }

    /** {@code /companion come} after a putting away, binding throws once: nothing stands unbound, the next binds. */
    @Test
    void aComeWhoseBindingThrowsIsRolledBackAndTheNextComeBindsIt() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, () -> presence.comeToOwner(place -> true));
        assertEquals(Optional.empty(), presence.body());
        assertFalse(made.getLast().isInTheWorld(), "rolled back");
        tellingThrows = false;
        assertTrue(presence.comeToOwner(place -> true));
        assertEquals(Optional.of(made.getLast()), presence.body());
        assertTrue(done.contains("told: body 3 made"), "bound: " + done);
        assertTrue(done.contains("body 3 health set to 7.0"), "the health kept is not lost: " + done);
        assertEquals(1, made.stream().filter(FakeBody::isInTheWorld).count(), "bodies in the world");
    }

    /** {@code /companion come}, the health refused once: the body stands bound and dressed, the cause is logged. */
    @Test
    void aComeWhoseHealthIsRefusedIsBoundAndDressed() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        madeRefusingHealth = true;
        assertTrue(presence.comeToOwner(place -> true));
        assertEquals(Optional.of(made.getLast()), presence.body());
        assertTrue(done.contains("told: body 2 made"), "bound: " + done);
        assertEquals(made.getLast(), dressed.getLast());
        assertTrue(done.stream().anyMatch(line -> line.contains("setting its health threw")), "" + done);
    }

    /** {@code /companion come}, the roll-back cannot remove the new body: no second body beside it, it goes first. */
    @Test
    void aComeWhoseRollBackCannotRemoveTheBodyMakesNoSecondBodyBesideIt() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        tellingThrows = true;
        madeRefusingTakeOut = true;
        assertThrows(IllegalStateException.class, () -> presence.comeToOwner(place -> true));
        FakeBody leftOver = made.getLast();
        tellingThrows = false;
        madeRefusingTakeOut = false;
        assertTrue(leftOver.isInTheWorld(), "cannot stage: it went");
        leftOver.refusesTakeOut = true;
        assertThrows(IllegalStateException.class, () -> presence.comeToOwner(place -> true));
        assertEquals(2, made.size(), "bodies made while it stands there");
        leftOver.refusesTakeOut = false;
        assertTrue(presence.comeToOwner(place -> true));
        assertFalse(leftOver.isInTheWorld());
        assertEquals(1, made.stream().filter(FakeBody::isInTheWorld).count(), "bodies in the world");
        assertEquals(Optional.of(made.getLast()), presence.body());
    }

    /** The same on the contact's road: the left-over body goes before the next try makes another. */
    @Test
    void aContactReturnWhoseRollBackCannotRemoveTheBodyMakesNoSecondBodyBesideIt() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        tellingThrows = true;
        madeRefusingTakeOut = true;
        assertThrows(IllegalStateException.class, presence::tick);
        FakeBody leftOver = made.getLast();
        tellingThrows = false;
        madeRefusingTakeOut = false;
        leftOver.refusesTakeOut = true;
        run(presence, 3 * Resurrection.TRY_EVERY_TICKS);
        assertEquals(2, made.size(), "bodies made while it stands there");
        leftOver.refusesTakeOut = false;
        run(presence, Resurrection.TRY_EVERY_TICKS);
        assertFalse(leftOver.isInTheWorld());
        assertEquals(1, made.stream().filter(FakeBody::isInTheWorld).count(), "bodies in the world");
    }

    /** The health kept from an unload is used up by a body that stands, though its greatest health threw. */
    @Test
    void aBodyWhoseGreatestHealthThrewUsesUpTheKeptHealth() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        madeRefusingGreatest = true;
        assertTrue(presence.comeToOwner(place -> true));
        assertEquals(Optional.of(made.getLast()), presence.body());
        madeRefusingGreatest = false;
        made.getLast().killed();
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(BESIDE_THE_OWNER)));
        assertTrue(presence.spawnBodyAsAsked());
        assertTrue(done.contains("body 3 health set to 20.0"), "the next return starts at full health: " + done);
    }

    /** A retry that throws for a new cause is logged once, and so is giving up; the same cause is not logged again. */
    @Test
    void aDressingThatKeepsThrowingIsLoggedForANewCauseAndForGivingUpOnce() {
        BodyPresence<FakeBody> presence = deadAndLetGo();
        dressingThrows = true;
        assertTrue(presence.spawnBodyAsAsked());
        run(presence, 5);
        dressingThrows = false;
        dressingThrowsOtherwise = true;
        run(presence, 150);
        assertEquals(1, done.stream().filter(line -> line.contains("dressing it again threw")).count(), "" + done);
        assertEquals(1, done.stream().filter(line -> line.contains("giving up dressing")).count(), "" + done);
        assertEquals(1, done.stream().filter(line -> line.contains("dressing it threw")).count(), "" + done);
    }

    /** A first join whose binding throws: no body stands, the new one is out of the world, and the throw goes on. */
    @Test
    void aFirstJoinWhoseBindingThrowsLeavesNoBodyAndThrows() {
        BodyPresence<FakeBody> presence = presence();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, () -> presence.arrive(Arrival::aimBesideOwner));
        assertEquals(Presence.NOT_ARRIVED, presence.presence());
        assertEquals(Optional.empty(), presence.body());
        assertEquals(1, made.size());
        assertFalse(made.getFirst().isInTheWorld(), "rolled back");
        assertTrue(done.stream().noneMatch(line -> line.startsWith("log: ")), "no body spawned in the log: " + done);
    }

    /** The tick that makes a body whose dressing threw has had its one try; the next eligible tick has the next. */
    @Test
    void aBodyDressedBadlyInTheTickThatMadeItIsTriedAgainOnlyInTheNext() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        dressingThrows = true;
        int before = dressingsAsked;
        assertTrue(presence.tick());
        assertEquals(1, dressingsAsked - before, "one try in the making tick");
        assertTrue(presence.tick());
        assertEquals(2, dressingsAsked - before, "the next try in the next tick");
    }

    /** Issue 447: a body that went with its chunk while its removal failed is still taken out when it can be. */
    @Test
    void aBodyInAnUnloadedChunkWhoseRemovalFailedIsTakenOutWhenItCanBe() {
        BodyPresence<FakeBody> presence = arrived();
        FakeBody stubborn = made.getFirst();
        stubborn.refusesTakeOut = true;
        assertThrows(IllegalStateException.class, () -> presence.remove(body -> { }));
        stubborn.goneWithItsChunk();
        stubborn.refusesTakeOut = false;
        done.clear();
        presence.remove(body -> { });
        assertTrue(done.contains("body 1 taken out"), "it is taken out again, in an unloaded chunk too: " + done);
    }

    /** A contact's throw was told; after a putting away the same cause is told again, not dropped (review of #443). */
    @Test
    void aThrowIsToldAgainAfterAPuttingAway() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, presence::tick);
        assertTrue(presence.putAway());
        assertThrows(IllegalStateException.class, presence::tick);
    }

    /** The same after a body that came by {@code /companion come}: it is a success, whatever the road. */
    @Test
    void aThrowIsToldAgainAfterABodyCameByCome() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().goneWithItsChunk();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, presence::tick);
        tellingThrows = false;
        assertTrue(presence.comeToOwner(place -> true));
        made.getLast().goneWithItsChunk();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, presence::tick);
    }

    /** Binding and roll-back both fail: it is not put away while that body stands in the world. */
    @Test
    void aPuttingAwayRemovesTheBodyARollBackLeftOrIsNotDone() {
        BodyPresence<FakeBody> presence = putAwayAndHurt();
        tellingThrows = true;
        madeRefusingTakeOut = true;
        assertThrows(IllegalStateException.class, () -> presence.comeToOwner(place -> true));
        FakeBody leftOver = made.getLast();
        tellingThrows = false;
        madeRefusingTakeOut = false;
        assertThrows(IllegalStateException.class, presence::putAway);
        leftOver.refusesTakeOut = false;
        assertTrue(presence.putAway());
        assertFalse(leftOver.isInTheWorld());
    }

    /** A body unloaded far off and a come that throws: the place is kept, for the words and for a log-out. */
    @Test
    void aComeThatThrowsKeepsTheUnloadedPlace() {
        BodyPresence<FakeBody> presence = arrived();
        Standing stood = new Standing(new Position(WORLD, 3.5, 1.0, 3.5), NORTH);
        made.getFirst().moveTo(stood);
        made.getFirst().goneWithItsChunk();
        tellingThrows = true;
        assertThrows(IllegalStateException.class, () -> presence.comeToOwner(place -> true));
        assertEquals(Presence.AWAY, presence.presence());
        assertEquals(Optional.of(stood), presence.lastPlace());
    }

    @Test
    void removeWithNoBodyDoesNothing() {
        BodyPresence<FakeBody> presence = new BodyPresence<>("Wren", owner,
                new FakeGround().with(WORLD, new BlockWorld().lowest(-3)), maker, line -> done.add("log: " + line),
                changes, made -> deathReturn);
        presence.arrive(Arrival::aimBesideOwner);
        done.clear();
        presence.remove(body -> done.add("before taking " + body + " out"));
        assertEquals(List.of(), done);
    }

    @Test
    void removeTakesTheBodyOutAfterTheCallback() {
        BodyPresence<FakeBody> presence = arrived();
        presence.remove(body -> done.add("before taking " + body + " out"));
        assertEquals(List.of("before taking body 1 out", "body 1 taken out"), done);
    }

    /** Ticks the presence this many times: what was done on each tick, in order, one list to a tick. */
    /** Put away by the first try, with only the body taken out: nothing of an unload is said or done. */
    private void putAwayTakingOutOnly(BodyPresence<FakeBody> presence, String... doneByIt) {
        done.clear();
        assertTrue(presence.putAway());
        assertEquals(List.of(doneByIt), done);
        assertEquals(Optional.empty(), presence.body());
        assertEquals(Presence.NOT_ARRIVED, presence.presence());
        assertEquals(List.of(), owner.told());
    }

    /** The next tick makes one body, beside the owner at 0 1 2, at this health. */
    private void comesBackBesideTheOwner(BodyPresence<FakeBody> presence, String health) {
        done.clear();
        assertTrue(presence.tick());
        String next = "body " + made.size();
        assertEquals(List.of(next + " made at 0 1 2", next + " health set to " + health, "told: " + next + " made",
                "log: body spawned"), done);
        assertEquals(1, made.stream().filter(FakeBody::isInTheWorld).count(), "bodies in the world");
    }

    @Test
    void putAwayTakesTheBodyOutAndTheNextOneIsBesideTheOwnerAtItsHealth() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().moveTo(new Standing(new Position(WORLD, 4.5, 1.0, 4.5), NORTH));
        made.getFirst().hurtTo(7.0);
        putAwayTakingOutOnly(presence, "body 1 taken out");
        comesBackBesideTheOwner(presence, "7.0");
    }

    /** Its area went and no tick has seen it: as a body in the world, with none of the unload's own notices. */
    @Test
    void putAwayTakesOutABodyGoneWithItsAreaThatNoTickHasSeen() {
        BodyPresence<FakeBody> presence = arrived();
        ground.notLoaded(WORLD, 0, -1);
        made.getFirst().moveTo(FAR_OFF);
        made.getFirst().hurtTo(7.0);
        made.getFirst().goneWithItsChunk();
        putAwayTakingOutOnly(presence, "body 1 taken out");
        comesBackBesideTheOwner(presence, "7.0");
    }

    /** It already reads as gone, so its reading as gone after a throw proves nothing: it is tried again. */
    @Test
    void putAwayTriesABodyGoneWithItsAreaAgainIfTakingItOutThrows() {
        BodyPresence<FakeBody> presence = arrived();
        FakeBody body = made.getFirst();
        body.hurtTo(7.0);
        body.goneWithItsChunk();
        body.refusesTakeOut = true;
        assertThrows(IllegalStateException.class, presence::putAway);
        assertEquals(Optional.of(body), presence.body(), "still held");
        body.refusesTakeOut = false;
        putAwayTakingOutOnly(presence, "body 1 taken out");
        comesBackBesideTheOwner(presence, "7.0");
    }

    /** The place kept from an unload is forgotten, the health kept then is not; nothing is left to take out. */
    @Test
    void putAwayAfterAnUnloadAlreadySeenKeepsTheHealthOfThenAndForgetsThePlace() {
        BodyPresence<FakeBody> presence = arrived();
        ground.notLoaded(WORLD, 0, -1);
        made.getFirst().moveTo(FAR_OFF);
        made.getFirst().hurtTo(7.0);
        made.getFirst().goneWithItsChunk();
        presence.tick();
        putAwayTakingOutOnly(presence);
        comesBackBesideTheOwner(presence, "7.0");
    }

    /** The time away ends with it: the ticks gone before do not count toward a line after it is back. */
    @Test
    void putAwayEndsTheTimeAwayWithNothingSaid() {
        BodyPresence<FakeBody> presence = arrived();
        ground.notLoaded(WORLD, 0, -1);
        made.getFirst().moveTo(FAR_OFF);
        made.getFirst().goneWithItsChunk();
        run(presence, 150);
        assertTrue(presence.putAway());
        presence.tick();
        made.getLast().moveTo(FAR_OFF);
        made.getLast().goneWithItsChunk();
        run(presence, 200);
        assertEquals(List.of(), owner.told(), "200 ticks gone, counted anew");
        run(presence, 1);
        assertEquals(List.of("Wren is too far away"), owner.told());
    }

    @Test
    void putAwayEndsARunOfSuspectLosses() {
        BodyPresence<FakeBody> presence = slowed();
        madeGone = false;
        assertTrue(presence.putAway());
        comesBackBesideTheOwner(presence, "20.0");
    }

    /** It never had a body: the place its join aimed at is not used any more. */
    @Test
    void putAwayBeforeItsFirstBodyAimsBesideTheOwner() {
        BodyPresence<FakeBody> presence = presence();
        ground.notLoaded(WORLD, 0, -1);
        presence.arrive(arrival -> arrival.aimWhereItStood(FAR_OFF));
        assertEquals(Optional.empty(), presence.body());
        putAwayTakingOutOnly(presence);
        comesBackBesideTheOwner(presence, "20.0");
    }

    /** The body stays: nothing is forgotten, and the health of the last try is the one kept. */
    @Test
    void putAwayOfABodyThatWillNotGoForgetsNothingAndReadsTheHealthAgain() {
        BodyPresence<FakeBody> presence = arrived();
        FakeBody body = made.getFirst();
        body.hurtTo(12.0);
        body.refusesTakeOut = true;
        assertThrows(IllegalStateException.class, presence::putAway);
        body.refusesTakeOut = false;
        body.ignoresTakeOut = true;
        assertFalse(presence.putAway(), "nothing thrown, and still in the world");
        assertEquals(Optional.of(body), presence.body());
        assertEquals(Presence.HERE, presence.presence());
        body.ignoresTakeOut = false;
        body.hurtTo(5.0);
        putAwayTakingOutOnly(presence, "body 1 taken out");
        comesBackBesideTheOwner(presence, "5.0");
    }

    /** Thrown after the world let it go: it is out, with one line in the log, and is not tried again. */
    @Test
    void putAwayCountsABodyTheWorldLetGoAsOutAlsoWhenThatThrew() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(7.0);
        made.getFirst().throwsOnceTakenOut = true;
        putAwayTakingOutOnly(presence, "body 1 taken out",
                "log: taking its body out threw after the world let it go; it counts as out: "
                        + "java.lang.IllegalStateException: staged: thrown once taken out");
        comesBackBesideTheOwner(presence, "7.0");
    }

    @Test
    void putAwayWhileDeadLeavesTheDeadBodyAndTheReturnAsTheyAre() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        assertTrue(presence.putAway());
        assertEquals(List.of(), done);
        assertEquals(Optional.of(made.getFirst()), presence.body());
        assertEquals(0, deathReturn.ticks);
        presence.tick();
        assertEquals(1, deathReturn.ticks, "its count goes on once it is ticked again");
    }

    /** Killed between two tries: the death has the word. */
    @Test
    void aBodyThatDiesBeforeTheNextTryIsPutAwayAsDead() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().refusesTakeOut = true;
        assertThrows(IllegalStateException.class, presence::putAway);
        made.getFirst().killed();
        assertTrue(presence.putAway());
        assertEquals(Presence.DEAD, presence.presence());
        assertEquals(List.of(), done);
    }

    /** As above: a living body is taken out, and the companion comes back as one who is not dead. */
    @Test
    void putAwayTakesALivingBodyOutAlsoWithAReturnLeftUnderway() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(9.0);
        deathReturn.underway = true;
        assertFalse(presence.isDeadOrReturning());
        putAwayTakingOutOnly(presence, "body 1 taken out");
        comesBackBesideTheOwner(presence, "9.0");
    }

    private List<List<String>> run(BodyPresence<FakeBody> presence, int ticks) {
        List<List<String>> each = new ArrayList<>();
        for (int tick = 0; tick < ticks; tick++) {
            int from = done.size();
            presence.tick();
            each.add(List.copyOf(done.subList(from, done.size())));
        }
        return each;
    }

    /** The ticks of a run on which a line starting so was done. */
    private static List<Integer> ticksWith(List<List<String>> each, String start) {
        List<Integer> ticks = new ArrayList<>();
        for (int tick = 0; tick < each.size(); tick++) {
            if (each.get(tick).stream().anyMatch(line -> line.startsWith(start))) {
                ticks.add(tick);
            }
        }
        return ticks;
    }

    /** What today's loss of body {@code n} where the first body stands does, in order. */
    private static List<String> lossOf(int n) {
        return List.of(UNLOADED_HERE, "told: body " + n + " leaving at 0 1 2", "body " + n + " taken out");
    }

    /** What making body {@code n} where the first body stands does, in order, at the 20 health kept. */
    private static List<String> madeHere(int n) {
        return List.of("body " + n + " made at 0 1 2", "body " + n + " health set to 20.0", "told: body " + n + " made",
                "log: body spawned");
    }

    private static List<String> both(List<String> first, List<String> then) {
        List<String> all = new ArrayList<>(first);
        all.addAll(then);
        return all;
    }

    /**
     * A presence whose bodies are made reading gone, ticked 17 times: 17 suspect losses on ticks 0 to 16, 16 bodies
     * remade at once, the run slowed on the 17th; the next body is tried on the 20th tick after, the 20th of the next
     * run of ticks (index 19).
     */
    private BodyPresence<FakeBody> slowed() {
        BodyPresence<FakeBody> presence = arrived();
        madeGone = true;
        made.getFirst().goneWithItsChunk();
        List<List<String>> each = run(presence, 17);
        assertEquals(List.of(16), ticksWith(each, SLOWED), "slowed on the 17th loss");
        assertEquals(17, made.size());
        return presence;
    }

    /**
     * Decision 10's lasting misread over 2,000 ticks, each body reading gone from the tick it is made: losses on ticks
     * 0 to 16, 16 remade at once, then remade after waits of 20, 40, 80, 160, 320, 400, 400 and 400 ticks. By tick
     * 1,200 the record's own numbers: 23 losses, 22 remakes, 1 notice, 46 lines.
     */
    @Test
    void aBodyReadAsGoneEveryTickIsRemade16TimesAtOnceThenAfterWaitsDoublingTo400() {
        BodyPresence<FakeBody> presence = arrived();
        madeGone = true;
        made.getFirst().goneWithItsChunk();
        List<List<String>> each = run(presence, 2000);
        List<Integer> losses = ticksWith(each, "log: unloaded with its chunk");
        List<Integer> remakes = ticksWith(each, "log: body spawned");
        List<Integer> expectedLosses = new ArrayList<>();
        List<Integer> expectedRemakes = new ArrayList<>();
        for (int tick = 0; tick < 16; tick++) {
            expectedLosses.add(tick);
            expectedRemakes.add(tick);
        }
        expectedLosses.addAll(List.of(16, 37, 78, 159, 320, 641, 1042, 1443, 1844));
        expectedRemakes.addAll(List.of(36, 77, 158, 319, 640, 1041, 1442, 1843));
        assertEquals(expectedLosses, losses);
        assertEquals(expectedRemakes, remakes);
        List<Integer> waits = new ArrayList<>();
        for (int i = 16; i < remakes.size(); i++) {
            waits.add(remakes.get(i) - losses.get(i));
        }
        assertEquals(List.of(20, 40, 80, 160, 320, 400, 400, 400), waits);
        assertEquals(25, made.size(), "the first body and 24 remade in 2,000 ticks");
        assertEquals(23, losses.stream().filter(tick -> tick < 1200).count());
        assertEquals(22, remakes.stream().filter(tick -> tick < 1200).count());
        long linesBy1200 = each.subList(0, 1200).stream().flatMap(List::stream)
                .filter(line -> line.startsWith("log: ")).count();
        assertEquals(46, linesBy1200);
    }

    /** One slowing notice in the run, after the 17th loss's own lines; every loss and remake logs today's lines. */
    @Test
    void theSlowingIsLoggedOnceInARunAndEachLossAndRemakeStillLogsTodaysLine() {
        BodyPresence<FakeBody> presence = arrived();
        madeGone = true;
        made.getFirst().goneWithItsChunk();
        List<List<String>> each = run(presence, 2000);
        assertEquals(List.of(16), ticksWith(each, SLOWED));
        assertEquals(both(lossOf(1), madeHere(2)), each.get(0));
        assertEquals(both(lossOf(16), madeHere(17)), each.get(15));
        assertEquals(both(lossOf(17), List.of(SLOWED)), each.get(16));
        assertEquals(List.of(), each.get(17));
        assertEquals(List.of(), each.get(35));
        assertEquals(madeHere(18), each.get(36));
        assertEquals(lossOf(18), each.get(37), "no notice at a later loss of the run");
        assertEquals(List.of(), ticksWith(each, STAYS_AGAIN));
        assertEquals(List.of(), owner.told().stream().filter(line -> line.contains("reading")).toList(),
                "neither notice is told in chat");
    }

    /** Taken out on the tick it is found, also while the next body waits; nothing is made then. */
    @Test
    void aBodyReadAsGoneIsTakenOutOnTheTickFoundAlsoWhileSlowed() {
        BodyPresence<FakeBody> presence = slowed();
        assertEquals(Optional.empty(), presence.body(), "the 17th taken out on its tick");
        List<List<String>> each = run(presence, 21);
        assertEquals(madeHere(18), each.get(19));
        assertEquals(lossOf(18), each.get(20));
        assertEquals(Optional.empty(), presence.body());
        assertTrue(presence.waitsUnloaded());
    }

    /**
     * A slowed run ends when a body stays 100 ticks, counted from the tick after it is made: the recovery notice once,
     * and nothing else.
     */
    @Test
    void aSlowedRunEndsWhenABodyStays100TicksAndThatIsLoggedOnce() {
        BodyPresence<FakeBody> presence = slowed();
        madeGone = false;
        List<List<String>> each = run(presence, 420);
        assertEquals(madeHere(18), each.get(19));
        assertEquals(List.of(STAYS_AGAIN), each.get(119), "on the 100th tick found there");
        for (int tick = 0; tick < each.size(); tick++) {
            if (tick != 19 && tick != 119) {
                assertEquals(List.of(), each.get(tick), "tick " + tick);
            }
        }
        assertEquals(List.of(), owner.told().stream().filter(line -> line.contains("stays")).toList(),
                "not told in chat");
    }

    /** After a body stayed 100 ticks the next 16 losses are remade at once again, and the slowing notice comes again. */
    @Test
    void aBodyThatStays100TicksEndsTheRunAndTheNext16AreAtOnceAgain() {
        BodyPresence<FakeBody> presence = slowed();
        madeGone = false;
        run(presence, 120);
        madeGone = true;
        made.getLast().goneWithItsChunk();
        List<List<String>> each = run(presence, 17);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
                ticksWith(each, "log: body spawned"));
        assertEquals(both(lossOf(34), List.of(SLOWED)), each.get(16));
    }

    /**
     * The #248 shape: 15 suspect losses, then a body that stays. The same bodies and lines as today, a loss and a
     * body made at once on each tick, and no notice of either kind.
     */
    @Test
    void fifteenSuspectLossesThenABodyThatStaysDoAsTodayWithNoNotice() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().goneWithItsChunk();
        List<List<String>> each = new ArrayList<>();
        for (int tick = 0; tick < 15; tick++) {
            madeGone = tick < 14;
            each.addAll(run(presence, 1));
        }
        for (int n = 1; n <= 15; n++) {
            assertEquals(both(lossOf(n), madeHere(n + 1)), each.get(n - 1), "tick " + (n - 1));
        }
        each = run(presence, 300);
        assertEquals(List.of(), each.stream().flatMap(List::stream).toList());
        assertEquals(16, made.size());
        assertTrue(made.getLast().isInTheWorld());
    }

    /** A loss whose chunk reads not loaded is a real one: not counted, and it ends the run, with nothing said. */
    @Test
    void aLossWithItsChunkNotLoadedIsNotCountedAndEndsTheRun() {
        BodyPresence<FakeBody> presence = slowed();
        madeGone = false;
        assertEquals(madeHere(18), run(presence, 20).get(19));
        ground.notLoaded(WORLD, 0, 0);
        made.getLast().goneWithItsChunk();
        assertEquals(lossOf(18), run(presence, 1).getFirst(), "a real loss: no notice");
        ground.loadedMeanwhile(WORLD, 0, 0);
        List<List<String>> each = run(presence, 220);
        assertEquals(List.of(19), ticksWith(each, "log: body spawned"), "the arrival's own retry, 20 ticks on");
        assertEquals(List.of(), ticksWith(each, STAYS_AGAIN), "the run had ended");
        made.getLast().goneWithItsChunk();
        assertEquals(both(lossOf(19), madeHere(20)), run(presence, 1).getFirst(), "the next loss is remade at once");
    }

    /**
     * The chunk where it stood unloads during a wait: the try at the end of the wait finds it not loaded, a real wait,
     * and the run ends with nothing said; the body is made when the chunk is loaded again, as today.
     */
    @Test
    void aChunkNotLoadedAtTheEndOfAWaitEndsTheRun() {
        BodyPresence<FakeBody> presence = slowed();
        madeGone = false;
        run(presence, 5);
        ground.notLoaded(WORLD, 0, 0);
        List<List<String>> each = run(presence, 25);
        assertEquals(List.of(), each.stream().flatMap(List::stream).toList(), "no body, nothing said");
        ground.loadedMeanwhile(WORLD, 0, 0);
        each = run(presence, 230);
        assertEquals(List.of(9), ticksWith(each, "log: body spawned"), "at the arrival's next retry, 20 ticks on");
        assertEquals(List.of(), ticksWith(each, STAYS_AGAIN), "the run had ended");
        made.getLast().goneWithItsChunk();
        assertEquals(both(lossOf(18), madeHere(19)), run(presence, 1).getFirst(), "the next loss is remade at once");
    }

    /** A death ends the run, with nothing said: the body back after it, staying, says nothing either. */
    @Test
    void aDeathEndsTheRun() {
        BodyPresence<FakeBody> presence = slowed();
        madeGone = false;
        run(presence, 20);
        made.getLast().killed();
        assertFalse(presence.tick());
        presence.letGo(() -> Arrival.Attempt.unspoken(Optional.of(BESIDE_THE_OWNER)));
        assertTrue(presence.spawnBody());
        done.clear();
        List<List<String>> each = run(presence, 300);
        assertEquals(List.of(), each.stream().flatMap(List::stream).toList(), "no recovery notice");
        made.getLast().goneWithItsChunk();
        assertEquals(both(lossOf(19), madeHere(20)), run(presence, 1).getFirst(), "the next loss is remade at once");
    }

    /** A new presence (a join, fresh, a restart) starts with no run: its first 16 suspect losses are remade at once. */
    @Test
    void aNewPresenceStartsWithNoRun() {
        slowed();
        BodyPresence<FakeBody> next = presence();
        next.arrive(Arrival::aimBesideOwner);
        done.clear();
        List<List<String>> each = run(next, 17);
        assertEquals(16, ticksWith(each, "log: body spawned").size());
        assertEquals(List.of(16), ticksWith(each, SLOWED));
    }

    /**
     * {@code come} during a wait makes a body beside the owner at once; the run is kept, so when that body reads gone
     * too, the next one waits the next wait, 40 ticks, with no second notice.
     */
    @Test
    void comeDuringAWaitMakesABodyAtOnceAndKeepsTheRun() {
        BodyPresence<FakeBody> presence = slowed();
        run(presence, 3);
        assertTrue(presence.comeToOwner(place -> true));
        assertEquals(madeHere(18), done.subList(done.size() - 4, done.size()));
        List<List<String>> each = run(presence, 41);
        assertEquals(lossOf(18), each.get(0));
        for (int tick = 1; tick < 40; tick++) {
            assertEquals(List.of(), each.get(tick), "tick " + tick);
        }
        assertEquals(madeHere(19), each.get(40));
    }

    /**
     * Under a lasting misread the time away never ends: its owner is told once, on the 200th tick after the first loss
     * (the 201st counting that tick), as today.
     */
    @Test
    void underALastingMisreadTooFarAwayIsToldOnceOnThe200thTick() {
        BodyPresence<FakeBody> presence = arrived();
        madeGone = true;
        made.getFirst().goneWithItsChunk();
        List<Integer> toldOn = new ArrayList<>();
        for (int tick = 0; tick < 2000; tick++) {
            int before = owner.told().size();
            presence.tick();
            if (owner.told().size() > before) {
                toldOn.add(tick);
            }
        }
        assertEquals(List.of(200), toldOn);
        assertEquals(List.of("Wren is too far away"), owner.told());
    }

    /**
     * Each new body reads in the world for one tick before it reads gone, so each wait is a time away of its own; the
     * waits of 320 and 400 ticks would each tell it (on ticks 540, 862, 1,264 and 1,666). In a run it is told once.
     */
    @Test
    void whenEachNewBodyReadsInTheWorldForOneTickTooFarAwayIsStillToldOnceInTheRun() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().goneWithItsChunk();
        int madeBeforeLastTick = made.size();
        List<Integer> toldOn = new ArrayList<>();
        for (int tick = 0; tick < 2000; tick++) {
            for (FakeBody body : made.subList(0, madeBeforeLastTick)) {
                body.goneWithItsChunk();
            }
            madeBeforeLastTick = made.size();
            int before = owner.told().size();
            presence.tick();
            if (owner.told().size() > before) {
                toldOn.add(tick);
            }
        }
        assertEquals(List.of(540), toldOn);
        assertEquals(List.of("Wren is too far away"), owner.told());
    }

    /** What a remake in place of body {@code n} does to a body at the first place, in order, at the health kept. */
    private static List<String> remadeHere(int n, String health) {
        return List.of("told: body " + n + " remaking", "body " + (n + 1) + " made at 0 1 2",
                "body " + (n + 1) + " health set to " + health, "body " + n + " taken out",
                "told: body " + (n + 1) + " made", "log: body spawned");
    }

    @Test
    void remakeInPlaceMakesANewBodyWhereTheOldOneStoodFacingAsItDidAndTellsTheOldBodyFirst() {
        BodyPresence<FakeBody> presence = arrived();
        assertTrue(presence.remakeInPlace());
        assertEquals(remadeHere(1, "20.0"), done, "told, new body made, health set, old body out, told, logged");
        assertEquals(2, made.size());
        assertEquals(Optional.of(made.get(1)), presence.body());
        assertEquals(BESIDE_THE_OWNER, made.get(1).standing());
        assertEquals(Presence.HERE, presence.presence());
    }

    @Test
    void remakeInPlaceStandsWhereTheBodyStandsNowWithoutAskingTheGroundForAPlace() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().moveTo(FAR_OFF);
        assertTrue(presence.remakeInPlace(), "there is no ground at that place in the fake ground");
        assertEquals(FAR_OFF, made.get(1).standing());
        assertEquals(Optional.of(FAR_OFF), presence.lastPlace());
        assertEquals(List.of(), owner.told());
    }

    @Test
    void remakeInPlaceKeepsTheHealthTheBodyHadWhenItWasRemade() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(7.5);
        assertTrue(presence.remakeInPlace());
        assertEquals(remadeHere(1, "7.5"), done);
        assertEquals(7.5, made.get(1).health());
    }

    @Test
    void remakeInPlaceNeverStartsAboveTheNewBodysMaximum() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(35.0);
        assertTrue(presence.remakeInPlace());
        assertEquals(FakeBody.GREATEST_HEALTH, made.get(1).health());
    }

    @Test
    void theHealthKeptByARemakeIsUsedOnceAndThenForgotten() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(9.0);
        assertTrue(presence.remakeInPlace());
        made.get(1).goneWithItsChunk();
        presence.tick();
        assertEquals(9.0, made.get(2).health(), "the loss after it keeps the health that body had, which was 9");
        made.get(2).hurtTo(15.0);
        assertTrue(presence.remakeInPlace());
        assertEquals(15.0, made.get(3).health(), "each remake keeps the health of its own body");
    }

    @Test
    void remakeInPlaceWithNoBodyDoesNothing() {
        BodyPresence<FakeBody> presence = presence();
        assertFalse(presence.remakeInPlace());
        assertEquals(List.of(), done);
        assertEquals(Optional.empty(), presence.body());
    }

    @Test
    void remakeInPlaceOfABodyGoneFromTheWorldDoesNothing() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().goneWithItsChunk();
        assertFalse(presence.remakeInPlace());
        assertEquals(List.of(), done, "it is the tick's to find it gone, not the remake's");
        assertEquals(1, made.size());
    }

    @Test
    void remakeInPlaceOfADeadBodyDoesNothingAndNeverBringsThemBack() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().killed();
        assertFalse(presence.remakeInPlace());
        assertEquals(List.of(), done);
        assertEquals(1, made.size());
        assertEquals(Presence.DEAD, presence.presence());
        assertEquals(Optional.of(made.getFirst()), presence.body(), "the dead body is still the one they have");
    }

    @Test
    void remakeInPlaceOfABodyAtNoHealthDoesNothing() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(0.0);
        assertFalse(presence.remakeInPlace());
        assertEquals(List.of(), done);
    }

    @Test
    void remakeInPlaceWhileTheReturnIsUnderwayDoesNothing() {
        BodyPresence<FakeBody> presence = arrived();
        deathReturn.underway = true;
        assertFalse(presence.remakeInPlace());
        assertEquals(List.of(), done);
        assertEquals(1, made.size());
    }

    @Test
    void remakeInPlaceIsNotALossItLeavesTheTimeAwayAndTheOwnerAlone() {
        BodyPresence<FakeBody> presence = arrived();
        assertTrue(presence.remakeInPlace());
        run(presence, 300);
        assertEquals(List.of(), owner.told(), "it was never away, so it is never too far away");
        assertEquals(Presence.HERE, presence.presence());
        assertEquals(2, made.size());
    }

    @Test
    void aRemakeWhoseMakerThrowsLeavesTheCompanionTheBodyTheyHad() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(12.0);
        makerThrows = true;
        assertThrows(IllegalStateException.class, presence::remakeInPlace);
        assertEquals(List.of("told: body 1 remaking"), done);
        theFirstBodyIsStillTheirs(presence);
    }

    @Test
    void aRemakeWhoseNewBodyTakesNoHealthTakesThatOneOutAndLeavesTheBodyTheyHad() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(12.0);
        madeRefusingHealth = true;
        assertThrows(IllegalStateException.class, presence::remakeInPlace);
        assertEquals(List.of("told: body 1 remaking", "body 2 made at 0 1 2", "body 2 taken out"), done);
        theFirstBodyIsStillTheirs(presence);
    }

    @Test
    void aRemakeWhoseNewBodyIsRefusedByTheWorldTakesItOutAndLeavesTheBodyTheyHad() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(12.0);
        madeGone = true;
        assertFalse(presence.remakeInPlace(), "a body the world did not take is no new body");
        assertEquals(List.of("told: body 1 remaking", "body 2 made at 0 1 2", "body 2 taken out"), done);
        theFirstBodyIsStillTheirs(presence);
    }

    private void theFirstBodyIsStillTheirs(BodyPresence<FakeBody> presence) {
        assertEquals(Optional.of(made.getFirst()), presence.body());
        assertTrue(made.getFirst().isInTheWorld());
        assertEquals(12.0, made.getFirst().health());
        done.clear();
        assertTrue(presence.tick(), "they go on with it");
        assertEquals(List.of(), done);
        assertEquals(List.of(), owner.told());
    }

    @Test
    void aRemakeThatThrowsAsTheCompanionTakesTheNewBodyOnLeavesThatBodyAtTheHealthKept() {
        BodyPresence<FakeBody> presence = arrived();
        made.getFirst().hurtTo(12.0);
        tellingThrows = true;
        assertThrows(IllegalStateException.class, presence::remakeInPlace);
        assertEquals(List.of("told: body 1 remaking", "body 2 made at 0 1 2", "body 2 health set to 12.0",
                "body 1 taken out"), done);
        assertEquals(Optional.of(made.get(1)), presence.body());
        assertEquals(12.0, made.get(1).health());
        assertTrue(presence.tick());
        assertEquals(2, made.size(), "one body, and no further one");
    }

    @Test
    void aRemakeLeavesARunOfSuspectLossesAsItWas() {
        BodyPresence<FakeBody> presence = arrived();
        madeGone = true;
        made.getFirst().goneWithItsChunk();
        run(presence, 15);
        madeGone = false;
        run(presence, 1);
        assertEquals(17, made.size(), "16 losses, each remade at once; body 17 stays");
        assertTrue(presence.remakeInPlace());
        assertEquals(18, made.size());
        done.clear();
        made.getLast().goneWithItsChunk();
        assertEquals(both(lossOf(18), List.of(SLOWED)), run(presence, 1).getFirst(),
                "the 17th loss of the run is slowed: the remake did not end the run");
        assertEquals(18, made.size());
        assertEquals(List.of(), run(presence, 19).stream().flatMap(List::stream).toList(), "it waits as before");
    }
}
