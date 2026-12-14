package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.Pose;
import org.bukkit.entity.Mannequin;

/** A companion's body on Paper, one mannequin, as the core's pose rule sees it ({@link BodyPose}). */
final class MannequinBody implements BodyPose {
    private final Mannequin mannequin;

    MannequinBody(Mannequin mannequin) {
        this.mannequin = mannequin;
    }

    Mannequin mannequin() {
        return mannequin;
    }

    /**
     * The pose it is in, by the game pose's name in lower case ({@link Appearance#corePose}).
     *
     * @platform.paper pose-asked: Entity#getPose. Tested headless.
     * @platform.neoforge pose-asked: The game's getPose. Not built.
     */
    @Override
    public Pose pose() {
        return Appearance.corePose(mannequin.getPose());
    }

    /**
     * Sets the pose, the game's pose of that name in upper case ({@link Appearance#gamePose}).
     *
     * @platform.paper pose: setPose(Pose), limited to Mannequin.validPoses(). Seen in a client for two poses.
     * @platform.neoforge pose: The game's setPose. Tested server side for the sleeping pose on 26.1.2.
     */
    @Override
    public void setPose(Pose pose) {
        mannequin.setPose(Appearance.gamePose(pose));
    }
}
