package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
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
                new ScheduleWithTidyJob(),
                new NinthJobRefused(),
                new DropNamesTheTree(),
                new WaitsOutOfRange(),
                new OwnerWalksOffMidTree());
    }

    /** The owner's line when a follow or hold order sets aside a tree it has cut into. */
    static String setAsideMidTree(Block foot) {
        return DemoCompanion.NAME + " has put gathering wood aside: the oak at " + GatherChecks.GatherCheck.place(foot)
                + " is part cut. /companion resume sends it back, /companion drop forgets it.";
    }

    static final String BACK_TO_WOOD = DemoCompanion.NAME + " is back to gathering wood.";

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
            String finishFirst = DemoCompanion.NAME + " will finish the oak at " + place(firstFoot) + " first, then gather crops.";
            String setAside = DemoCompanion.NAME + " has put gathering wood aside with ";
            boolean toldSetAside = owner.told().stream()
                    .anyMatch(line -> line.startsWith(setAside) && line.endsWith(" of 5 logs. It goes back to it afterwards."));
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
                companion.order(DemoCompanion.Order.FOLLOW);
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
                waitingBeforeResume = companion.waitingJobs();
                busyBeforeResume = companion.isOnErrand();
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
            String setAside = DemoCompanion.NAME + " has put gathering wood aside with 0 of 3 logs. It goes back to it afterwards.";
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
                waitingAfterOrders = companion.waitingJobs();
                toldAfterOrders = owner.told().getLast();
                busyAfterOrders = companion.isOnErrand();
            }
            if (tick == FOLLOW_AT) {
                companion.order(DemoCompanion.Order.FOLLOW);
            }
            if (tick == LIST_AT) {
                companion.tellBacklog();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String refused = DemoCompanion.NAME + " already has 8 jobs waiting, so it will not take on another."
                    + " /companion backlog lists them, /companion drop forgets them.";
            String stopped = DemoCompanion.NAME + " already has 8 jobs waiting, so it has stopped doing chore 9 for good.";
            List<String> told = owner.told();
            List<String> listed = told.subList(told.size() - 9, told.size());
            boolean listedInOrder = listed.getFirst().equals(DemoCompanion.NAME + " has 8 jobs waiting, oldest first:");
            for (int number = 1; number <= 8; number++) {
                listedInOrder &= listed.get(number).equals(number + ". Doing chore " + number + ".");
            }
            String detail = Checks.fmt("taken: %s; after the orders %d waiting, on an errand %b, last told: %s; at the end"
                            + " %d waiting, on an errand %b, order %s; owner told: %s; log: %s",
                    taken, waitingAfterOrders, busyAfterOrders, toldAfterOrders, companion.waitingJobs(),
                    companion.isOnErrand(), companion.order(), told, log());
            return verdict(taken.subList(0, 9).stream().allMatch(Boolean::booleanValue) && !taken.get(9)
                    && waitingAfterOrders == 8 && busyAfterOrders && toldAfterOrders.equals(refused)
                    && timesSaid("errand started: chore 10") == 0 && timesSaid("errand ended early: chore 9") == 1
                    && told.contains(stopped) && companion.waitingJobs() == 8 && !companion.isOnErrand()
                    && companion.order() == DemoCompanion.Order.FOLLOW && listedInOrder, detail);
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
                companion.order(DemoCompanion.Order.FOLLOW);
            }
            if (followAt < 0) {
                return null;
            }
            if (tick == followAt + AFTER_FOLLOW) {
                standingAtDrop = GatherChecks.GatherCheck.logsStanding(foot, LOGS);
                companion.dropBacklog();
                waitingAfterDrop = companion.waitingJobs();
                companion.resume();
                companion.tellBacklog();
            }
            if (tick < followAt + VERDICT_AFTER) {
                return null;
            }
            String dropped = DemoCompanion.NAME + " has forgotten 1 waiting job. Nothing will finish the oak at "
                    + GatherChecks.GatherCheck.place(foot) + ", which is part cut.";
            List<String> told = owner.told();
            String detail = Checks.fmt("%d of %d logs standing when dropped, %d now; %d waiting after the drop; owner told: %s;"
                            + " log: %s",
                    standingAtDrop, LOGS, GatherChecks.GatherCheck.logsStanding(foot, LOGS), waitingAfterDrop, told, log());
            GatherChecks.GatherCheck.removeItems(arena);
            return verdict(standingAtDrop == LOGS - 1 && GatherChecks.GatherCheck.logsStanding(foot, LOGS) == LOGS - 1
                    && waitingAfterDrop == 0 && timesSaid("backlog dropped: 1 waiting") == 1
                    && timesSaid("errand taken up again") == 0 && !companion.isOnErrand()
                    && told.equals(List.of(setAsideMidTree(foot), dropped, TriageLines.NOTHING_WAITS, TriageLines.NOTHING_WAITS)),
                    detail);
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
            String setAside = DemoCompanion.NAME + " has put gathering wood aside: you are more than 16 blocks away, and the"
                    + " oak at " + place(foot) + " is part cut. /companion resume sends it back, /companion drop forgets it.";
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
                companion.order(DemoCompanion.Order.FOLLOW);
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
                toldOutOfRangeWhileAway = timesToldStarting(DemoCompanion.NAME + " has gathering wood waiting ");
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
            String waits = DemoCompanion.NAME + " has gathering wood waiting 20 blocks to the east of you, at the oak at "
                    + place(foot) + ". It goes back to it when you are within 16 blocks of it.";
            String detail = Checks.fmt("followed at tick %d; told where it waits %d time(s) while the owner was away;"
                            + " taken up at tick %d, the owner back at tick %d; oak now %d of %d standing, foot %s; owner told: %s;"
                            + " log: %s",
                    followAt, toldOutOfRangeWhileAway, takenUpAt, followAt + BACK_AFTER, logsStanding(foot, LOGS), LOGS,
                    foot.getType(), owner.told(), log());
            return verdict(toldOutOfRangeWhileAway == 1 && owner.told().contains(waits)
                    && timesToldStarting(DemoCompanion.NAME + " has gathering wood waiting ") == 1
                    && said.indexOf("errand finished: craft 4 oak_planks") < said.indexOf("errand taken up again: gather wood")
                    && takenUpAt > followAt + BACK_AFTER && owner.told().contains(BACK_TO_WOOD)
                    && logsStanding(foot, LOGS) == 0 && foot.getType() == Material.OAK_SAPLING, detail);
        }
    }
}
