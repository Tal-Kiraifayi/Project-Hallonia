package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.ON_GUARD;
import static dev.hallonia.spike.paper.SleepScene.SET_OFF_FOR_A_BED;
import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.feetCell;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;
import static dev.hallonia.spike.paper.SleepScene.standsAtAPostOf;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.block.Block;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;

/**
 * Where a companion goes at night, by the owner's ruling of 2026-12-26 (issue 417, docs/player-heuristics.md,
 * section 9):
 * a free bed within 30 blocks of the owner's bed if the way is safe and no monster is near it; else it stands guard
 * by the owner's bed. What each demands comes from the ruling, not from a run: the bed is 28 blocks from the owner's
 * (further than the old 8, the leash of 16 and the walk's reach of 24); a monster within 10 blocks of the bed, the
 * repository's one distance, closes it; one post is one companion's.
 */
final class NightGuardChecks {
    private NightGuardChecks() {
    }

    static List<Check> all() {
        return List.of(new WalksToABedFarOff(), new MonsterNearTheBed(), new TwoGuardsTwoPosts());
    }

    /**
     * The only empty bed is 28 blocks from the owner's, along the arena, and the body starts on the owner's far side,
     * 26 blocks from the bed: out of the old range of 8, past the leash of 16 and further than the walk's
     * straight-line reach of 24, which this check fails on. The leash yields to the walk to bed: it walks there and lies in it.
     */
    private static final class WalksToABedFarOff extends ScriptedCompanionCheck {
        private Block ownerBed;
        private Block emptyBed;
        private double farthest;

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
            farthest = Math.max(farthest,
                    FollowSteering.horizontalDistance(body().getLocation(), owner.location()));
            if (!has(Pose.SLEEPING)) {
                return null;
            }
            boolean inTheBed = liesOnBed(body().getLocation(), emptyBed);
            boolean marked = isMarked(emptyBed);
            boolean far = farthest > BED_BEYOND_THE_OLD_REACH;
            String detail = Checks.fmt("it set off for the bed %d time(s), 1 asked; lay down at tick %d in the bed: "
                    + "%b, marked: %b; the farthest it was from its owner was %.1f blocks, more than %.0f asked; "
                    + "log: %s", timesSaid(SET_OFF_FOR_A_BED), tick, inTheBed, marked, farthest,
                    BED_BEYOND_THE_OLD_REACH, String.join(" / ", said));
            return verdict(timesSaid(SET_OFF_FOR_A_BED) == 1 && inTheBed && marked && far, detail);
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
     * A creeper, its thinking switched off so that it neither fights nor goes off, stands 2 blocks from the only empty
     * bed. A monster within 10 blocks of the bed counts the bed out: it does not set off for it, and goes on guard.
     */
    private static final class MonsterNearTheBed extends ScriptedCompanionCheck {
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
                    + "stands guard at a post by its owner's bed, awake";
        }

        @Override
        public int timeoutTicks() {
            return 400;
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
            if (tick < guardAt + 20) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body().getLocation(), ownerBed);
            String detail = Checks.fmt("on guard at tick %d, and 20 ticks on at a post by its owner's bed: %b; "
                    + "it set off for the bed %d time(s), 0 asked; asleep at any time: %b; the bed was marked: %b; "
                    + "log: %s",
                    guardAt, atAPost, timesSaid(SET_OFF_FOR_A_BED), everAsleep, everMarked, String.join(" / ", said));
            return verdict(atAPost && timesSaid(SET_OFF_FOR_A_BED) == 0 && !everAsleep && !everMarked, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never went on guard; log: " + String.join(" / ", said));
        }
    }

    /**
     * Two companions of one owner, no bed to go to: each stands guard at a post of its own, no two in one cell, none
     * beside the bed where the owner gets up, and neither is a player, so that what counts for skipping the night, the
     * players in the world, is the same with them standing there as without (read from the game's code, not run).
     */
    private static final class TwoGuardsTwoPosts implements Check {
        private final List<String> firstSaid = new ArrayList<>();
        private final List<String> secondSaid = new ArrayList<>();
        private org.bukkit.entity.Mannequin first;
        private org.bukkit.entity.Mannequin second;
        private FollowSteering firstSteering;
        private FollowSteering secondSteering;
        private Sleep firstSleep;
        private Sleep secondSleep;
        private Block ownerBed;
        private int playersBefore;
        private int bothAt = -1;

        @Override
        public String id() {
            return "sleep_two_guards_stand_at_two_posts";
        }

        @Override
        public String claim() {
            return "Two companions of one owner with no bed to go to each stand guard at a post of their own, none "
                    + "beside the owner's bed, and the players in the world are as many as before";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            first = arena.mannequin(-5, 1);
            second = arena.mannequin(-5, -1);
            firstSteering = new FollowSteering(first);
            secondSteering = new FollowSteering(second);
            firstSleep = new Sleep(arena.beds, firstSaid::add);
            secondSleep = new Sleep(arena.beds, secondSaid::add);
            playersBefore = first.getWorld().getPlayers().size();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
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
            boolean atPosts = standsAtAPostOf(first.getLocation(), ownerBed)
                    && standsAtAPostOf(second.getLocation(), ownerBed);
            boolean apart = !feetCell(first.getLocation()).equals(feetCell(second.getLocation()));
            boolean awake = !firstSleep.isAsleep() && !secondSleep.isAsleep();
            int posts = arena.beds.posts().count();
            int playersAfter = first.getWorld().getPlayers().size();
            boolean notPlayers = !(((Object) first) instanceof Player) && !(((Object) second) instanceof Player);
            String detail = Checks.fmt("both on guard at tick %d, 20 ticks on both at a post by the owner's bed: %b, "
                    + "in two different cells: %b, awake: %b; posts held: %d, 2 asked; players in the world before "
                    + "%d and after %d, neither companion a player: %b; first: %s; second: %s", bothAt, atPosts, apart,
                    awake, posts, playersBefore, playersAfter, notPlayers, String.join(" / ", firstSaid),
                    String.join(" / ", secondSaid));
            firstSleep.wake(first);
            secondSleep.wake(second);
            boolean released = arena.beds.posts().count() == 0;
            return new Outcome(atPosts && apart && awake && posts == 2
                    && playersBefore == playersAfter && notPlayers && released,
                    detail + Checks.fmt("; posts held after they get up: %d, 0 asked", arena.beds.posts().count()));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never both on guard; first: " + String.join(" / ", firstSaid) + "; second: "
                    + String.join(" / ", secondSaid));
        }
    }
}
