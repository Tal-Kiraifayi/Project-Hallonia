package dev.hallonia.spike.core;

/** A companion's body as the pose rule sees it: its pose, read and set. */
public interface BodyPose {
    Pose pose();

    void setPose(Pose pose);
}
