package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.StandingPlace;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where a companion appears when their owner joins again, through the mod's session: the place kept by the core's join
 * rule, as the Paper plugin keeps it. Each check is the relative of the Paper check named as it is after {@code demo_},
 * with that check's expected values, and makes its own session and owner ({@link SessionCheck}). On the mod the
 * companion does not walk, so where they stood is where they appeared, beside their owner: the owner joins, leaves and
 * joins again elsewhere, all in the check's first tick. One check takes more ticks: the area unloaded as the owner
 * left, which waits for a floor of its own 80 blocks off to load and tick, then for the body to go with that area once
 * it is let go, ticking the session meanwhile (up to 200 ticks for each). An owner on the arena's floor faces +X, so
 * the place beside them is the middle of the block 2 along +X.
 */
final class KeptPlaceChecks {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private KeptPlaceChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new WhereItStood(held), new FacesAsItDid(held), new MoreThan16Blocks(held),
                new AfterTheExpiry(held), new KeptGroundBeyond16Blocks(held), new UnloadedAsTheyLeft(held));
    }

    /** What the checks share: the id and claim, one owner's visit, the leave, the join again and the judging. */
    private abstract static class Rejoin extends SessionCheck {
        private final String name;
        private final String claim;
        final UUID id;
        /** Blocks the scene sets, put back on every way out. */
        final SetBlocks blocks = new SetBlocks();
        CompanionSession<Owner, SessionCompanion<MannequinBody>> session;
        /** Where the body stood, facing as it did, as their owner left. */
        Standing stood;

        Rejoin(HeldBodies held, String name, String claim) {
            super(held);
            this.name = name;
            this.claim = claim;
            this.id = idOf(name);
        }

        @Override
        public String id() {
            return name;
        }

        @Override
        public String claim() {
            return claim;
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        /** The owner joins at these offsets and leaves; false, with "cannot stage", if no body was made. */
        boolean visit(Arena arena, double dx, double dz) {
            session = session(arena.level.getServer());
            session.joined(id, ownerAt(arena, dx, dz));
            Optional<MannequinBody> body = bodyOf(session, id);
            if (body.isEmpty()) {
                answers.cannotStage("no body was made at the first join");
                return false;
            }
            beforeLeaving(body.get());
            stood = body.get().standing();
            session.left(id);
            return true;
        }

        /** What the scene does to the body in the tick its owner leaves, before the leave. */
        void beforeLeaving(MannequinBody body) {
        }

        /** The owner joins again; where the new body stands, or null with none. */
        Standing rejoin(CheckOwner owner) {
            session.joined(id, owner);
            return bodyOf(session, id).map(MannequinBody::standing).orElse(null);
        }

        Outcome done(ServerLevel level) {
            if (session != null) {
                session.stopping();
            }
            return finish(level);
        }

        @Override
        void letGo(ServerLevel level) {
            try {
                super.letGo(level);
            } finally {
                blocks.restore();
            }
        }

        /** Where they stood, from where their owner joined again, as Paper's scene has it. */
        enum Stood { WITHIN_16, MORE_THAN_16 }

        /** True if the scene is as staged; otherwise false, and "cannot stage" with the scene's text. */
        boolean sceneHolds(boolean holds, String scene) {
            if (!holds) {
                answers.cannotStage(scene);
            }
            return holds;
        }

        /** Paper's scene: a body made, and they stood as {@code where} says from where their owner joined again. */
        boolean sceneHolds(CheckOwner owner, Standing at, Stood where) {
            boolean within = where == Stood.WITHIN_16;
            double stoodFromOwner = across(stood.at(), owner.position());
            boolean staged = (within ? stoodFromOwner <= 16.0 : stoodFromOwner > 16.0) && at != null;
            return sceneHolds(staged, fmt("the scene: they stood %.1f blocks from where their owner joined again, not"
                    + " %s; a body: %s", stoodFromOwner, within ? "within 16" : "more than 16", yesNo(at != null)));
        }

        /** Paper's where-it-stood judging: they appear where they stood, not beside their owner. */
        Outcome whereTheyStood(Arena arena, CheckOwner owner, Standing at) {
            if (!sceneHolds(owner, at, Stood.WITHIN_16)) {
                return done(arena.level);
            }
            double fromWhereItStood = across(at.at(), stood.at());
            double fromBeside = across(at.at(), besideAnOwnerFacingPlusX(owner.position()));
            answers.record(fmt("they appeared %.2f blocks from where they stood (under 0.75)", fromWhereItStood),
                    fromWhereItStood < 0.75);
            answers.record(fmt("they appeared %.2f blocks from the place beside their owner (over 3.0)", fromBeside),
                    fromBeside > 3.0);
            return done(arena.level);
        }

        /** Paper's beside-them judging, after the scene ({@link #sceneHolds}): they appear beside their owner. */
        Outcome besideThem(Arena arena, CheckOwner owner, Standing at, Stood where) {
            if (!sceneHolds(owner, at, where)) {
                return done(arena.level);
            }
            double fromBeside = across(at.at(), besideAnOwnerFacingPlusX(owner.position()));
            double fromWhereItStood = across(at.at(), stood.at());
            answers.record(fmt("they appeared %.2f blocks from the place beside their owner and %.2f from where they"
                    + " stood (under 0.01 from the place beside)", fromBeside, fromWhereItStood), fromBeside < 0.01);
            return done(arena.level);
        }

        static double across(Position a, Position b) {
            return HorizontalDistance.between(a.x(), a.z(), b.x(), b.z());
        }

        /** The place beside an owner facing +X: the middle of the block 2 along +X from them. */
        static Position besideAnOwnerFacingPlusX(Position owner) {
            return new Position(owner.world(), Math.floor(owner.x() + 2.0) + 0.5, owner.y(),
                    Math.floor(owner.z()) + 0.5);
        }
    }

    /** They stood beside their owner, who joins again 12 blocks from there: they appear where they stood. */
    private static final class WhereItStood extends Rejoin {
        WhereItStood(HeldBodies held) {
            super(held, "session_join_where_it_stood", "Their owner having left and joined again within 16 blocks of"
                    + " where they stood, less than 30 minutes later, the companion appears where they stood, not"
                    + " beside them");
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (!visit(arena, 2, 0)) {
                return done(arena.level);
            }
            CheckOwner owner = ownerAt(arena, -8, 2);
            return whereTheyStood(arena, owner, rejoin(owner));
        }
    }

    /** As the one before, the body turned to yaw 37, pitch 20 as their owner leaves: they appear facing as they did. */
    private static final class FacesAsItDid extends Rejoin {
        private static final float YAW = 37.0F;
        private static final float PITCH = 20.0F;

        FacesAsItDid(HeldBodies held) {
            super(held, "session_join_where_it_stood_faces_as_it_did", "Their owner having left and joined again within"
                    + " 16 blocks of where they stood, less than 30 minutes later, the companion appears where they"
                    + " stood facing as they did, yaw and pitch");
        }

        @Override
        void beforeLeaving(MannequinBody body) {
            body.mannequin().setYRot(YAW);
            body.mannequin().setXRot(PITCH);
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (!visit(arena, 2, 0)) {
                return done(arena.level);
            }
            CheckOwner owner = ownerAt(arena, -4, 2);
            Standing at = rejoin(owner);
            if (!sceneHolds(owner, at, Stood.WITHIN_16)) {
                return done(arena.level);
            }
            double fromWhereItStood = across(at.at(), stood.at());
            float yawOff = Math.abs(at.facing().yaw() - stood.facing().yaw());
            float pitchOff = Math.abs(at.facing().pitch() - stood.facing().pitch());
            answers.record(fmt("they appeared %.2f blocks from where they stood (under 0.75)", fromWhereItStood),
                    fromWhereItStood < 0.75);
            answers.record(fmt("they appeared facing yaw %.3f, pitch %.3f, where they stood facing yaw %.3f, pitch %.3f"
                    + " (the same, within 0.01)", at.facing().yaw(), at.facing().pitch(), stood.facing().yaw(),
                    stood.facing().pitch()), yawOff < 0.01F && pitchOff < 0.01F);
            return done(arena.level);
        }
    }

    /** Their owner joins again 19 blocks from where they stood: they appear beside them. */
    private static final class MoreThan16Blocks extends Rejoin {
        MoreThan16Blocks(HeldBodies held) {
            super(held, "session_join_more_than_16_blocks_from_where_it_stood_appears_beside_them", "Their owner having"
                    + " left and joined again more than 16 blocks from where they stood, the companion appears beside"
                    + " them, not where they stood");
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (!visit(arena, -15, 0)) {
                return done(arena.level);
            }
            CheckOwner owner = ownerAt(arena, 6, 2);
            return besideThem(arena, owner, rejoin(owner), Stood.MORE_THAN_16);
        }
    }

    /** As the first, the session's clock moved on by exactly the default expiry, 30 minutes: they appear beside. */
    private static final class AfterTheExpiry extends Rejoin {
        AfterTheExpiry(HeldBodies held) {
            super(held, "session_join_after_the_kept_place_expired_appears_beside_them", "Their owner having left and"
                    + " joined again within 16 blocks of where they stood, exactly 30 minutes later by the session's"
                    + " clock, the companion appears beside them, not where they stood");
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (!visit(arena, 2, 0)) {
                return done(arena.level);
            }
            now = now.plus(Duration.ofMinutes(30));
            CheckOwner owner = ownerAt(arena, -8, 2);
            return besideThem(arena, owner, rejoin(owner), Stood.WITHIN_16);
        }
    }

    /**
     * Where they stood is 15.5 blocks from where their owner joins again, but after the leave a stone wall 4 blocks
     * along X to the owner's side, 7 along Z and 4 high fills every column round it, so its nearest standing place is
     * 16.5 from the owner: they appear beside the owner. The wall is made air again on every way out.
     */
    private static final class KeptGroundBeyond16Blocks extends Rejoin {
        KeptGroundBeyond16Blocks(HeldBodies held) {
            super(held, "session_join_kept_place_whose_ground_is_beyond_16_blocks_appears_beside_them", "The place"
                    + " they stood 15.5 blocks from where their owner joins again, but its nearest standing place 16.5"
                    + " off, the companion appears beside their owner, not there");
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (!visit(arena, 10, 0)) {
                return done(arena.level);
            }
            BlockPos foot = BlockPos.containing(stood.at().x(), stood.at().y(), stood.at().z());
            for (int dx = -3; dx <= 0; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = 0; dy <= 3; dy++) {
                        blocks.set(arena, foot.offset(dx, dy, dz), STONE);
                    }
                }
            }
            CheckOwner owner = new CheckOwner(new Position(stood.at().world(), stood.at().x() - 15.5, stood.at().y(),
                    stood.at().z()), lines);
            Position groundNearIt = StandingPlace.nearest(new LevelGround(arena.level.getServer()), stood)
                    .map(Standing::at).orElse(null);
            double stoodFromOwner = across(stood.at(), owner.position());
            double groundFromOwner = groundNearIt == null ? -1.0 : across(groundNearIt, owner.position());
            if (!sceneHolds(stoodFromOwner <= 16.0 && groundFromOwner > 16.0, fmt("the scene: they stood %.2f blocks"
                    + " from their owner and the nearest standing place to it is %.2f off", stoodFromOwner,
                    groundFromOwner))) {
                return done(arena.level);
            }
            return besideThem(arena, owner, rejoin(owner), Stood.WITHIN_16);
        }
    }

    /**
     * Their body goes with its area in the tick their owner leaves, before the session's tick has seen it go: a place
     * is kept for them all the same, and as their owner joins again 80 blocks off they appear beside them. That a
     * place is kept, more than 16 blocks from the owner, is read from the rejoin's joining line, the one place the
     * session tells it; where the kept place is, is not read here (the core's unit tests hold it). The owner joins on a
     * floor of the check's own 80 blocks off, held by a forced chunk, goes back to the arena and the chunk is let go;
     * each tick, before the session's tick, the check looks for the body gone, and the owner leaves in that tick. The
     * floor is put back on every way out.
     */
    private static final class UnloadedAsTheyLeft extends Rejoin {
        private static final int OFF = 80;
        private static final int WAIT = 200;
        private static final String FAR = LINE + "joining: more than a chunk away";
        private CheckOwner owner;
        private MannequinBody body;
        private ChunkPos floor;
        private int letGoAt;

        UnloadedAsTheyLeft(HeldBodies held) {
            super(held, "session_join_after_its_area_unloaded_as_its_owner_left", "Their area unloaded in the tick"
                    + " their owner left, a place is kept for them (read from the rejoin's joining line), and when"
                    + " their owner joins again where they left, more than 16 blocks off, they appear beside them");
        }

        @Override
        public int timeoutTicks() {
            return 2 * WAIT + 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            ServerLevel level = arena.level;
            BlockPos middle = arena.pos(0, 0, 0);
            if (floor == null) {
                floor = new ChunkPos(middle.getX() >> 4, (middle.getZ() + OFF) >> 4);
                level.setChunkForced(floor.x(), floor.z(), true);
                return null;
            }
            if (body == null) {
                if (!level.areEntitiesActuallyLoadedAndTicking(floor)) {
                    return tick > WAIT ? cannot(level, "the floor's chunk never loaded and ticking") : null;
                }
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos at = middle.offset(dx, 0, OFF + dz);
                        blocks.set(arena, at, STONE);
                        for (int dy = 1; dy <= 3; dy++) {
                            blocks.set(arena, at.above(dy), AIR);
                        }
                    }
                }
                session = session(level.getServer());
                owner = new CheckOwner(new Position(OVERWORLD, arena.x(0), FEET, arena.z(OFF)), lines);
                session.joined(id, owner);
                body = bodyOf(session, id).orElse(null);
                if (body == null) {
                    return cannot(level, "no body was made on the floor");
                }
                owner.moveTo(new Position(OVERWORLD, arena.x(0), FEET, arena.z(0)));
                level.setChunkForced(floor.x(), floor.z(), false);
                letGoAt = tick;
                return null;
            }
            if (body.isInTheWorld()) {
                session.tick();
                return tick - letGoAt > WAIT ? cannot(level, fmt("their body not gone with its area %d ticks after it"
                        + " was let go; the area full: %s", tick - letGoAt,
                        yesNo(FullChunks.isFull(level, floor.x(), floor.z())))) : null;
            }
            boolean fullWhenGone = FullChunks.isFull(level, floor.x(), floor.z());
            stood = body.standing();
            session.left(id);
            int before = lines.size();
            Standing at = rejoin(owner);
            String joining = lines.size() > before ? lines.get(before) : "none";
            if (!sceneHolds(!fullWhenGone,
                    "the scene: the area still full on the tick their body was first seen gone")) {
                return done(level);
            }
            answers.record(fmt("the rejoin's joining line: %s (%s)", joining, FAR), joining.equals(FAR));
            return besideThem(arena, owner, at, Stood.MORE_THAN_16);
        }

        private Outcome cannot(ServerLevel level, String why) {
            answers.cannotStage(why);
            return done(level);
        }

        /** The floor's chunk held while its blocks are put back, and let go after. */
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
                level.setChunkForced(floor.x(), floor.z(), false);
            }
        }
    }

    /** Blocks a check sets, each with what was there first, put back in the reverse order. */
    static final class SetBlocks {
        private final List<BlockPos> where = new ArrayList<>();
        private final List<BlockState> before = new ArrayList<>();
        private Arena arena;

        void set(Arena on, BlockPos pos, BlockState state) {
            // Read the old state first, so a failed read leaves both lists the same length.
            BlockState old = on.level.getBlockState(pos);
            arena = on;
            where.add(pos);
            before.add(old);
            on.blockWithoutUpdates(pos, state);
        }

        void restore() {
            // Put back as many blocks as possible. If one put-back fails, keep going and rethrow the first failure after the loop.
            RuntimeException first = null;
            for (int i = Math.min(where.size(), before.size()) - 1; i >= 0; i--) {
                try {
                    arena.blockWithoutUpdates(where.get(i), before.get(i));
                } catch (RuntimeException e) {
                    if (first == null) {
                        first = e;
                    }
                }
            }
            where.clear();
            before.clear();
            if (first != null) {
                throw first;
            }
        }
    }
}
