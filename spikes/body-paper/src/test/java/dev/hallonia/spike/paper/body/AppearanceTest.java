package dev.hallonia.spike.paper.body;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.Pose;
import org.junit.jupiter.api.Test;

/** A game pose and the core's, by name in lower case one way and upper case back. */
class AppearanceTest {
    @Test
    void theCoresThreePosesAreTheGamesOfTheSameName() {
        assertEquals(org.bukkit.entity.Pose.STANDING, Appearance.gamePose(Pose.STANDING));
        assertEquals(org.bukkit.entity.Pose.SNEAKING, Appearance.gamePose(Pose.SNEAKING));
        assertEquals(org.bukkit.entity.Pose.SLEEPING, Appearance.gamePose(Pose.SLEEPING));
    }

    @Test
    void aGamePoseIsTheWordTheLogGivesIt() {
        assertEquals(new Pose("standing"), Appearance.corePose(org.bukkit.entity.Pose.STANDING));
        assertEquals(new Pose("long_jumping"), Appearance.corePose(org.bukkit.entity.Pose.LONG_JUMPING));
    }

    @Test
    void everyGamePoseComesBackAsItWent() {
        for (org.bukkit.entity.Pose pose : org.bukkit.entity.Pose.values()) {
            assertEquals(pose, Appearance.gamePose(Appearance.corePose(pose)));
        }
    }
}
