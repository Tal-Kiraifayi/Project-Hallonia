package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Standing;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * HAL-DEF-34: a body whose entry another mod cancels. The same id, scene and expected values as the Paper check of that
 * name, with the mod's own event and chunk calls.
 *
 * <p>In a far chunk of its own, forced, a {@link BodyPresence} on the mod's own
 * {@link MannequinMaker} and {@link LevelGround} arrives on scene tick 0, with do-nothing body changes and death return
 * and a check-only owner standing in that chunk. A listener of the check's own cancels the entry of each companion's
 * body in that chunk, as a protection mod may, through scene tick 199, and lets every one through after that. The
 * presence's {@code tick()} runs once on each scene tick from 1 to 450.
 *
 * <p>Judged, each expected value written here: a body asked for on scene ticks 0, 20, 60 and 140, each refused, and on
 * 300, where it stands; two lines in the log, the refusal and "body spawned", so none of a spawn or an unload that was
 * not; the owner told once; the same line given for a typed word while refused, and none after; no refused body's id
 * held; one companion mannequin in the chunk at the end, here. On every way out, a throw and a timeout included, the
 * listener is taken off, the body taken out and the chunk let go.
 *
 * @platform.neoforge chunk-full-by-scene: the scene's far chunk is held by ServerLevel#setChunkForced(x, z, true),
 *     which loads it to full before it returns, as in BodyMadeAsItsChunkBecomesFullCheck.
 */
final class PresenceWaitsWhileRefusedCheck implements Check {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NAME = "Ranger";
    private static final String REFUSED = "HALLONIA|error|body-refused|";
    private static final String SPAWNED = "body spawned";
    /** The listener cancels on scene ticks 0 to 199. */
    private static final int REFUSING_TICKS = 200;
    /** The scene's last tick, where it is judged: a body that stands from tick 300 has stayed 100 ticks by then. */
    private static final int TICKS = 450;
    private static final List<Integer> ASKED_ON = List.of(0, 20, 60, 140, 300);
    /** The middle of a far chunk no other check uses. */
    private static final int X = -200_000 + 8;
    private static final int Z = 64_000 + 8;
    private static final int CHUNK_X = X >> 4;
    private static final int CHUNK_Z = Z >> 4;
    private final HeldBodies held;
    private final CheckAnswers answers = new CheckAnswers();
    /** One object, as the bus takes a listener off by it. */
    private final Consumer<EntityJoinLevelEvent> refusing = this::onEntityJoinLevel;
    /** The scene ticks on which the presence asked its maker for a body. */
    private final List<Integer> askedOn = new ArrayList<>();
    private final List<MannequinBody> made = new ArrayList<>();
    private final List<UUID> refused = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private BodyPresence<MannequinBody> presence;
    private Optional<String> lineWhileRefused = Optional.empty();
    private int sceneTick;
    private boolean forced;

    PresenceWaitsWhileRefusedCheck(HeldBodies held) {
        this.held = held;
    }

    @Override
    public String id() {
        return "presence_waits_while_a_body_is_refused";
    }

    @Override
    public String claim() {
        return "A body whose entry another mod cancels is logged and told as refused, once, never as spawned or"
                + " unloaded; it is tried after waits doubling from 20 ticks, and stands once the mod lets it";
    }

    @Override
    public int timeoutTicks() {
        return TICKS + 40;
    }

    @Override
    public void start(Arena arena) {
    }

    /** As a protection mod may, but for the companion's bodies in this scene's chunk only. */
    private void onEntityJoinLevel(EntityJoinLevelEvent event) {
        BlockPos at = event.getEntity().blockPosition();
        if (sceneTick < REFUSING_TICKS && Companions.isCompanion(event.getEntity())
                && at.getX() >> 4 == CHUNK_X && at.getZ() >> 4 == CHUNK_Z) {
            refused.add(event.getEntity().getUUID());
            event.setCanceled(true);
        }
    }

    /** Every way out lets the scene go: a throw lets it go before it is passed on. */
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
        sceneTick = tick - 1;
        if (sceneTick == 0) {
            return arrive(level);
        }
        presence.tick();
        if (sceneTick == REFUSING_TICKS - 1) {
            lineWhileRefused = presence.refusedLine();
        }
        if (sceneTick < TICKS) {
            return null;
        }
        judge(level);
        return finish(level);
    }

    private Outcome arrive(ServerLevel level) {
        if (FullChunks.isFull(level, CHUNK_X, CHUNK_Z)) {
            answers.cannotStage("the far chunk is full before the scene forces it");
            return finish(level);
        }
        level.setChunkForced(CHUNK_X, CHUNK_Z, true);
        forced = true;
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, EntityJoinLevelEvent.class, refusing);
        double feet = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X, Z);
        StandInOwner owner = new StandInOwner(new Position(OVERWORLD, X + 0.5, feet, Z + 0.5), told);
        MannequinMaker maker = new MannequinMaker(level.getServer(), NAME, "sunny", held);
        presence = new BodyPresence<>(NAME, owner, new LevelGround(level.getServer()), standing -> {
            askedOn.add(sceneTick);
            Optional<MannequinBody> body = maker.make(standing);
            body.ifPresent(made::add);
            return body;
        }, said::add, new DoNothingChanges(), self -> new DoNothingDeathReturn());
        presence.arrive(arrival -> arrival.aimOnJoining(JoinRule.Aim.NO_KEPT_PLACE.tries(), Optional.empty()));
        if (askedOn.isEmpty()) {
            answers.cannotStage("no body was asked for on arrival");
            return finish(level);
        }
        return null;
    }

    private void judge(ServerLevel level) {
        String ownersLine = JoinLines.bodyRefused(NAME);
        answers.record(fmt("a body asked for on ticks %s (%s)", askedOn, ASKED_ON), askedOn.equals(ASKED_ON));
        answers.record(fmt("entries cancelled: %d (4)", refused.size()), refused.size() == 4);
        answers.record(fmt("lines said: %s (\"%s...\", then \"%s\", no other)", said, REFUSED, SPAWNED),
                said.size() == 2 && said.getFirst().startsWith(REFUSED) && said.getLast().equals(SPAWNED));
        answers.record(fmt("told: %s (\"%s\", once)", told, ownersLine), told.equals(List.of(ownersLine)));
        answers.record(fmt("the line for a typed word while refused: %s (that one)", lineWhileRefused.orElse("none")),
                lineWhileRefused.equals(Optional.of(ownersLine)));
        answers.record(fmt("and at t%d: %s (none)", TICKS, presence.refusedLine().orElse("none")),
                presence.refusedLine().isEmpty());
        long stillHeld = refused.stream().filter(held::holds).count();
        answers.record(fmt("refused bodies whose id is held: %d (0)", stillHeld), stillHeld == 0);
        MannequinBody body = presence.body().orElse(null);
        boolean stands = body != null && body.isInTheWorld() && presence.presence() == Presence.HERE;
        answers.record(fmt("the body in the world and here at t%d: %s (yes)", TICKS, stands ? "yes" : "no"), stands);
        int tagged = taggedInTheChunk(level);
        answers.record(fmt("mannequins with the companion's tag in the chunk then: %d (1)", tagged), tagged == 1);
    }

    private static int taggedInTheChunk(ServerLevel level) {
        AABB chunk = new AABB(CHUNK_X * 16, level.getMinY(), CHUNK_Z * 16, CHUNK_X * 16 + 16, level.getMaxY() + 1,
                CHUNK_Z * 16 + 16);
        return level.getEntitiesOfClass(Mannequin.class, chunk, Companions::isCompanion).size();
    }

    private Outcome finish(ServerLevel level) {
        letGo(level);
        return answers.outcome();
    }

    /** The listener off first, then each body made taken out, then the chunk let go. Safe to run twice. */
    private void letGo(ServerLevel level) {
        NeoForge.EVENT_BUS.unregister(refusing);
        made.forEach(MannequinBody::takeOutOfTheWorld);
        if (forced) {
            forced = false;
            level.setChunkForced(CHUNK_X, CHUNK_Z, false);
        }
    }

    /** As {@link #letGo}, after a throw; a throw while letting go is added to the first, not put in its place. */
    private void letGoAfter(Throwable thrown, ServerLevel level) {
        try {
            letGo(level);
        } catch (RuntimeException | Error whileLettingGo) {
            thrown.addSuppressed(whileLettingGo);
        }
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        answers.cannotStage("timed out");
        return finish(arena.level);
    }

    /** The owner as the join reads them: where they stand, facing yaw 0, not sneaking; their chat lines collected. */
    private record StandInOwner(Position position, List<String> lines) implements Owner {
        @Override
        public Facing facing() {
            return new Facing(0.0F, 0.0F);
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public void tell(String line) {
            lines.add(line);
        }
    }

    private static final class DoNothingChanges implements BodyPresence.BodyChanges<MannequinBody> {
        @Override
        public void bodyMade(MannequinBody body) {
        }

        @Override
        public void remaking(MannequinBody body) {
        }

        @Override
        public void leavingWithItsArea(Standing stood, MannequinBody body) {
        }

        @Override
        public void lettingGo(MannequinBody body) {
        }
    }

    private static final class DoNothingDeathReturn implements BodyPresence.DeathReturn {
        @Override
        public void tick() {
        }

        @Override
        public boolean isUnderway() {
            return false;
        }

        @Override
        public String comeLine() {
            return "";
        }
    }
}
