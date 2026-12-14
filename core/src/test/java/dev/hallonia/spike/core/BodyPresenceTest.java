package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    /** Everything done, in order: what is made, what the body has done to it, what the companion is told, the log. */
    private final List<String> done = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position(WORLD, 0.5, 1.0, 0.5), NORTH);
    private final FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-5, -5, 5, 5));
    private final FakeReturn deathReturn = new FakeReturn();

    private final BodyMaker<FakeBody> maker = at -> {
        FakeBody body = new FakeBody("body " + (made.size() + 1), at, done);
        made.add(body);
        Cell cell = at.at().cell();
        done.add(String.format(Locale.ROOT, "%s made at %d %d %d", body, cell.x(), cell.y(), cell.z()));
        return body;
    };

    private final BodyPresence.BodyChanges<FakeBody> changes = new BodyPresence.BodyChanges<>() {
        @Override
        public void bodyMade(FakeBody body) {
            done.add("told: " + body + " made");
        }

        @Override
        public void leavingWithItsArea(Standing stood, FakeBody body) {
            Cell cell = stood.at().cell();
            done.add(String.format(Locale.ROOT, "told: %s leaving at %d %d %d", body, cell.x(), cell.y(), cell.z()));
        }

        @Override
        public void lettingGo(FakeBody body) {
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

    @Test
    void aBodyIsMadeAtFullHealthThenTheChangeIsToldThenLogged() {
        BodyPresence<FakeBody> presence = presence();
        presence.arrive(Arrival::aimBesideOwner);
        assertEquals(List.of("body 1 made at 0 1 2", "body 1 health set to 20.0", "told: body 1 made",
                "log: body spawned"), done);
        assertEquals(Presence.HERE, presence.presence());
        assertEquals(Optional.of(BESIDE_THE_OWNER), presence.lastPlace());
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

    @Test
    void comeWhileItsReturnIsUnderwayTellsTheReturnLine() {
        BodyPresence<FakeBody> presence = arrived();
        deathReturn.underway = true;
        assertFalse(presence.comeToOwner(place -> true));
        assertEquals(List.of(COME_WHILE_DEAD), owner.told());
        assertEquals(List.of(), done);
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
}
