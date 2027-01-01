package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The pose follows from what the companion is doing, so nobody has to set it: upright in a fight,
 * lying down while asleep, crouched while its owner sneaks, upright otherwise. A pose asked for by
 * command is dropped as soon as the companion has to walk or fight. Sleeping cannot be asked for: it lies down only
 * asleep in a bed (owner, 2026-12-26: "the companion can ONLY sleep in beds").
 */
public final class Posture {
    private final Owner owner;
    private final BooleanSupplier asleep;
    private final Consumer<String> say;
    private Optional<Pose> askedPose = Optional.empty();

    public Posture(Owner owner, BooleanSupplier asleep, Consumer<String> say) {
        this.owner = owner;
        this.asleep = asleep;
        this.say = say;
    }

    /** True for a pose that may be asked for by command: any but sleeping, which only a bed gives it. */
    public static boolean canBeAsked(Pose pose) {
        return !pose.equals(Pose.SLEEPING);
    }

    /** A pose asked for by command lasts only while the companion stands idle; see {@link #update}. */
    public void ask(Pose pose) {
        if (canBeAsked(pose)) {
            askedPose = Optional.of(pose);
        }
    }

    /** Call once a tick, after the companion has decided what to do; a pose set is logged as "pose " and its word. */
    public void update(BodyPose body, boolean fighting, boolean walking) {
        if (fighting || walking) {
            askedPose = Optional.empty();
        }
        Pose wanted = poseFor(fighting, asleep.getAsBoolean(), askedPose, owner.isSneaking());
        if (!body.pose().equals(wanted)) {
            body.setPose(wanted);
            say.accept("pose " + wanted.word());
        }
    }

    /**
     * The pose for these facts, the first that holds: upright in a fight, lying down asleep, the asked pose, crouched
     * while the owner sneaks, upright otherwise.
     */
    public static Pose poseFor(boolean fighting, boolean asleep, Optional<Pose> asked, boolean ownerSneaking) {
        if (fighting) {
            return Pose.STANDING;
        }
        if (asleep) {
            return Pose.SLEEPING;
        }
        if (asked.isPresent()) {
            return asked.get();
        }
        return ownerSneaking ? Pose.SNEAKING : Pose.STANDING;
    }
}
