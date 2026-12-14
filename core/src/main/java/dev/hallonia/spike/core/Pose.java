package dev.hallonia.spike.core;

import java.util.Objects;

/**
 * A body's pose, by the word the log gives it. The pose rule sets the three named here; an adapter may hand in others
 * its game knows, which an owner asked for, and they are carried as they came.
 */
public record Pose(String word) {
    public static final Pose STANDING = new Pose("standing");
    public static final Pose SNEAKING = new Pose("sneaking");
    public static final Pose SLEEPING = new Pose("sleeping");

    public Pose {
        Objects.requireNonNull(word, "word");
    }
}
