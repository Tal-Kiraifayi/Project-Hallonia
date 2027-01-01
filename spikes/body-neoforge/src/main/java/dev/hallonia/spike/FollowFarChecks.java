package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * An owner out of a companion's reach, in the mod's session: it is never put beside them, it stands and says so once.
 * The names, the scenes and the bounds are the Paper plugin's (its {@code FollowFarChecks}), written out here. The
 * owner is a place the check moves in one step, as a player who ran, rode or was teleported there would be.
 */
final class FollowFarChecks {
    private FollowFarChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new CannotKeepUp(held), new UnloadedAsTheirOwnerWent(held));
    }

    /** The line an owner is told, with the block it waits in, written out here. */
    private static String cannotKeepUpAt(Vec3 place) {
        BlockPos block = BlockPos.containing(place);
        return fmt("Ranger cannot keep up with you. They wait at %d %d %d.", block.getX(), block.getY(), block.getZ());
    }

    /**
     * Its owner goes out of every reach: 200 blocks along the arena's line, then on 10 blocks more, then into another
     * world. It stands where it was and its owner is told once where it waits. Its owner comes back within 8 blocks: it
     * walks to them. Out of reach again after that, it says so again.
     */
    private static final class CannotKeepUp extends FollowChecks.Following {
        private static final int ON_AGAIN_AT = 60;
        private static final int OTHER_WORLD_AT = 100;
        private static final int BACK_AT = 140;
        private static final int GONE_AGAIN_AFTER = 20;
        private static final int VERDICT_AFTER = 20;
        /** Less than this it may shift on the spot; more is a walk after an owner it cannot reach. */
        private static final double STANDS = 0.3;
        private static final String LOGGED = LINE + "cannot keep up";
        private Vec3 stood;
        private String firstLine;
        private String secondLine;
        private double moved;
        private List<String> toldBeforeBack = List.of();
        private int goneAgainAt = -1;

        CannotKeepUp(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_cannot_keep_up";
        }

        @Override
        public String claim() {
            return "Its owner 200 blocks off and then in another world, the companion stands where it is and its owner"
                    + " is told once that it cannot keep up and where it waits; back within reach, it walks to them;"
                    + " out of reach again, it says so again";
        }

        @Override
        public int timeoutTicks() {
            return BACK_AT + 300;
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                moveOwner(arena, 200, 0, 0);
            } else if (tick == ON_AGAIN_AT) {
                moveOwner(arena, 210, 0, 0);
            } else if (tick == OTHER_WORLD_AT) {
                moveOwner(new Position("minecraft:the_nether", 0.5, 100.0, 0.5));
            } else if (tick == BACK_AT) {
                moveOwner(arena, 3, 0, 0);
            } else if (arrivedAt >= 0 && goneAgainAt < 0 && tick >= arrivedAt + GONE_AGAIN_AFTER) {
                goneAgainAt = tick;
                moveOwner(arena, -300, 0, 0);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                stood = body().position();
                firstLine = cannotKeepUpAt(stood);
            }
            if (stood != null && tick < BACK_AT) {
                moved = Math.max(moved, across(stood, body().position()));
                toldBeforeBack = toldSinceTheWelcome();
            }
            if (moved >= STANDS) {
                recordOutOfReach(); // judged at once: it would walk off the arena's end and fall
                return finish(arena.level);
            }
            noteArrival(tick, BACK_AT);
            if (tick == goneAgainAt) {
                secondLine = cannotKeepUpAt(body().position());
            }
            if (goneAgainAt < 0 || tick < goneAgainAt + VERDICT_AFTER) {
                return null;
            }
            recordOutOfReach();
            List<String> expected = List.of(firstLine, secondLine);
            long logged = lines.stream().filter(line -> line.startsWith(LOGGED)).count();
            answers.record(fmt("back within reach: came in %d ticks; out of reach again: told in all %s (%s), logged"
                    + " %d times (2)", arrivedAt - BACK_AT, toldSinceTheWelcome(), expected, logged),
                    toldSinceTheWelcome().equals(expected) && logged == 2);
            answers.note(fmt("the server's simulation distance: %d chunks",
                    made.getFirst().simulationDistanceInChunks()));
            return finish(arena.level);
        }

        private void recordOutOfReach() {
            answers.record(fmt("out of reach: moved %.2f blocks (under %.1f); told %s ([%s])", moved, STANDS,
                    toldBeforeBack, firstLine), moved < STANDS && toldBeforeBack.equals(List.of(firstLine)));
        }
    }

    /**
     * Their owner gone 200 blocks off in the very tick their body goes with its area, before their steering has had a
     * tick to see them gone. The owner joins on a floor of the check's own 80 blocks from the arena, its chunk held by
     * a forced chunk, which is then let go with the owner still beside them. Each tick, before the session's, the check
     * looks for the body gone; on that tick it reads that the area is not full and moves the owner. The session's tick
     * that follows is the first to find the body gone, and tells the owner that they cannot keep up and where they
     * wait. 40 ticks after, the area is held again, and their next body says nothing more: one line in all up to the
     * verdict, 220 ticks after the unload, so never that they are too far away either (told after 200 ticks away).
     */
    private static final class UnloadedAsTheirOwnerWent extends SessionCheck {
        private static final BlockState STONE = Blocks.STONE.defaultBlockState();
        private static final BlockState AIR = Blocks.AIR.defaultBlockState();
        private static final int OFF = 80;
        /** The longest wait for the area to load and for the body to go. */
        private static final int WAIT = 200;
        private static final int HELD_AGAIN_AFTER = 40;
        private static final int VERDICT_AFTER = 220;
        private final UUID id = idOf("unloaded as their owner went");
        private final KeptPlaceChecks.SetBlocks blocks = new KeptPlaceChecks.SetBlocks();
        private CompanionSession<Owner, SessionCompanion<MannequinBody>> session;
        private CheckOwner owner;
        private MannequinBody body;
        private ChunkPos floor;
        private int letGoAt = -1;
        private int goneAt = -1;
        private int backAt = -1;
        private boolean fullWhenGone;
        private List<String> toldOnThatTick = List.of();
        private String expected;

        UnloadedAsTheirOwnerWent(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_unloaded_as_its_owner_went_says_it_cannot_keep_up";
        }

        @Override
        public String claim() {
            return "Their body gone with their area unloaded in the tick their owner went 200 blocks off, the"
                    + " companion's owner is told once, on that tick, that they cannot keep up and where they wait, and"
                    + " nothing more, their next body included";
        }

        @Override
        public int timeoutTicks() {
            return 2 * WAIT + VERDICT_AFTER + 30;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            ServerLevel level = arena.level;
            if (floor == null) {
                BlockPos middle = arena.pos(0, 0, OFF);
                floor = new ChunkPos(middle.getX() >> 4, middle.getZ() >> 4);
                level.setChunkForced(floor.x(), floor.z(), true);
                return null;
            }
            if (body == null) {
                return level.areEntitiesActuallyLoadedAndTicking(floor) ? join(arena)
                        : orCannot(level, tick, "the floor's chunk loaded and ticking: no");
            }
            if (goneAt < 0 && !body.isInTheWorld()) {
                goneAt = tick;
                theirOwnerGoes(arena);
                return null;
            }
            session.tick();
            if (letGoAt < 0) {
                return letGoOnceFound(level, tick);
            }
            if (goneAt < 0) {
                return orCannot(level, tick - letGoAt, "their body gone with its area: no");
            }
            if (tick == goneAt + HELD_AGAIN_AFTER) {
                level.setChunkForced(floor.x(), floor.z(), true);
            }
            backAt = backAt < 0 && made.size() > 1 ? tick : backAt;
            return tick < goneAt + VERDICT_AFTER ? null : judge(level);
        }

        private Outcome join(Arena arena) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    blocks.set(arena, arena.pos(dx, 0, OFF + dz), STONE);
                    for (int dy = 1; dy <= 3; dy++) {
                        blocks.set(arena, arena.pos(dx, dy, OFF + dz), AIR);
                    }
                }
            }
            session = session(arena.level.getServer());
            owner = ownerAt(arena, 0, OFF);
            session.joined(id, owner);
            body = bodyOf(session, id).orElse(null);
            if (body == null) {
                answers.cannotStage("no body was made on the floor");
                return finish(arena.level);
            }
            return null;
        }

        private Outcome letGoOnceFound(ServerLevel level, int tick) {
            if (level.getEntity(body.mannequin().getUUID()) != body.mannequin()) {
                return orCannot(level, tick, "the body found by its level: no");
            }
            level.setChunkForced(floor.x(), floor.z(), false);
            letGoAt = tick;
            return null;
        }

        /** The tick the body is first seen gone: the owner goes, then the session's tick finds it gone. */
        private void theirOwnerGoes(Arena arena) {
            fullWhenGone = FullChunks.isFull(arena.level, floor.x(), floor.z());
            expected = cannotKeepUpAt(body.mannequin().position());
            owner.moveTo(new Position(OVERWORLD, arena.x(200), FEET, arena.z(OFF)));
            int before = owner.told().size();
            session.tick();
            toldOnThatTick = owner.told().subList(before, owner.told().size());
        }

        private Outcome judge(ServerLevel level) {
            if (letGoAt < 0 || fullWhenGone) {
                answers.cannotStage(fmt("the area let go: %s, still full as the body was first seen gone: %s",
                        yesNo(letGoAt >= 0), yesNo(fullWhenGone)));
            }
            answers.record(fmt("told on the tick their body went: %s ([%s])", toldOnThatTick, expected),
                    toldOnThatTick.equals(List.of(expected)));
            answers.record(fmt("the area held again %d ticks after: %d bodies made in all (2), the next one %d ticks"
                    + " after the unload", HELD_AGAIN_AFTER, made.size(), backAt < 0 ? -1 : backAt - goneAt),
                    made.size() == 2 && backAt > goneAt + HELD_AGAIN_AFTER);
            List<String> inAll = List.of(WELCOME, expected);
            answers.record(fmt("told in all, %d ticks after the unload: %s (%s)", VERDICT_AFTER, owner.told(), inAll),
                    owner.told().equals(inAll));
            return finish(level);
        }

        private Outcome orCannot(ServerLevel level, int waited, String condition) {
            if (waited < WAIT) {
                return null;
            }
            answers.cannotStage(fmt("after %d ticks, %s", waited, condition));
            return finish(level);
        }

        /** The floor's chunk is held while the bodies go and its blocks are put back, and let go after. */
        @Override
        void letGo(ServerLevel level) {
            if (floor == null) {
                super.letGo(level);
                return;
            }
            level.setChunkForced(floor.x(), floor.z(), true);
            try {
                super.letGo(level);
            } finally {
                try {
                    blocks.restore();
                } finally {
                    level.setChunkForced(floor.x(), floor.z(), false);
                }
            }
        }
    }
}
