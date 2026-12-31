package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * A presence that takes the place of another presence's body ({@link BodyPresence#takeThePlaceOf}). Expected values
 * are the rules written in its Javadoc: the order of the steps, the standing and health that go over, what a refusal
 * or a throw up to the old body's going leaves, and that nothing is undone after it.
 */
class BodyPresenceTakeOverTest {
    private static final String WORLD = "world";
    private static final Standing PLACE = new Standing(new Position(WORLD, 4.5, 1.0, -2.5), new Facing(37.0F, 20.0F));

    /** What happens, in order: the bodies' own, and the changes told to each side. */
    private final List<String> events = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position(WORLD, 0.5, 1.0, 0.5), new Facing(0.0F, 0.0F));
    private final FakeGround ground = new FakeGround().with(WORLD, new BlockWorld().floor(-9, -9, 9, 9));
    private final List<FakeBody> made = new ArrayList<>();
    /** What each body made is staged with, before it is handed out. */
    private Consumer<FakeBody> staging = body -> {
    };
    private boolean makerThrows;
    private boolean remakingThrows;
    private boolean bodyMadeThrows;
    private final BodyMaker<FakeBody> maker = at -> {
        if (makerThrows) {
            throw new IllegalStateException("staged: no body can be made");
        }
        FakeBody body = new FakeBody("body " + (made.size() + 1), at, events);
        made.add(body);
        events.add("made " + body);
        staging.accept(body);
        return Optional.of(body);
    };
    private final BodyPresence<FakeBody> oldSide = presenceOf("old");
    private final BodyPresence<FakeBody> newSide = presenceOf("new");

    private BodyPresence<FakeBody> presenceOf(String side) {
        return new BodyPresence<>("Wren", owner, ground, maker, log::add, new BodyPresence.BodyChanges<>() {
            @Override
            public void bodyMade(FakeBody body) {
                events.add(side + " told bodyMade " + body);
                if (bodyMadeThrows) {
                    throw new IllegalStateException("staged: bodyMade throws");
                }
            }

            @Override
            public void remaking(FakeBody body) {
                events.add(side + " told remaking " + body);
                if (remakingThrows) {
                    throw new IllegalStateException("staged: remaking throws");
                }
            }

            @Override
            public void leavingWithItsArea(Standing stood, FakeBody body) {
            }

            @Override
            public void lettingGo(FakeBody body) {
            }
        }, presence -> new BodyPresence.DeathReturn() {
            @Override
            public void tick() {
            }

            @Override
            public boolean isUnderway() {
                return false;
            }

            @Override
            public String comeLine() {
                return "";
            }
        });
    }

    /** The old side's body, made at {@link #PLACE} and hurt to 7.5; the made-lines of the setup are forgotten. */
    private FakeBody oldBody() {
        oldSide.arrive(arrival -> arrival.aimBesideOwner());
        FakeBody body = oldSide.body().orElseThrow();
        body.moveTo(PLACE);
        body.hurtTo(7.5);
        events.clear();
        log.clear();
        return body;
    }

    private Runnable handOver() {
        return () -> events.add("handed over");
    }

    @Test
    void theStepsGoInTheOrderOfTheRule() {
        FakeBody old = oldBody();
        assertTrue(newSide.takeThePlaceOf(oldSide, handOver()), "taken");
        assertEquals(List.of("old told remaking body 1", "made body 2", "body 2 health set to 7.5",
                "body 1 taken out", "handed over", "new told bodyMade body 2"), events);
        assertFalse(old.isInTheWorld(), "the old body in the world");
    }

    @Test
    void theNewBodyStandsWhereTheOldOneStoodWithItsHealthAndIsTheOnlyOne() {
        FakeBody old = oldBody();
        newSide.takeThePlaceOf(oldSide, handOver());
        FakeBody now = newSide.body().orElseThrow();
        assertNotSame(old, now, "another body");
        assertEquals(PLACE, now.standing(), "where it stands");
        assertEquals(7.5, now.health(), "its health");
        assertTrue(now.isInTheWorld(), "the new body in the world");
        assertEquals(1, made.stream().filter(FakeBody::isInTheWorld).count(), "bodies in the world");
        assertTrue(log.contains("body spawned"), "the log " + log);
    }

    @Test
    void theHealthGoesOverNoHigherThanTheNewBodysGreatest() {
        FakeBody old = oldBody();
        old.hurtTo(FakeBody.GREATEST_HEALTH + 5.0);
        newSide.takeThePlaceOf(oldSide, handOver());
        assertEquals(FakeBody.GREATEST_HEALTH, newSide.body().orElseThrow().health());
    }

    @Test
    void theOldPresenceHasNoBodyAfterSoEndingItCannotTakeTheNewBodyOut() {
        oldBody();
        newSide.takeThePlaceOf(oldSide, handOver());
        assertEquals(Optional.empty(), oldSide.body(), "the old presence's body");
        oldSide.remove(body -> events.add("before taking out " + body));
        assertTrue(newSide.body().orElseThrow().isInTheWorld(), "the new body after the old one was ended");
    }

    @Test
    void aNewBodyTheWorldDidNotTakeIsTakenOutAgainAndNothingIsHandedOver() {
        FakeBody old = oldBody();
        staging = FakeBody::goneWithItsChunk;
        assertFalse(newSide.takeThePlaceOf(oldSide, handOver()), "taken");
        assertSame(old, oldSide.body().orElseThrow(), "the old presence's body");
        assertTrue(old.isInTheWorld(), "the old body in the world");
        assertEquals(Optional.empty(), newSide.body(), "the new presence's body");
        assertEquals(List.of("old told remaking body 1", "made body 2", "body 2 taken out"), events);
    }

    @Test
    void aNewBodyThatRefusesItsHealthIsTakenOutAndTheOldOneKeepsItsBody() {
        FakeBody old = oldBody();
        staging = body -> body.refusesHealth = true;
        assertThrows(IllegalStateException.class, () -> newSide.takeThePlaceOf(oldSide, handOver()));
        assertSame(old, oldSide.body().orElseThrow(), "the old presence's body");
        assertTrue(old.isInTheWorld(), "the old body in the world");
        assertFalse(made.get(1).isInTheWorld(), "the new body in the world");
        assertEquals(Optional.empty(), newSide.body(), "the new presence's body");
        assertFalse(events.contains("handed over"), "handed over");
    }

    @Test
    void anOldBodyThatThrowsAsItIsTakenOutLeavesItsPresenceItsBodyAndTheNewBodyIsTakenOut() {
        FakeBody old = oldBody();
        old.refusesTakeOut = true;
        assertThrows(IllegalStateException.class, () -> newSide.takeThePlaceOf(oldSide, handOver()));
        assertSame(old, oldSide.body().orElseThrow(), "the old presence's body");
        assertTrue(old.isInTheWorld(), "the old body in the world");
        assertFalse(made.get(1).isInTheWorld(), "the new body in the world");
        assertEquals(Optional.empty(), newSide.body(), "the new presence's body");
        assertFalse(events.contains("handed over"), "handed over");
        assertFalse(events.contains("new told bodyMade body 2"), "the new side told");
    }

    /**
     * Issue 454, case 2: the new body that could not be taken out again is kept in the left-over memory of issue 447,
     * on the old presence, which stays in the session; its next try takes it out. Nothing makes a second memory.
     */
    @Test
    void aNewBodyThatCannotBeTakenOutAgainEitherIsKeptAndTakenOutOnTheNextTry() {
        FakeBody old = oldBody();
        old.refusesTakeOut = true;
        staging = body -> body.refusesTakeOut = true;
        assertThrows(IllegalStateException.class, () -> newSide.takeThePlaceOf(oldSide, handOver()));
        FakeBody next = made.get(1);
        assertTrue(next.isInTheWorld(), "the new body stands, nobody steers it");
        old.refusesTakeOut = false;
        next.refusesTakeOut = false;
        assertTrue(oldSide.takeOutAgain(), "the next try");
        assertFalse(next.isInTheWorld(), "the new body in the world");
    }

    /** Issue 454, case 2, the other path: a new body in place, with the old one's removal and its own undo failing. */
    @Test
    void aRemadeBodyThatCannotBeTakenOutAgainEitherIsKeptAndTakenOutOnTheNextTry() {
        FakeBody old = oldBody();
        old.refusesTakeOut = true;
        staging = body -> body.refusesTakeOut = true;
        assertThrows(IllegalStateException.class, oldSide::remakeInPlace);
        FakeBody next = made.get(1);
        assertTrue(next.isInTheWorld(), "the new body stands, nobody steers it");
        old.refusesTakeOut = false;
        next.refusesTakeOut = false;
        assertTrue(oldSide.takeOutAgain(), "the next try");
        assertFalse(next.isInTheWorld(), "the new body in the world");
    }

    @Test
    void aMakerThatThrowsLeavesTheOldBodyAndThrows() {
        FakeBody old = oldBody();
        makerThrows = true;
        assertThrows(IllegalStateException.class, () -> newSide.takeThePlaceOf(oldSide, handOver()));
        assertSame(old, oldSide.body().orElseThrow(), "the old presence's body");
        assertTrue(old.isInTheWorld(), "the old body in the world");
        assertEquals(1, made.size(), "bodies made");
    }

    @Test
    void anOldSideThatThrowsWhenToldItIsBeingRemadeMakesNoNewBody() {
        FakeBody old = oldBody();
        remakingThrows = true;
        assertThrows(IllegalStateException.class, () -> newSide.takeThePlaceOf(oldSide, handOver()));
        assertEquals(1, made.size(), "bodies made");
        assertTrue(old.isInTheWorld(), "the old body in the world");
    }

    @Test
    void aHandOverThatThrowsUndoesNothingAndTheNewSideIsStillTold() {
        FakeBody old = oldBody();
        assertTrue(newSide.takeThePlaceOf(oldSide, () -> {
            throw new IllegalStateException("staged: hand-over throws");
        }), "taken");
        assertFalse(old.isInTheWorld(), "the old body in the world");
        assertSame(made.get(1), newSide.body().orElseThrow(), "the new presence's body");
        assertTrue(made.get(1).isInTheWorld(), "the new body in the world");
        assertEquals(Optional.empty(), oldSide.body(), "the old presence's body");
        assertTrue(events.contains("new told bodyMade body 2"), "the new side told");
        assertEquals(1, log.stream().filter(line -> line.contains("staged: hand-over throws")).count(), "log " + log);
    }

    @Test
    void aBodyMadeThatThrowsUndoesNothingAndIsLogged() {
        FakeBody old = oldBody();
        bodyMadeThrows = true;
        assertTrue(newSide.takeThePlaceOf(oldSide, handOver()), "taken");
        assertFalse(old.isInTheWorld(), "the old body in the world");
        assertTrue(made.get(1).isInTheWorld(), "the new body in the world");
        assertSame(made.get(1), newSide.body().orElseThrow(), "the new presence's body");
        assertTrue(events.contains("handed over"), "handed over");
        assertEquals(1, log.stream().filter(line -> line.contains("staged: bodyMade throws")).count(), "log " + log);
    }

    @Test
    void anOldPresenceWithNoBodyIsNotReplacedAndNothingHappens() {
        assertFalse(newSide.takeThePlaceOf(oldSide, handOver()), "taken");
        assertEquals(List.of(), events, "what happened");
    }

    @Test
    void aDeadOldBodyIsNotReplacedAndNothingHappens() {
        FakeBody old = oldBody();
        old.killed();
        assertFalse(newSide.takeThePlaceOf(oldSide, handOver()), "taken");
        assertEquals(List.of(), events, "what happened");
        assertSame(old, oldSide.body().orElseThrow(), "the old presence's body");
    }

    @Test
    void anOldBodyGoneFromTheWorldIsNotReplacedAndNothingHappens() {
        FakeBody old = oldBody();
        old.goneWithItsChunk();
        assertFalse(newSide.takeThePlaceOf(oldSide, handOver()), "taken");
        assertEquals(List.of(), events, "what happened");
        assertSame(old, oldSide.body().orElseThrow(), "the old presence's body");
    }

    @Test
    void aPresenceThatHasABodyCannotTakeAnotherPlace() {
        oldBody();
        newSide.arrive(arrival -> arrival.aimBesideOwner());
        assertThrows(IllegalStateException.class, () -> newSide.takeThePlaceOf(oldSide, handOver()));
    }
}
