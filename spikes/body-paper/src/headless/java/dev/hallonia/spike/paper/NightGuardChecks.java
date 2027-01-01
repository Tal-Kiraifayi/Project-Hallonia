package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.ON_GUARD;
import static dev.hallonia.spike.paper.SleepScene.SET_OFF_FOR_A_BED;
import static dev.hallonia.spike.paper.SleepScene.TO_THE_POST;
import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.feetCell;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.leaveAsAPlayer;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;
import static dev.hallonia.spike.paper.SleepScene.markAsAPlayer;
import static dev.hallonia.spike.paper.SleepScene.standsAtAPostOf;
import static dev.hallonia.spike.paper.SleepScene.verdict;
import static dev.hallonia.spike.paper.SleepScene.wallRound;

import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.GuardPosts;
import dev.hallonia.spike.core.MonsterClearance;
import dev.hallonia.spike.core.NightBeds;
import dev.hallonia.spike.paper.SleepScene.Scene;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.world.BlockTerrain;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Creeper;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.util.Vector;

/**
 * Where a companion goes at night, by the owner's ruling of 2026-12-26 (issue 417, docs/player-heuristics.md,
 * section 9):
 * a free bed within 30 blocks of the owner's bed if the way is safe and no monster is near it; else it stands guard
 * by the owner's bed. What each demands comes from the ruling, not from a run: the bed is 28 blocks from the owner's
 * (further than the old 8, the leash of 16 and the walk's reach of 24); a monster within 10 blocks sideways and 5 up or
 * down of the bed or of the companion closes it; one post is one companion's.
 */
final class NightGuardChecks {
    private NightGuardChecks() {
    }

    static List<Check> all() {
        return List.of(new WalksToABedFarOff(), new NoPursuitPastTheLeash(), new MonsterNearTheBed(),
                new MonsterNearTheBodyAsItArrives(), new SecondBedAfterOneOutOfReach(), new MonsterByTheGuardLeaves(),
                new MonsterByTheGuardStays(), new MonsterEightBelow(), new MonsterFourBelowThenEight(),
                new StuckOnTheWay(), new OnlyInABed(), new TwoGuardsTwoPosts());
    }

    /**
     * The only empty bed is 28 blocks from the owner's, along the arena, and the body starts on the owner's far side,
     * 26 blocks from the bed: out of the old range of 8, past the leash of 16 and further than the walk's
     * straight-line reach of 24, which this check fails on. The leash yields to the walk to bed: it walks there and
     * lies in it.
     */
    private static final class WalksToABedFarOff extends ScriptedCompanionCheck {
        private Block ownerBed;
        private Block emptyBed;
        private double farthest;
        private double startDistance = -1.0;

        @Override
        public String id() {
            return "sleep_walks_to_a_bed_28_blocks_from_the_owners";
        }

        @Override
        public String claim() {
            return "With the only empty bed 28 blocks from its owner's bed, the demo companion walks all the way, "
                    + "past the 16 blocks of the leash, and lies in it, marked";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, -15, 1, 0, true);
            emptyBed = bed(arena, 13, 1, 0, false);
            startCompanion(arena, -14, 2);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT_TICK) {
                owner.lieIn(ownerBed);
            }
            if (startDistance < 0) {
                // Before the first step that counts: the way starts further from its goal than the old reach.
                startDistance = FollowSteering.horizontalDistance(body().getLocation(), emptyBed.getLocation());
            }
            farthest = Math.max(farthest,
                    FollowSteering.horizontalDistance(body().getLocation(), owner.location()));
            if (!has(Pose.SLEEPING)) {
                return null;
            }
            boolean inTheBed = liesOnBed(body().getLocation(), emptyBed);
            boolean marked = isMarked(emptyBed);
            boolean far = farthest > BED_BEYOND_THE_OLD_REACH;
            boolean staged = startDistance > BED_BEYOND_THE_OLD_REACH;
            String detail = Checks.fmt("it set off for the bed %d time(s), 1 asked; lay down at tick %d in the bed: "
                    + "%b, marked: %b; the farthest it was from its owner was %.1f blocks, more than %.0f asked; "
                    + "staged: the way started %.1f blocks from the bed, more than %.0f asked: %b; log: %s",
                    timesSaid(SET_OFF_FOR_A_BED), tick, inTheBed, marked, farthest, BED_BEYOND_THE_OLD_REACH,
                    startDistance, BED_BEYOND_THE_OLD_REACH, staged, String.join(" / ", said));
            return verdict(staged && timesSaid(SET_OFF_FOR_A_BED) == 1 && inTheBed && marked && far, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; the farthest from its owner was " + farthest + "; log: "
                    + String.join(" / ", said));
        }

        private static final int OWNER_TO_BED_AT_TICK = 5;
        /** The old walk gave up at 24 blocks; the bed is 28 from the owner's and 26 from the body at the start. */
        private static final double BED_BEYOND_THE_OLD_REACH = 24.0;
    }

    /**
     * Out past the leash on the walk to bed, a mob that is after it and stands 8 blocks off its way, beyond its
     * reach, is not gone after: the leash yields for the walk to bed only, and a fight out there defends itself
     * within reach. It walks on and lies in the bed. (Within the leash it would close in: the mob is set on it only
     * once it is out.)
     *
     * <p>The mob is a creeper with its thinking off, 11 blocks or more from the body as it sets off and as it lies
     * down, and from the bed, so that no look for monsters sees it. Before each of the companion's ticks the check asks
     * whether it is tempted: the mob alive, after this body, out of its strike reach, in its sight range, and the body
     * past the leash. Unless that was so on some ticks nothing is shown, and the check fails.
     */
    private static final class NoPursuitPastTheLeash extends ScriptedCompanionCheck {
        /** It passes 8 blocks from the mob; one that went after it would strike it from 3. */
        private static final double SAFE_GAP = 6.0;
        private static final int TEMPTED_FOR = 5;
        /** {@code Fight}'s own two distances: how far off it notices a mob, and how near it strikes. */
        private static final double NOTICED_WITHIN = 10.0;
        private static final double STRUCK_WITHIN = 3.0;
        private Block ownerBed;
        private Block emptyBed;
        private Creeper creeper;
        private double closest = Double.MAX_VALUE;
        private boolean targeted;
        private int temptedOn;

        @Override
        public String id() {
            return "sleep_does_not_pursue_past_the_leash";
        }

        @Override
        public String claim() {
            return "Past 16 blocks from its owner on the walk to bed, a mob after it that stands out of its reach is "
                    + "not gone after: the companion walks on, never strikes, never comes within "
                    + "6 blocks of it, and lies in the bed";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, -15, 1, 0, true);
            emptyBed = bed(arena, 13, 1, -3, false);
            creeper = arena.mob(Creeper.class, 0, 5);
            creeper.setAI(false);
            startCompanion(arena, -14, -3);
        }

        @Override
        void beforeCompanionTick(int tick) {
            if (body() != null && isTempted()) {
                temptedOn++;
            }
        }

        private boolean isTempted() {
            return !creeper.isDead() && body().equals(creeper.getTarget())
                    && !body().getBoundingBox().expand(STRUCK_WITHIN).overlaps(creeper.getBoundingBox())
                    && body().getBoundingBox().expand(NOTICED_WITHIN).overlaps(creeper.getBoundingBox())
                    && FollowSteering.horizontalDistance(body().getLocation(), owner.location()) > WorkArea.LEASH;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == 5) {
                owner.lieIn(ownerBed);
            }
            double fromOwner = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            if (fromOwner > WorkArea.LEASH + 0.5) {
                creeper.setTarget(body());
                targeted = true;
            }
            if (targeted) {
                // From the first targeting on, wherever it goes: also back within the leash.
                closest = Math.min(closest, body().getLocation().distance(creeper.getLocation()));
            }
            if (!has(Pose.SLEEPING)) {
                return null;
            }
            boolean inTheBed = liesOnBed(body().getLocation(), emptyBed);
            String detail = Checks.fmt("past the leash, with the mob alive, after it, in its sight range and out of "
                    + "its strike reach, on %d tick(s), %d or more asked; the closest it "
                    + "came to the mob was %.2f blocks, more than %.1f asked; it struck %d time(s), 0 asked; it lay "
                    + "down at tick %d in the bed: %b; log: %s", temptedOn, TEMPTED_FOR, closest, SAFE_GAP,
                    timesSaid("struck"), tick, inTheBed, String.join(" / ", said));
            return verdict(temptedOn >= TEMPTED_FOR && closest > SAFE_GAP && timesSaid("struck") == 0 && inTheBed,
                    detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; tempted on " + temptedOn + " tick(s); the closest it came to the mob "
                    + "was " + closest + "; log: "
                    + String.join(" / ", said));
        }
    }

    /**
     * A creeper, its thinking switched off so that it neither fights nor goes off, stands 2 blocks from the only empty
     * bed. A monster within 10 blocks of the bed counts the bed out: it does not set off for it, and goes on guard.
     */
    private static final class MonsterNearTheBed extends ScriptedCompanionCheck {
        private static final int WATCHED_FOR = 2 * NightBeds.LOOK_AGAIN_AFTER + 100;
        private Block ownerBed;
        private Block emptyBed;
        private boolean everMarked;
        private boolean everAsleep;
        private int guardAt = -1;

        @Override
        public String id() {
            return "sleep_goes_on_guard_when_a_monster_is_near_the_bed";
        }

        @Override
        public String claim() {
            return "With a monster 2 blocks from the only empty bed, the demo companion does not go to that bed and "
                    + "stands guard at a post by its owner's bed, awake, for as long as two looks for a bed and more";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, -1, 1, 0, true);
            emptyBed = bed(arena, 6, 1, 0, false);
            Creeper creeper = arena.mob(Creeper.class, 9, 0);
            creeper.setAI(false);
            startCompanion(arena, -6, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == 5) {
                owner.lieIn(ownerBed);
            }
            everMarked |= isMarked(emptyBed);
            everAsleep |= has(Pose.SLEEPING);
            if (guardAt < 0) {
                guardAt = timesSaid(ON_GUARD) > 0 ? tick : -1;
                return null;
            }
            if (tick < guardAt + WATCHED_FOR) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body().getLocation(), ownerBed);
            String detail = Checks.fmt("on guard at tick %d, and %d ticks on at a post by its owner's bed: %b; "
                    + "it set off for the bed %d time(s), 0 asked; asleep at any time: %b; the bed was marked: %b; "
                    + "log: %s",
                    guardAt, WATCHED_FOR, atAPost, timesSaid(SET_OFF_FOR_A_BED), everAsleep, everMarked,
                    String.join(" / ", said));
            return verdict(atAPost && timesSaid(SET_OFF_FOR_A_BED) == 0 && !everAsleep && !everMarked, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never went on guard; log: " + String.join(" / ", said));
        }
    }

    /**
     * A creeper with its thinking off is put behind the companion once it has set off, 10 blocks or less from where it
     * lies down from and more than 10 from the bed: as it arrives, the bed is clear and the body is not. It does not
     * lie down, and goes on guard. Then the creeper is taken away: the bed that failed is tried again, and it lies in
     * it. The look before it sets off is another check's ({@code sleep_goes_on_guard_when_a_monster_is_near_the_bed}).
     */
    private static final class MonsterNearTheBodyAsItArrives extends Scene {
        /** 9.1 to 9.5 blocks from where it stops, in the cell at the foot end; 11.5 from the pillow. */
        private static final double CREEPER_DX = -10.5;
        private Block emptyBed;
        private Creeper creeper;
        private boolean markedBefore;
        private boolean turnedDown;
        private boolean staged;
        private int onGuardAt = -1;
        private boolean atAPost;
        private double fromTheBed;
        private double fromTheBody;

        @Override
        public String id() {
            return "sleep_goes_on_guard_when_a_monster_is_near_it_at_the_bed";
        }

        @Override
        public String claim() {
            return "With a monster within 10 blocks of the companion, and not of the bed, as it gets to the bed, it "
                    + "does not lie down and stands guard at a post by its owner's bed, awake; with the monster gone "
                    + "it tries that bed again and lies in it";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 8, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 0, false);
            begin(arena, owners, -5, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            if (onGuardAt >= 0) {
                return onceTheMonsterIsGone(tick);
            }
            markedBefore |= isMarked(emptyBed);
            if (sleep.isAsleep()) {
                sleep.wake(body);
                return Outcome.fail("it lay down at tick " + tick + "; log: " + log());
            }
            if (creeper == null && setOffForABed()) {
                creeper = arena.mob(Creeper.class, CREEPER_DX, 0);
                creeper.setAI(false);
            }
            if (!turnedDown && said.contains(TO_THE_POST)) {
                turnedDown = true;
                judgeTheStaging();
            }
            if (said.contains(ON_GUARD)) {
                onGuardAt = tick;
                atAPost = standsAtAPostOf(body.getLocation(), ownerBed);
                if (creeper != null) {
                    creeper.remove();
                }
            }
            return null;
        }

        private Outcome onceTheMonsterIsGone(int tick) {
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheBed = liesOnBed(body.getLocation(), emptyBed) && isMarked(emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("as it turned the bed down it stood beside it, the monster %.2f blocks along "
                    + "from it, 10 or less asked, and %.2f from the bed, more than 10 asked: %b; on guard at tick %d "
                    + "at a post by its owner's bed: %b; the bed was marked before that: %b; the monster gone, it lay "
                    + "down at tick %d in that bed, marked: %b; log: %s", fromTheBody, fromTheBed, staged,
                    onGuardAt, atAPost,
                    markedBefore, tick, inTheBed, log());
            return verdict(staged && atAPost && !markedBefore && inTheBed, detail);
        }

        private void judgeTheStaging() {
            if (creeper == null) {
                return;
            }
            fromTheBody = Math.abs(body.getLocation().getX() - creeper.getLocation().getX());
            fromTheBed = Math.abs(emptyBed.getX() + 0.5 - creeper.getLocation().getX());
            boolean besideTheBed = BedSide.isBeside(new BlockTerrain(body.getWorld()),
                    new Cell(emptyBed.getX(), emptyBed.getY(), emptyBed.getZ()), 1, 0, feetCell(body.getLocation()));
            staged = !creeper.isDead() && besideTheBed && fromTheBody <= MonsterClearance.BLOCKS
                    && fromTheBed > MonsterClearance.BLOCKS;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("on guard at tick " + onGuardAt + "; the monster gone, it never lay down; log: "
                    + log());
        }
    }

    /** The nearest empty bed is walled in and a farther one is free: it tries the first, and lies in the second. */
    private static final class SecondBedAfterOneOutOfReach extends Scene {
        private Block walledBed;
        private Block freeBed;
        private boolean firstIsNearer;
        private boolean firstEverMarked;

        @Override
        public String id() {
            return "sleep_second_bed_after_one_out_of_reach";
        }

        @Override
        public String claim() {
            return "With no way to the nearest empty bed, the companion goes to the next and lies in it";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, 3, 1, -4, true);
            walledBed = bed(arena, 0, 1, 4, false);
            wallRound(arena, -2, 2, 3, 6);
            freeBed = bed(arena, 9, 1, 0, false);
            begin(arena, owners, -6, 0);
            firstIsNearer = Sleep.nearestEmptyBed(body.getLocation(), owners).equals(walledBed);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            firstEverMarked |= isMarked(walledBed);
            if (said.contains(ON_GUARD)) {
                return Outcome.fail("it went on guard with a free bed in reach; log: " + log());
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheSecond = liesOnBed(body.getLocation(), freeBed) && isMarked(freeBed);
            int setOffs = Collections.frequency(said, SET_OFF_FOR_A_BED);
            sleep.wake(body);
            String detail = Checks.fmt("the walled bed is the nearest: %b; it set off %d times, 2 asked; it lay down "
                    + "at tick %d in the free bed, marked: %b; the walled bed was ever marked: %b; log: %s",
                    firstIsNearer,
                    setOffs, tick, inTheSecond, firstEverMarked, log());
            return verdict(firstIsNearer && setOffs == 2 && inTheSecond && !firstEverMarked, detail);
        }
    }

    /**
     * A free bed clear of danger, and a creeper with its thinking off within 10 blocks of the companion, both as it
     * chooses and at its post, and not of the bed (owner, 2026-12-26, asked what it should do if a monster near it has
     * gone later in the night).
     */
    private abstract static class MonsterByTheGuard extends Scene {
        Block emptyBed;
        Creeper creeper;
        int onGuardAt = -1;

        @Override
        public final void start(Arena arena) {
            Block owners = bed(arena, -10, 1, 0, true);
            emptyBed = bed(arena, 9, 1, 0, false);
            creeper = arena.mob(Creeper.class, -4, 4);
            creeper.setAI(false);
            begin(arena, owners, -6, -2);
        }

        /** True if the creeper is there, near the companion and not near the bed or the cell on its near side. */
        final boolean isStaged() {
            Location monster = creeper.getLocation();
            Location at = body.getLocation();
            return creeper.isValid() && MonsterClearance.keepsOutOfBed(monster.getX() - at.getX(),
                    monster.getY() - at.getY(), monster.getZ() - at.getZ())
                    && emptyBed.getX() - 2 - monster.getX() > MonsterClearance.BLOCKS;
        }

        final int setOffs() {
            return Collections.frequency(said, SET_OFF_FOR_A_BED);
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            return Outcome.fail("on guard at tick " + onGuardAt + "; asleep: " + sleep.isAsleep() + "; log: " + log());
        }
    }

    /**
     * The creeper is taken away once a look for a bed on guard has been in vain: it looks again, and goes to bed. One
     * that gave up after a look in vain would stay on guard.
     */
    private static final class MonsterByTheGuardLeaves extends MonsterByTheGuard {
        private int goneAt = -1;
        private int looksInVain;
        private boolean stagedOnGuard;

        @Override
        public String id() {
            return "sleep_goes_to_bed_once_the_monster_has_gone";
        }

        @Override
        public String claim() {
            return "On guard because a monster is near it, and after a look for a bed in vain, the companion goes to "
                    + "the free bed and lies in it once the monster has gone";
        }

        @Override
        public int timeoutTicks() {
            return 1000;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            if (onGuardAt < 0) {
                onGuardAt = said.contains(ON_GUARD) ? tick : -1;
                return null;
            }
            if (goneAt < 0 && (sleep.looks() > 0 || setOffs() > 0)) {
                goneAt = tick;
                looksInVain = sleep.looks();
                stagedOnGuard = isStaged() && setOffs() == 0;
                creeper.remove();
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheBed = liesOnBed(body.getLocation(), emptyBed) && isMarked(emptyBed);
            sleep.wake(body);
            String detail = Checks.fmt("on guard at tick %d; at tick %d, after %d look(s) for a bed there, 1 asked, "
                    + "it had set off for none, the monster near it and not the bed: %b, and then taken away; it lay "
                    + "down at tick %d in the bed, marked: %b; log: %s", onGuardAt, goneAt, looksInVain,
                    stagedOnGuard, tick, inTheBed, log());
            return verdict(stagedOnGuard && looksInVain == 1 && inTheBed, detail);
        }
    }

    /** The creeper stays: through two looks and more it stays on guard. That it does look is the check above. */
    private static final class MonsterByTheGuardStays extends MonsterByTheGuard {
        private static final int WATCHED_FOR = 2 * NightBeds.LOOK_AGAIN_AFTER + 100;
        private boolean everMarked;

        @Override
        public String id() {
            return "sleep_stays_on_guard_while_the_monster_stays";
        }

        @Override
        public String claim() {
            return "With a monster near it for as long as two looks for a bed and more, the companion stays on guard "
                    + "at its post, awake, though a free bed is clear of monsters";
        }

        @Override
        public int timeoutTicks() {
            return 800;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            everMarked |= isMarked(emptyBed);
            if (setOffs() > 0) {
                return Outcome.fail("it set off for a bed at tick " + tick + ", with the monster near it: " + isStaged()
                        + "; log: " + log());
            }
            if (onGuardAt < 0) {
                onGuardAt = said.contains(ON_GUARD) ? tick : -1;
                return null;
            }
            if (tick < onGuardAt + WATCHED_FOR) {
                return null;
            }
            boolean staged = isStaged();
            boolean atAPost = standsAtAPostOf(body.getLocation(), ownerBed);
            String detail = Checks.fmt("on guard at tick %d, and %d ticks on still at a post by its owner's bed: %b, "
                    + "awake: %b; it looked for a bed %d time(s), 2 or more asked; the monster still near it and not "
                    + "the bed: %b; it never set off for the bed, which was ever marked: %b; log: %s", onGuardAt,
                    WATCHED_FOR, atAPost, !sleep.isAsleep(), sleep.looks(), staged, everMarked, log());
            return verdict(staged && atAPost && !sleep.isAsleep() && sleep.looks() >= 2 && !everMarked, detail);
        }
    }

    /**
     * A free bed and a creeper with its thinking off and no weight, in the air under the floor, within 10 blocks
     * sideways of the bed and of wherever the companion goes (owner, 2026-12-26, asked how far up or down a monster
     * should still keep it out of bed: "5 up or down, like players").
     */
    private abstract static class MonsterUnderTheFloor extends Scene {
        private static final double DEPTH_WITHIN = 0.1;
        Block emptyBed;
        Creeper creeper;
        private Location onTheFloor;

        final void begin(Arena arena, int below) {
            Block owners = bed(arena, -4, 1, 0, true);
            emptyBed = bed(arena, 3, 1, 0, false);
            creeper = arena.mob(Creeper.class, 0, 3);
            creeper.setAI(false);
            creeper.setGravity(false);
            onTheFloor = creeper.getLocation();
            putBelow(below);
            begin(arena, owners, 0, -2);
        }

        final void putBelow(int below) {
            creeper.teleport(onTheFloor.clone().subtract(0.0, below, 0.0));
        }

        /** True if the creeper is there, this far below the bed and the companion, and within 10 sideways of both. */
        final boolean isBelow(int below) {
            return creeper.isValid() && isBelow(emptyBed.getLocation().add(0.5, 0.0, 0.5), below)
                    && isBelow(body.getLocation(), below);
        }

        private boolean isBelow(Location place, int below) {
            Location monster = creeper.getLocation();
            return Math.abs(place.getX() - monster.getX()) <= MonsterClearance.BLOCKS
                    && Math.abs(place.getZ() - monster.getZ()) <= MonsterClearance.BLOCKS
                    && Math.abs(place.getY() - monster.getY() - below) < DEPTH_WITHIN;
        }

        final boolean liesInTheBed() {
            return liesOnBed(body.getLocation(), emptyBed) && isMarked(emptyBed);
        }
    }

    /** The creeper is 8 blocks below, as in a cave under the bed: it goes to bed at once, and never on guard. */
    private static final class MonsterEightBelow extends MonsterUnderTheFloor {
        private static final int BELOW = 8;
        private boolean stagedThroughout = true;

        @Override
        public String id() {
            return "sleep_goes_to_bed_over_a_monster_8_blocks_below";
        }

        @Override
        public String claim() {
            return "With a monster 8 blocks below the free bed and the companion, the companion goes to that bed and "
                    + "lies in it, without standing guard first";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            begin(arena, BELOW);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            stagedThroughout &= isBelow(BELOW);
            tickSleep();
            if (said.contains(TO_THE_POST)) {
                return Outcome.fail("it went to stand guard at tick " + tick + ", the monster " + BELOW
                        + " blocks below up to then: " + stagedThroughout + "; log: " + log());
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheBed = liesInTheBed();
            sleep.wake(body);
            String detail = Checks.fmt("up to the tick it lay down the monster was %d blocks below the bed and the "
                    + "companion, 10 or less sideways: %b; it never went to stand guard, and lay down at tick %d in "
                    + "the bed, marked: %b; log: %s", BELOW, stagedThroughout, tick, inTheBed, log());
            return verdict(stagedThroughout && inTheBed, detail);
        }
    }

    /**
     * The creeper is 4 blocks below: it stands guard, and a look for a bed there is in vain. Then the creeper is put 8
     * blocks below: a later look finds the bed, and it lies in it.
     */
    private static final class MonsterFourBelowThenEight extends MonsterUnderTheFloor {
        private static final int NEAR = 4;
        private static final int FAR = 8;
        private int onGuardAt = -1;
        private int putFarAt = -1;
        private boolean stagedNear;
        private boolean stagedFar = true;

        @Override
        public String id() {
            return "sleep_stands_guard_over_a_monster_4_blocks_below";
        }

        @Override
        public String claim() {
            return "With a monster 4 blocks below the free bed and the companion, the companion stands guard, awake; "
                    + "with that monster 8 blocks below it goes to the bed and lies in it";
        }

        @Override
        public int timeoutTicks() {
            return 1000;
        }

        @Override
        public void start(Arena arena) {
            begin(arena, NEAR);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (putFarAt >= 0) {
                stagedFar &= isBelow(FAR);
            }
            tickSleep();
            if (putFarAt < 0) {
                return whileItIsNear(tick);
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheBed = liesInTheBed();
            sleep.wake(body);
            String detail = Checks.fmt("the monster %d blocks below, 10 or less sideways: %b; on guard at tick %d, "
                    + "and a look for a bed there at tick %d in vain; then %d blocks below: %b; it lay down at tick "
                    + "%d in the bed, marked: %b; log: %s", NEAR, stagedNear, onGuardAt, putFarAt, FAR, stagedFar,
                    tick, inTheBed, log());
            return verdict(stagedNear && stagedFar && inTheBed, detail);
        }

        private Outcome whileItIsNear(int tick) {
            if (setOffForABed()) {
                return Outcome.fail("it set off for the bed by tick " + tick + ", with the monster " + NEAR
                        + " blocks below: " + isBelow(NEAR) + "; log: " + log());
            }
            if (onGuardAt < 0) {
                onGuardAt = said.contains(ON_GUARD) ? tick : -1;
            }
            if (sleep.looks() > 0) {
                stagedNear = isBelow(NEAR);
                putFarAt = tick;
                putBelow(FAR);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("on guard at tick " + onGuardAt + "; the monster put " + FAR + " blocks below at tick "
                    + putFarAt + "; it never lay down; log: " + log());
        }
    }

    /**
     * On its way to the only free bed something holds the companion where it is, on open floor, until it gives the walk
     * up: stuck, with a way all the time. Then it is let go. At a later look it sets off for the same bed; a player
     * has that bed for that walk. At the look after that it lies in it. It says once that it goes to stand guard,
     * though it turned back twice.
     */
    private static final class StuckOnTheWay extends Scene {
        /** Five routes given up, each after 40 ticks on one step ({@code WayRound}). */
        private static final int HELD_FOR = 200;
        private Block emptyBed;
        private Location heldAt;
        private int heldFrom = -1;
        private int givenUpAt = -1;
        private double moved;
        private boolean taken;
        private boolean closedToThePlayer;

        @Override
        public String id() {
            return "sleep_tries_a_bed_again_after_it_got_stuck";
        }

        @Override
        public String claim() {
            return "Held fast on its way to the only free bed, the companion gives the walk up and stands guard; let "
                    + "go, it tries the same bed again at its next looks and lies in it, and says once that it goes to "
                    + "stand guard";
        }

        @Override
        public int timeoutTicks() {
            return 1400;
        }

        @Override
        public void start(Arena arena) {
            Block owners = bed(arena, -8, 1, 0, true);
            emptyBed = bed(arena, 5, 1, 0, false);
            begin(arena, owners, -3, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            tickSleep();
            if (givenUpAt < 0) {
                hold(tick);
                return null;
            }
            haveAPlayerInTheBedOnTheSecondWalk();
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheBed = liesOnBed(body.getLocation(), emptyBed) && isMarked(emptyBed);
            int setOffs = Collections.frequency(said, SET_OFF_FOR_A_BED);
            int goings = Collections.frequency(said, TO_THE_POST);
            int heldFor = givenUpAt - heldFrom;
            sleep.wake(body);
            String detail = Checks.fmt("held for %d ticks before it gave the walk up, %d or more asked, and moved %.2f "
                    + "blocks in them, less than 0.5 asked; the bed taken on the second walk: %b; it set off %d times, "
                    + "3 asked, and lay down at tick %d in the bed, marked: %b; it said %d time(s) that it was going "
                    + "to stand guard, 1 asked; log: %s", heldFor, HELD_FOR, moved, closedToThePlayer, setOffs, tick,
                    inTheBed, goings, log());
            return verdict(heldFor >= HELD_FOR && moved < 0.5 && closedToThePlayer && setOffs == 3 && inTheBed
                    && goings == 1, detail);
        }

        /** Takes away what its step gave it, on each tick from the one it set off on until it turns to its post. */
        private void hold(int tick) {
            if (said.contains(TO_THE_POST)) {
                givenUpAt = tick;
                return;
            }
            if (!setOffForABed()) {
                return;
            }
            if (heldFrom < 0) {
                heldFrom = tick;
                heldAt = body.getLocation();
            }
            moved = Math.max(moved, body.getLocation().distance(heldAt));
            body.setVelocity(new Vector());
        }

        private void haveAPlayerInTheBedOnTheSecondWalk() {
            boolean onTheSecondWalk = Collections.frequency(said, SET_OFF_FOR_A_BED) == 2
                    && Collections.frequency(said, ON_GUARD) == 1;
            if (onTheSecondWalk && !taken) {
                markAsAPlayer(emptyBed);
                taken = true;
            } else if (taken && !closedToThePlayer && Collections.frequency(said, ON_GUARD) == 2) {
                leaveAsAPlayer(emptyBed);
                closedToThePlayer = true;
            }
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("held from tick %d, gave the walk up at tick %d; the bed taken on the "
                    + "second walk: %b, and free again: %b; it never lay down in it; log: %s", heldFrom, givenUpAt,
                    taken, closedToThePlayer, log()));
        }
    }

    /**
     * Owner, 2026-12-26: "the companion can ONLY sleep in beds". The demo companion is asked to pose as sleeping where
     * it stands; then it sleeps in a bed, which is broken under it just before its tick; then there is no bed. On every
     * tick, if it has the sleeping pose, it lies on that bed and the bed is there and marked.
     */
    private static final class OnlyInABed extends ScriptedCompanionCheck {
        private static final int POSE_ASKED_AT = 10;
        private static final int OWNER_TO_BED_AT = 30;
        private static final int BROKEN_AFTER = 10;
        private static final int WATCHED_FOR = 40;
        private Block ownerBed;
        private Block emptyBed;
        private int asleepAt = -1;
        private int brokenAt = -1;
        private boolean asleepAsItBroke;
        private boolean awakeAtOnce;
        private int onGuardAt = -1;

        @Override
        public String id() {
            return "sleep_only_ever_in_a_bed";
        }

        @Override
        public String claim() {
            return "The demo companion has the sleeping pose only in a bed it has marked: not when the pose is asked "
                    + "for, not once the bed is broken under it, and not with no bed at all";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 4, false);
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        void beforeCompanionTick(int tick) {
            if (tick == POSE_ASKED_AT) {
                companion.pose(Pose.SLEEPING);
            }
            if (asleepAt >= 0 && brokenAt < 0 && tick >= asleepAt + BROKEN_AFTER) {
                brokenAt = tick;
                asleepAsItBroke = has(Pose.SLEEPING);
                emptyBed.getRelative(-1, 0, 0).setType(Material.AIR, false);
                emptyBed.setType(Material.AIR, false);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (has(Pose.SLEEPING) && !liesInTheMarkedBed()) {
                return Outcome.fail("at tick " + tick + " it has the sleeping pose and lies in no bed it marked; the "
                        + "bed was broken at tick " + brokenAt + "; log: " + log());
            }
            if (asleepAt < 0) {
                asleepAt = has(Pose.SLEEPING) ? tick : -1;
                return null;
            }
            if (tick == brokenAt) {
                awakeAtOnce = !has(Pose.SLEEPING) && body().hasGravity();
            }
            if (onGuardAt < 0) {
                onGuardAt = timesSaid(ON_GUARD) > 0 ? tick : -1;
                return null;
            }
            if (tick < onGuardAt + WATCHED_FOR) {
                return null;
            }
            String detail = Checks.fmt("asked to pose as sleeping at tick %d, it did not; asleep in the bed at tick "
                    + "%d; the bed broken at tick %d under it: %b, awake with its gravity on that same tick: %b; with "
                    + "no bed on guard at tick %d, and not once in the sleeping pose without a marked bed under it up "
                    + "to %d ticks on; log: %s", POSE_ASKED_AT, asleepAt, brokenAt, asleepAsItBroke, awakeAtOnce,
                    onGuardAt,
                    WATCHED_FOR, log());
            return verdict(asleepAsItBroke && awakeAtOnce, detail);
        }

        private boolean liesInTheMarkedBed() {
            return emptyBed.getType() == Material.RED_BED && isMarked(emptyBed)
                    && liesOnBed(body().getLocation(), emptyBed);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("asleep at tick %d, the bed broken at tick %d, on guard at tick %d; log: %s",
                    asleepAt, brokenAt, onGuardAt, log()));
        }
    }

    /**
     * Two companions of one owner, no bed to go to, 2 blocks apart on one line to the bed, so that the post nearest
     * each is one cell. Which post each would like best is read from where it stands on the tick it chooses, not from
     * where it was put: the first takes it and the second takes another, each ends in the cell it holds, and neither is
     * beside the bed where the owner gets up. Judged by the posts these two hold, not by a count of all posts: the
     * checks share one book.
     *
     * <p>Neither companion is a player, which is all this check shows of the night's skip: it does not show that a
     * night is skipped, which the game decides by the players asleep and is read from its code, not run.
     */
    private static final class TwoGuardsTwoPosts implements Check {
        private final List<String> firstSaid = new ArrayList<>();
        private final List<String> secondSaid = new ArrayList<>();
        private Mannequin first;
        private Mannequin second;
        private FollowSteering firstSteering;
        private FollowSteering secondSteering;
        private Sleep firstSleep;
        private Sleep secondSleep;
        private Block ownerBed;
        private Cell firstWanted;
        private Cell secondWanted;
        private int playersBefore;
        private int bothAt = -1;

        @Override
        public String id() {
            return "sleep_two_guards_stand_at_two_posts";
        }

        @Override
        public String claim() {
            return "Two companions of one owner with no bed to go to, both wanting the same post first, each stand "
                    + "guard at a post of their own, in different cells, none beside the owner's bed";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            first = arena.mannequin(-5, 0);
            second = arena.mannequin(-7, 0);
            firstSteering = new FollowSteering(first);
            secondSteering = new FollowSteering(second);
            firstSleep = SleepScene.whereEveryBedIsAllowed(arena.beds, firstSaid::add);
            secondSleep = SleepScene.whereEveryBedIsAllowed(arena.beds, secondSaid::add);
            playersBefore = first.getWorld().getPlayers().size();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            // Read before their ticks, and not once each has chosen: so it is where it stood as it chose.
            firstWanted = firstSaid.contains(TO_THE_POST) ? firstWanted : nearestPostTo(first.getLocation());
            secondWanted = secondSaid.contains(TO_THE_POST) ? secondWanted : nearestPostTo(second.getLocation());
            firstSleep.ownerInBed(true);
            firstSleep.tick(first, firstSteering, ownerBed);
            secondSleep.ownerInBed(true);
            secondSleep.tick(second, secondSteering, ownerBed);
            if (bothAt < 0) {
                bothAt = firstSaid.contains(ON_GUARD) && secondSaid.contains(ON_GUARD) ? tick : -1;
                return null;
            }
            if (tick < bothAt + 20) {
                return null;
            }
            Cell firstPost = firstSleep.guardPost();
            Cell secondPost = secondSleep.guardPost();
            boolean staged = firstWanted.equals(secondWanted) && firstWanted.equals(firstPost);
            boolean atPosts = standsAtAPostOf(first.getLocation(), ownerBed)
                    && standsAtAPostOf(second.getLocation(), ownerBed);
            Cell firstStandsIn = feetCell(first.getLocation());
            Cell secondStandsIn = feetCell(second.getLocation());
            boolean apart = secondPost != null && !secondPost.equals(firstPost) && firstStandsIn.equals(firstPost)
                    && secondStandsIn.equals(secondPost);
            boolean awake = !firstSleep.isAsleep() && !secondSleep.isAsleep();
            int playersAfter = first.getWorld().getPlayers().size();
            boolean notPlayers = !(((Object) first) instanceof Player) && !(((Object) second) instanceof Player);
            String detail = Checks.fmt("both on guard at tick %d; as they chose the nearest post to the first was %s "
                    + "and to the second %s; the first holds %s; staged, all three one cell: %b; the second holds %s; "
                    + "20 ticks on they stand in %s and %s, both at a post by the owner's bed: %b, each in the cell it "
                    + "holds and those not one: %b, awake: %b; players in the world before %d and after %d, "
                    + "neither companion a player: %b (this does not show that the night is skipped); first: %s; "
                    + "second: %s",
                    bothAt, firstWanted, secondWanted, firstPost, staged, secondPost, firstStandsIn, secondStandsIn,
                    atPosts, apart, awake, playersBefore, playersAfter, notPlayers, String.join(" / ", firstSaid),
                    String.join(" / ", secondSaid));
            wakeBoth();
            return new Outcome(staged && atPosts && apart && awake && playersBefore == playersAfter && notPlayers,
                    detail);
        }

        /** The ring-2 cell at the owner's bed's height nearest this place. */
        private Cell nearestPostTo(Location at) {
            org.bukkit.block.data.type.Bed data = (org.bukkit.block.data.type.Bed) ownerBed.getBlockData();
            Cell head = new Cell(ownerBed.getX(), ownerBed.getY(), ownerBed.getZ());
            Cell nearest = null;
            double nearestDistance = Double.MAX_VALUE;
            for (Cell cell : GuardPosts.cellsAround(head, data.getFacing().getModX(), data.getFacing().getModZ())) {
                double across = cell.middleX() - at.getX();
                double along = cell.middleZ() - at.getZ();
                double distance = across * across + along * along;
                if (cell.y() == head.y() && distance < nearestDistance) {
                    nearest = cell;
                    nearestDistance = distance;
                }
            }
            return nearest;
        }

        private void wakeBoth() {
            firstSleep.ownerInBed(false);
            secondSleep.ownerInBed(false);
            firstSleep.wake(first);
            secondSleep.wake(second);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            wakeBoth();
            return Outcome.fail("never both on guard; first: " + String.join(" / ", firstSaid) + "; second: "
                    + String.join(" / ", secondSaid));
        }

        @Override
        public void onThrow(Arena arena) {
            wakeBoth();
        }
    }
}
