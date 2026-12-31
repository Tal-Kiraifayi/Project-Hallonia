package dev.hallonia.spike.paper.body;

import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.BodyState;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Pose;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.paper.owner.Locations;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mannequin;

/**
 * A companion's body on Paper, one mannequin, as the core's rules see it: its life ({@link BodyLife}), where it is
 * ({@link BodyState}) and its pose ({@link BodyPose}). Not final only so that a check can stage a body that does not go
 * out of the world.
 */
public class MannequinBody implements BodyLife, BodyState, BodyPose {
    private final Mannequin mannequin;
    /** The plugin's one set of held body ids, which this body's id leaves when it is taken out. */
    private final HeldBodies held;

    public MannequinBody(Mannequin mannequin, HeldBodies held) {
        this.mannequin = mannequin;
        this.held = held;
    }

    public Mannequin mannequin() {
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
     * body the game has already taken out stays as it was, as a removal keeps its first reason. Its id is no longer
     * held. Every way the plugin takes a body out comes here: the presence's replacement of a body, its loss with its
     * chunk, the companion put away, and its removal, as at a quit and at the plugin's stop (the core's BodyPresence).
     * If the removal throws, its id stays held while the body may still be there, and is dropped if the world let it
     * go.
     *
     * @platform.paper body-removal: Entity#remove discards the body (Entity#discard, reason DISCARDED), in a chunk
     *     below full too; Entity#setRemoved keeps the first removal reason. Tested headless.
     */
    @Override
    public void takeOutOfTheWorld() {
        boolean stood = isInTheWorld();
        try {
            mannequin.remove();
        } catch (RuntimeException trouble) {
            if (stood && !isInTheWorld()) {
                held.drop(mannequin.getUniqueId());
            }
            throw trouble;
        }
        held.drop(mannequin.getUniqueId());
    }

    /**
     * Where it stands and which way it faces.
     *
     * @platform.paper body-place: Entity#getLocation, its yaw and pitch with it, read through {@link Locations}. Tested
     *     headless (demo_unloaded_body_comes_back_where_it_stood).
     */
    @Override
    public Standing standing() {
        return Locations.standing(mannequin.getLocation());
    }

    /**
     * The pose it is in, by the game pose's name in lower case ({@link Appearance#corePose}).
     *
     * @platform.paper pose-asked: Entity#getPose. Tested headless.
     */
    @Override
    public Pose pose() {
        return Appearance.corePose(mannequin.getPose());
    }

    /**
     * Sets the pose, the game's pose of that name in upper case ({@link Appearance#gamePose}).
     *
     * @platform.paper pose: setPose(Pose), limited to Mannequin.validPoses(). Seen in a client for two poses.
     */
    @Override
    public void setPose(Pose pose) {
        mannequin.setPose(Appearance.gamePose(pose));
    }
}
