package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.GatherStop;
import dev.hallonia.spike.paper.errand.GatherWood;
import dev.hallonia.spike.paper.errand.HarvestCrops;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.workload.WaitingJob;
import dev.hallonia.spike.paper.workload.WorkOutcome;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;

/**
 * Headless checks for the triage of a new order and the backlog: the whole demo companion beside a stand-in
 * owner, given a second order in the middle of a job. Every tree and field here is conjured by command in the
 * headless arena (rule R11: built to be tested on), on flat stone; nothing in a played world is touched. They
 * prove what the server does and what the owner is told. They do not prove what a client draws.
 */
final class TriageChecks {
    private TriageChecks() {
    }

    static List<Check> all() {
        return List.of(
                new CropsOrderMidTree(),
                new FollowMidTree(),
                new FollowMidPlot(false),
                new FollowMidPlot(true),
                new OrderMidPlotInDoubt(Stance.Order.FOLLOW, Stance.Order.HOLD),
                new OrderMidPlotInDoubt(Stance.Order.HOLD, Stance.Order.FOLLOW),
                new ScheduleWithTidyJob(),
                new NinthJobRefused(),
                new DropNamesTheTree(),
                new WaitsOutOfRange(),
                new OwnerWalksOffMidTree(),
                new OwnerFarMidTreeBacklogFull(),
                new OwnerFarMidPlotBacklogFull(),
                new OwnerFarDropsTheNextErrand(),
                new CarriesOnWithTheTree(),
                new CarriesOnWithThePlot(),
                new OwnerMovesBeforeTheTakeUp("triage_owner_leaves_before_the_take_up", true),
                new OwnerMovesBeforeTheTakeUp("triage_owner_comes_back_before_the_take_up", false));
    }

    /** The owner's line when a follow or hold order sets aside a tree it has cut into. */
    static String setAsideMidTree(Block foot) {
        return "Ranger has put gathering wood aside: the oak at " + GatherChecks.GatherCheck.place(foot)
                + " is part cut. /companion resume sends them back, /companion drop forgets it.";
    }

    static final String BACK_TO_WOOD = "Ranger is back to gathering wood.";

    /**
     * (a) A crops order comes on the tick the first log of an oak breaks. The oak is finished first, felled whole
     * and replanted; then gathering wood is set aside and the crops are harvested; then wood is taken up again and
     * fells a second oak to reach its count.
     */
    private static final class CropsOrderMidTree extends GatherChecks.GatherCheck {
        private static final int LOGS = 3;
        private static final int WANTED = 5;
        private static final int FIELD_DZ = -4;
        private static final int SECOND_DX = 8;
        private static final int SECOND_DZ = 4;
        private Block firstFoot;
        private Block secondFoot;
        private List<Block> plots;
        private boolean ordered;
        private boolean taken;
        private int firstStandingWhenCropsStarted = -1;
        private Material firstFootWhenCropsStarted;

        @Override
        public String id() {
            return "triage_crops_mid_tree";
        }

        @Override
        public String claim() {
            return "Given a crops order after the first log of an oak, the demo companion fells that oak whole and replants it,"
                    + " then sets gathering wood aside, harvests the crops, then takes wood up again and reaches its count";
        }

        @Override
        public int timeoutTicks() {
            return 1600;
        }

        @Override
        int wanted() {
            return WANTED;
        }

        @Override
        void scene(Arena arena) {
            firstFoot = plantTree(arena, TREE_DX, 0, LOGS);
            secondFoot = plantTree(arena, SECOND_DX, SECOND_DZ, LOGS);
            plots = GatherChecks.HarvestCheck.plantWheatRow(arena, FIELD_DZ, 7, 7, 7);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 2);
            give(Material.WHEAT_SEEDS, 3);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (!ordered && !breakTicks(fresh, "oak_log").isEmpty()) {
                ordered = true;
                taken = companion.start(new HarvestCrops(plots.size()));
            }
            if (fresh.contains("errand started: gather crops")) {
                firstStandingWhenCropsStarted = logsStanding(firstFoot, LOGS);
                firstFootWhenCropsStarted = firstFoot.getType();
            }
        }

        @Override
        Outcome judge(Arena arena) {
            int replanted = said.indexOf("replanted oak_sapling at " + place(firstFoot));
            int shelved = said.indexOf("errand shelved: gather wood");
            int cropsStarted = said.indexOf("errand started: gather crops");
            int cropsFinished = said.indexOf("errand finished: gather crops");
            int takenUp = said.indexOf("errand taken up again: gather wood");
            boolean inOrder = replanted >= 0 && replanted < shelved && shelved < cropsStarted && cropsStarted < cropsFinished
                    && cropsFinished < takenUp;
            String finishFirst = "Ranger will finish the oak at " + place(firstFoot) + " first, then gather crops.";
            String setAside = "Ranger has put gathering wood aside with ";
            boolean toldSetAside = owner.told().stream()
                    .anyMatch(line -> line.startsWith(setAside) && line.endsWith(" of 5 logs. They go back to it afterwards."));
            List<Integer> ages = GatherChecks.HarvestCheck.agesOf(plots);
            String detail = Checks.fmt("order taken: %b; when the crops started the first oak had %d of %d logs standing and"
                            + " its foot was %s; first oak now %d standing, foot %s; second oak %d standing; wheat ages %s;"
                            + " %d logs in the pack; owner told: %s; log: %s",
                    taken, firstStandingWhenCropsStarted, LOGS, firstFootWhenCropsStarted, logsStanding(firstFoot, LOGS),
                    firstFoot.getType(), logsStanding(secondFoot, LOGS), ages, inPack(Material.OAK_LOG), owner.told(), log());
            return verdict(taken && inOrder && firstStandingWhenCropsStarted == 0
                    && firstFootWhenCropsStarted == Material.OAK_SAPLING && logsStanding(secondFoot, LOGS) == 0
                    && ages.stream().allMatch(age -> age >= 0 && age < 7)
                    && timesSaid("harvest stopped: count reached") == 1 && timesSaid("gather stopped: count reached") == 1
                    && owner.told().contains(finishFirst) && toldSetAside && owner.told().contains(BACK_TO_WOOD), detail);
        }

        @Override
        void tidyUp(Arena arena) {
            GatherChecks.HarvestCheck.drainWheatRow(arena, FIELD_DZ);
        }
    }

    /**
     * (b) Follow on the tick the first log of an oak breaks: it follows at once, the job waits and nothing takes
     * it up, then resume sends it back and it fells the rest of the oak and replants it.
     */
    private static final class FollowMidTree extends GatherChecks.GatherCheck {
        private static final int LOGS = 4;
        private static final int WAIT = 40;
        private Block foot;
        private int followAt = -1;
        private int logsBrokenWhileWaiting;
        private double fromOwnerBeforeResume = -1.0;
        private Material handBeforeResume;
        private int waitingBeforeResume = -1;
        private boolean busyBeforeResume;

        @Override
        public String id() {
            return "triage_follow_mid_tree";
        }

        @Override
        public String claim() {
            return "Told to follow after the first log of an oak, the demo companion puts the axe away and follows at once,"
                    + " the job waits and is not taken up by itself, and resume sends it back to fell the rest and replant";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (followAt < 0 && !breakTicks(fresh, "oak_log").isEmpty()) {
                followAt = tick;
                companion.order(Stance.Order.FOLLOW);
                return;
            }
            if (followAt < 0) {
                return;
            }
            if (tick < followAt + WAIT) {
                logsBrokenWhileWaiting += breakTicks(fresh, "oak_log").size();
            } else if (tick == followAt + WAIT) {
                fromOwnerBeforeResume = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
                handBeforeResume = inHand();
                waitingBeforeResume = companion.workload().waitingJobs();
                busyBeforeResume = companion.workload().hasErrand();
                companion.resume();
            }
        }

        @Override
        Outcome judge(Arena arena) {
            int taken = said.indexOf("errand taken up again: gather wood");
            int logsAsItems = inPack(Material.OAK_LOG) + lyingInArena(arena, Material.OAK_LOG);
            String detail = Checks.fmt("followed at tick %d; while it followed: %d logs broken, on an errand %b, %d waiting,"
                            + " %.1f blocks from its owner, holding %s; oak now %d of %d standing, foot %s; %d logs in the pack"
                            + " or lying; owner told: %s; log: %s",
                    followAt, logsBrokenWhileWaiting, busyBeforeResume, waitingBeforeResume, fromOwnerBeforeResume,
                    handBeforeResume, logsStanding(foot, LOGS), LOGS, foot.getType(), logsAsItems, owner.told(), log());
            boolean waited = logsBrokenWhileWaiting == 0 && !busyBeforeResume && waitingBeforeResume == 1
                    && fromOwnerBeforeResume <= 4.0 && handBeforeResume == Material.IRON_SWORD
                    && timesSaid("errand shelved: gather wood") == 1 && timesSaid("errand taken up again") == 1;
            boolean finished = taken > said.indexOf("errand shelved: gather wood") && logsStanding(foot, LOGS) == 0
                    && foot.getType() == Material.OAK_SAPLING && logsAsItems == LOGS;
            List<String> told = owner.told();
            boolean toldInOrder = told.size() == 3 && told.get(0).equals(setAsideMidTree(foot)) && told.get(1).equals(BACK_TO_WOOD);
            return verdict(waited && finished && toldInOrder, detail);
        }
    }

    /**
     * (c) A crops order while it walks to an oak and has cut nothing: the job in hand is tidy, so it is set
     * aside at once and the crops start in the same tick; when they are done, wood is taken up again and fells the oak.
     */
    private static final class ScheduleWithTidyJob extends GatherChecks.GatherCheck {
        private static final int LOGS = 3;
        private static final int FIELD_DZ = -4;
        private Block foot;
        private List<Block> plots;
        private boolean ordered;
        private boolean taken;

        @Override
        public String id() {
            return "triage_schedule_tidy";
        }

        @Override
        public String claim() {
            return "Given a crops order while it walks to an oak and has cut nothing, the demo companion sets gathering wood"
                    + " aside at once and starts the crops in the same tick, then takes wood up again and fells the oak";
        }

        @Override
        public int timeoutTicks() {
            return 1200;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            plots = GatherChecks.HarvestCheck.plantWheatRow(arena, FIELD_DZ, 7, 7);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
            give(Material.WHEAT_SEEDS, 2);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (!ordered && fresh.stream().anyMatch(line -> line.startsWith("going to the oak tree"))) {
                ordered = true;
                taken = companion.start(new HarvestCrops(plots.size()));
            }
        }

        @Override
        Outcome judge(Arena arena) {
            int shelved = said.indexOf("errand shelved: gather wood");
            int cropsStarted = said.indexOf("errand started: gather crops");
            int firstLog = indexStarting("broke oak_log");
            int takenUp = said.indexOf("errand taken up again: gather wood");
            String setAside = "Ranger has put gathering wood aside with 0 of 3 logs. They go back to it afterwards.";
            String detail = Checks.fmt("order taken: %b; oak now %d of %d standing, foot %s; wheat ages %s; owner told: %s; log: %s",
                    taken, logsStanding(foot, LOGS), LOGS, foot.getType(), GatherChecks.HarvestCheck.agesOf(plots),
                    owner.told(), log());
            return verdict(taken && shelved >= 0 && cropsStarted == shelved + 1 && firstLog > takenUp
                    && takenUp > said.indexOf("errand finished: gather crops") && logsStanding(foot, LOGS) == 0
                    && foot.getType() == Material.OAK_SAPLING && timesSaid("harvest stopped: count reached") == 1
                    && timesSaid("gather stopped: count reached") == 1 && owner.told().contains(setAside)
                    && owner.told().contains(BACK_TO_WOOD), detail);
        }

        private int indexStarting(String start) {
            for (int i = 0; i < said.size(); i++) {
                if (said.get(i).startsWith(start)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        void tidyUp(Arena arena) {
            GatherChecks.HarvestCheck.drainWheatRow(arena, FIELD_DZ);
        }
    }

    /** A stand-in for an errand the owner gave: it never finishes and is never in the middle of anything. */
    private static final class Chore implements Errand {
        private final int number;

        Chore(int number) {
            this.number = number;
        }

        @Override
        public String name() {
            return "chore " + number;
        }

        /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public String doing() {
            return "doing chore " + number;
        }

        @Override
        public boolean tick(Worker worker) {
            return true;
        }
    }

    /**
     * (d) Ten errands given one after another, each setting the last aside: eight wait, the ninth is in hand,
     * and the tenth is refused because it would make a ninth waiting. A follow order then ends the job in hand
     * early, since there is no room left to set it aside.
     */
    private static final class NinthJobRefused extends ScriptedCompanionCheck {
        private static final int ORDERS_AT = 5;
        private static final int FOLLOW_AT = 10;
        private static final int LIST_AT = 12;
        private static final int VERDICT_AT = 15;
        private final List<Boolean> taken = new ArrayList<>();
        private int waitingAfterOrders;
        private String toldAfterOrders = "";
        private boolean busyAfterOrders;

        @Override
        public String id() {
            return "triage_ninth_refused";
        }

        @Override
        public String claim() {
            return "With eight jobs waiting, the demo companion refuses an errand that would make a ninth, and names"
                    + " /companion backlog and /companion drop; a follow order then ends the job in hand early and says so";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ORDERS_AT) {
                for (int number = 1; number <= 10; number++) {
                    taken.add(companion.start(new Chore(number)));
                }
                waitingAfterOrders = companion.workload().waitingJobs();
                toldAfterOrders = owner.told().getLast();
                busyAfterOrders = companion.workload().hasErrand();
            }
            if (tick == FOLLOW_AT) {
                companion.order(Stance.Order.FOLLOW);
            }
            if (tick == LIST_AT) {
                companion.workload().tellBacklog();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String refused = "Ranger already has 8 jobs waiting, so they will not take on another."
                    + " /companion backlog lists them, /companion drop forgets them.";
            String stopped = "Ranger already has 8 jobs waiting, so they have stopped doing chore 9 for good.";
            List<String> told = owner.told();
            List<String> listed = told.subList(told.size() - 9, told.size());
            boolean listedInOrder = listed.getFirst().equals("Ranger has 8 jobs waiting, oldest first:");
            for (int number = 1; number <= 8; number++) {
                listedInOrder &= listed.get(number).equals(number + ". Doing chore " + number + ".");
            }
            String detail = Checks.fmt("taken: %s; after the orders %d waiting, on an errand %b, last told: %s; at the end"
                            + " %d waiting, on an errand %b, order %s; owner told: %s; log: %s",
                    taken, waitingAfterOrders, busyAfterOrders, toldAfterOrders, companion.workload().waitingJobs(),
                    companion.workload().hasErrand(), companion.order(), told, log());
            return verdict(taken.subList(0, 9).stream().allMatch(Boolean::booleanValue) && !taken.get(9)
                    && waitingAfterOrders == 8 && busyAfterOrders && toldAfterOrders.equals(refused)
                    && timesSaid("errand started: chore 10") == 0 && timesSaid("errand ended early: chore 9") == 1
                    && told.contains(stopped) && companion.workload().waitingJobs() == 8
                    && !companion.workload().hasErrand()
                    && companion.order() == Stance.Order.FOLLOW && listedInOrder, detail);
        }
    }

    /**
     * (e) Follow after the first log of an oak, then drop: the owner hears that nothing will finish the part-cut
     * oak, and where it is. Afterwards nothing waits, so resume and backlog say so, and the oak stays as it was.
     */
    private static final class DropNamesTheTree extends ScriptedCompanionCheck {
        private static final int LOGS = 4;
        private static final int START_AT = 5;
        private static final int AFTER_FOLLOW = 10;
        private static final int VERDICT_AFTER = 20;
        private Block foot;
        private int followAt = -1;
        private int waitingAfterDrop = -1;
        private int standingAtDrop = -1;

        @Override
        public String id() {
            return "triage_drop_names_tree";
        }

        @Override
        public String claim() {
            return "With gathering wood set aside on a part-cut oak, /companion drop forgets it and tells the owner that"
                    + " nothing will finish that oak and where it is; resume and backlog then say nothing waits";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            GatherChecks.GatherCheck.removeItems(arena);
            foot = GatherChecks.GatherCheck.plantTree(arena, GatherChecks.GatherCheck.TREE_DX, 0, LOGS);
            startCompanion(arena, OWNER_DX, 0);
            companion.pack().getInventory().addItem(new ItemStack(Material.IRON_AXE), new ItemStack(Material.OAK_SAPLING));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == START_AT) {
                companion.start(new GatherWood(LOGS));
            }
            if (followAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("broke oak_log"))) {
                followAt = tick;
                companion.order(Stance.Order.FOLLOW);
            }
            if (followAt < 0) {
                return null;
            }
            if (tick == followAt + AFTER_FOLLOW) {
                standingAtDrop = GatherChecks.GatherCheck.logsStanding(foot, LOGS);
                companion.workload().drop();
                waitingAfterDrop = companion.workload().waitingJobs();
                companion.resume();
                companion.workload().tellBacklog();
            }
            if (tick < followAt + VERDICT_AFTER) {
                return null;
            }
            // The loop contract's section 3, outcome nothing_waiting, word for word.
            String nothingWaits = "Nothing waits: Ranger has no jobs set aside.";
            String dropped = "Ranger has forgotten 1 waiting job. Nothing will finish the oak at "
                    + GatherChecks.GatherCheck.place(foot) + ", which is part cut.";
            List<String> told = owner.told();
            String detail = Checks.fmt("%d of %d logs standing when dropped, %d now; %d waiting after the drop; owner told: %s;"
                            + " log: %s",
                    standingAtDrop, LOGS, GatherChecks.GatherCheck.logsStanding(foot, LOGS), waitingAfterDrop, told, log());
            GatherChecks.GatherCheck.removeItems(arena);
            return verdict(standingAtDrop == LOGS - 1 && GatherChecks.GatherCheck.logsStanding(foot, LOGS) == LOGS - 1
                    && waitingAfterDrop == 0 && timesSaid("backlog dropped: 1 waiting") == 1
                    && timesSaid("errand taken up again") == 0 && !companion.workload().hasErrand()
                    && told.equals(List.of(setAsideMidTree(foot), dropped, nothingWaits, nothingWaits)),
                    detail);
        }
    }

    /**
     * Follow on the tick after a wheat plant breaks, before its seed is planted (issue 60, heuristic F2). The seed goes
     * back first; then the job goes on the backlog with the second plant still ripe, and the companion follows. With
     * work given after the follow, on the same tick, the last word counts: that work starts once the seed is back.
     */
    private static final class FollowMidPlot extends ScriptedCompanionCheck {
        private static final int WANTED = 2;
        private static final int RIPE = 7;
        private static final int START_AT = 5;
        /** Counted from the job's setting aside, so that the time the drops take to collect is not in it. */
        private static final int TIME_TO_FOLLOW = 40;
        private final boolean workAfterwards;
        private List<Block> plots;
        private int followAt = -1;
        private int setAsideAt = -1;
        private boolean weighed;
        private boolean busyAfterWait;
        private int waitingAfterWait = -1;
        private double fromOwnerAfterWait = -1.0;

        FollowMidPlot(boolean workAfterwards) {
            this.workAfterwards = workAfterwards;
        }

        @Override
        public String id() {
            return workAfterwards ? "triage_follow_then_work_mid_plot" : "triage_follow_mid_plot";
        }

        @Override
        public String claim() {
            if (workAfterwards) {
                return "Told to follow and then given work on the tick after a wheat plant breaks, the demo companion"
                        + " plants its seed back first, then puts gathering crops on the backlog and starts that work";
            }
            return "Told to follow on the tick after a wheat plant breaks, the demo companion plants its seed back"
                    + " first, then puts gathering crops on the backlog and follows, and the owner is told it finishes"
                    + " the plot first";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            GatherChecks.GatherCheck.removeItems(arena);
            plots = GatherChecks.HarvestCheck.plantWheat(arena, RIPE, RIPE);
            startCompanion(arena, OWNER_DX, 0);
            CraftChecks.give(companion, Map.of(Material.WHEAT_SEEDS, 3)); // Wheat can drop none.
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == START_AT) {
                companion.order(Stance.Order.HOLD); // Not the order they begin with, so that a lost follow shows.
                companion.start(new HarvestCrops(WANTED));
            }
            if (followAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("broke wheat"))) {
                followAt = tick;
                weighed = companion.order(Stance.Order.FOLLOW).map(WorkOutcome::outcome)
                        .filter(outcome -> outcome == dev.hallonia.spike.core.loop.Outcome.STARTS_AFTER_UNIT)
                        .isPresent() && (!workAfterwards || companion.start(new Chore(1)));
            }
            if (setAsideAt < 0 && firstSaid("errand shelved: gather crops") >= 0) {
                setAsideAt = tick;
            }
            if (followAt < 0 || setAsideAt < 0 || tick < setAsideAt + TIME_TO_FOLLOW) {
                return null;
            }
            busyAfterWait = companion.workload().hasErrand();
            waitingAfterWait = companion.workload().waitingJobs();
            fromOwnerAfterWait = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            List<Integer> ages = GatherChecks.HarvestCheck.agesOf(plots);
            List<String> told = owner.told();
            int replanted = firstSaid("replanted the wheat at ");
            int shelved = said.indexOf("errand shelved: gather crops");
            String detail = Checks.fmt("order weighed: %b, at tick %d; replanted at log index %d, shelved at %d;"
                            + " wheat ages %s; on an errand %b, %d waiting, %.1f blocks from its owner; owner told: %s;"
                            + " log: %s",
                    weighed, followAt, replanted, shelved, ages, busyAfterWait, waitingAfterWait, fromOwnerAfterWait,
                    told, log());
            boolean toldFirst = told.size() == (workAfterwards ? 3 : 2)
                    && told.get(0).startsWith("Ranger will finish the wheat plot at ")
                    && told.get(0).endsWith(" first, then follow.")
                    && (!workAfterwards || told.get(1).endsWith(" first, then chore 1."))
                    && told.getLast().startsWith("Ranger has put gathering crops aside");
            boolean plantedBeforeFollowing = replanted >= 0 && replanted < shelved && timesSaid("replanted") == 1
                    && ages.stream().filter(age -> age >= 0 && age < RIPE).count() == 1 && ages.contains(RIPE);
            tidyUp(arena);
            boolean last = workAfterwards
                    ? busyAfterWait && shelved < firstSaid("errand started: chore 1")
                    : !busyAfterWait && fromOwnerAfterWait <= 4.0;
            return verdict(weighed && toldFirst && plantedBeforeFollowing && last && waitingAfterWait == 1
                    && companion.order() == Stance.Order.FOLLOW && timesSaid("errand shelved: gather crops") == 1,
                    detail);
        }

        /** The index in the log of the first line that starts like this, or -1. */
        private int firstSaid(String start) {
            for (int index = 0; index < said.size(); index++) {
                if (said.get(index).startsWith(start)) {
                    return index;
                }
            }
            return -1;
        }

        private void tidyUp(Arena arena) {
            GatherChecks.HarvestCheck.drainWheatRow(arena, 0);
            GatherChecks.GatherCheck.removeItems(arena);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            tidyUp(arena);
            String missing = followAt < 0 ? "no follow was given" : "gathering crops was not set aside";
            return Outcome.fail(missing + " within " + timeoutTicks() + " ticks; log: " + log());
        }
    }

    /**
     * Issue 450: a plant is broken and its seed not planted back, a move goes wrong for good, and the owner orders the
     * other stance before the next tick. There is no plot to finish then, so the order is not put off behind it.
     */
    private static final class OrderMidPlotInDoubt extends ScriptedCompanionCheck {
        private static final int RIPE = 7;
        private static final int START_AT = 5;
        private static final int LOOK_AFTER = 40;
        private static final int SEEDS = 3;
        private static final String NOTHING_WAITS = "Nothing waits: Ranger has no jobs set aside.";
        private final Stance.Order from;
        private final Stance.Order to;
        private List<Block> plots;
        private int orderedAt = -1;
        private boolean midPlot;
        private String outcome = "none";
        private boolean obeyedAtOnce;
        private List<String> told = List.of();
        private int seedsThen;

        OrderMidPlotInDoubt(Stance.Order from, Stance.Order to) {
            this.from = from;
            this.to = to;
        }

        @Override
        public String id() {
            return "triage_" + to.word() + "_mid_plot_with_items_in_doubt_is_obeyed_at_once";
        }

        @Override
        public String claim() {
            return "On " + from.word() + ", a wheat plant broken and its seed not yet planted back, items in doubt, and"
                    + " " + to.word() + " ordered before the next tick: done at once, with no word of a plot to finish"
                    + " first; backlog and drop then say that nothing waits; 40 ticks later the order stands, no job is"
                    + " in hand or waiting, no seed was planted and the seeds in the pack are as many";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            GatherChecks.GatherCheck.removeItems(arena);
            plots = GatherChecks.HarvestCheck.plantWheat(arena, RIPE, RIPE);
            startCompanion(arena, OWNER_DX, 0);
            CraftChecks.give(companion, Map.of(Material.WHEAT_SEEDS, SEEDS)); // Wheat can drop none.
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == START_AT) {
                companion.order(from);
                companion.start(new HarvestCrops(2));
            }
            if (orderedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("broke wheat"))) {
                orderedAt = tick;
                orderInDoubt();
            }
            if (orderedAt < 0 || tick < orderedAt + LOOK_AFTER) {
                return null;
            }
            boolean noJob = !companion.workload().hasErrand() && companion.workload().waitingJobs() == 0;
            int seeds = seedsInPack();
            List<Integer> ages = GatherChecks.HarvestCheck.agesOf(plots);
            tidyUp(arena);
            boolean pass = midPlot && outcome.equals("DONE") && obeyedAtOnce && companion.order() == to && noJob
                    && told.equals(List.of(NOTHING_WAITS, NOTHING_WAITS)) && timesSaid("replanted") == 0
                    && seeds == seedsThen;
            return verdict(pass, Checks.fmt("mid plot %b; the order's outcome %s, obeyed at once %b, the order now %s;"
                    + " no job in hand or waiting %b; the owner heard from the order on %s; replanted %d times, seeds"
                    + " %d then and %d now, wheat ages %s; log: %s", midPlot, outcome, obeyedAtOnce, companion.order(),
                    noJob, told, timesSaid("replanted"), seedsThen, seeds, ages, log()));
        }

        private void orderInDoubt() {
            midPlot = companion.workload().inHand().flatMap(Errand::partDone).filter(Errand.PartDone::seedToPlant)
                    .isPresent();
            seedsThen = seedsInPack();
            OneMoveChecks.putInDoubt(companion.pack());
            int before = owner.told().size();
            outcome = companion.order(to).map(done -> done.outcome().name()).orElse("not weighed");
            obeyedAtOnce = companion.order() == to && !companion.workload().hasErrand();
            companion.workload().tellBacklog();
            companion.workload().drop();
            told = List.copyOf(owner.told().subList(before, owner.told().size()));
        }

        private int seedsInPack() {
            return Arrays.stream(companion.pack().getInventory().getStorageContents())
                    .filter(item -> item != null && item.getType() == Material.WHEAT_SEEDS)
                    .mapToInt(ItemStack::getAmount).sum();
        }

        private void tidyUp(Arena arena) {
            GatherChecks.HarvestCheck.drainWheatRow(arena, 0);
            GatherChecks.GatherCheck.removeItems(arena);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            tidyUp(arena);
            return Outcome.fail("no wheat plant was broken within " + timeoutTicks() + " ticks; log: " + log());
        }
    }

    /**
     * Its owner walks 20 blocks off on the tick the first log of an oak breaks. The oak is half done, so the job is
     * set aside on the next tick, not dropped, and it follows. It does not go back by itself, even when its owner
     * comes back; resume sends it back, and it fells the rest and replants.
     */
    private static final class OwnerWalksOffMidTree extends GatherChecks.GatherCheck {
        private static final int LOGS = 4;
        private static final int TREE_AT_DX = 8;
        private static final double OWNER_STARTS_DX = -2.0;
        private static final double OWNER_LEAVES_TO_DX = -12.0;
        private static final double OWNER_COMES_BACK_TO_DX = 0.0;
        private static final int BACK_AFTER = 80;
        private static final int RESUME_AFTER = 110;
        private Block foot;
        private int leftAt = -1;
        private int setAsideAt = -1;
        private int standingWhenSetAside = -1;
        private double fromOwnerWhenSetAside = -1.0;
        private double fromOwnerBeforeBack = -1.0;
        private Material handBeforeBack;
        private int takenUpBeforeResume = -1;

        @Override
        public String id() {
            return "triage_owner_far_mid_tree";
        }

        @Override
        public String claim() {
            return "When its owner walks more than 16 blocks away after the first log of an oak, the demo companion sets the"
                    + " job aside on the next tick instead of dropping it, follows, does not go back by itself, and finishes"
                    + " the oak when sent back";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_AT_DX, 0, LOGS);
            startCompanion(arena, OWNER_STARTS_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (leftAt < 0 && !breakTicks(fresh, "oak_log").isEmpty()) {
                leftAt = tick;
                owner.moveTo(arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X));
                return;
            }
            if (leftAt < 0) {
                return;
            }
            if (setAsideAt < 0 && fresh.contains("errand shelved: gather wood")) {
                setAsideAt = tick;
                standingWhenSetAside = logsStanding(foot, LOGS);
                fromOwnerWhenSetAside = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            }
            if (tick == leftAt + BACK_AFTER) {
                fromOwnerBeforeBack = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
                handBeforeBack = inHand();
                owner.moveTo(arena.at(OWNER_COMES_BACK_TO_DX, 0, Arena.FACING_PLUS_X));
            }
            if (tick == leftAt + RESUME_AFTER) {
                takenUpBeforeResume = timesSaid("errand taken up again");
                companion.resume();
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String setAside = "Ranger has put gathering wood aside: you are more than 16 blocks away, and the"
                    + " oak at " + place(foot) + " is part cut. /companion resume sends them back, /companion drop forgets it.";
            String detail = Checks.fmt("owner left at tick %d; set aside at tick %d, %.1f blocks from its owner, %d of %d logs"
                            + " standing; %.1f blocks from its owner %d ticks later, holding %s; taken up before resume: %d;"
                            + " oak now %d standing, foot %s; owner told: %s; log: %s",
                    leftAt, setAsideAt, fromOwnerWhenSetAside, standingWhenSetAside, LOGS, fromOwnerBeforeBack, BACK_AFTER,
                    handBeforeBack, takenUpBeforeResume, logsStanding(foot, LOGS), foot.getType(), owner.told(), log());
            return verdict(setAsideAt == leftAt + 1 && fromOwnerWhenSetAside > WorkArea.LEASH
                    && standingWhenSetAside == LOGS - 1 && fromOwnerBeforeBack <= 4.0 && handBeforeBack == Material.IRON_SWORD
                    && takenUpBeforeResume == 0 && timesSaid("gather stopped: owner too far") == 0
                    && !owner.told().isEmpty() && owner.told().getFirst().equals(setAside)
                    && owner.told().contains(BACK_TO_WOOD) && logsStanding(foot, LOGS) == 0
                    && foot.getType() == Material.OAK_SAPLING, detail);
        }
    }

    /**
     * Eight errands wait, the most the backlog holds, when a gathering errand is in the middle of a unit and its owner
     * walks more than 16 blocks off (E-06, section 5, row 3). With no room to set the job aside it is stopped for good
     * by the errand's own owner-far stop: its stop line with the tally, on the next tick, and nothing goes on the
     * backlog. The waiting errands are stand-ins ({@link Chore}) given by the check, as {@code triage_ninth_refused}
     * gives them; the oak and the wheat are conjured as for every other check here.
     */
    private abstract static class OwnerFarWithBacklogFull extends GatherChecks.GatherCheck {
        private static final int CHORES_AT = 3;
        private final List<Boolean> choresTaken = new ArrayList<>();
        private int waitingWhenStarted = -1;
        private int leftAt = -1;
        private boolean midUnitWhenLeft;
        private int stoppedAt = -1;
        private int waitingAtStop = -1;
        private double fromOwnerAtStop = -1.0;

        /** The start of the line it logs on the tick it breaks the first block of the unit. */
        abstract String breakLine();

        /** Where the owner walks to: more than 16 blocks from where the companion works. */
        abstract Location ownerWalksTo(Arena arena);

        /** The start of its stop line in the log, for example "gather stopped". */
        abstract String stopWord();

        /** The whole stop line in its log, with the tally. */
        abstract String stopLog();

        /** The whole line its owner hears when it stops, with the tally. */
        abstract String stopLine();

        /** The unit as it was when it stopped, for the detail, and whether that is as the claim says. */
        abstract String unitAtStop();

        abstract boolean unitLeftAsItWas();

        @Override
        final void watch(Arena arena, int tick, List<String> fresh) {
            if (tick == CHORES_AT) {
                for (int number = 1; number <= Backlog.MOST_WAITING; number++) {
                    choresTaken.add(companion.start(new Chore(number)));
                }
            }
            if (waitingWhenStarted < 0 && fresh.stream().anyMatch(line -> line.startsWith("errand started: gather"))) {
                waitingWhenStarted = companion.workload().waitingJobs();
            }
            if (leftAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(breakLine()))) {
                leftAt = tick;
                midUnitWhenLeft = companion.workload().inHand().flatMap(Errand::partDone).isPresent();
                owner.moveTo(ownerWalksTo(arena));
            }
            if (stoppedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(stopWord()))) {
                stoppedAt = tick;
                waitingAtStop = companion.workload().waitingJobs();
                fromOwnerAtStop = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            }
        }

        @Override
        final Outcome judge(Arena arena) {
            String name = errand().name();
            List<String> told = owner.told();
            List<String> stops = said.stream().filter(line -> line.startsWith(stopWord())).toList();
            String detail = Checks.fmt("chores taken: %s; %d waiting when it started; owner left at tick %d, mid-unit %b;"
                            + " stopped at tick %d, %.1f blocks from its owner, %d waiting; %s; owner told: %s; log: %s",
                    choresTaken, waitingWhenStarted, leftAt, midUnitWhenLeft, stoppedAt, fromOwnerAtStop, waitingAtStop,
                    unitAtStop(), told, log());
            boolean choresWait = choresTaken.size() == Backlog.MOST_WAITING
                    && choresTaken.stream().allMatch(Boolean::booleanValue) && waitingWhenStarted == Backlog.MOST_WAITING;
            boolean stoppedWithItsOwnLine = stoppedAt == leftAt + 1 && fromOwnerAtStop > WorkArea.LEASH
                    && stops.equals(List.of(stopLog())) && !told.isEmpty() && told.getLast().equals(stopLine())
                    && told.size() == Backlog.MOST_WAITING + 1;
            boolean nothingSetAside = waitingAtStop == Backlog.MOST_WAITING && timesSaid("errand shelved: " + name) == 0
                    && timesSaid("errand ended early: " + name) == 0;
            return verdict(choresWait && midUnitWhenLeft && stoppedWithItsOwnLine && nothingSetAside
                    && unitLeftAsItWas(), detail);
        }
    }

    /**
     * Row 3 for gathering wood, staged as {@code triage_owner_far_mid_tree} but with the backlog full: on the tick the
     * first log of an oak breaks, the owner walks off to more than 16 blocks from the companion at the oak.
     */
    private static final class OwnerFarMidTreeBacklogFull extends OwnerFarWithBacklogFull {
        private static final int LOGS = 4;
        private static final int TREE_AT_DX = 8;
        private static final double OWNER_STARTS_DX = -2.0;
        private static final double OWNER_LEAVES_TO_DX = -12.0;
        private Block foot;

        @Override
        public String id() {
            return "triage_owner_far_mid_tree_backlog_full";
        }

        @Override
        public String claim() {
            return "With eight jobs waiting, when its owner walks more than 16 blocks away after the first log of an oak, the"
                    + " demo companion stops gathering wood on the next tick with its owner-far stop line and tally, and puts"
                    + " nothing on the backlog";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_AT_DX, 0, LOGS);
            startCompanion(arena, OWNER_STARTS_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        String breakLine() {
            return "broke oak_log";
        }

        @Override
        Location ownerWalksTo(Arena arena) {
            return arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X);
        }

        @Override
        String stopWord() {
            return GatherStop.stoppedPrefix(GatherStop.GATHER_WORD);
        }

        /**
         * The log it cut lies where it fell: a dropped item waits 10 ticks before it can be picked up
         * ({@link dev.hallonia.spike.paper.errand.Pickup}).
         */
        @Override
        String stopLog() {
            return "gather stopped: owner too far; 0 logs gathered, 1 left lying";
        }

        @Override
        String stopLine() {
            return "Ranger has stopped gathering wood: you are more than 16 blocks away. They picked up 0 logs."
                    + " They cut 1 more that they had to leave lying. They left 3 logs standing in a tree they cut.";
        }

        @Override
        String unitAtStop() {
            return Checks.fmt("oak %d of %d standing, foot %s", logsStanding(foot, LOGS), LOGS, foot.getType());
        }

        @Override
        boolean unitLeftAsItWas() {
            return logsStanding(foot, LOGS) == LOGS - 1;
        }
    }

    /**
     * Row 3 for gathering crops: the owner walks off on the tick the first wheat plant breaks, while it is in the
     * collect step, between harvesting the plot and planting it again.
     */
    private static final class OwnerFarMidPlotBacklogFull extends OwnerFarWithBacklogFull {
        private static final int RIPE = 7;
        private static final double OWNER_LEAVES_TO_DX = -20.0;
        private List<Block> plots;

        @Override
        public String id() {
            return "triage_owner_far_mid_plot_backlog_full";
        }

        @Override
        public String claim() {
            return "With eight jobs waiting, when its owner walks more than 16 blocks away after it harvests a wheat plot and"
                    + " before it plants it again, the demo companion stops gathering crops on the next tick with its owner-far"
                    + " stop line and tally, and puts nothing on the backlog";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        int wanted() {
            return 2;
        }

        @Override
        Errand errand() {
            return new HarvestCrops(wanted());
        }

        @Override
        void scene(Arena arena) {
            plots = GatherChecks.HarvestCheck.plantWheat(arena, RIPE, RIPE);
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        String breakLine() {
            return "broke wheat";
        }

        @Override
        Location ownerWalksTo(Arena arena) {
            return arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X);
        }

        @Override
        String stopWord() {
            return GatherStop.stoppedPrefix(GatherStop.HARVEST_WORD);
        }

        @Override
        String stopLog() {
            return "harvest stopped: owner too far; 1 plant harvested";
        }

        @Override
        String stopLine() {
            return "Ranger has stopped gathering crops: you are more than 16 blocks away. They harvested 1 plant.";
        }

        @Override
        String unitAtStop() {
            return Checks.fmt("wheat ages %s (were [7, 7])", GatherChecks.HarvestCheck.agesOf(plots));
        }

        /** One plot harvested and not planted again (no wheat block, age -1), the other still ripe. */
        @Override
        boolean unitLeftAsItWas() {
            List<Integer> ages = GatherChecks.HarvestCheck.agesOf(plots);
            return ages.stream().filter(age -> age == -1).count() == 1 && ages.contains(RIPE)
                    && timesSaid("replanted") == 0;
        }

        @Override
        void tidyUp(Arena arena) {
            GatherChecks.HarvestCheck.drainWheatRow(arena, 0);
        }
    }

    /**
     * The companion does what its table answers for a far owner (issue 122): this one's table answers "carry on" for
     * every job, where the core's would set a job in the middle of a unit aside (row 2) or stop it (row 3). The
     * gathering errand then goes by its own rule (row 3a): it finishes the unit it has begun, although its owner is
     * far, and stops for the far owner before it begins another. The table is the check's own; in play every companion
     * has the core's.
     */
    private abstract static class CarriesOnFarFromItsOwner extends GatherChecks.GatherCheck {
        private int leftAt = -1;
        private boolean midUnitWhenLeft;
        private int stoppedAt = -1;
        private double fromOwnerAtStop = -1.0;

        /** The start of the line it logs on the tick it breaks the first block of the unit. */
        abstract String breakLine();

        /** Where the owner walks to: more than 16 blocks from where the companion works. */
        abstract Location ownerWalksTo(Arena arena);

        /** The start of its stop line in the log, for example "gather stopped". */
        abstract String stopWord();

        /** The unit as it is at the verdict, for the detail, and whether it was finished and no other begun. */
        abstract String unit();

        abstract boolean onlyThatUnitFinished();

        @Override
        final CompanionEvents.Table table() {
            return (event, state) -> event == CompanionEvents.Event.OWNER_FAR
                    ? CompanionEvents.Decision.CARRY_ON
                    : CompanionEvents.TABLE.decide(event, state);
        }

        @Override
        final void watch(Arena arena, int tick, List<String> fresh) {
            if (leftAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(breakLine()))) {
                leftAt = tick;
                midUnitWhenLeft = companion.workload().inHand().flatMap(Errand::partDone).isPresent();
                owner.moveTo(ownerWalksTo(arena));
            }
            if (stoppedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(stopWord()))) {
                stoppedAt = tick;
                fromOwnerAtStop = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            }
        }

        @Override
        final Outcome judge(Arena arena) {
            List<String> stops = said.stream().filter(line -> line.startsWith(stopWord())).toList();
            String detail = Checks.fmt("owner left at tick %d, mid-unit %b; stopped at tick %d, %.1f blocks from its"
                            + " owner, stop lines %s; %s; set aside %d time(s); owner told: %s; log: %s",
                    leftAt, midUnitWhenLeft, stoppedAt, fromOwnerAtStop, stops, unit(), timesSaid("errand shelved"),
                    owner.told(), log());
            boolean stoppedForTheFarOwner = fromOwnerAtStop > WorkArea.LEASH && stops.size() == 1
                    && stops.getFirst().startsWith(stopWord() + ": owner too far; ");
            return verdict(midUnitWhenLeft && onlyThatUnitFinished() && stoppedForTheFarOwner
                    && timesSaid("errand shelved") == 0, detail);
        }
    }

    /** One log more is wanted than the oak has, so that the count does not end the errand with the tree. */
    private static final class CarriesOnWithTheTree extends CarriesOnFarFromItsOwner {
        private static final int LOGS = 4;
        private static final int TREE_AT_DX = 8;
        private static final double OWNER_STARTS_DX = -2.0;
        private static final double OWNER_LEAVES_TO_DX = -12.0;
        private Block foot;

        @Override
        public String id() {
            return "triage_owner_far_mid_tree_carries_on_if_the_table_says_so";
        }

        @Override
        public String claim() {
            return "Given a table that answers \"carry on\" for a far owner, the demo companion whose owner walks more"
                    + " than 16 blocks away after the first log of an oak fells and replants that oak, and then stops"
                    + " for the far owner";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        int wanted() {
            return LOGS + 1;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_AT_DX, 0, LOGS);
            startCompanion(arena, OWNER_STARTS_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        String breakLine() {
            return "broke oak_log";
        }

        @Override
        Location ownerWalksTo(Arena arena) {
            return arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X);
        }

        @Override
        String stopWord() {
            return GatherStop.stoppedPrefix(GatherStop.GATHER_WORD);
        }

        @Override
        String unit() {
            return Checks.fmt("oak %d of %d standing, foot %s", logsStanding(foot, LOGS), LOGS, foot.getType());
        }

        @Override
        boolean onlyThatUnitFinished() {
            return logsStanding(foot, LOGS) == 0 && foot.getType() == Material.OAK_SAPLING;
        }
    }

    /** The same between harvesting a wheat plot and planting it again, with a second ripe plant that stays as it is. */
    private static final class CarriesOnWithThePlot extends CarriesOnFarFromItsOwner {
        private static final int RIPE = 7;
        private static final double OWNER_LEAVES_TO_DX = -20.0;
        private List<Block> plots;

        @Override
        public String id() {
            return "triage_owner_far_mid_plot_carries_on_if_the_table_says_so";
        }

        @Override
        public String claim() {
            return "Given a table that answers \"carry on\" for a far owner, the demo companion whose owner walks more"
                    + " than 16 blocks away after it harvests a wheat plot plants that plot again, and then stops for"
                    + " the far owner with the next plant still ripe";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        int wanted() {
            return 2;
        }

        @Override
        Errand errand() {
            return new HarvestCrops(wanted());
        }

        /** With a seed in the pack, as a wheat plant can drop none. */
        @Override
        void scene(Arena arena) {
            plots = GatherChecks.HarvestCheck.plantWheat(arena, RIPE, RIPE);
            startCompanion(arena, OWNER_DX, 0);
            give(Material.WHEAT_SEEDS, 1);
        }

        @Override
        String breakLine() {
            return "broke wheat";
        }

        @Override
        Location ownerWalksTo(Arena arena) {
            return arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X);
        }

        @Override
        String stopWord() {
            return GatherStop.stoppedPrefix(GatherStop.HARVEST_WORD);
        }

        @Override
        String unit() {
            return Checks.fmt("wheat ages %s (were [7, 7]), replanted %d time(s)",
                    GatherChecks.HarvestCheck.agesOf(plots), timesSaid("replanted the wheat"));
        }

        @Override
        boolean onlyThatUnitFinished() {
            List<Integer> ages = GatherChecks.HarvestCheck.agesOf(plots);
            return timesSaid("replanted the wheat") == 1 && ages.contains(RIPE)
                    && ages.stream().anyMatch(age -> age >= 0 && age < RIPE);
        }

        @Override
        void tidyUp(Arena arena) {
            GatherChecks.HarvestCheck.drainWheatRow(arena, 0);
        }
    }

    /**
     * E-06, section 5, row 2 with the backlog one short of full. Seven errands wait; on the tick the first log of an oak
     * breaks, a new errand is given, which waits for the oak (the triage table's FINISH_UNIT_THEN_START), and the owner
     * walks off to more than 16 blocks from the companion. On the next tick gathering wood goes on the backlog as the
     * eighth job, and the errand that waited for the oak is dropped, as there is no room left for it. The waiting
     * errands are stand-ins ({@link Chore}) given by the check; the oak is conjured as for every other check here.
     */
    private static final class OwnerFarDropsTheNextErrand extends ScriptedCompanionCheck {
        private static final int LOGS = 4;
        private static final int TREE_AT_DX = 8;
        private static final double OWNER_STARTS_DX = -2.0;
        private static final double OWNER_LEAVES_TO_DX = -12.0;
        private static final int CHORES_AT = 3;
        private static final int WOOD_AT = 5;
        private static final int WAITING_BEFORE = Backlog.MOST_WAITING - 1;
        private static final int NEXT = Backlog.MOST_WAITING;
        private final List<Boolean> choresTaken = new ArrayList<>();
        private Block foot;
        private int waitingWhenWoodStarted = -1;
        private int leftAt = -1;
        private boolean nextTaken;
        private boolean midUnitWhenOrdered;
        private int waitingWhenOrdered = -1;

        @Override
        public String id() {
            return "triage_owner_far_next_errand_dropped";
        }

        @Override
        public String claim() {
            return "With seven jobs waiting and a new errand waiting for the oak it has cut into, when its owner walks more than"
                    + " 16 blocks away the demo companion puts gathering wood aside as the eighth waiting job and says so, then"
                    + " drops the errand that waited and says it already has 8 jobs waiting";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            GatherChecks.GatherCheck.removeItems(arena);
            foot = GatherChecks.GatherCheck.plantTree(arena, TREE_AT_DX, 0, LOGS);
            startCompanion(arena, OWNER_STARTS_DX, 0);
            companion.pack().getInventory().addItem(new ItemStack(Material.IRON_AXE), new ItemStack(Material.OAK_SAPLING));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == CHORES_AT) {
                for (int number = 1; number <= WAITING_BEFORE; number++) {
                    choresTaken.add(companion.start(new Chore(number)));
                }
            }
            if (tick == WOOD_AT) {
                companion.start(new GatherWood(LOGS));
            }
            if (waitingWhenWoodStarted < 0 && fresh.contains("errand started: gather wood")) {
                waitingWhenWoodStarted = companion.workload().waitingJobs();
            }
            if (leftAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("broke oak_log"))) {
                leftAt = tick;
                midUnitWhenOrdered = companion.workload().inHand().flatMap(Errand::partDone).isPresent();
                waitingWhenOrdered = companion.workload().waitingJobs();
                nextTaken = companion.start(new Chore(NEXT));
                owner.moveTo(arena.at(OWNER_LEAVES_TO_DX, 0, Arena.FACING_PLUS_X));
                return null;
            }
            if (leftAt < 0 || !fresh.contains("errand shelved: gather wood")) {
                return null;
            }
            Outcome outcome = judge(tick);
            GatherChecks.GatherCheck.removeItems(arena);
            return outcome;
        }

        private Outcome judge(int setAsideAt) {
            String place = GatherChecks.GatherCheck.place(foot);
            String finishFirst = "Ranger will finish the oak at " + place + " first, then chore " + NEXT + ".";
            String setAside = "Ranger has put gathering wood aside: you are more than 16 blocks away, and the"
                    + " oak at " + place + " is part cut. /companion resume sends them back, /companion drop forgets it.";
            String full = "Ranger already has 8 jobs waiting, so they will not take on another."
                    + " /companion backlog lists them, /companion drop forgets them.";
            List<String> told = owner.told();
            List<WaitingJob> waiting = companion.workload().waiting();
            double fromOwner = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            int standing = GatherChecks.GatherCheck.logsStanding(foot, LOGS);
            String detail = Checks.fmt("chores taken: %s; %d waiting when wood started; at the first log (tick %d) mid-unit %b,"
                            + " %d waiting, next errand taken %b; set aside at tick %d, %.1f blocks from its owner; now %d"
                            + " waiting, the last %s, on an errand %b; oak %d of %d standing; owner told: %s; log: %s",
                    choresTaken, waitingWhenWoodStarted, leftAt, midUnitWhenOrdered, waitingWhenOrdered, nextTaken, setAsideAt,
                    fromOwner, waiting.size(), waiting.isEmpty() ? "none" : waiting.getLast().errand().name(),
                    companion.workload().hasErrand(), standing, LOGS, told, log());
            boolean staged = choresTaken.size() == WAITING_BEFORE && choresTaken.stream().allMatch(Boolean::booleanValue)
                    && waitingWhenWoodStarted == WAITING_BEFORE && midUnitWhenOrdered
                    && waitingWhenOrdered == WAITING_BEFORE && nextTaken;
            boolean woodEighth = setAsideAt == leftAt + 1 && fromOwner > WorkArea.LEASH
                    && waiting.size() == Backlog.MOST_WAITING && waiting.getLast().errand().name().equals("gather wood")
                    && !companion.workload().hasErrand() && standing == LOGS - 1;
            boolean nextDropped = timesSaid("errand dropped: chore " + NEXT) == 1 && timesSaid("errand started: chore " + NEXT) == 0
                    && timesSaid("errand shelved: chore " + NEXT) == 0;
            boolean toldInOrder = told.size() == WAITING_BEFORE + 3 && told.get(WAITING_BEFORE).equals(finishFirst)
                    && told.subList(WAITING_BEFORE + 1, told.size()).equals(List.of(setAside, full));
            return verdict(staged && woodEighth && nextDropped && toldInOrder, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            GatherChecks.GatherCheck.removeItems(arena);
            return Outcome.fail("gathering wood was not set aside after " + timeoutTicks() + " ticks; owner told: "
                    + owner.told() + "; log: " + log());
        }
    }

    /**
     * (f) Gathering wood is set aside on a part-cut oak, and the owner walks 20 blocks off. A craft order there
     * is done on the spot, and when it ends the wood waits, out of range: the owner is told once where it is,
     * and nothing more while they stay away. When they come back within range, it is taken up and the oak finished.
     */
    private static final class WaitsOutOfRange extends GatherChecks.GatherCheck {
        private static final int LOGS = 4;
        private static final int TREE_AT_DX = 8;
        private static final double OWNER_STARTS_DX = -2.0;
        private static final double OWNER_WALKS_TO_DX = -12.0;
        private static final double OWNER_COMES_BACK_TO_DX = 0.0;
        private static final int CRAFT_AFTER = 40;
        private static final int BACK_AFTER = 100;
        private Block foot;
        private int followAt = -1;
        private int toldOutOfRangeWhileAway = -1;
        private int takenUpAt = -1;

        @Override
        public String id() {
            return "triage_waits_out_of_range";
        }

        @Override
        public String claim() {
            return "A job set aside on an oak 20 blocks from its owner stays waiting when the next errand ends, the owner is"
                    + " told once where it is and that it goes on when they are near, and it is taken up when they come back";
        }

        @Override
        public int timeoutTicks() {
            return 1000;
        }

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_AT_DX, 0, LOGS);
            startCompanion(arena, OWNER_STARTS_DX, 0);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
            // The one log the craft order makes planks from, so that it is done on the spot.
            give(Material.OAK_LOG, 1);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (followAt < 0 && !breakTicks(fresh, "oak_log").isEmpty()) {
                followAt = tick;
                companion.order(Stance.Order.FOLLOW);
                owner.moveTo(arena.at(OWNER_WALKS_TO_DX, 0, Arena.FACING_PLUS_X));
                return;
            }
            if (followAt < 0) {
                return;
            }
            if (tick == followAt + CRAFT_AFTER) {
                companion.start(new CraftErrand("oak_planks", 4, RecipeBook.ofServer()));
            }
            if (tick == followAt + BACK_AFTER) {
                toldOutOfRangeWhileAway = timesToldStarting("Ranger has gathering wood waiting ");
                owner.moveTo(arena.at(OWNER_COMES_BACK_TO_DX, 0, Arena.FACING_PLUS_X));
            }
            if (takenUpAt < 0 && fresh.contains("errand taken up again: gather wood")) {
                takenUpAt = tick;
            }
        }

        private int timesToldStarting(String start) {
            return (int) owner.told().stream().filter(line -> line.startsWith(start)).count();
        }

        @Override
        Outcome judge(Arena arena) {
            String waits = "Ranger has gathering wood waiting 20 blocks to the east of you, at the oak at "
                    + place(foot) + ". They go back to it when you are within 16 blocks of it.";
            String detail = Checks.fmt("followed at tick %d; told where it waits %d time(s) while the owner was away;"
                            + " taken up at tick %d, the owner back at tick %d; oak now %d of %d standing, foot %s; owner told: %s;"
                            + " log: %s",
                    followAt, toldOutOfRangeWhileAway, takenUpAt, followAt + BACK_AFTER, logsStanding(foot, LOGS), LOGS,
                    foot.getType(), owner.told(), log());
            return verdict(toldOutOfRangeWhileAway == 1 && owner.told().contains(waits)
                    && timesToldStarting("Ranger has gathering wood waiting ") == 1
                    && said.indexOf("errand finished: craft 4 oak_planks") < said.indexOf("errand taken up again: gather wood")
                    && takenUpAt > followAt + BACK_AFTER && owner.told().contains(BACK_TO_WOOD)
                    && logsStanding(foot, LOGS) == 0 && foot.getType() == Material.OAK_SAPLING, detail);
        }
    }

    /**
     * E-06 rows 5 and 5a, the owner moved in the one tick between them and what follows. An errand ends with a job
     * waiting, and the table answers for the owner's place at that moment; the job is taken up, or its owner told where
     * it waits, on the next idle tick, which asks the table again, by the owner's place then ({@code Workload.idle}).
     * So an owner who has just left is told once and the job waits until they are back. For one who has just come back
     * it is taken up at once, and they are told nothing of a job out of range. The waiting job is a stand-in that does
     * nothing, set aside by a craft done on the spot.
     */
    private static final class OwnerMovesBeforeTheTakeUp extends ScriptedCompanionCheck {
        private static final double NEAR_DX = -2.0;
        private static final double FAR_DX = -22.0;
        private static final int CHORE_AT = 3;
        private static final int CRAFT_AT = 6;
        private static final int AWAY_FOR = 30;
        private static final String ENDED = "errand finished: craft 4 oak_planks";
        private static final String TAKEN_UP = "errand taken up again: chore 1";
        private static final String WAITS = "Ranger has doing chore 1 waiting ";
        private final String id;
        /** True: the errand ends with its owner near, who then leaves. False: it ends with them away, who come back. */
        private final boolean leaves;
        private int endedAt = -1;
        private int toldWhileAway;

        OwnerMovesBeforeTheTakeUp(String id, boolean leaves) {
            this.id = id;
            this.leaves = leaves;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return leaves
                    ? "An owner who leaves in the tick an errand ended is told once where the waiting job is, and it is"
                            + " taken up when they are back"
                    : "For an owner who comes back in the tick an errand ended, the waiting job is taken up on the next"
                            + " tick, and they are not told that it waits";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, NEAR_DX, 0);
            companion.pack().getInventory().addItem(new ItemStack(Material.OAK_LOG));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == CHORE_AT) {
                companion.start(new Chore(1));
            }
            if (tick == CRAFT_AT) {
                companion.start(new CraftErrand("oak_planks", 4, RecipeBook.ofServer()));
                ownerAt(arena, leaves ? NEAR_DX : FAR_DX);
            }
            if (endedAt < 0 && fresh.contains(ENDED)) {
                endedAt = tick;
                ownerAt(arena, leaves ? FAR_DX : NEAR_DX);
            }
            if (leaves && endedAt >= 0 && tick == endedAt + AWAY_FOR) {
                toldWhileAway = timesToldItWaits();
                ownerAt(arena, NEAR_DX);
            }
            return fresh.contains(TAKEN_UP) ? judge(tick) : null;
        }

        private void ownerAt(Arena arena, double dx) {
            owner.moveTo(arena.at(dx, 0, Arena.FACING_PLUS_X));
        }

        private int timesToldItWaits() {
            return (int) owner.told().stream().filter(line -> line.startsWith(WAITS)).count();
        }

        private Outcome judge(int takenUpAt) {
            int told = leaves ? 1 : 0;
            int wantedAt = endedAt + 1 + (leaves ? AWAY_FOR : 0);
            return verdict(endedAt >= 0 && takenUpAt == wantedAt && toldWhileAway == told && timesToldItWaits() == told,
                    Checks.fmt("the craft ended at tick %d; taken up at tick %d, wanted %d; told that it waits %d"
                            + " time(s) while away, %d in all, wanted %d; ",
                            endedAt, takenUpAt, wantedAt, toldWhileAway, timesToldItWaits(), told) + happened());
        }

        private String happened() {
            return "owner told: " + owner.told() + "; log: " + log();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("the chore was not taken up again; the craft ended at tick " + endedAt + "; "
                    + happened());
        }
    }
}
