package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.BodyState;
import dev.hallonia.spike.core.Pose;
import dev.hallonia.spike.core.Standing;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mannequin;

/**
 * A companion's body on Paper, one mannequin, as the core's rules see it: its life ({@link BodyLife}), where it is
 * ({@link BodyState}) and its pose ({@link BodyPose}).
 */
final class MannequinBody implements BodyLife, BodyState, BodyPose {
    private final Mannequin mannequin;

    MannequinBody(Mannequin mannequin) {
        this.mannequin = mannequin;
    }

    Mannequin mannequin() {
        return mannequin;
    }

    /**
     * True while the game ticks the body. False, with its health above 0, once its chunk drops below full: the body is
     * then gone with its chunk, not killed.
     *
     * @platform.paper unloaded-body: Entity#isValid is false and its health above 0 once its chunk drops below full
     *     (Moonrise EntityLookup#entityStatusChange calls ServerLevel.EntityCallbacks#onTrackingEnd, which clears
     *     Entity.valid); the body stays in the chunk's ChunkEntitySlices until the chunk is unloaded outright, and
     *     onTrackingStart makes it valid again if the chunk is full first. Tested headless with a real unload by chunk
     *     ticket, the chunk left below full and the chunk unloaded outright, and with Entity#remove.
     * @platform.neoforge unloaded-body: Below full, PersistentEntitySectionManager#updateChunkStatus stops tracking the
     *     body (ServerLevel#getEntity(UUID) no longer finds it) and keeps it in its section; only a chunk unloaded
     *     outright removes it, with getRemovalReason() UNLOADED_TO_CHUNK. Read in the 26.1.2 source. Not built.
     */
    @Override
    public boolean isInTheWorld() {
        return mannequin.isValid();
    }

    @Override
    public boolean isDead() {
        return mannequin.isDead();
    }

    @Override
    public double health() {
        return mannequin.getHealth();
    }

    /**
     * The most health the body can have.
     *
     * @platform.paper body-health: Attribute.MAX_HEALTH's value, 20 for a mannequin, read with getAttribute; the health
     *     itself is set with LivingEntity#setHealth, which fires no damage or regain event. Tested headless.
     * @platform.neoforge body-health: getMaxHealth() and setHealth(float) on the LivingEntity. Not built.
     */
    @Override
    public double greatestHealth() {
        AttributeInstance max = mannequin.getAttribute(Attribute.MAX_HEALTH);
        return max == null ? mannequin.getHealth() : max.getValue();
    }

    /** Sets its health with no damage or regain event ({@link #greatestHealth}). */
    @Override
    public void setHealth(double health) {
        mannequin.setHealth(health);
    }

    /**
     * Takes the body out of the world, wherever it is: in a full chunk, or in one below full where it is not valid. A
     * body the game has already taken out stays as it was, as a removal keeps its first reason.
     *
     * @platform.paper body-removal: Entity#remove discards the body (Entity#discard, reason DISCARDED), in a chunk
     *     below full too; Entity#setRemoved keeps the first removal reason. Tested headless.
     * @platform.neoforge body-removal: Entity.discard() does the same in the 26.1.2 source. Not built.
     */
    @Override
    public void takeOutOfTheWorld() {
        mannequin.remove();
    }

    /**
     * Where it stands and which way it faces.
     *
     * @platform.paper body-place: Entity#getLocation, its yaw and pitch with it, read through {@link Locations}. Tested
     *     headless (demo_unloaded_body_comes_back_where_it_stood).
     * @platform.neoforge body-place: The entity's position(), getYRot() and getXRot(). Not built.
     */
    @Override
    public Standing standing() {
        return Locations.standing(mannequin.getLocation());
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
