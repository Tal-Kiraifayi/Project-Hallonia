package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.BodyReset;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Pose;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Standing;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.AABB;

/**
 * A companion whose tick keeps failing gets a new body where it stands, then a new companion, once each for one
 * trouble. The owner's one ask
 * that reaches only the pose, whether they sneak, throws on request; the presence asks nothing of the kind. The body is
 * hurt to 12 first. Everything is judged at a count of throws of that ask, never at a server tick: the check ticks the
 * session once in each of its own ticks, so each tick adds at most one throw. At the 99th throw the body is the one
 * from before. At the 100th it is another entity, at the same place and facing as the old one stood at the 99th, at
 * 12 health, in the iron kit, tagged, the only companion body in the arena, the old one out of the world and its id
 * not held, the new id held, and the owner told the reset line once. At the 199th the body is the same. At the 200th
 * it is a third body of another companion object, at the place, facing and health of the second as read at the 199th,
 * in the iron kit, tagged, the only companion body in the arena, the second out of the world and its id not held; the
 * owner is told the replacement line once and the reset line still once, and the log says each once. At the 300th the
 * companion and its body are the same, and the still-throwing line is logged once. Then the throwing stops, the owner
 * sneaks, and one tick poses the new companion's body sneaking. Its time limit is more than twice the 301 ticks
 * needed.
 */
final class BodyResetCheck extends SessionCheck {
    private static final int TRIES = 100;
    private static final double HURT_TO = 12.0;
    private static final double SAME_PLACE = 0.001;
    private static final String RESET_LOGGED = LINE + BodyReset.RESET_LINE;
    private static final String NOT_RESET_LOGGED = LINE + BodyReset.NOT_RESET_LINE;
    private static final String STILL_LOGGED = LINE + BodyReset.STILL_THROWING_LINE;
    private static final String REPLACED_LOGGED = LINE + CompanionSession.REPLACED_LINE;
    private static final String NOT_REPLACED_LOGGED = LINE + CompanionSession.NOT_REPLACED_LINE;
    private final UUID id = idOf("body reset");
    private CompanionSession<Owner, SessionCompanion<MannequinBody>> session;
    private CheckOwner owner;
    private MannequinBody first;
    private MannequinBody second;
    private MannequinBody third;
    private SessionCompanion<MannequinBody> secondCompanion;
    private Standing stood;
    private Standing secondStood;
    private AABB room;
    private int phase;

    BodyResetCheck(HeldBodies held) {
        super(held);
    }

    @Override
    public String id() {
        return "session_companion_that_keeps_failing_gets_a_new_body";
    }

    @Override
    public String claim() {
        return "A companion whose tick throws 100 times in a row outside its errand and meal gets a new body where it"
                + " stands, with its health and the iron kit, and its owner is told once; 100 throws more give a new"
                + " companion that takes its place, with its health and the iron kit, and its owner is told once;"
                + " 100 throws more only log; when the throwing stops its pose follows its owner";
    }

    @Override
    public int timeoutTicks() {
        return 8 * TRIES;
    }

    @Override
    Outcome step(Arena arena, int tick) {
        ServerLevel level = arena.level;
        if (tick == 1) {
            session = session(level.getServer());
            owner = ownerAt(arena, -6, 0);
            session.joined(id, owner);
            first = bodyOf(session, id).orElse(null);
            if (first == null) {
                answers.cannotStage("no body was made");
                return finish(level);
            }
            stood = null;
            first.setHealth(HURT_TO);
            if (first.health() != HURT_TO) {
                answers.cannotStage(fmt("the body hurt to %.1f reads %.1f", HURT_TO, first.health()));
                return finish(level);
            }
            owner.sneak(true);
            owner.throwWhenAskedIfSneaking();
            return null;
        }
        session.tick();
        int threw = owner.sneakingThrows();
        if (phase == 0 && threw == TRIES - 1) {
            phase = 1;
            stood = first.standing();
            answers.record(fmt("after %d throws: the body is the one from before, in the world and held, its health"
                    + " %.1f (yes, %.1f), the owner told the reset line %d times (0)", threw,
                    first.health(), HURT_TO, resetTold()), isSameAndThere(bodyOf(session, id).orElse(null), first)
                    && first.health() == HURT_TO && resetTold() == 0);
        } else if (phase == 1 && threw == TRIES) {
            phase = 2;
            second = bodyOf(session, id).orElse(null);
            judgeTheNewBody(level);
        } else if (phase == 2 && threw == 2 * TRIES - 1) {
            phase = 3;
            secondStood = second == null ? null : second.standing();
            secondCompanion = session.companionOf(id).orElse(null);
            answers.record(fmt("after %d throws: the body is the one from the first reset, in the world and held, its"
                    + " health %.1f (yes, %.1f), the owner told the replacement line %d times (0)", threw,
                    second == null ? 0.0 : second.health(), HURT_TO, replacedTold()),
                    second != null && isSameAndThere(bodyOf(session, id).orElse(null), second)
                    && second.health() == HURT_TO && replacedTold() == 0);
        } else if (phase == 3 && threw == 2 * TRIES) {
            phase = 4;
            third = bodyOf(session, id).orElse(null);
            judgeTheReplacement(level);
        } else if (phase == 4 && threw == 3 * TRIES) {
            phase = 5;
            judgeTheEnd(level);
            owner.stopThrowing();
            session.tick();
            Pose posed = bodyOf(session, id).map(MannequinBody::pose).orElse(null);
            answers.record(fmt("the throwing over and the owner sneaking, the pose after one tick: %s (SNEAKING)",
                    posed), posed == Pose.SNEAKING);
            session.stopping();
            return finish(level);
        }
        return null;
    }

    private void judgeTheNewBody(ServerLevel level) {
        boolean another = second != null && second != first;
        answers.record(fmt("after %d throws: another body than the one before: %s (yes)", TRIES, yesNo(another)),
                another);
        if (!another) {
            return;
        }
        Standing now = second.standing();
        answers.record(fmt("the new body stands at %s facing %s, the old one stood at %s facing %s (the same)",
                now.at(), now.facing(), stood.at(), stood.facing()), isSamePlace(now, stood));
        answers.record(fmt("the new body's health: %.1f (%.1f)", second.health(), HURT_TO),
                second.health() == HURT_TO);
        String read = IronKitCheck.kitRead(second);
        answers.record(fmt("the new body wears: %s (%s)", read, IronKitCheck.kitExpected()),
                read.equals(IronKitCheck.kitExpected()));
        answers.record(fmt("the new body is tagged as a companion: %s (yes)",
                yesNo(Companions.isCompanion(second.mannequin()))), Companions.isCompanion(second.mannequin()));
        answers.record(fmt("companion bodies in the arena: %d (1)", companionsIn(level)), companionsIn(level) == 1);
        answers.record(fmt("the old body in the world: %s, its id held: %s; the new one's id held: %s (no, no, yes)",
                yesNo(first.isInTheWorld()), yesNo(isHeld(first)), yesNo(isHeld(second))),
                !first.isInTheWorld() && !isHeld(first) && isHeld(second));
        answers.record(fmt("the owner told the reset line %d times, the log says it %d times, \"did not work\" %d times"
                + " (1, 1, 0)", resetTold(), count(RESET_LOGGED), count(NOT_RESET_LOGGED)),
                resetTold() == 1 && count(RESET_LOGGED) == 1 && count(NOT_RESET_LOGGED) == 0);
    }

    private void judgeTheReplacement(ServerLevel level) {
        boolean another = third != null && third != second && third != first && secondStood != null;
        SessionCompanion<MannequinBody> now = session.companionOf(id).orElse(null);
        answers.record(fmt("after %d throws: another companion object: %s, another body than the two before: %s"
                + " (yes, yes)", 2 * TRIES, yesNo(now != null && now != secondCompanion), yesNo(another)),
                now != null && now != secondCompanion && another);
        if (!another) {
            return;
        }
        Standing at = third.standing();
        answers.record(fmt("the third body stands at %s facing %s, the second one stood at %s facing %s (the same)",
                at.at(), at.facing(), secondStood.at(), secondStood.facing()), isSamePlace(at, secondStood));
        answers.record(fmt("the third body's health: %.1f (%.1f)", third.health(), HURT_TO),
                third.health() == HURT_TO);
        String read = IronKitCheck.kitRead(third);
        answers.record(fmt("the third body wears: %s (%s)", read, IronKitCheck.kitExpected()),
                read.equals(IronKitCheck.kitExpected()));
        answers.record(fmt("the third body is tagged as a companion: %s (yes)",
                yesNo(Companions.isCompanion(third.mannequin()))), Companions.isCompanion(third.mannequin()));
        answers.record(fmt("companion bodies in the arena: %d (1)", companionsIn(level)), companionsIn(level) == 1);
        answers.record(fmt("the second body in the world: %s, its id held: %s; the third one's id held: %s"
                + " (no, no, yes)", yesNo(second.isInTheWorld()), yesNo(isHeld(second)), yesNo(isHeld(third))),
                !second.isInTheWorld() && !isHeld(second) && isHeld(third));
        answers.record(fmt("the owner told the replacement line %d times, the log says it %d times, \"did not work\""
                + " %d times (1, 1, 0)", replacedTold(), count(REPLACED_LOGGED), countStarting(NOT_REPLACED_LOGGED)),
                replacedTold() == 1 && count(REPLACED_LOGGED) == 1 && countStarting(NOT_REPLACED_LOGGED) == 0);
        answers.record(fmt("the owner told the reset line %d times, the log says it %d times (1, 1)", resetTold(),
                count(RESET_LOGGED)), resetTold() == 1 && count(RESET_LOGGED) == 1);
        answers.record(fmt("\"still throws\" logged %d times (0)", count(STILL_LOGGED)), count(STILL_LOGGED) == 0);
    }

    private void judgeTheEnd(ServerLevel level) {
        if (third == null || third == second) {
            return;
        }
        SessionCompanion<MannequinBody> now = session.companionOf(id).orElse(null);
        answers.record(fmt("after %d throws: the companion is the replacement: %s, its body the third one, in the"
                + " world and held: %s (yes, yes)", 3 * TRIES, yesNo(now != null && now != secondCompanion),
                yesNo(isSameAndThere(bodyOf(session, id).orElse(null), third))),
                now != null && now != secondCompanion && isSameAndThere(bodyOf(session, id).orElse(null), third));
        answers.record(fmt("bodies made in all: %d (3); companion bodies in the arena: %d (1)", made.size(),
                companionsIn(level)), made.size() == 3 && companionsIn(level) == 1);
        answers.record(fmt("\"still throws\" logged %d times, the reset line %d times, the replacement line %d times,"
                + " the owner told the reset line %d times and the replacement line %d times (1, 1, 1, 1, 1)",
                count(STILL_LOGGED), count(RESET_LOGGED), count(REPLACED_LOGGED), resetTold(), replacedTold()),
                count(STILL_LOGGED) == 1 && count(RESET_LOGGED) == 1 && count(REPLACED_LOGGED) == 1
                && resetTold() == 1 && replacedTold() == 1);
    }

    private boolean isSameAndThere(MannequinBody now, MannequinBody before) {
        return now == before && now != null && now.isInTheWorld() && isHeld(now);
    }

    private static boolean isSamePlace(Standing now, Standing before) {
        return now.at().world().equals(before.at().world())
                && Math.abs(now.at().x() - before.at().x()) <= SAME_PLACE
                && Math.abs(now.at().y() - before.at().y()) <= SAME_PLACE
                && Math.abs(now.at().z() - before.at().z()) <= SAME_PLACE
                && Math.abs(now.facing().yaw() - before.facing().yaw()) <= SAME_PLACE
                && Math.abs(now.facing().pitch() - before.facing().pitch()) <= SAME_PLACE;
    }

    private long resetTold() {
        return owner.told().stream().filter(JoinLines.reset(NAME)::equals).count();
    }

    private long replacedTold() {
        return owner.told().stream().filter(JoinLines.replaced(NAME)::equals).count();
    }

    private long count(String line) {
        return lines.stream().filter(line::equals).count();
    }

    private long countStarting(String start) {
        return lines.stream().filter(line -> line.startsWith(start)).count();
    }

    /** The mannequins tagged as companions in this check's own arena room. */
    private long companionsIn(ServerLevel level) {
        List<Mannequin> found = level.getEntitiesOfClass(Mannequin.class, room, Companions::isCompanion);
        return found.size();
    }

    @Override
    public void start(Arena arena) {
        room = new AABB(arena.x(-Arena.HALF_LENGTH - 1), Arena.FLOOR_Y, arena.z(-Arena.HALF_WIDTH - 1),
                arena.x(Arena.HALF_LENGTH + 1), Arena.FLOOR_Y + Arena.ROOF_DY, arena.z(Arena.HALF_WIDTH + 1));
    }
}
