package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.paper.JudgesOwnersBlocks.Verdict;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

/**
 * A companion breaks and plants only what its owner may (issue 511, the design of 2026-12-29, section 6, checks B1 to
 * B4 and R1), and looks again after other plugins' listeners ran inside the question. A stand-in for a protection
 * plugin ({@link JudgesOwnersBlocks}) answers for the owner. The expected sentences are written out here and not read
 * from the code. Written to fail on the code before the change, which asks in the companion's name: Hypothesis until
 * run.
 */
final class ProtectedBlockChecks {
    private static final String PROTECTED = " here: this place is protected, or you may not build here.";
    private static final String AWAY = " here while you are away: what you may do here can only be asked while you are"
            + " in"
            + " this world.";
    private static final String NO_TREE = "Ranger has stopped gathering wood: there is no tree they can cut within 16"
            + " blocks of you";
    private static final int LOGS = 4;
    private static final int RIPE = 7;

    private ProtectedBlockChecks() {
    }

    static List<Check> all() {
        return List.of(new RefusedTreeStands(), new RefusedCropStands(), new RefusedPlanting(Verdict.CANCEL),
                new RefusedPlanting(Verdict.CANNOT_BUILD), new TreeWithoutDrops(), new CropWithoutDrops(),
                new WorksWhereOnlyItsBodyIsRefused(), new ThirdRefusedPlotEndsTheJob(),
                new ThirdRefusedTreeEndsTheJob(), new CropReplantedDuringTheAsk(), new SetAsideDuringTheAskToCut(),
                new SetAsideDuringTheAskToPlant(),
                new ChangedDuringTheAskToPlant(true), new ChangedDuringTheAskToPlant(false), new OwnerAwayFromATree(),
                new OwnerAwayFromAFurnace());
    }

    /** A gathering errand whose owner is a player the stand-in plugin judges. */
    private abstract static class JudgedCheck extends GatherChecks.GatherCheck {
        StandInPlayer player;
        JudgesOwnersBlocks plugin;

        /** The companion beside its owner, as in every gathering check, with the owner's rights asked of the server. */
        final void startJudged(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            player = new StandInPlayer(owner.location());
            owner.asksAs(player.asPlayer());
            plugin = new JudgesOwnersBlocks(player.id()).listen();
        }

        @Override
        void tidyUp(Arena arena) {
            plugin.stop();
        }

        /** The scene did what it says and nothing was asked in a wrong name; what differs is in the detail. */
        final Outcome judged(boolean asExpected, String detail) {
            return verdict(asExpected && plugin.strays().isEmpty(), Checks.fmt("%s; asked of the owner: %d breaks, %d"
                            + " placings; wrong questions: %s; owner told: %s; log: %s", detail,
                    plugin.breaksAsked().size(),
                    plugin.placesAsked().size(), plugin.strays(), owner.told(), log()));
        }

        final boolean toldOnly(String line) {
            return owner.told().equals(List.of(line));
        }

        final int axeWear() {
            for (ItemStack item : pack().getContents()) {
                if (item != null && item.getType() == Material.IRON_AXE) {
                    return ((Damageable) item.getItemMeta()).getDamage();
                }
            }
            return -1;
        }
    }

    /** The same with one 4-log oak in reach, an iron axe and one sapling in the pack. */
    private abstract static class JudgedTree extends JudgedCheck {
        Block foot;

        @Override
        int wanted() {
            return LOGS;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startJudged(arena);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
            script();
        }

        /** What the plugin says, and what happens while it is asked. */
        abstract void script();

        final String treeNow(Arena arena) {
            return Checks.fmt("%d of 4 logs standing, the foot %s; %d logs in the pack, %d lying; axe wear %d; %d"
                    + " saplings in"
                            + " the pack, %d lying", logsStanding(foot, LOGS), foot.getType(), inPack(Material.OAK_LOG),
                    lyingInArena(arena, Material.OAK_LOG), axeWear(), inPack(Material.OAK_SAPLING),
                    lyingInArena(arena, Material.OAK_SAPLING));
        }
    }

    /** The same with a row of ripe wheat and seeds enough in the pack. */
    private abstract static class JudgedField extends JudgedCheck {
        static final int SEEDS = 8;
        List<Block> plots;

        @Override
        Errand errand() {
            return new HarvestCrops(wanted());
        }

        final void field(Arena arena, int... ages) {
            plots = GatherChecks.HarvestCheck.plantWheat(arena, ages);
            startJudged(arena);
            give(Material.WHEAT_SEEDS, SEEDS);
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            GatherChecks.HarvestCheck.drainWheatRow(arena, 0);
        }

        final String fieldNow(Arena arena) {
            return Checks.fmt("wheat ages %s; in the pack %d wheat, %d seeds; lying %d wheat, %d seeds", ages(),
                    inPack(Material.WHEAT), inPack(Material.WHEAT_SEEDS), lyingInArena(arena, Material.WHEAT),
                    lyingInArena(arena, Material.WHEAT_SEEDS));
        }

        final List<Integer> ages() {
            return GatherChecks.HarvestCheck.agesOf(plots);
        }

        /** Nothing came off the field and nothing left the pack. */
        final boolean nothingMoved(Arena arena) {
            return inPack(Material.WHEAT) == 0 && inPack(Material.WHEAT_SEEDS) == SEEDS
                    && lyingInArena(arena, Material.WHEAT) == 0 && lyingInArena(arena, Material.WHEAT_SEEDS) == 0;
        }
    }

    private static final class RefusedTreeStands extends JudgedTree {
        @Override
        public String id() {
            return "refused_tree_stands_and_the_owner_is_told_once";
        }

        @Override
        public String claim() {
            return "A 4-log oak where a plugin refuses its owner's breaking: asked once, all 4 logs stand, nothing"
                    + " lies or is"
                    + " in the pack, the axe is not worn, and the owner reads one line, which ends \"They may not cut"
                    + " 1 of the"
                    + " trees here: this place is protected, or you may not build here.\"";
        }

        @Override
        void script() {
            plugin.breaks(block -> Verdict.CANCEL);
        }

        @Override
        Outcome judge(Arena arena) {
            boolean leftAlone = logsStanding(foot, LOGS) == LOGS && inPack(Material.OAK_LOG) == 0
                    && lyingInArena(arena, Material.OAK_LOG) == 0 && axeWear() == 0;
            return judged(leftAlone && plugin.breaksAsked().equals(List.of(foot)) && owner.told().size() == 1
                    && lastTold().startsWith(NO_TREE)
                    && lastTold().endsWith(" They picked up 0 logs. They may not cut 1 of the trees" + PROTECTED),
                    treeNow(arena));
        }
    }

    private static final class RefusedCropStands extends JudgedField {
        @Override
        public String id() {
            return "refused_crop_stands_and_the_owner_is_told_once";
        }

        @Override
        public String claim() {
            return "A ripe wheat plant where a plugin refuses its owner's breaking: asked once, it stands ripe,"
                    + " nothing lies or"
                    + " is in the pack, and the owner reads one line, which ends \"They may not harvest 1 of the crops"
                    + " here:"
                    + " this place is protected, or you may not build here.\"";
        }

        @Override
        int wanted() {
            return 1;
        }

        @Override
        void scene(Arena arena) {
            field(arena, RIPE);
            plugin.breaks(block -> Verdict.CANCEL);
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(ages().equals(List.of(RIPE)) && nothingMoved(arena) && plugin.breaksAsked().equals(plots)
                    && toldOnly("Ranger has stopped gathering crops: there is no ripe crop within 16 blocks of you."
                            + " They"
                    + " harvested 0 plants. They may not harvest 1 of the crops" + PROTECTED), fieldNow(arena));
        }
    }

    /** Refused in either of the two ways the event has: cancelled, or "may not build". */
    private static final class RefusedPlanting extends JudgedTree {
        private final Verdict refusal;
        private int saplingsDuringTheAsk = -1;

        RefusedPlanting(Verdict refusal) {
            this.refusal = refusal;
        }

        @Override
        public String id() {
            return refusal == Verdict.CANCEL ? "refused_planting_keeps_the_sapling_and_the_soil"
                    : "planting_where_the_owner_cannot_build_keeps_the_sapling_and_the_soil";
        }

        @Override
        public String claim() {
            return "A 4-log oak the owner may cut, where a plugin " + (refusal == Verdict.CANCEL ? "cancels"
                    : "answers \"cannot build\" to") + " its owner's placing of the sapling: the sapling stands on the"
                            + " dirt while"
                    + " the plugin is asked and is still in the pack then; afterwards the spot is air again, the one"
                    + " sapling"
                    + " is in the pack, and the owner is told once";
        }

        @Override
        void script() {
            plugin.places(block -> refusal);
            plugin.duringTheNextPlace(() -> saplingsDuringTheAsk = inPack(Material.OAK_SAPLING));
        }

        @Override
        Outcome judge(Arena arena) {
            boolean askedRight = plugin.placesAsked().size() == 1 && isAsAPlayerPlaces(plugin.placesAsked().getFirst());
            return judged(askedRight && saplingsDuringTheAsk == 1 && foot.getType() == Material.AIR
                            && inPack(Material.OAK_SAPLING) == 1 && lyingInArena(arena, Material.OAK_SAPLING) == 0
                            && inPack(Material.OAK_LOG) == LOGS
                            && toldOnly("Ranger has stopped gathering wood: they have the logs you asked for. They"
                                    + " picked up 4"
                            + " logs. They may not plant 1 of the saplings" + PROTECTED),
                    treeNow(arena) + "; saplings in the pack during the ask: " + saplingsDuringTheAsk + "; placings: "
                            + plugin.placesAsked());
        }

        private boolean isAsAPlayerPlaces(JudgesOwnersBlocks.Placing asked) {
            return asked.spot().equals(foot) && asked.standing().getMaterial() == Material.OAK_SAPLING
                    && asked.against().equals(foot.getRelative(0, -1, 0))
                    && asked.before().getMaterial() == Material.AIR
                    && asked.hand().equals(new ItemStack(Material.OAK_SAPLING, 1));
        }
    }

    private static final class TreeWithoutDrops extends JudgedTree {
        @Override
        public String id() {
            return "tree_cut_without_drops_drops_nothing_and_counts";
        }

        @Override
        public String claim() {
            return "A 4-log oak that a plugin lets the owner cut with the drops switched off: the 4 logs go, none lies"
                    + " or is in"
                    + " the pack, the axe wears by 4, the sapling is replanted, and the job ends at the 4 it was asked"
                    + " for,"
                    + " with the owner told that 4 dropped nothing";
        }

        @Override
        void script() {
            plugin.breaks(block -> Verdict.NO_DROPS);
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == 0
                    && lyingInArena(arena, Material.OAK_LOG) == 0 && axeWear() == LOGS
                    && foot.getType() == Material.OAK_SAPLING && inPack(Material.OAK_SAPLING) == 0
                    && toldOnly("Ranger has stopped gathering wood: they have cut as many logs as you asked for. They"
                            + " picked up 0"
                    + " logs. They cut 4 more that dropped nothing."), treeNow(arena));
        }
    }

    private static final class CropWithoutDrops extends JudgedField {
        @Override
        public String id() {
            return "crop_harvested_without_drops_drops_nothing";
        }

        @Override
        public String claim() {
            return "A ripe wheat plant that a plugin lets the owner break with the drops switched off: nothing lies"
                    + " and no"
                    + " wheat is in the pack, and the plot is planted again with one of the 8 seeds that were in the"
                    + " pack";
        }

        @Override
        int wanted() {
            return 1;
        }

        @Override
        void scene(Arena arena) {
            field(arena, RIPE);
            plugin.breaks(block -> Verdict.NO_DROPS);
        }

        @Override
        Outcome judge(Arena arena) {
            int age = ages().getFirst();
            return judged(age >= 0 && age < RIPE && inPack(Material.WHEAT) == 0
                    && lyingInArena(arena, Material.WHEAT) == 0 && inPack(Material.WHEAT_SEEDS) == SEEDS - 1
                    && lyingInArena(arena, Material.WHEAT_SEEDS) == 0
                    && plugin.placesAsked().size() == 1, fieldNow(arena));
        }
    }

    /** As WorldGuard can outside a region: it refuses the mannequin and has nothing against the owner. */
    private static final class WorksWhereOnlyItsBodyIsRefused extends JudgedTree implements Listener {
        private final List<String> refusedToItsBody = new ArrayList<>();

        @Override
        public String id() {
            return "work_goes_on_where_a_plugin_refuses_only_the_companions_body";
        }

        @Override
        public String claim() {
            return "Where a plugin cancels each block change, trampling and pickup in the companion's own name but"
                    + " lets its"
                    + " owner break and place: the 4-log oak is felled, picked up and replanted";
        }

        @Override
        void script() {
            Checks.listen(this);
        }

        @EventHandler
        public void onChange(EntityChangeBlockEvent event) {
            refuse(event.getEntity(), event);
        }

        @EventHandler
        public void onInteract(EntityInteractEvent event) {
            refuse(event.getEntity(), event);
        }

        @EventHandler
        public void onPickup(EntityPickupItemEvent event) {
            refuse(event.getEntity(), event);
        }

        private void refuse(Entity entity, Cancellable event) {
            if (entity instanceof Mannequin) {
                refusedToItsBody.add(event.getClass().getSimpleName());
                event.setCancelled(true);
            }
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == LOGS
                    && foot.getType() == Material.OAK_SAPLING && inPack(Material.OAK_SAPLING) == 0
                    && stoppedFor(GatherWood.Stop.COUNT_REACHED, LOGS), treeNow(arena) + "; refused to its body: "
                    + refusedToItsBody);
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            HandlerList.unregisterAll(this);
        }
    }

    private static final class ThirdRefusedPlotEndsTheJob extends JudgedField {
        @Override
        public String id() {
            return "third_refused_plot_ends_the_harvest_with_one_line";
        }

        @Override
        public String claim() {
            return "Six ripe plots where a plugin refuses each of its owner's breaks: 3 different plots are asked for"
                    + " and no"
                    + " more, all 6 stand ripe, and the owner reads one line: \"Ranger has stopped gathering crops:"
                    + " they may not"
                    + " harvest 3 of the crops here: this place is protected, or you may not build here. They"
                    + " harvested 0"
                    + " plants.\"";
        }

        @Override
        int wanted() {
            return 6;
        }

        @Override
        void scene(Arena arena) {
            field(arena, RIPE, RIPE, RIPE, RIPE, RIPE, RIPE);
            plugin.breaks(block -> Verdict.CANCEL);
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(plugin.breaksAsked().size() == 3 && plugin.breaksAsked().stream().distinct().count() == 3
                    && ages().stream().allMatch(age -> age == RIPE) && nothingMoved(arena)
                    && toldOnly("Ranger has stopped gathering crops: they may not harvest 3 of the crops" + PROTECTED
                    + " They harvested 0 plants."), fieldNow(arena));
        }
    }

    private static final class ThirdRefusedTreeEndsTheJob extends JudgedCheck {
        private static final int LOW = 2;
        private static final int[][] TREES = {{0, -3}, {0, 3}, {5, -3}, {5, 3}};
        private final List<Block> feet = new ArrayList<>();

        @Override
        public String id() {
            return "third_refused_tree_ends_the_gathering_with_one_line";
        }

        @Override
        public String claim() {
            return "Four 2-log oaks where a plugin refuses each of its owner's breaks: 3 different trees are asked"
                    + " for, once"
                    + " each, and no more, all logs stand, and the owner reads one line: \"Ranger has stopped"
                    + " gathering wood:"
                    + " they may not cut 3 of the trees here: this place is protected, or you may not build here. They"
                    + " picked"
                    + " up 0 logs.\"";
        }

        @Override
        int wanted() {
            return TREES.length * LOW;
        }

        @Override
        public int timeoutTicks() {
            return 1000;
        }

        @Override
        void scene(Arena arena) {
            for (int[] tree : TREES) {
                feet.add(plantTree(arena, tree[0], tree[1], LOW));
            }
            startJudged(arena);
            give(Material.IRON_AXE, 1);
            plugin.breaks(block -> Verdict.CANCEL);
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = feet.stream().mapToInt(foot -> logsStanding(foot, LOW)).sum();
            long trees = plugin.breaksAsked().stream().map(block -> block.getX() + " " + block.getZ())
                    .distinct().count();
            return judged(plugin.breaksAsked().size() == 3 && trees == 3 && standing == wanted()
                    && inPack(Material.OAK_LOG) == 0 && axeWear() == 0
                    && toldOnly("Ranger has stopped gathering wood: they may not cut 3 of the trees" + PROTECTED
                    + " They picked up 0 logs."), standing + " of 8 logs standing, " + trees + " trees asked for");
        }
    }

    private static final class CropReplantedDuringTheAsk extends JudgedField {
        @Override
        public String id() {
            return "crop_a_listener_replants_during_the_ask_is_left_alone";
        }

        @Override
        public String claim() {
            return "A ripe wheat plant whose listener puts it back at age 0 inside the question and allows the break:"
                    + " the young"
                    + " plant stands, nothing dropped, no seed left the pack, and nothing counts as harvested";
        }

        @Override
        int wanted() {
            return 1;
        }

        @Override
        void scene(Arena arena) {
            field(arena, RIPE);
            plugin.duringTheNextBreak(() -> plots.getFirst().setBlockData(Material.WHEAT.createBlockData(), false));
        }

        @Override
        Outcome judge(Arena arena) {
            int age = ages().getFirst();
            return judged(age >= 0 && age < RIPE && nothingMoved(arena) && plugin.breaksAsked().size() == 1
                    && plugin.placesAsked().isEmpty()
                    && toldOnly("Ranger has stopped gathering crops: there is no ripe crop within 16 blocks of you."
                            + " They"
                    + " harvested 0 plants."), fieldNow(arena));
        }
    }

    /** Set aside by a listener inside the question, looked at 20 ticks later, and then taken up again to its end. */
    private abstract static class SetAsideDuringTheAsk extends JudgedTree {
        private static final int LOOK_AFTER = 20;
        private boolean orderGiven;
        private int givenAt = -1;
        private String whileAside = "never looked";
        private boolean asideAsExpected;

        /** What the listener does: the owner's order to follow, given inside the question. */
        final void follow() {
            companion.order(Stance.Order.FOLLOW);
            orderGiven = true;
        }

        abstract boolean isUntouched(Arena arena);

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (orderGiven && givenAt < 0) {
                givenAt = tick;
            }
            if (givenAt >= 0 && tick == givenAt + LOOK_AFTER) {
                asideAsExpected = companion.workload().waitingJobs() == 1 && !companion.workload().hasErrand()
                        && isUntouched(arena);
                whileAside = Checks.fmt("%d jobs waiting, %s", companion.workload().waitingJobs(), treeNow(arena));
                companion.resume();
            }
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(asideAsExpected && logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == LOGS
                            && foot.getType() == Material.OAK_SAPLING && inPack(Material.OAK_SAPLING) == 0
                            && timesSaid("gather stopped: count reached; 4 logs gathered") == 1,
                    "20 ticks after the order: " + whileAside + "; at the end: " + treeNow(arena));
        }
    }

    private static final class SetAsideDuringTheAskToCut extends SetAsideDuringTheAsk {
        @Override
        public String id() {
            return "gather_set_aside_by_a_listener_during_the_ask_cuts_nothing_until_resumed";
        }

        @Override
        public String claim() {
            return "The owner's follow comes inside the question about the first log, and the plugin allows the break:"
                    + " no log is"
                    + " cut and the errand waits; resumed, the 4 logs are cut and picked up and the sapling is planted";
        }

        @Override
        void script() {
            plugin.duringTheNextBreak(this::follow);
        }

        @Override
        boolean isUntouched(Arena arena) {
            return logsStanding(foot, LOGS) == LOGS && axeWear() == 0 && lyingInArena(arena, Material.OAK_LOG) == 0;
        }
    }

    private static final class SetAsideDuringTheAskToPlant extends SetAsideDuringTheAsk {
        @Override
        public String id() {
            return "gather_set_aside_by_a_listener_during_the_ask_plants_nothing_until_resumed";
        }

        @Override
        public String claim() {
            return "The owner's follow comes inside the question about the sapling, and the plugin allows the placing:"
                    + " the spot"
                    + " is air, the one sapling is in the pack and the errand waits; resumed, it is planted once";
        }

        @Override
        void script() {
            plugin.duringTheNextPlace(this::follow);
        }

        @Override
        boolean isUntouched(Arena arena) {
            return foot.getType() == Material.AIR && inPack(Material.OAK_SAPLING) == 1;
        }
    }

    /**
     * The listener allows the planting, but takes the sapling out of the pack, or puts a block of its own on the spot.
     */
    private static final class ChangedDuringTheAskToPlant extends JudgedTree {
        private final boolean seedTaken;

        ChangedDuringTheAskToPlant(boolean seedTaken) {
            this.seedTaken = seedTaken;
        }

        @Override
        public String id() {
            return seedTaken ? "sapling_a_listener_takes_during_the_ask_is_not_planted"
                    : "spot_a_listener_builds_on_during_the_ask_keeps_its_block";
        }

        @Override
        public String claim() {
            return seedTaken ? "A listener takes the one sapling out of the pack inside the question and allows the"
                    + " placing: no"
                    + " sapling stands on the spot, so none was planted for nothing"
                    : "A listener puts stone on the spot inside the question and allows the placing: the stone stays"
                            + " and the one"
                    + " sapling is in the pack";
        }

        @Override
        void script() {
            plugin.duringTheNextPlace(() -> {
                if (seedTaken) {
                    pack().remove(Material.OAK_SAPLING);
                } else {
                    foot.setType(Material.STONE);
                }
            });
        }

        @Override
        Outcome judge(Arena arena) {
            Material spot = foot.getType();
            foot.setType(Material.AIR);
            return judged(plugin.placesAsked().size() == 1 && spot == (seedTaken ? Material.AIR : Material.STONE)
                            && inPack(Material.OAK_SAPLING) == (seedTaken ? 0 : 1) && inPack(Material.OAK_LOG) == LOGS,
                    "the spot was " + spot + "; " + treeNow(arena));
        }
    }

    /** A world other than the arena's, or null if the server has only one: the check then fails and says so. */
    private static World anotherWorldThan(World here) {
        return Bukkit.getWorlds().stream().filter(world -> !world.equals(here)).findFirst().orElse(null);
    }

    private static final class OwnerAwayFromATree extends JudgedTree {
        private World elsewhere;

        @Override
        public String id() {
            return "tree_of_an_owner_who_cannot_be_asked_stands";
        }

        @Override
        public String claim() {
            return "The player whose rights are asked is in another world while the companion reaches a tree: no event"
                    + " is raised,"
                    + " the 4 logs stand, and the owner reads that it can only be asked while they are in this world";
        }

        @Override
        void script() {
            elsewhere = anotherWorldThan(foot.getWorld());
            if (elsewhere != null) {
                player.moveTo(elsewhere.getSpawnLocation());
            }
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(elsewhere != null && logsStanding(foot, LOGS) == LOGS && plugin.breaksAsked().isEmpty()
                    && toldOnly("Ranger has stopped gathering wood: they may not cut trees" + AWAY
                    + " They picked up 0 logs."), treeNow(arena) + "; another world: " + elsewhere);
        }
    }

    private static final class OwnerAwayFromAFurnace extends JudgedCheck {
        private Block furnace;
        private World elsewhere;

        @Override
        public String id() {
            return "furnace_of_an_owner_who_cannot_be_asked_is_left_alone";
        }

        @Override
        public String claim() {
            return "The player whose rights are asked is in another world while the companion smelts: the furnace"
                    + " stays empty,"
                    + " the 3 logs stay in the pack, and the owner is told once, in a sentence that says nothing of a"
                    + " protected"
                    + " place";
        }

        @Override
        int wanted() {
            return 3;
        }

        @Override
        Errand errand() {
            return new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(), FuelRule.withPlanksBeforeLogs());
        }

        @Override
        void scene(Arena arena) {
            arena.block(0, 1, 2, Material.FURNACE);
            furnace = blockAt(arena, 0, 1, 2);
            startJudged(arena);
            give(Material.OAK_LOG, wanted());
            elsewhere = anotherWorldThan(arena.world);
            if (elsewhere != null) {
                player.moveTo(elsewhere.getSpawnLocation());
            }
        }

        @Override
        Outcome judge(Arena arena) {
            String told = "Ranger may not use the furnace" + AWAY;
            FurnaceInventory slots = ((Furnace) furnace.getState(false)).getInventory();
            boolean empty = slots.isEmpty();
            slots.clear();
            furnace.setType(Material.AIR);
            return judged(elsewhere != null && empty && inPack(Material.OAK_LOG) == wanted()
                            && owner.told().stream().filter(told::equals).count() == 1
                            && owner.told().stream().noneMatch(line -> line.contains("protected")),
                    Checks.fmt("the furnace empty: %b; %d logs in the pack; another world: %s", empty,
                            inPack(Material.OAK_LOG), elsewhere));
        }
    }
}
