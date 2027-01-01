package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A companion's standing order, and what it has the steering do. */
class StanceTest {
    private static final String WORLD = "world";

    /**
     * An order obeyed is "The order from now on". Catches an order that is not kept, and a following that does not go
     * by the order kept.
     */
    @Test
    void anOrderObeyedIsTheOrderFromThenOn() {
        Stance stance = new Stance(null);

        stance.obeyed(Stance.Order.HOLD);
        assertEquals(Stance.Order.HOLD, stance.order());
        assertFalse(stance.isFollowing());

        stance.obeyed(Stance.Order.FOLLOW);
        assertEquals(Stance.Order.FOLLOW, stance.order());
        assertTrue(stance.isFollowing());
    }

    /**
     * An order's word is "The word the owner gives it by", and the Paper README's commands: {@code /companion follow}
     * and {@code /companion hold}. Catches the two words swapped, and both orders given one word.
     */
    @Test
    void eachOrdersWordIsTheOneTheOwnerTypes() {
        assertEquals("follow", Stance.Order.FOLLOW.word());
        assertEquals("hold", Stance.Order.HOLD.word());
    }

    /**
     * An order's word is the one "which the triage table knows it by", and the Paper README's commands: follow and hold
     * are "Obeyed at once". Catches a word the triage table does not know, which the companion would answer by asking
     * its owner, and one it would put off.
     */
    @Test
    void theTriageTableKnowsEachOrdersWordAsOneToDoNow() {
        for (Stance.Order order : Stance.Order.values()) {
            assertEquals(Optional.of(Triage.Quadrant.DO), Triage.quadrantOf(order.word()), order.name());
        }
    }

    /** Catches a hold that follows, and a follow that does not start again after one. */
    @Test
    void itFollowsItsOwnerAndOnHoldStands() {
        FakeOwner owner = new FakeOwner(new Position(WORLD, 7.5, 1.0, 0.5), new Facing(0.0F, 0.0F));
        FakeSteeredBody body = new FakeSteeredBody(new Position(WORLD, 0.5, 1.0, 0.5));
        Steering steering = new Steering(body, new FakeGround().with(WORLD, new BlockWorld().floor(-9, -9, 9, 9)),
                () -> true, WayTurns.unlimited());
        List<String> logged = new ArrayList<>();
        NoWayNotice noWay = new NoWayNotice("Wren", owner, logged::add);
        Stance stance = new Stance(owner);

        body.lives();
        stance.followOrHold(steering, noWay);
        assertEquals(Optional.of(Gait.WALKING), body.walks, "following, 7 blocks off");
        stance.obeyed(Stance.Order.HOLD);
        body.lives();
        stance.followOrHold(steering, noWay);
        assertEquals(Optional.empty(), body.walks, "on hold");
        stance.obeyed(Stance.Order.FOLLOW);
        body.lives();
        stance.followOrHold(steering, noWay);
        assertEquals(Optional.of(Gait.WALKING), body.walks, "following again");
        assertEquals(List.of(), owner.told());
        assertEquals(List.of(), logged);
    }
}
