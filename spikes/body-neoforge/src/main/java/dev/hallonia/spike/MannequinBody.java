package dev.hallonia.spike;

import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Gait;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Pose;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.SteeredBody;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.Mannequin;

/**
 * A companion's body on NeoForge, one mannequin, as the core's rules see it: its life ({@link BodyLife}), where it is
 * and how it is walked ({@link SteeredBody}), and its pose ({@link BodyPose}).
 *
 * @platform.neoforge way-round: A mannequin is not a Mob there either, so the game's PathNavigation does not apply as
 *     it is; the way is the core's own search over the blocks (LevelTerrain), walked through this class. Tested
 *     headless by follow_round_fenced_yard (GitHub run 53068089224).
 * @platform.neoforge push-once-per-age: The mod walks by the movement input, which the game applies only in a tick of
 *     the body, so nothing piles up. The steering still asks for one stride per Entity.tickCount. Walked
 *     headless by the follow_ checks; that nothing piles up in a body that is not ticked is a Hypothesis.
 */
final class MannequinBody implements BodyLife, BodyPose, SteeredBody {
    /** The movement speed of a walking player and of a sprinting one. */
    private static final float WALK_SPEED = 0.1F;
    private static final float SPRINT_SPEED = 0.13F;
    /**
     * The core's poses and the game's, row by row; a core pose not in it is refused. A mannequin takes each of the
     * three (Mannequin's valid poses, 26.3 source).
     */
    private static final Map<Pose, net.minecraft.world.entity.Pose> GAME_POSES = Map.of(
            Pose.STANDING, net.minecraft.world.entity.Pose.STANDING,
            Pose.SNEAKING, net.minecraft.world.entity.Pose.CROUCHING,
            Pose.SLEEPING, net.minecraft.world.entity.Pose.SLEEPING);

    /**
     * The same rows read the other way, so that each game pose has one answer; any other game pose is read as standing.
     * Each row is checked both ways (mannequin_health_and_poses).
     */
    private static final Map<net.minecraft.world.entity.Pose, Pose> CORE_POSES = Map.of(
            net.minecraft.world.entity.Pose.STANDING, Pose.STANDING,
            net.minecraft.world.entity.Pose.CROUCHING, Pose.SNEAKING,
            net.minecraft.world.entity.Pose.SLEEPING, Pose.SLEEPING);

    private final Mannequin mannequin;
    private final HeldBodies held;

    MannequinBody(Mannequin mannequin, HeldBodies held) {
        this.mannequin = mannequin;
        this.held = held;
    }

    Mannequin mannequin() {
        return mannequin;
    }

    /**
     * True while the game holds the body: it is not removed, and its level's lookup by id finds no other object, so the
     * lookup's answer is this same object or nothing. Nothing is a body just added: the lookup finds it only once its
     * chunk's entities are accessible, which can be a few ticks after it was added. A body gone with its chunk is not
     * that case, because the game sets it removed when its chunk drops below full: on that tick, or some ticks later
     * while the chunk's stored entities are still being read, and until then it still reads as in the world (see the
     * note below). Another object is a saved copy read back with the same id: not this body, refused at entry. Outside
     * the copy clause of mannequin_made_where_and_as_asked, which asks one on purpose, a {@code MannequinBody} exists
     * only for a mannequin the maker has added to its level, so a mannequin that was never added is not asked. A body
     * in a chunk that is full but not entity-ticking is held and not ticked, and counts as in the world, as on Paper.
     * False, with its health above 0, once the game has set it removed with its chunk: the body is then gone with its
     * chunk, not killed. The lookup half is checked with a mannequin created directly with the body's id and never
     * added (mannequin_made_where_and_as_asked).
     *
     * @platform.neoforge unloaded-body: In 26.3 a chunk that drops below full saves the body and removes it, with
     *     getRemovalReason() UNLOADED_TO_CHUNK, on the same tick when the chunk's stored entities are not still being
     *     read (below): the chunk's entities become HIDDEN (Visibility#fromFullChunkStatus) and that tick's entity
     *     manager unloads them, saved first (PersistentEntitySectionManager#processChunkUnload). So Entity#isRemoved is
     *     true and Level#getEntity(UUID) null from that tick, its health above 0; discard() then changes nothing, as a
     *     removed entity keeps its first reason; and its saved copy, read back when the chunk is full again, is kept
     *     out (body-entry). A body added to a chunk whose entities are not yet accessible is not removed and not yet
     *     found by Level#getEntity, so "in the world" is "not removed, and the lookup finds this object or nothing": a
     *     body made in the tick its chunk becomes full is in the world from that tick, as Paper's Entity#isValid has
     *     it. Tested headless on 26.3 (mannequin_below_full_is_not_in_the_world,
     *     presence_keeps_a_body_made_as_its_chunk_becomes_full). Such a body, added and not yet tracked, is still set
     *     removed when its chunk goes: updateChunkStatus(HIDDEN) queues the chunk in chunksToUnload; processUnloads
     *     tries processChunkUnload on each tick, whose storeChunkSections stores the saved entities
     *     (EntityAccess#shouldBeSaved) of every existing section of the chunk, hidden ones included, and passes each to
     *     unloadEntity, which sets it removed (UNLOADED_TO_CHUNK). storeChunkSections answers false, and is tried again
     *     next tick, while the chunk's stored entities are still being read (PENDING), and first asks for them if they
     *     were never read (FRESH): so the removal comes on the tick the chunk drops below full or some ticks later, and
     *     until then the body reads as in the world. A mannequin is saved, so it is removed; an entity that is not
     *     saved would not be. Read (game source, 26.3); only the same-tick removal is tested
     *     (mannequin_below_full_is_not_in_the_world), the later one is Read, not tested. What this rests on, Read: a
     *     chunk is queued for unload only when its status goes back to hidden, which follows a promotion, and a body is
     *     made only in a full chunk, because the ground port offers no place in a chunk that is not full, so its chunk
     *     has been or will be promoted.
     */
    @Override
    public boolean isInTheWorld() {
        Entity found = mannequin.level().getEntity(mannequin.getUUID());
        return !mannequin.isRemoved() && (found == null || found == mannequin);
    }

    @Override
    public boolean isDead() {
        return mannequin.isDeadOrDying();
    }

    @Override
    public double health() {
        return mannequin.getHealth();
    }

    /**
     * The most health the body can have.
     *
     * @platform.neoforge body-health: LivingEntity#getMaxHealth, the max-health attribute's value, 20 for a mannequin;
     *     the health itself set with LivingEntity#setHealth(float), which only sets the synced value, clamped, and
     *     fires no damage or heal event. Tested headless (mannequin_health_and_poses).
     */
    @Override
    public double greatestHealth() {
        return mannequin.getMaxHealth();
    }

    /** Sets its health with no damage or heal event ({@link #greatestHealth}). */
    @Override
    public void setHealth(double health) {
        mannequin.setHealth((float) health);
    }

    /**
     * Takes the body out of the world, wherever it is, and drops its id from the held set first, whatever the game then
     * does with it. A body the game has already taken out stays as it was, as a removal keeps its first reason.
     *
     * @platform.neoforge body-removal: Entity#discard (reason DISCARDED); on a body already removed, with its chunk
     *     dropped below full, it changes nothing. The id leaves HeldBodies either way. Tested headless
     *     (mannequin_taken_out_is_gone_and_not_held, mannequin_below_full_is_not_in_the_world).
     */
    @Override
    public void takeOutOfTheWorld() {
        held.drop(mannequin.getUUID());
        mannequin.discard();
    }

    /**
     * Where it stands and which way it faces.
     *
     * @platform.neoforge body-place: The entity's position(), getYRot() and getXRot(), with Levels.nameOf(level()) as
     *     the world's name. Tested headless (mannequin_made_where_and_as_asked).
     */
    @Override
    public Standing standing() {
        return new Standing(new Position(Levels.nameOf(mannequin.level()), mannequin.getX(), mannequin.getY(),
                mannequin.getZ()), new Facing(mannequin.getYRot(), mannequin.getXRot()));
    }

    /** True if the game says it is on the ground: {@code Entity.onGround()}. */
    @Override
    public boolean isOnTheGround() {
        return mannequin.onGround();
    }

    @Override
    public boolean isInWater() {
        return mannequin.isInWater();
    }

    @Override
    public int ageInTicks() {
        return mannequin.tickCount;
    }

    @Override
    public long gameTime() {
        return mannequin.level().getGameTime();
    }

    /**
     * @platform.neoforge keep-up-reach: PlayerList#getSimulationDistance, one for the whole server. Read (26.3 source);
     *     the checks run through it, none tests the limit.
     */
    @Override
    public int simulationDistanceInChunks() {
        return mannequin.level().getServer().getPlayerList().getSimulationDistance();
    }

    /**
     * @platform.neoforge turn: setYRot, setYHeadRot and setXRot here; the trunk with setYBodyRot, as it walks.
     *     Hypothesis: not seen in a client.
     */
    @Override
    public void face(Facing facing) {
        mannequin.setYRot(facing.yaw());
        mannequin.setYHeadRot(facing.yaw());
        mannequin.setXRot(facing.pitch());
    }

    /**
     * @platform.neoforge jump-when-blocked: The game's horizontalCollision is public (jump_full_block reads it), but
     *     the companion jumps when the core's steering says so, which goes by headway on both platforms;
     *     setJumping(true) has the game's own aiStep jump, or swim up in water. The jump is tested
     *     headless by follow_jumps_a_step; swimming up is a Hypothesis.
     */
    @Override
    public void jump(boolean jumps) {
        mannequin.setJumping(jumps);
    }

    /**
     * @platform.neoforge walk: The forward input (zza) and setSpeed, read by the game in the body's next tick, whose
     *     travel() walks it. The game keeps the input, 0.98 of it a tick, until it is written again, so it is let go
     *     ({@link #stopWalking}) before each of the companion's ticks. In water and in the air a sprint is walked at
     *     the walking pace (sprint-like-a-player). On land tested headless by the follow_
     *     checks; the pace in water and in the air is a Hypothesis.
     */
    @Override
    public void walk(float yaw, Gait gait) {
        mannequin.setYBodyRot(yaw);
        mannequin.setSpeed(gait == Gait.SPRINTING ? SPRINT_SPEED : WALK_SPEED);
        mannequin.zza = 1.0F;
    }

    @Override
    public void stopWalking() {
        mannequin.zza = 0.0F;
    }

    /**
     * The pose it is in, by the table read the other way; a game pose not in it is standing.
     *
     * @platform.neoforge pose-asked: The game's getPose, through the table: STANDING standing, CROUCHING sneaking,
     *     SLEEPING sleeping, any other standing. Tested headless, row by row (mannequin_health_and_poses).
     */
    @Override
    public Pose pose() {
        return CORE_POSES.getOrDefault(mannequin.getPose(), Pose.STANDING);
    }

    /**
     * Sets the pose by the table above; a pose not in it is refused with an {@link IllegalArgumentException}.
     *
     * @platform.neoforge pose: The game's setPose, through the table. Tested headless, each row
     *     (mannequin_health_and_poses).
     */
    @Override
    public void setPose(Pose pose) {
        net.minecraft.world.entity.Pose game = GAME_POSES.get(pose);
        if (game == null) {
            throw new IllegalArgumentException("A companion has no pose for \"" + pose.word() + "\"");
        }
        mannequin.setPose(game);
    }
}
