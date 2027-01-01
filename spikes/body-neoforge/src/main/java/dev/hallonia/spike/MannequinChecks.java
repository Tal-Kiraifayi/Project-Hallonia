package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Pose;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.ClientAsset;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueOutput;

/**
 * The mod's {@link MannequinMaker} and {@link MannequinBody} asked directly: a body made where and as it was asked, its
 * health and poses, taken out, and gone with its chunk. Every expected value is written in the check, never read from
 * the mod's code. Mod ids: Paper's body is asked through its demo's checks.
 */
final class MannequinChecks {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NAME = "Ranger";
    private static final String SKIN = "sunny";
    private static final String TAG = "hallonia_spike_companion";
    private static final float YAW = 37.0F;
    private static final float PITCH = 10.0F;
    private static final double FEET = Arena.FLOOR_Y + 1;

    private MannequinChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new MadeWhereAndAsAsked(held), new HealthAndPoses(held), new TakenOut(held),
                new OutAgainWhenAddingThrows(held), new BelowFull(held));
    }

    private static Standing arenaStanding(Arena arena, double dx) {
        return new Standing(new Position(OVERWORLD, arena.x(dx), FEET, arena.z(0)), new Facing(YAW, PITCH));
    }

    private static String yesNo(boolean answer) {
        return answer ? "yes" : "no";
    }

    /**
     * Made at a standing place in the arena: it stands there and faces that way, head and body too, a tick later; it
     * carries the companion's tag; its plate reads the name and is shown; it wears the skin asked; its description line
     * is hidden, read by the two routes there are; its id is the game's own random one; it is in the world and its id
     * held. A second mannequin, created directly with the body's id and never added, is not in the world: it is not
     * removed, and the level's lookup by that id finds the body, another object. A place in a level not loaded is
     * refused, and so is nothing made by the game, with its line. The body is taken out on every path.
     */
    private static final class MadeWhereAndAsAsked implements Check {
        private final HeldBodies held;
        private MannequinBody body;
        private Standing asked;

        MadeWhereAndAsAsked(HeldBodies held) {
            this.held = held;
        }

        @Override
        public String id() {
            return "mannequin_made_where_and_as_asked";
        }

        @Override
        public String claim() {
            return "A body the mod makes stands and faces where it was asked, with the companion's tag, name plate and"
                    + " skin, no description line, a random id, in the world and held; when the game makes nothing, the"
                    + " maker refuses with the line \"The game made no body for the companion in\" and the world (this"
                    + " holds the refusal and its text only: the game giving no body for this type is not something"
                    + " 26.3 does, by reading)";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            ServerLevel level = arena.level;
            MannequinMaker maker = new MannequinMaker(level.getServer(), NAME, SKIN, held);
            if (tick == 1) {
                asked = arenaStanding(arena, 0);
                body = maker.make(asked).orElseThrow();
                return null;
            }
            try {
                return read(level, maker);
            } finally {
                body.takeOutOfTheWorld();
            }
        }

        private Outcome read(ServerLevel level, MannequinMaker maker) {
            CheckAnswers answers = new CheckAnswers();
            Mannequin mannequin = body.mannequin();
            Standing standing = body.standing();
            Position at = standing.at();
            Position wanted = asked.at();
            answers.record(fmt("stands at %s %.3f %.3f %.3f (%.3f %.3f %.3f asked, within 0.001)", at.world(), at.x(),
                    at.y(), at.z(), wanted.x(), wanted.y(), wanted.z()), at.world().equals(OVERWORLD)
                    && Math.abs(at.x() - wanted.x()) < 0.001 && Math.abs(at.y() - wanted.y()) < 0.001
                    && Math.abs(at.z() - wanted.z()) < 0.001);
            answers.record(fmt("faces yaw %.1f pitch %.1f (37.0 and 10.0)", standing.facing().yaw(),
                    standing.facing().pitch()), standing.facing().yaw() == 37.0F && standing.facing().pitch() == 10.0F);
            answers.record(fmt("head yaw %.1f, body yaw %.1f (37.0 each)", mannequin.getYHeadRot(), mannequin.yBodyRot),
                    mannequin.getYHeadRot() == 37.0F && mannequin.yBodyRot == 37.0F);
            answers.record(fmt("tags %s (%s expected)", mannequin.entityTags(), TAG),
                    mannequin.entityTags().contains(TAG));
            Component name = mannequin.getCustomName();
            String plate = name == null ? "none" : name.getString();
            answers.record(fmt("name plate \"%s\", shown %s (\"Ranger\", shown)", plate,
                    yesNo(mannequin.isCustomNameVisible())), plate.equals("Ranger") && mannequin.isCustomNameVisible());
            skin(answers, mannequin.getProfile());
            hiddenLine(answers, mannequin, level);
            answers.record(fmt("id version %d (4)", mannequin.getUUID().version()), mannequin.getUUID().version() == 4);
            answers.record(fmt("in the world %s, held %s", yesNo(body.isInTheWorld()),
                    yesNo(held.holds(mannequin.getUUID()))), body.isInTheWorld() && held.holds(mannequin.getUUID()));
            copyWithItsId(answers, mannequin, level);
            refusedInALevelNotLoaded(answers, maker);
            refusedWhenTheGameMakesNothing(answers);
            return answers.outcome();
        }

        /**
         * A mannequin created directly with the body's id and never added: the state the second half of
         * {@link MannequinBody#isInTheWorld} is for, an object not removed while the level's lookup by its id finds
         * another. It reads "removed no, in the world no" because the lookup finds the body, another object; a lookup
         * that found nothing would count it in the world, as a body just added. The copy is never taken out, which
         * would drop the body's id from the held set.
         */
        private void copyWithItsId(CheckAnswers answers, Mannequin mannequin, ServerLevel level) {
            Mannequin copy = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
            if (copy == null) {
                answers.cannotStage("the game made no mannequin for the copy");
                return;
            }
            copy.setUUID(mannequin.getUUID());
            boolean inTheWorld = new MannequinBody(copy, held).isInTheWorld();
            answers.record(fmt("a copy with its id, made directly and never added: removed %s, in the world %s"
                    + " (no, no)", yesNo(copy.isRemoved()), yesNo(inTheWorld)), !copy.isRemoved() && !inTheWorld);
        }

        /** The skin through the public read: a static profile with the built-in texture and model, and no name. */
        private static void skin(CheckAnswers answers, ResolvableProfile profile) {
            Optional<Identifier> texture = profile.skinPatch().body().map(ClientAsset.ResourceTexture::id);
            boolean expected = profile instanceof ResolvableProfile.Static
                    && texture.equals(Optional.of(Identifier.parse("minecraft:entity/player/wide/sunny")))
                    && profile.skinPatch().model().equals(Optional.of(PlayerModelType.WIDE))
                    && profile.name().isEmpty();
            answers.record(fmt("skin %s, texture %s, model %s, name %s (static, minecraft:entity/player/wide/sunny,"
                    + " wide, none)", profile.getClass().getSimpleName(),
                    texture.map(Identifier::toString).orElse("none"),
                    profile.skinPatch().model().map(Enum::name).orElse("none"), profile.name().orElse("none")),
                    expected);
        }

        /**
         * The hidden description line, which has no public read, by the two routes there are: the saved form, which
         * proves the entity's state (it holds hide_description while the line is hidden and a description only while it
         * is shown: Mannequin#addAdditionalSaveData, 26.3 source); and the synced values a client is sent when it
         * starts tracking the body, which hold an empty optional text beside the name while the line is hidden. That
         * value is found by its shape, never by its number, which is only the order the game defines its values in.
         */
        private static void hiddenLine(CheckAnswers answers, Mannequin mannequin, ServerLevel level) {
            TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            mannequin.saveWithoutId(out);
            CompoundTag saved = out.buildResult();
            boolean hidden = saved.getBooleanOr("hide_description", false);
            answers.record(fmt("saved form: hide_description %s (true)", hidden), hidden);
            List<String> texts = syncedTexts(mannequin);
            answers.record(fmt("synced optional texts %s (\"Ranger\" and one empty)", texts),
                    texts.size() == 2 && texts.contains("\"Ranger\"") && texts.contains("empty"));
        }

        private static List<String> syncedTexts(Mannequin mannequin) {
            List<String> texts = new ArrayList<>();
            List<SynchedEntityData.DataValue<?>> values = mannequin.getEntityData().getNonDefaultValues();
            if (values == null) {
                return texts;
            }
            for (SynchedEntityData.DataValue<?> value : values) {
                if (value.serializer() == EntityDataSerializers.OPTIONAL_COMPONENT) {
                    Optional<?> text = (Optional<?>) value.value();
                    texts.add(text.map(c -> "\"" + ((Component) c).getString() + "\"").orElse("empty"));
                }
            }
            return texts;
        }

        private static void refusedInALevelNotLoaded(CheckAnswers answers, MannequinMaker maker) {
            String answer;
            try {
                maker.make(new Standing(new Position("minecraft:nowhere", 0.5, FEET, 0.5), new Facing(YAW, PITCH)));
                answer = "a body made";
            } catch (IllegalArgumentException refused) {
                answer = "IllegalArgumentException";
            }
            answers.record(fmt("a place in a level not loaded: %s", answer), answer.equals("IllegalArgumentException"));
        }

        /**
         * The maker's refusal when the game makes nothing, and its text, by the maker's own test of the game's answer.
         * Only the refusal is held: by reading, 26.3 never gives nothing for this type (MannequinMaker#madeOrRefused).
         */
        private static void refusedWhenTheGameMakesNothing(CheckAnswers answers) {
            String answer;
            try {
                MannequinMaker.madeOrRefused(null, OVERWORLD);
                answer = "nothing refused";
            } catch (IllegalStateException refused) {
                answer = "IllegalStateException: " + refused.getMessage();
            }
            String expected = "IllegalStateException: The game made no body for the companion in " + OVERWORLD;
            answers.record(fmt("the game made nothing: %s (%s)", answer, expected), answer.equals(expected));
        }
    }

    /**
     * A new body's health and greatest health are 20; health set to 10 reads 10 and hurts nothing; each row of the pose
     * table set and read back, the game's pose and the core's; a game pose not in the table read as standing; a core
     * pose not in it refused; health set to 0, the body is dead. The body is taken out on every path.
     */
    private static final class HealthAndPoses implements Check {
        private final HeldBodies held;

        HealthAndPoses(HeldBodies held) {
            this.held = held;
        }

        @Override
        public String id() {
            return "mannequin_health_and_poses";
        }

        @Override
        public String claim() {
            return "A body's health is read and set with no damage, each pose of the table is set and read back, a pose"
                    + " not in it is refused with the line \"A companion has no pose for\" and the word, and a body at 0"
                    + " health is dead";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            MannequinBody body = new MannequinMaker(arena.level.getServer(), NAME, SKIN, held)
                    .make(arenaStanding(arena, 0)).orElseThrow();
            try {
                return read(body);
            } finally {
                body.takeOutOfTheWorld();
            }
        }

        private static Outcome read(MannequinBody body) {
            Mannequin mannequin = body.mannequin();
            CheckAnswers answers = new CheckAnswers();
            answers.record(fmt("health %.1f, greatest %.1f (20.0 each)", body.health(), body.greatestHealth()),
                    body.health() == 20.0 && body.greatestHealth() == 20.0);
            body.setHealth(10.0);
            answers.record(fmt("set to 10: health %.1f, hurt time %d, last damage %s (10.0, 0, none)", body.health(),
                    mannequin.hurtTime, mannequin.getLastDamageSource() == null ? "none" : "some"),
                    body.health() == 10.0 && mannequin.hurtTime == 0 && mannequin.getLastDamageSource() == null);
            pose(answers, body, Pose.STANDING, net.minecraft.world.entity.Pose.STANDING);
            pose(answers, body, Pose.SNEAKING, net.minecraft.world.entity.Pose.CROUCHING);
            pose(answers, body, Pose.SLEEPING, net.minecraft.world.entity.Pose.SLEEPING);
            mannequin.setPose(net.minecraft.world.entity.Pose.SWIMMING);
            answers.record(fmt("the game's SWIMMING read as %s (standing)", body.pose().word()),
                    body.pose().equals(Pose.STANDING));
            String refusal;
            try {
                body.setPose(new Pose("flying"));
                refusal = "set";
            } catch (IllegalArgumentException refused) {
                refusal = "IllegalArgumentException: " + refused.getMessage();
            }
            String expected = "IllegalArgumentException: A companion has no pose for \"flying\"";
            answers.record(fmt("\"flying\" set: %s (%s)", refusal, expected), refusal.equals(expected));
            body.setHealth(0.0);
            answers.record(fmt("set to 0: dead %s", yesNo(body.isDead())), body.isDead());
            return answers.outcome();
        }

        private static void pose(CheckAnswers answers, MannequinBody body, Pose pose,
                                 net.minecraft.world.entity.Pose game) {
            body.setPose(pose);
            net.minecraft.world.entity.Pose set = body.mannequin().getPose();
            Pose read = body.pose();
            answers.record(fmt("%s set: the game's %s, read back %s (%s, %s)", pose.word(), set, read.word(), game,
                    pose.word()), set == game && read.equals(pose));
        }
    }

    /**
     * The add throws once the level has the body, as it does when a listener of PlayerEvent.StartTracking throws for a
     * player near it: staged by adding it and throwing, as no player is on the server here.
     */
    private static final class OutAgainWhenAddingThrows implements Check {
        private final HeldBodies held;
        private boolean wasInItsLevel;

        OutAgainWhenAddingThrows(HeldBodies held) {
            this.held = held;
        }

        @Override
        public String id() {
            return "mannequin_out_again_when_adding_it_throws";
        }

        @Override
        public String claim() {
            return "Where adding a body throws once its level has it, the throw goes on, and the body is out of its"
                    + " level again and no longer held, so the next try stands no second one beside it";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Mannequin mannequin = EntityTypes.MANNEQUIN.create(arena.level, EntitySpawnReason.COMMAND);
            mannequin.snapTo(arena.x(0), FEET, arena.z(0), YAW, PITCH);
            Companions.mark(mannequin);
            try {
                return read(arena, mannequin);
            } finally {
                held.drop(mannequin.getUUID());
                mannequin.discard();
            }
        }

        private Outcome read(Arena arena, Mannequin mannequin) {
            MannequinMaker maker = new MannequinMaker(arena.level.getServer(), NAME, SKIN, held);
            String threw = SessionCheck.thrown(() -> maker.isAdded(mannequin, () -> {
                wasInItsLevel = arena.level.addFreshEntity(mannequin)
                        && arena.level.getEntity(mannequin.getUUID()) == mannequin;
                throw new IllegalStateException("staged: the add");
            }));
            CheckAnswers answers = new CheckAnswers();
            if (!wasInItsLevel) {
                answers.cannotStage("the body was not in its level as the add threw");
            }
            answers.record(fmt("the maker threw: %s (yes, java.lang.IllegalStateException: staged: the add)", threw),
                    threw.equals("yes, java.lang.IllegalStateException: staged: the add"));
            boolean found = arena.level.getEntity(mannequin.getUUID()) != null;
            answers.record(fmt("after it: removed %s, found by its level %s, held %s (yes, no, no)",
                    yesNo(mannequin.isRemoved()), yesNo(found), yesNo(held.holds(mannequin.getUUID()))),
                    mannequin.isRemoved() && !found && !held.holds(mannequin.getUUID()));
            return answers.outcome();
        }
    }

    /**
     * Taken out, the body is removed, discarded, not in the world, not found by its level, and its id no longer held;
     * taken out again, nothing changes and nothing is thrown. The body is taken out on every path.
     */
    private static final class TakenOut implements Check {
        private final HeldBodies held;

        TakenOut(HeldBodies held) {
            this.held = held;
        }

        @Override
        public String id() {
            return "mannequin_taken_out_is_gone_and_not_held";
        }

        @Override
        public String claim() {
            return "A body taken out is removed, not in the world and no longer held, and taking it out again changes"
                    + " nothing";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            MannequinBody body = new MannequinMaker(arena.level.getServer(), NAME, SKIN, held)
                    .make(arenaStanding(arena, 0)).orElseThrow();
            try {
                return read(arena, body);
            } finally {
                body.takeOutOfTheWorld();
            }
        }

        private Outcome read(Arena arena, MannequinBody body) {
            Mannequin mannequin = body.mannequin();
            CheckAnswers answers = new CheckAnswers();
            if (!body.isInTheWorld() || !held.holds(mannequin.getUUID())) {
                answers.cannotStage("the new body is not in the world and held");
            }
            body.takeOutOfTheWorld();
            answers.record(fmt("taken out: removed %s (%s), in the world %s, found by its level %s, held %s (yes,"
                            + " DISCARDED, no, no, no)", yesNo(mannequin.isRemoved()), mannequin.getRemovalReason(),
                    yesNo(body.isInTheWorld()), yesNo(arena.level.getEntity(mannequin.getUUID()) != null),
                    yesNo(held.holds(mannequin.getUUID()))), mannequin.isRemoved()
                    && mannequin.getRemovalReason() == Entity.RemovalReason.DISCARDED && !body.isInTheWorld()
                    && arena.level.getEntity(mannequin.getUUID()) == null && !held.holds(mannequin.getUUID()));
            body.takeOutOfTheWorld();
            answers.record(fmt("taken out again: %s, held %s (DISCARDED, no)", mannequin.getRemovalReason(),
                    yesNo(held.holds(mannequin.getUUID()))), mannequin.getRemovalReason()
                    == Entity.RemovalReason.DISCARDED && !held.holds(mannequin.getUUID()));
            return answers.outcome();
        }
    }

    /**
     * A body whose chunk drops below full, not unloaded outright, is not in the world from that tick, its health above
     * 0: the game has saved and removed it. Its id stays held until it is taken out, and taking it out drops it though
     * the game's removal stands. The chunk is held full by the check's own forced chunk and let go to below full, held
     * there by a second forced chunk three chunks off (a forced chunk holds level 31, one more per chunk away, and full
     * ends after 33); no player's ticket type is used. Then both are let go. The chunk is not held full again: the copy
     * the game saved is refused at entry when it is read back, which is judged by
     * session_tagged_mannequin_does_not_enter_unless_the_maker_added_it. On every way out, a stage that fails and a
     * timeout included, the body is taken out before the chunks are let go. The stage waits, up to a bound, until the
     * chunk is full and the body is found by its level and held, because a body made in the tick its chunk is forced was
     * missing from its level's lookup on the first tick after, in a run that judged the stage then. The stage asks the
     * level's lookup itself, not {@link MannequinBody#isInTheWorld}, which counts a body just added as in the world at
     * once: the chunk is let go only once the game's entity manager tracks the body, so that the game saves and
     * removes it with the chunk. Noted, not judged (decision 10): on the first tick the body reads not in the world,
     * whether the mod's ground reads its chunk as loaded, which would make this real loss a suspect one.
     *
     * @platform.neoforge chunk-unload-by-scene: ServerLevel#setChunkForced(x, z, true) holds a chunk at level 31 and
     *     loads it (26.3 source); setChunkForced(x, z, false) lets it go, and its level falls on the chunk system's
     *     schedule, here to 34, below full, held there by a forced chunk three chunks off. Tested headless
     *     (mannequin_below_full_is_not_in_the_world). A body made in the tick its chunk is forced is found by
     *     Level#getEntity only once the chunk's entities are accessible: the entity manager tracks an entity added to
     *     a chunk whose status is not yet accessible only when that status changes
     *     (PersistentEntitySectionManager#addEntity and #updateChunkStatus), which reaches it apart from the return of
     *     setChunkForced's own getChunk. The cause read in the 26.3 source; the effect Tested headless
     *     (mannequin_below_full_is_not_in_the_world, its stage judged on the first tick after the body was made: the
     *     chunk full and the id held, the body not found by its level).
     */
    private static final class BelowFull implements Check {
        /** The body's chunk and the one that holds it below full, far from every arena and every other far chunk. */
        private static final int CHUNK_X = -200_000 >> 4;
        private static final int CHUNK_Z = 8_000 >> 4;
        private static final int HOLDER_X = CHUNK_X + 3;
        /** The most ticks the stage waits for the chunk to be full and the body found by its level and held. */
        private static final int STAGE_WAIT = 100;
        private static final int WAIT = 100;
        private final HeldBodies held;
        private final CheckAnswers answers = new CheckAnswers();
        private MannequinBody body;
        private int phase;
        private int mark;
        private int release = -1;

        BelowFull(HeldBodies held) {
            this.held = held;
        }

        @Override
        public String id() {
            return "mannequin_below_full_is_not_in_the_world";
        }

        @Override
        public String claim() {
            return "A body whose chunk drops below full is not in the world, its health above 0, and stays held until"
                    + " it is taken out";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            ServerLevel level = arena.level;
            ServerChunkCache chunks = level.getChunkSource();
            switch (phase) {
                case 0 -> {
                    level.setChunkForced(CHUNK_X, CHUNK_Z, true);
                    level.setChunkForced(HOLDER_X, CHUNK_Z, true);
                    int x = CHUNK_X * 16 + 8;
                    int z = CHUNK_Z * 16 + 8;
                    double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    body = new MannequinMaker(level.getServer(), NAME, SKIN, held).make(new Standing(
                            new Position(OVERWORLD, x + 0.5, y, z + 0.5), new Facing(0.0F, 0.0F))).orElseThrow();
                    mark = tick;
                    phase = 1;
                }
                case 1 -> {
                    int waited = tick - mark;
                    boolean full = chunks.getChunkNow(CHUNK_X, CHUNK_Z) != null;
                    boolean found = level.getEntity(bodyId()) == body.mannequin();
                    boolean holds = held.holds(bodyId());
                    if (!(full && found && holds)) {
                        if (waited < STAGE_WAIT) {
                            return null;
                        }
                        answers.cannotStage(fmt("after %d ticks: chunk full %s, found by its level %s, held %s",
                                waited, yesNo(full), yesNo(found), yesNo(holds)));
                        return finish(level);
                    }
                    answers.note(fmt("staged %d ticks after the body was made", waited));
                    level.setChunkForced(CHUNK_X, CHUNK_Z, false);
                    mark = tick;
                    phase = 2;
                }
                case 2 -> {
                    if (!body.mannequin().isRemoved() && tick < mark + WAIT) {
                        return null;
                    }
                    release = tick - mark;
                    Mannequin mannequin = body.mannequin();
                    if (!body.isInTheWorld()) {
                        answers.note(fmt("on the first tick the body reads not in the world, the mod's ground read"
                                + " its chunk as %s (decision 10: loaded would make this real loss a suspect one)",
                                new LevelGround(level.getServer()).isChunkLoadedAt(body.standing().at()) ? "loaded"
                                        : "not loaded"));
                    }
                    answers.record(fmt("%d ticks after its chunk was let go: chunk full %s, in the world %s, health"
                                    + " %.1f, removed as %s, held %s (no, no, above 0, UNLOADED_TO_CHUNK, yes)",
                            release, yesNo(chunks.getChunkNow(CHUNK_X, CHUNK_Z) != null),
                            yesNo(body.isInTheWorld()), body.health(), mannequin.getRemovalReason(),
                            yesNo(held.holds(bodyId()))), chunks.getChunkNow(CHUNK_X, CHUNK_Z) == null
                            && !body.isInTheWorld() && body.health() > 0.0
                            && mannequin.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK
                            && held.holds(bodyId()));
                    body.takeOutOfTheWorld();
                    answers.record(fmt("taken out then: held %s, removed as %s (no, UNLOADED_TO_CHUNK)",
                            yesNo(held.holds(bodyId())), mannequin.getRemovalReason()), !held.holds(bodyId())
                            && mannequin.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    return finish(level);
                }
                default -> throw new IllegalStateException("phase " + phase);
            }
            return null;
        }

        private UUID bodyId() {
            return body.mannequin().getUUID();
        }

        private Outcome finish(ServerLevel level) {
            if (body != null) {
                body.takeOutOfTheWorld();
            }
            level.setChunkForced(CHUNK_X, CHUNK_Z, false);
            level.setChunkForced(HOLDER_X, CHUNK_Z, false);
            answers.note("both forced chunks let go");
            return answers.outcome();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            answers.cannotStage("timed out in phase " + phase);
            return finish(arena.level);
        }
    }
}
