package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * A mannequin with the companion's tag enters a level only if the mod's maker added it ({@link BodyEntry}), in three
 * records, each in a far chunk of the check's own, held full by the check's own forced chunks (no player's ticket
 * type). (1) A tagged mannequin the check creates and adds itself, its id not held, is refused: the level's add answers
 * false and its lookup finds nothing by that id. (2) A body made by the maker directly, with no session, so nothing
 * ticks a presence: once the level's lookup finds it, its chunk is let go to below full, held there by a forced chunk
 * three chunks off as in mannequin_below_full_is_not_in_the_world; once the body is gone with its chunk, its id still
 * held, the chunk is held full again, and once the chunk's saved entities have been read back, the level holds no
 * entity of that id: the saved copy, which carries the held id, was refused because it came from a save. The check
 * then takes the body out itself, which drops the id. (3) A body the maker adds: the add did not throw, and the body is
 * in the level. The maker's refusal is caught and written as a value ("threw: yes"), since that is this record's
 * claim. Records 1 and 3 share one chunk; record 2 has its own. Each wait is bounded: a bound passed is "cannot stage",
 * with each condition written. Every expected value is written here. On every way out, a timeout and a throw included,
 * each body and mannequin of the check is taken out, then its chunks are let go; a throw is then passed on to the
 * runner.
 *
 * <p>How the scene knows a chunk's saved entities were read back, Read in the 26.3 source: the level's
 * areEntitiesActuallyLoadedAndTicking(ChunkPos) is true once the chunk's entities are ticking and its saved entities
 * have been read and offered to the level (PersistentEntitySectionManager#processPendingLoads marks the chunk LOADED
 * after the add of each). A chunk let go to below full has its entities saved and removed and its load status cleared
 * (PersistentEntitySectionManager#processChunkUnload), so when it is full again they are read back, each offered with
 * EntityJoinLevelEvent#loadedFromDisk true. Mod only: a body on Paper is never saved (its not-saved note). The wait
 * is trusted, not too early, because a staged run with the rule's from-a-save half removed found the copy in the
 * level at that moment; were a later game to read the saved entities back after this marker, record 2 would pass
 * without asking anything, so a change to the game's load order needs that staged run again.
 */
final class BodyEntryCheck implements Check {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NAME = "Ranger";
    private static final String SKIN = "sunny";
    private static final String TAG = "hallonia_spike_companion";
    /** The middle of a far chunk no other check uses: records 1 and 3. */
    private static final int ENTRY_X = -200_000 + 8;
    private static final int ENTRY_Z = 24_000 + 8;
    /** The middle of another far chunk no other check uses: record 2, its body saved with the chunk. */
    private static final int SAVE_X = -200_000 + 8;
    private static final int SAVE_Z = 32_000 + 8;
    private static final ChunkPos ENTRY_CHUNK = new ChunkPos(ENTRY_X >> 4, ENTRY_Z >> 4);
    private static final ChunkPos SAVE_CHUNK = new ChunkPos(SAVE_X >> 4, SAVE_Z >> 4);
    /** Three chunks off, so that the record-2 chunk, let go, drops below full and stays loaded. */
    private static final ChunkPos HOLDER_CHUNK = new ChunkPos(SAVE_CHUNK.x() + 3, SAVE_CHUNK.z());
    /** The most ticks any one wait of the scene takes. */
    private static final int WAIT = 100;
    private final HeldBodies held;
    private final CheckAnswers answers = new CheckAnswers();
    private final List<ChunkPos> forced = new ArrayList<>();
    private MannequinBody added;
    private Mannequin strangerThatEntered;
    private MannequinBody saved;
    private Entity copyThatEntered;
    private int phase;
    private int mark;

    BodyEntryCheck(HeldBodies held) {
        this.held = held;
    }

    @Override
    public String id() {
        return "session_tagged_mannequin_does_not_enter_unless_the_maker_added_it";
    }

    @Override
    public String claim() {
        return "A mannequin with the companion's tag does not enter a level if its id is not held or it comes from a"
                + " save; a body the maker adds enters";
    }

    @Override
    public int timeoutTicks() {
        return 5 * WAIT;
    }

    @Override
    public void start(Arena arena) {
    }

    /** Every way out lets the scene go: a throw takes out what the check made and lets its chunks go first. */
    @Override
    public Outcome tick(Arena arena, int tick) {
        try {
            return step(arena.level, tick);
        } catch (RuntimeException | Error thrown) {
            letGoAfter(thrown, arena.level);
            throw thrown;
        }
    }

    private Outcome step(ServerLevel level, int tick) {
        int waited = tick - mark;
        switch (phase) {
            case 0 -> {
                return forceTheChunks(level, tick);
            }
            case 1 -> {
                boolean entry = level.areEntitiesActuallyLoadedAndTicking(ENTRY_CHUNK);
                boolean save = level.areEntitiesActuallyLoadedAndTicking(SAVE_CHUNK);
                if (!(entry && save)) {
                    return waitOr(level, waited, fmt("entities loaded and ticking: in the entry chunk %s, in the"
                            + " save chunk %s", yesNo(entry), yesNo(save)));
                }
                makerAdds(level);
                strangerAdded(level);
                return makeTheBodyToSave(level, tick);
            }
            case 2 -> {
                boolean found = level.getEntity(savedId()) == saved.mannequin();
                if (!found) {
                    return waitOr(level, waited, "the body to save found by its level: no");
                }
                answers.note(fmt("the body to save found by its level %d ticks after it was made", waited));
                letGo(level, SAVE_CHUNK);
                return next(tick, 3);
            }
            case 3 -> {
                return goneWithItsChunk(level, tick, waited);
            }
            case 4 -> {
                // Trusted, not too early: with the rule's from-a-save half removed, the copy was in the level here.
                if (!level.areEntitiesActuallyLoadedAndTicking(SAVE_CHUNK)) {
                    return waitOr(level, waited, "the save chunk held full again, its entities read back: no");
                }
                answers.note(fmt("the save chunk's entities read back %d ticks after it was held full again", waited));
                savedCopyRefused(level);
                return finish(level);
            }
            default -> throw new IllegalStateException("phase " + phase);
        }
    }

    private Outcome forceTheChunks(ServerLevel level, int tick) {
        for (ChunkPos chunk : List.of(ENTRY_CHUNK, SAVE_CHUNK, HOLDER_CHUNK)) {
            if (FullChunks.isFull(level, chunk.x(), chunk.z())) {
                answers.cannotStage(fmt("the chunk %d %d is full before the scene forces it", chunk.x(), chunk.z()));
                return finish(level);
            }
        }
        for (ChunkPos chunk : List.of(ENTRY_CHUNK, SAVE_CHUNK, HOLDER_CHUNK)) {
            force(level, chunk);
        }
        return next(tick, 1);
    }

    /** Record 3: a body the maker adds, its refusal caught and written as a value. */
    private void makerAdds(ServerLevel level) {
        String threw = "no";
        boolean inTheLevel = false;
        try {
            added = new MannequinMaker(level.getServer(), NAME, SKIN, held)
                    .make(standingAt(level, ENTRY_X, ENTRY_Z)).orElseThrow();
            inTheLevel = level.getEntity(added.mannequin().getUUID()) == added.mannequin();
        } catch (RuntimeException refused) {
            threw = "yes, " + refused;
        }
        answers.record(fmt("(3) a body the maker adds: threw %s, in the level %s (no, yes)", threw, yesNo(inTheLevel)),
                threw.equals("no") && inTheLevel);
    }

    /** Record 1: a mannequin with the companion's tag that the check creates and adds itself, its id not held. */
    private void strangerAdded(ServerLevel level) {
        Mannequin stranger = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
        if (stranger == null) {
            answers.cannotStage("the game made no mannequin for record 1");
            return;
        }
        int x = ENTRY_X + 3;
        stranger.snapTo(x + 0.5, feet(level, x, ENTRY_Z), ENTRY_Z + 0.5, 0.0F, 0.0F);
        stranger.addTag(TAG);
        if (held.holds(stranger.getUUID())) {
            answers.cannotStage("record 1's mannequin has a held id");
            return;
        }
        boolean enters = level.addFreshEntity(stranger);
        if (enters) {
            strangerThatEntered = stranger;
        }
        boolean found = level.getEntity(stranger.getUUID()) != null;
        answers.record(fmt("(1) a mannequin with the companion's tag added by the check, its id not held: the add"
                + " answered %s, found by its level %s (false, no)", enters, yesNo(found)), !enters && !found);
    }

    /** Record 2's body, made by the maker directly; nothing ticks a presence for it. */
    private Outcome makeTheBodyToSave(ServerLevel level, int tick) {
        try {
            saved = new MannequinMaker(level.getServer(), NAME, SKIN, held)
                    .make(standingAt(level, SAVE_X, SAVE_Z)).orElseThrow();
        } catch (RuntimeException refused) {
            answers.cannotStage("the maker made no body for record 2: " + refused);
            return finish(level);
        }
        return next(tick, 2);
    }

    private Outcome goneWithItsChunk(ServerLevel level, int tick, int waited) {
        Mannequin body = saved.mannequin();
        boolean full = FullChunks.isFull(level, SAVE_CHUNK.x(), SAVE_CHUNK.z());
        boolean holds = held.holds(savedId());
        if (!body.isRemoved() || full) {
            return waitOr(level, waited, fmt("the body to save removed %s, its chunk full %s", yesNo(body.isRemoved()),
                    yesNo(full)));
        }
        if (body.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK || !holds) {
            answers.cannotStage(fmt("the body to save removed as %s, held %s, where UNLOADED_TO_CHUNK and held were"
                    + " to be staged", body.getRemovalReason(), yesNo(holds)));
            return finish(level);
        }
        answers.note(fmt("the body to save gone with its chunk %d ticks after it was let go, held yes", waited));
        force(level, SAVE_CHUNK);
        return next(tick, 4);
    }

    /** Record 2: no entity of the body's id in the level once its chunk's saved entities were read back. */
    private void savedCopyRefused(ServerLevel level) {
        Entity copy = level.getEntity(savedId());
        if (copy != null) {
            copyThatEntered = copy;
        }
        if (!held.holds(savedId())) {
            answers.cannotStage("record 2's id was no longer held when its chunk's entities were read back");
        }
        answers.record(fmt("(2) the saved copy of a body gone with its chunk, its id held: an entity of that id in the"
                + " level %s (no)", yesNo(copy != null)), copy == null);
    }

    private Outcome waitOr(ServerLevel level, int waited, String conditions) {
        if (waited < WAIT) {
            return null;
        }
        answers.cannotStage(fmt("phase %d after %d ticks: %s", phase, waited, conditions));
        return finish(level);
    }

    private Outcome next(int tick, int nextPhase) {
        mark = tick;
        phase = nextPhase;
        return null;
    }

    private UUID savedId() {
        return saved.mannequin().getUUID();
    }

    private static Standing standingAt(ServerLevel level, int x, int z) {
        return new Standing(new Position(OVERWORLD, x + 0.5, feet(level, x, z), z + 0.5), new Facing(0.0F, 0.0F));
    }

    private static double feet(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private static String yesNo(boolean answer) {
        return answer ? "yes" : "no";
    }

    private void force(ServerLevel level, ChunkPos chunk) {
        level.setChunkForced(chunk.x(), chunk.z(), true);
        forced.add(chunk);
    }

    private void letGo(ServerLevel level, ChunkPos chunk) {
        level.setChunkForced(chunk.x(), chunk.z(), false);
        forced.remove(chunk);
    }

    private Outcome finish(ServerLevel level) {
        letGo(level);
        return answers.outcome();
    }

    /**
     * Each body the maker made taken out, which drops its id; a mannequin or copy that entered discarded; then each
     * chunk still forced let go. Safe to run twice: a body taken out again changes nothing
     * (mannequin_taken_out_is_gone_and_not_held), and each chunk is let go once.
     */
    private void letGo(ServerLevel level) {
        if (added != null) {
            added.takeOutOfTheWorld();
        }
        if (saved != null) {
            saved.takeOutOfTheWorld();
        }
        if (strangerThatEntered != null) {
            strangerThatEntered.discard();
        }
        if (copyThatEntered != null) {
            copyThatEntered.discard();
        }
        for (ChunkPos chunk : List.copyOf(forced)) {
            letGo(level, chunk);
        }
    }

    /** As {@link #letGo}, after a throw; a second throw while letting go is added to the first, not put in its place. */
    private void letGoAfter(Throwable thrown, ServerLevel level) {
        try {
            letGo(level);
        } catch (RuntimeException | Error whileLettingGo) {
            thrown.addSuppressed(whileLettingGo);
        }
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        answers.cannotStage("timed out in phase " + phase);
        return finish(arena.level);
    }
}
