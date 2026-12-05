package dev.hallonia.spike.paper;

import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;

/**
 * The pose follows from what the companion is doing, so nobody has to set it: upright in a fight,
 * lying down while asleep, crouched while its owner sneaks, upright otherwise. A pose asked for by
 * command is dropped as soon as the companion has to walk or fight.
 */
final class Posture {
    private final Owner owner;
    private final Sleep sleep;
    private final Consumer<String> say;
    private Pose askedPose;

    Posture(Owner owner, Sleep sleep, Consumer<String> say) {
        this.owner = owner;
        this.sleep = sleep;
        this.say = say;
    }

    /** A pose asked for by command lasts only while the companion stands idle; see {@link #update}. */
    void ask(Pose pose) {
        askedPose = pose;
    }

    /**
     * Call once a tick, after the companion has decided what to do.
     *
     * @platform.paper pose: setPose(Pose), limited to Mannequin.validPoses(). Seen in a client for two poses.
     * @platform.neoforge pose: The game's setPose. Tested server side for the sleeping pose on 26.1.2.
     */
    void update(Mannequin body, boolean fighting, boolean walking) {
        if (fighting || walking) {
            askedPose = null;
        }
        Pose wanted = poseFor(fighting);
        if (body.getPose() != wanted) {
            body.setPose(wanted);
            say.accept("pose " + wanted.name().toLowerCase(Locale.ROOT));
        }
    }

    private Pose poseFor(boolean fighting) {
        if (fighting) {
            return Pose.STANDING;
        }
        if (sleep.isAsleep()) {
            return Pose.SLEEPING;
        }
        if (askedPose != null) {
            return askedPose;
        }
        return owner.isSneaking() ? Pose.SNEAKING : Pose.STANDING;
    }
}
