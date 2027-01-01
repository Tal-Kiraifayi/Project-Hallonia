package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The pose rule: the pose by rank, an asked pose dropped by walking or fighting, and a pose set only when it changes. */
class PostureTest {
    private static final Pose SITTING = new Pose("sitting");

    /** A body that keeps its pose and writes down each one set. */
    private static final class FakeBodyPose implements BodyPose {
        private final List<Pose> set = new ArrayList<>();
        private Pose pose = Pose.STANDING;

        @Override
        public Pose pose() {
            return pose;
        }

        @Override
        public void setPose(Pose newPose) {
            pose = newPose;
            set.add(newPose);
        }
    }

    private final List<String> said = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position("world", 0.5, 1.0, 0.5), new Facing(0.0F, 0.0F));
    private boolean asleep;
    private final Posture posture = new Posture(owner, () -> asleep, said::add);
    private final FakeBodyPose body = new FakeBodyPose();

    @Test
    void inAFightItStands() {
        assertEquals(Pose.STANDING, Posture.poseFor(true, true, Optional.of(SITTING), true));
    }

    @Test
    void asleepItLiesDown() {
        assertEquals(Pose.SLEEPING, Posture.poseFor(false, true, Optional.of(SITTING), true));
    }

    @Test
    void anAskedPoseHoldsWhileIdle() {
        assertEquals(SITTING, Posture.poseFor(false, false, Optional.of(SITTING), true));
    }

    @Test
    void whileItsOwnerSneaksItCrouches() {
        assertEquals(Pose.SNEAKING, Posture.poseFor(false, false, Optional.empty(), true));
    }

    @Test
    void otherwiseItStands() {
        assertEquals(Pose.STANDING, Posture.poseFor(false, false, Optional.empty(), false));
    }

    /** The owner, 2026-12-26: "the companion can ONLY sleep in beds". */
    @Test
    void sleepingCannotBeAskedForAndLeavesTheAskedPose() {
        posture.ask(Pose.SLEEPING);
        posture.update(body, false, false);
        assertEquals(Pose.STANDING, body.pose(), "awake, it does not lie down for the asking");
        posture.ask(SITTING);
        posture.ask(Pose.SLEEPING);
        posture.update(body, false, false);
        assertEquals(SITTING, body.pose(), "the pose asked for before holds");
        assertEquals(List.of(SITTING), body.set, "it never had the sleeping pose");
    }

    @Test
    void walkingOrFightingDropsAnAskedPose() {
        posture.ask(SITTING);
        posture.update(body, false, false);
        assertEquals(SITTING, body.pose(), "held while idle");
        posture.update(body, false, true);
        posture.update(body, false, false);
        assertEquals(Pose.STANDING, body.pose(), "gone after a tick of walking");
        posture.ask(SITTING);
        posture.update(body, true, false);
        posture.update(body, false, false);
        assertEquals(Pose.STANDING, body.pose(), "gone after a tick of fighting");
    }

    @Test
    void thePoseIsSetOnlyWhenItChangesAndLogged() {
        owner.sneak(true);
        posture.update(body, false, false);
        posture.update(body, false, false);
        assertEquals(List.of(Pose.SNEAKING), body.set);
        assertEquals(List.of("pose sneaking"), said);
        asleep = true;
        posture.update(body, false, false);
        assertEquals(List.of("pose sneaking", "pose sleeping"), said);
    }
}
