package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.ON_GUARD;
import static dev.hallonia.spike.paper.SleepScene.SET_OFF_FOR_A_BED;
import static dev.hallonia.spike.paper.SleepScene.TO_THE_POST;
import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.feetCell;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;
import static dev.hallonia.spike.paper.SleepScene.standsAtAPostOf;
import static dev.hallonia.spike.paper.SleepScene.verdict;

import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.GuardPosts;
import dev.hallonia.spike.core.MonsterClearance;
import dev.hallonia.spike.paper.SleepScene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.block.Block;
import org.bukkit.entity.Creeper;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;

/**
 * Where a companion goes at night, by the owner's ruling of 2026-12-26 (issue 417, docs/player-heuristics.md,
 * section 9):
 * a free bed within 30 blocks of the owner's bed if the way is safe and no monster is near it; else it stands guard
 * by the owner's bed. What each demands comes from the ruling, not from a run: the bed is 28 blocks from the owner's
 * (further than the old 8, the leash of 16 and the walk's reach of 24); a monster within 10 blocks of the bed or of the
 * companion, the repository's one distance, closes it; one post is one companion's.
 */
final class NightGuardChecks {
    private NightGuardChecks() {
    }

    static List<Check> all() {
        return List.of(new WalksToABedFarOff(), new NoPursuitPastTheLeash(), new MonsterNearTheBed(),
                new MonsterNearTheBodyAsItArrives(), new TwoGuardsTwoPosts());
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
     * Out past the leash on the walk to bed, a mob that is after it and stands 4 to 5 blocks off its way, beyond its
     * reach, is not gone after: the leash yields for the walk to bed only, and a fight out there defends itself
     * within reach. It walks on and lies in the bed. (Within the leash it would close in: the mob is set on it only once
     * it is out.)
     *
     * <p>The mob is a creeper with its thinking off, 11 blocks or more from the body as it sets off and as it lies down,
     * and from the bed, so that no look for monsters sees it. Before each of the companion's ticks the check asks
     * whether it is tempted: the mob alive, after this body, out of its strike reach, in its sight range, and the body
     * past the leash. Unless that was so on some ticks nothing is shown, and the check fails.
     */
    private static final class NoPursuitPastTheLeash extends ScriptedCompanionCheck {
        private static final double SAFE_GAP = 4.0;
        private static final int TEMPTED_FOR = 5;
        /** {@code Fight}'s own two distances: how far off it notices a mob, and how near it strikes. */
        private static final double NOTICED_WITHIN = 10.0;
        private static final double STRUCK_WITHIN = 3.0;
        private Block ownerBed;
        private Block emptyBed;
        private Creeper creeper;
        private double closest = Double.MAX_VALUE;
        private int temptedOn;

        @Override
        public String id() {
            return "sleep_does_not_pursue_past_the_leash";
        }

        @Override
        public String claim() {
            return "Past 16 blocks from its owner on the walk to bed, a mob after it that stands out of its reach is "
                    + "not gone after: the companion walks on, never strikes, never comes within "
                    + "4 blocks of it, and lies in the bed";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, -15, 1, 0, true);
            emptyBed = bed(arena, 13, 1, 0, false);
            creeper = arena.mob(Creeper.class, 0, 5);
            creeper.setAI(false);
            startCompanion(arena, -14, 2);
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
                closest = Math.min(closest, body().getLocation().distance(creeper.getLocation()));
            }
            if (!has(Pose.SLEEPING)) {
                return null;
            }
            boolean inTheBed = liesOnBed(body().getLocation(), emptyBed);
            String detail = Checks.fmt("past the leash, with the mob alive, after it, in its sight range and out of its "
                    + "strike reach, on %d tick(s), %d or more asked; the closest it "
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
     * A creeper with its thinking off is put behind the companion once it has set off, 10 blocks or less from where it
     * lies down from and more than 10 from the bed: as it arrives, the bed is clear and the body is not. It does not lie
     * down, and goes on guard. The look before it sets off is another check's
     * ({@code sleep_goes_on_guard_when_a_monster_is_near_the_bed}).
     */
    private static final class MonsterNearTheBodyAsItArrives extends Scene {
        /** 9.1 to 9.5 blocks from where it stops, in the cell at the foot end; 11.5 from the pillow. */
        private static final double CREEPER_DX = -10.5;
        private Block emptyBed;
        private Creeper creeper;
        private boolean everMarked;
        private boolean turnedDown;
        private boolean staged;
        private double fromTheBed;
        private double fromTheBody;

        @Override
        public String id() {
            return "sleep_goes_on_guard_when_a_monster_is_near_it_at_the_bed";
        }

        @Override
        public String claim() {
            return "With a monster within 10 blocks of the companion, and not of the bed, as it gets to the bed, it "
                    + "does not lie down and stands guard at a post by its owner's bed, awake";
        }

        @Override
        public int timeoutTicks() {
            return 400;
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
            everMarked |= isMarked(emptyBed);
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
            if (!said.contains(ON_GUARD)) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body.getLocation(), ownerBed);
            String detail = Checks.fmt("as it turned the bed down it stood beside it, the monster %.2f blocks along "
                    + "from it, 10 or less asked, and %.2f from the bed, more than 10 asked: %b; on guard at tick %d at "
                    + "a post by its owner's bed: %b; the bed was ever marked: %b; log: %s", fromTheBody, fromTheBed,
                    staged, tick, atAPost, everMarked, log());
            return verdict(staged && atAPost && !everMarked, detail);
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
            return Outcome.fail("never on guard; log: " + log());
        }
    }

    /**
     * Two companions of one owner, no bed to go to, 2 blocks apart on one line to the bed, so that the post nearest each
     * is one cell. Which post each would like best is read from where it stands on the tick it chooses, not from where
     * it was put: the first takes it and the second takes another, each ends in the cell it holds, and neither is
     * beside the bed where the owner gets up. Judged by the posts these two hold, not by a count of all posts: the
     * checks share one book.
     *
     * <p>Neither companion is a player, which is all this check shows of the night's skip: it does not show that a night
     * is skipped, which the game decides by the players asleep and is read from its code, not run.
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
            firstSleep = new Sleep(arena.beds, firstSaid::add);
            secondSleep = new Sleep(arena.beds, secondSaid::add);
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
