package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.Pauses;
import dev.hallonia.spike.paper.JudgesOwnersBlocks.Verdict;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.Approach;
import dev.hallonia.spike.paper.errand.GatherWood;
import dev.hallonia.spike.paper.errand.HarvestCrops;
import dev.hallonia.spike.paper.errand.Planting;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.Tree;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.block.data.Orientable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.util.Vector;

/**
 * A companion breaks and plants only what its owner may (issue 511, the design of 2026-12-29, section 6, checks B1 to
 * B4 and R1), and looks again after other plugins' listeners ran inside the question. A stand-in for a protection
 * plugin ({@link JudgesOwnersBlocks}) answers for the owner. The expected sentences are written out here and not read
 * from the code. Written to fail on the code before the change, which asks in the companion's name.
 * Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five.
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
                new SaplingSwappedDuringTheAsk(), new SoilTakenDuringTheAsk(),
                new PlantChangedDuringTheAsk(Material.AIR, Verdict.ALLOW),
                new PlantChangedDuringTheAsk(Material.AIR, Verdict.CANCEL),
                new PlantChangedDuringTheAsk(Material.OAK_LOG, Verdict.ALLOW),
                new PlantChangedDuringTheAsk(Material.STONE, Verdict.ALLOW),
                new SeedThatCannotGoBack(true, false), new SeedThatCannotGoBack(false, false),
                new SeedThatCannotGoBack(false, true), new LogsPutBackAtEachAsk(false),
                new LogsPutBackAtEachAsk(true),
                new LogsThePluginDropsItself(), new RefusedLeafAfterTheTree(),
                new LogTurnedAtEachAsk(Verdict.CANCEL), new LogTurnedAtEachAsk(Verdict.ALLOW), new MixedRefusals(),
                new OwnerAwayFromATree(false), new OwnerAwayFromATree(true),
                new OwnerAwayFromAFurnace(false), new OwnerAwayFromAFurnace(true),
                new LogsLeftAtAnEarlierTreeAreNotLogsThatDroppedNothing(), new LeafFarFromTheTree(true),
                new LeafFarFromTheTree(false), new LeafOnTheWayBackAfterTheLastLog(),
                new TreeTheGameRefusesItsOwner(false), new TreeTheGameRefusesItsOwner(true),
                new TreeAnAdventurersAxeMayCut(), new TreeAnAdventurersSaplingMayReplace(),
                new CropWaitsForADeadOwner(), new TreeWaitsForADeadOwner());
    }

    /** The times the player whose rights are asked is dead, one after the other, and how long each has lasted. */
    private static final class TimesDead {
        private int since = -1;

        /** True on the one tick on which they have been dead for this long; a check then brings them back. */
        boolean isLongEnough(StandInPlayer player, int tick, int ticks) {
            if (!player.asPlayer().isDead()) {
                return false;
            }
            since = since < 0 ? tick : since;
            if (tick < since + ticks) {
                return false;
            }
            since = -1;
            return true;
        }
    }

    /** A gathering errand whose owner is a player the stand-in plugin judges. */
    abstract static class JudgedCheck extends GatherChecks.GatherCheck {
        StandInPlayer player;
        JudgesOwnersBlocks plugin;

        /** The companion beside its owner, as in every gathering check, with the owner's rights asked of the server. */
        final void startJudged(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            player = new StandInPlayer(owner.location());
            owner.asksAs(player.asPlayer());
            plugin = new JudgesOwnersBlocks(player.id(), arena).listen();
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

        /** The tick of the first line that starts so: {@code before} if one was seen already, else -1. */
        final int firstTickOf(String start, int before, int tick, List<String> fresh) {
            return before >= 0 || fresh.stream().noneMatch(line -> line.startsWith(start)) ? before : tick;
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
            foot = plantTree(arena, treeDx(), 0, LOGS);
            startJudged(arena);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 1);
            script();
        }

        int treeDx() {
            return TREE_DX;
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
    abstract static class JudgedField extends JudgedCheck {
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

    /**
     * The game itself refuses the owner, before any event, so the plugin, which would allow it, is not asked (the
     * owner's answer of 2026-12-31: the same limits as players near the spawn and in adventure mode).
     */
    private static final class TreeTheGameRefusesItsOwner extends JudgedTree {
        private static final int RADIUS = 5;
        /** Says yes to oak logs that lie along x; those of a standing trunk do not. */
        private static final String AXE_FOR_LYING_LOGS =
                "minecraft:iron_axe[minecraft:can_break={blocks:\"minecraft:oak_log\",state:{axis:\"x\"}}]";
        private final boolean inAdventureMode;

        TreeTheGameRefusesItsOwner(boolean inAdventureMode) {
            this.inAdventureMode = inAdventureMode;
        }

        @Override
        public String id() {
            return inAdventureMode ? "tree_of_an_owner_in_adventure_mode_stands_and_the_owner_is_told_once"
                    : "tree_in_spawn_protection_stands_and_the_owner_is_told_once";
        }

        @Override
        public String claim() {
            return "A 4-log oak " + (inAdventureMode ? "whose owner is in adventure mode, in the hand an axe that may"
                    + " break only oak logs lying along x" : "on the last protected column round the spawn, its owner"
                    + " no operator") + ": no plugin is asked, all 4 logs stand, nothing lies or is in the pack, the"
                    + " companion's axe is not worn, and the owner reads the one line of a refused tree";
        }

        @Override
        void script() {
            if (inAdventureMode) {
                player.plays(GameMode.ADVENTURE);
                player.holds(Bukkit.getItemFactory().createItemStack(AXE_FOR_LYING_LOGS));
            } else {
                player.isOn(ServerWithItsSpawnAt.protecting(foot.getRelative(RADIUS, 0, 0), RADIUS));
            }
        }

        @Override
        Outcome judge(Arena arena) {
            boolean leftAlone = logsStanding(foot, LOGS) == LOGS && inPack(Material.OAK_LOG) == 0
                    && lyingInArena(arena, Material.OAK_LOG) == 0 && axeWear() == 0;
            return judged(leftAlone && plugin.breaksAsked().isEmpty() && owner.told().size() == 1
                    && lastTold().startsWith(NO_TREE)
                    && lastTold().endsWith(" They picked up 0 logs. They may not cut 1 of the trees" + PROTECTED),
                    treeNow(arena));
        }
    }

    private static final class TreeAnAdventurersAxeMayCut extends JudgedTree {
        @Override
        public String id() {
            return "tree_an_adventure_owners_axe_may_break_is_cut_and_not_replanted";
        }

        @Override
        public String claim() {
            return "A 4-log oak whose owner is in adventure mode, in the hand an axe that may break oak logs: the"
                    + " companion cuts and picks up the 4 logs; its sapling, which may be set on nothing in that mode,"
                    + " stays in the pack, no plugin is asked about it, and the owner is told once";
        }

        @Override
        void script() {
            player.plays(GameMode.ADVENTURE);
            player.holds(Bukkit.getItemFactory().createItemStack(
                    "minecraft:iron_axe[minecraft:can_break={blocks:\"minecraft:oak_log\"}]"));
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == LOGS
                    && foot.getType() == Material.AIR && inPack(Material.OAK_SAPLING) == 1
                    && lyingInArena(arena, Material.OAK_SAPLING) == 0 && plugin.placesAsked().isEmpty()
                    && toldOnly("Ranger has stopped gathering wood: they have the logs you asked for. They picked up 4"
                            + " logs. They may not plant 1 of the saplings" + PROTECTED), treeNow(arena));
        }
    }

    /** What an item may be set on is the block below, which a player clicks: the dirt, not the air above it. */
    private static final class TreeAnAdventurersSaplingMayReplace extends JudgedTree {
        @Override
        public String id() {
            return "tree_is_replanted_for_an_adventure_owner_with_a_sapling_that_may_go_on_dirt";
        }

        @Override
        public String claim() {
            return "A 4-log oak on dirt whose owner is in adventure mode, in the hand an axe that may break oak logs,"
                    + " and in the companion's pack one sapling that may be set on dirt: the 4 logs are cut and picked"
                    + " up, the plugin is asked once about the sapling, it stands at the tree's foot, and no refusal is"
                    + " told";
        }

        @Override
        void script() {
            player.plays(GameMode.ADVENTURE);
            player.holds(Bukkit.getItemFactory().createItemStack(
                    "minecraft:iron_axe[minecraft:can_break={blocks:\"minecraft:oak_log\"}]"));
            pack().remove(Material.OAK_SAPLING);
            pack().addItem(Bukkit.getItemFactory().createItemStack(
                    "minecraft:oak_sapling[minecraft:can_place_on={blocks:\"minecraft:dirt\"}]"));
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(logsStanding(foot, LOGS) == 0 && inPack(Material.OAK_LOG) == LOGS
                    && foot.getType() == Material.OAK_SAPLING && inPack(Material.OAK_SAPLING) == 0
                    && lyingInArena(arena, Material.OAK_SAPLING) == 0 && plugin.placesAsked().size() == 1
                    && toldOnly("Ranger has stopped gathering wood: they have the logs you asked for. They picked up 4"
                            + " logs."), treeNow(arena));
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
                    + " is in the pack, and the owner reads one line, which says that no ripe crop is left"
                    + " that they can harvest, not that there is none, and ends \"They may not harvest 1 of the crops"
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
                    && toldOnly("Ranger has stopped gathering crops: there is no ripe crop they can harvest within 16"
                            + " blocks of you. They harvested 0 plants. They may not harvest 1 of the crops"
                            + PROTECTED), fieldNow(arena));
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
                            + " dirt while the plugin is asked, and is not in the pack as well; afterwards the spot is"
                    + " air again, the one sapling is back in the pack, and the owner is told once";
        }

        @Override
        void script() {
            plugin.places(block -> refusal);
            plugin.duringTheNextPlace(() -> saplingsDuringTheAsk = inPack(Material.OAK_SAPLING));
        }

        @Override
        Outcome judge(Arena arena) {
            boolean askedRight = plugin.placesAsked().size() == 1 && isAsAPlayerPlaces(plugin.placesAsked().getFirst());
            return judged(askedRight && saplingsDuringTheAsk == 0 && foot.getType() == Material.AIR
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

    /**
     * HAL-DEF-38: the game ignores a dead player's clicks, so nobody is asked for one. Written to fail on the code
     * before the change, which asks for a dead owner at each step. Hypothesis: not run yet.
     */
    private static final class CropWaitsForADeadOwner extends JudgedField {
        /** Longer than the 60 ticks the errand has for what one plant dropped. */
        private static final int DEAD_FOR = 90;
        private static final int WAITS = 4;
        private final TimesDead dead = new TimesDead();
        /** For each time they were dead, whether all was as it should be at its end. */
        private final List<Boolean> leftAlone = new ArrayList<>();
        private JudgesOwnersPickups pickups;

        @Override
        public String id() {
            return "crop_waits_while_its_owner_is_dead_at_the_harvest_the_pickup_and_the_planting";
        }

        @Override
        public String claim() {
            return "One ripe wheat plant whose owner is dead for 90 ticks four times: before the harvest; again as they"
                    + " die inside that question and a plugin refuses it; as what dropped lies there; and before the"
                    + " planting. Each time no question is raised, nothing is told, nothing moves and the errand goes"
                    + " on once they are alive. It is asked twice for the harvest and once for the planting, the drops"
                    + " are picked up, the plot is planted, and the owner reads the one line of a finished harvest, with no"
                    + " word of a refusal";
        }

        @Override
        int wanted() {
            return 1;
        }

        @Override
        public int timeoutTicks() {
            return 800;
        }

        @Override
        void scene(Arena arena) {
            field(arena, RIPE);
            pickups = new JudgesOwnersPickups(player.id()).listen();
            player.die();
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (!dead.isLongEnough(player, tick, DEAD_FOR)) {
                return;
            }
            leftAlone.add(isLeftAlone(arena));
            switch (leftAlone.size()) {
                case 1 -> {
                    plugin.breaks(block -> Verdict.CANCEL);
                    plugin.duringTheNextBreak(player::die);
                }
                case 2 -> {
                    plugin.breaks(block -> Verdict.ALLOW);
                    plugin.duringTheNextBreak(player::die);
                }
                // The last item is taken in the tick that would plant.
                case 3 -> pickups.duringTheFirstQuestion(item -> itemsLyingNear(plots.getFirst()) == 1,
                        item -> player.die());
                default -> { }
            }
            player.revive();
        }

        private boolean isLeftAlone(Arena arena) {
            boolean waits = owner.told().isEmpty() && companion.workload().hasErrand()
                    && plugin.placesAsked().isEmpty();
            boolean stands = ages().equals(List.of(RIPE)) && nothingMoved(arena) && pickups.asked().isEmpty();
            boolean bare = plots.getFirst().getType() == Material.AIR && plugin.breaksAsked().size() == 2;
            boolean somethingLies = itemsLyingNear(plots.getFirst()) > 0;
            return waits && switch (leftAlone.size()) {
                case 0 -> stands && plugin.breaksAsked().isEmpty();
                case 1 -> stands && plugin.breaksAsked().size() == 1;
                case 2 -> bare && somethingLies && pickups.asked().isEmpty();
                default -> bare && !somethingLies && inPack(Material.WHEAT) > 0;
            };
        }

        @Override
        Outcome judge(Arena arena) {
            int age = ages().getFirst();
            return judged(leftAlone.equals(Collections.nCopies(WAITS, true)) && age >= 0 && age < RIPE
                    && plugin.breaksAsked().size() == 2 && plugin.placesAsked().size() == 1
                    && inPack(Material.WHEAT) > 0 && itemsLyingNear(plots.getFirst()) == 0
                    && toldOnly("Ranger has stopped gathering crops: they have harvested the plants you asked for. They"
                            + " harvested 1 plant."), "left alone while dead: " + leftAlone + "; " + fieldNow(arena)
                    + "; items asked about: " + pickups.asked());
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            pickups.stop();
        }
    }

    /** The same at a tree, whose logs take time to break and lie further off. Hypothesis: not run yet. */
    private static final class TreeWaitsForADeadOwner extends JudgedTree {
        private static final int DEAD_FOR = 90;
        /** Longer than the 40 ticks a falling drop is waited for and the 80 that one lying there is walked to. */
        private static final int DEAD_BESIDE_THE_LOGS_FOR = 160;
        private static final int WAITS = 3;
        private final TimesDead dead = new TimesDead();
        private final List<Boolean> leftAlone = new ArrayList<>();
        private JudgesOwnersPickups pickups;
        private boolean diesAtTheLastLog;

        @Override
        public String id() {
            return "tree_waits_while_its_owner_is_dead_at_the_cut_and_beside_the_logs";
        }

        @Override
        public String claim() {
            return "A 4-log oak whose owner is dead three times: for 90 ticks as the first log is to be cut; for 90"
                    + " more as they die inside that question and a plugin refuses it; and for 160 once the last log is"
                    + " cut and logs lie there. Each time no question is raised, nothing is told and no log is given up."
                    + " Alive again, all 4 logs are cut and picked up, the sapling is planted, and the owner reads the"
                    + " one line of a finished job, with no word of a refusal";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        void script() {
            pickups = new JudgesOwnersPickups(player.id()).listen();
            player.die();
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (leftAlone.size() == 2 && !diesAtTheLastLog && logsStanding(foot, LOGS) == 1) {
                diesAtTheLastLog = true;
                plugin.duringTheNextBreak(player::die);
            }
            if (!dead.isLongEnough(player, tick, leftAlone.size() < 2 ? DEAD_FOR : DEAD_BESIDE_THE_LOGS_FOR)) {
                return;
            }
            leftAlone.add(isLeftAlone(arena));
            if (leftAlone.size() == 1) {
                plugin.breaks(block -> Verdict.CANCEL);
                plugin.duringTheNextBreak(player::die);
            } else {
                plugin.breaks(block -> Verdict.ALLOW);
            }
            player.revive();
        }

        private boolean isLeftAlone(Arena arena) {
            boolean waits = owner.told().isEmpty() && companion.workload().hasErrand()
                    && plugin.placesAsked().isEmpty();
            boolean stands = logsStanding(foot, LOGS) == LOGS && axeWear() == 0 && pickups.asked().isEmpty();
            return waits && switch (leftAlone.size()) {
                case 0 -> stands && plugin.breaksAsked().isEmpty();
                case 1 -> stands && plugin.breaksAsked().size() == 1;
                default -> logsStanding(foot, LOGS) == 0 && plugin.breaksAsked().size() == 1 + LOGS
                        && lyingInArena(arena, Material.OAK_LOG) > 0
                        && lyingInArena(arena, Material.OAK_LOG) + inPack(Material.OAK_LOG) == LOGS
                        && oakLogDropsGivenUp() == 0;
            };
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(leftAlone.equals(Collections.nCopies(WAITS, true)) && logsStanding(foot, LOGS) == 0
                    && inPack(Material.OAK_LOG) == LOGS && foot.getType() == Material.OAK_SAPLING
                    && plugin.breaksAsked().size() == 1 + LOGS && plugin.placesAsked().size() == 1
                    && toldOnly("Ranger has stopped gathering wood: they have the logs you asked for. They picked up 4"
                            + " logs."), "left alone while dead: " + leftAlone + "; " + treeNow(arena));
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            pickups.stop();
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

    private static final class SaplingSwappedDuringTheAsk extends JudgedTree {
        private static final String NAME = "Keepsake";

        @Override
        public String id() {
            return "sapling_swapped_for_a_named_one_during_the_ask_leaves_the_named_one";
        }

        @Override
        public String claim() {
            return "Two plain saplings in the pack; a listener takes every sapling out of the pack inside the question,"
                    + " puts one with a name there, and allows the placing: the sapling asked about is planted, and the"
                    + " named one is still in the pack";
        }

        @Override
        void script() {
            give(Material.OAK_SAPLING, 1);
            plugin.duringTheNextPlace(() -> {
                pack().remove(Material.OAK_SAPLING);
                ItemStack named = new ItemStack(Material.OAK_SAPLING);
                named.editMeta(meta -> meta.itemName(Component.text(NAME)));
                pack().addItem(named);
            });
        }

        @Override
        Outcome judge(Arena arena) {
            int slot = pack().first(Material.OAK_SAPLING);
            boolean namedOneKept = slot >= 0 && pack().getItem(slot).getItemMeta().hasItemName();
            return judged(plugin.placesAsked().size() == 1 && foot.getType() == Material.OAK_SAPLING && namedOneKept
                            && inPack(Material.OAK_SAPLING) == 1 && lyingInArena(arena, Material.OAK_SAPLING) == 0,
                    treeNow(arena) + "; the one in the pack has the name: " + namedOneKept);
        }
    }

    private static final class SoilTakenDuringTheAsk extends JudgedTree {
        @Override
        public String id() {
            return "sapling_whose_soil_a_listener_takes_during_the_ask_is_not_planted";
        }

        @Override
        public String claim() {
            return "One sapling in the pack; a listener turns the dirt under the spot to stone inside the question and"
                    + " allows the placing: no sapling stands there, and the one sapling is back in the pack";
        }

        @Override
        void script() {
            plugin.duringTheNextPlace(() -> foot.getRelative(0, -1, 0).setType(Material.STONE, false));
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(plugin.placesAsked().size() == 1 && foot.getType() == Material.AIR
                    && inPack(Material.OAK_SAPLING) == 1 && lyingInArena(arena, Material.OAK_SAPLING) == 0,
                    treeNow(arena));
        }
    }

    /**
     * The listener breaks the sapling that stands there for the question, so that it drops, grows it into a tree, or
     * builds on the spot. The one sapling of the scene is then a sapling somewhere or spent, never both.
     */
    private static final class PlantChangedDuringTheAsk extends JudgedTree {
        private final Material leaves;
        private final Verdict verdict;
        private int droppedAtTheSpot;

        /** {@code leaves} is what stands there after the listener's work; air is a sapling broken with its drop. */
        PlantChangedDuringTheAsk(Material leaves, Verdict verdict) {
            this.leaves = leaves;
            this.verdict = verdict;
        }

        @Override
        public String id() {
            return switch (leaves) {
                case AIR -> verdict == Verdict.ALLOW ? "sapling_a_listener_breaks_during_the_ask_is_not_doubled"
                        : "sapling_a_listener_breaks_and_refuses_is_not_doubled";
                case OAK_LOG -> "sapling_a_listener_grows_during_the_ask_is_paid_for";
                default -> "spot_a_listener_builds_on_during_the_ask_keeps_its_block";
            };
        }

        @Override
        public String claim() {
            String work = switch (leaves) {
                case AIR -> "breaks the sapling, which drops it,";
                case OAK_LOG -> "puts a log in the sapling's place, as one that grows it at once does,";
                default -> "puts stone in the sapling's place";
            };
            return "One sapling in the pack; a listener " + work + " inside the question and "
                    + (verdict == Verdict.ALLOW ? "allows" : "cancels") + " the placing: " + (leaves == Material.AIR
                    ? "there is one sapling afterwards, in the pack or lying, and none stands"
                    : "what the listener put there stays, the sapling is spent, and no log is told as left standing");
        }

        @Override
        void script() {
            plugin.places(block -> verdict);
            plugin.duringTheNextPlace(() -> {
                if (leaves == Material.AIR) {
                    foot.breakNaturally();
                    droppedAtTheSpot = lyingAt(foot);
                } else {
                    foot.setType(leaves, false);
                }
            });
        }

        @Override
        Outcome judge(Arena arena) {
            Material spot = foot.getType();
            foot.setType(Material.AIR);
            int saplings = inPack(Material.OAK_SAPLING) + lyingInArena(arena, Material.OAK_SAPLING);
            String line = "Ranger has stopped gathering wood: they have the logs you asked for. They picked up 4 logs.";
            return judged(plugin.placesAsked().size() == 1 && spot == leaves
                            && saplings == (leaves == Material.AIR ? 1 : 0) && droppedAtTheSpot == saplings
                            && inPack(Material.OAK_LOG) == LOGS
                            && toldOnly(verdict == Verdict.ALLOW ? line
                                    : line + " They may not plant 1 of the saplings" + PROTECTED),
                    "the spot was " + spot + ", dropped there " + droppedAtTheSpot + "; " + treeNow(arena));
        }
    }

    /** Asked in one moment, beside the companion: the seed is out of the pack when its way back closes. */
    private static final class SeedThatCannotGoBack extends JudgedCheck implements Listener {
        private static final int DX = 2;
        private final boolean bodyGone;
        private final boolean dropRefused;
        private final List<String> logged = new ArrayList<>();
        private Planting.Result result;
        private Block spot;

        SeedThatCannotGoBack(boolean bodyGone, boolean dropRefused) {
            this.bodyGone = bodyGone;
            this.dropRefused = dropRefused;
        }

        @EventHandler
        public void onSpawn(ItemSpawnEvent event) {
            event.setCancelled(event.getEntity().getItemStack().getType() == Material.OAK_SAPLING);
        }

        @Override
        public String id() {
            return dropRefused ? "seed_with_no_way_back_whose_drop_is_refused_is_told_as_lost_in_the_log"
                    : bodyGone ? "seed_of_a_body_gone_during_the_ask_falls_where_it_was_to_grow"
                    : "seed_with_no_room_left_after_a_refusal_falls_where_it_was_to_grow";
        }

        @Override
        public String claim() {
            return "One sapling in the pack; a listener " + (bodyGone ? "takes the companion's body out of the world"
                    + " and allows the placing" : "fills the pack and cancels the placing") + ": nothing is planted,"
                    + " and " + (dropRefused ? "with the drop refused too the planting ends without a throw and one log"
                    + " line says that 1 sapling is lost, and why" : "the one sapling lies on the spot and is not in"
                    + " the pack");
        }

        @Override
        int wanted() {
            return 1;
        }

        @Override
        void scene(Arena arena) {
            arena.block(DX, 0, 0, Material.DIRT);
            spot = blockAt(arena, DX, 1, 0);
            startJudged(arena);
            give(Material.OAK_SAPLING, 1);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (result != null) {
                return;
            }
            Mannequin worksHere = arena.mannequin(0, 0);
            Worker worker = new Worker("Ranger", worksHere, null, companion.pack(), null, owner, logged::add, null);
            plugin.places(block -> bodyGone ? Verdict.ALLOW : Verdict.CANCEL);
            plugin.duringTheNextPlace(bodyGone ? worksHere::remove : this::fillThePack);
            if (dropRefused) {
                Checks.listen(this);
            }
            result = Planting.plant(worker, spot, Material.OAK_SAPLING, Material.OAK_SAPLING.createBlockData(),
                    new Pauses());
            HandlerList.unregisterAll(this);
            inPackThen = inPack(Material.OAK_SAPLING);
            lyingThen = lyingAt(spot);
            spotThen = spot.getType();
        }

        private int inPackThen;
        private int lyingThen;
        private Material spotThen;

        private void fillThePack() {
            for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                if (pack().getItem(slot) == null) {
                    pack().setItem(slot, new ItemStack(Material.STONE, Material.STONE.getMaxStackSize()));
                }
            }
        }

        @Override
        Outcome judge(Arena arena) {
            Planting.Result expected = bodyGone ? Planting.Result.CANCELLED : Planting.Result.PROTECTED;
            return judged(result == expected && spotThen == Material.AIR && inPackThen == 0
                            && lyingThen == (dropRefused ? 0 : 1)
                            && logged.stream().filter(line -> line.startsWith("lost 1 oak_sapling: ")).count()
                            == (dropRefused ? 1 : 0),
                    Checks.fmt("the planting ended %s; the spot %s; saplings in the pack %d, lying %d",
                            result, spotThen, inPackThen, lyingThen));
        }
    }

    /** As a plugin with drops of its own does: it switches the game's off and drops the log itself. */
    private static final class LogsThePluginDropsItself extends JudgedCheck {
        private static final int LOW = 2;
        private final List<Block> feet = new ArrayList<>();

        @Override
        public String id() {
            return "logs_a_plugin_drops_itself_count_once";
        }

        @Override
        public String claim() {
            return "Two 2-log oaks and 4 logs asked for, where a plugin switches the drops off and drops each log"
                    + " itself:"
                    + " both trees are felled, 4 logs are in the pack, and the owner reads that they have the logs"
                    + " asked"
                    + " for and picked up 4, and nothing of logs that dropped nothing";
        }

        @Override
        int wanted() {
            return 2 * LOW;
        }

        @Override
        public int timeoutTicks() {
            return 1000;
        }

        @Override
        void scene(Arena arena) {
            feet.add(plantTree(arena, 0, -3, LOW));
            feet.add(plantTree(arena, 0, 3, LOW));
            startJudged(arena);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 2);
            plugin.breaks(block -> {
                ItemStack own = new ItemStack(block.getType());
                own.editMeta(meta -> meta.itemName(Component.text("Dropped by the plugin")));
                block.getWorld().dropItemNaturally(block.getLocation(), own);
                return Verdict.NO_DROPS;
            });
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = feet.stream().mapToInt(foot -> logsStanding(foot, LOW)).sum();
            int own = Arrays.stream(pack().getContents()).filter(item -> item != null
                    && item.getType() == Material.OAK_LOG && item.getItemMeta().hasItemName())
                    .mapToInt(ItemStack::getAmount).sum();
            return judged(standing == 0 && own == wanted() && inPack(Material.OAK_LOG) == wanted()
                            && toldOnly("Ranger has stopped gathering wood: they have the logs you asked for. They"
                                    + " picked up 4 logs."),
                    Checks.fmt("%d of 4 logs standing, %d in the pack, %d of the plugin's own", standing,
                            inPack(Material.OAK_LOG), own));
        }
    }

    /**
     * The first tree is cut with the drops on, and one of its logs is put by the check into a walled pocket the
     * companion cannot walk into, where it gives that log up and leaves it lying. Only at the second tree does a plugin
     * switch the drops off, and for that tree's first log it drops the log itself, which is picked up. The logs of
     * the first tree that lie must not be counted as logs that dropped nothing, nor bring the order's end. Written
     * to fail on the code that noted the logs left only once some log of the job had been cut with its drops off:
     * Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five.
     *
     * <p>Every drop is put down at rest: the first in the pocket, the others one block from their trunk, on the side
     * the companion comes from. Thrown down by the game's dice at a corner of the trunk's block, half in the floor, the
     * plugin's own log could be pushed over the arena's edge, 2 blocks from there, and was then not picked up.
     */
    private static final class LogsLeftAtAnEarlierTreeAreNotLogsThatDroppedNothing extends JudgedCheck {
        private static final int FIRST_LOGS = 4;
        private static final int SECOND_LOGS = 2;
        private static final int FIRST_DZ = -2;
        private static final int SECOND_DZ = 5;
        private static final int POCKET_DX = TREE_DX + 3;
        private static final int WALL_HEIGHT = 2;
        private static final double NEAR_THE_TRUNK = 2.5;
        private static final double AT_THE_POCKET = 1.5;
        private static final String GOING = "going to the ";
        private final List<UUID> moved = new ArrayList<>();
        private final List<UUID> laidBesideTheFirst = new ArrayList<>();
        private Block firstFoot;
        private Block secondFoot;
        private Location pocket;
        private boolean secondTreeDropsItself;
        private int treesGoneTo;
        private int lyingAtTheSecondTree = -1;

        @Override
        public String id() {
            return "logs_left_lying_at_an_earlier_tree_are_not_told_as_dropped_nothing";
        }

        @Override
        public String claim() {
            return "A 4-log oak cut with the drops on, one log of which lies out of reach and is given up, and then a"
                    + " 2-log oak where a plugin switches the drops off and drops one log itself, with 6 logs asked"
                    + " for: the owner reads that 1 log dropped nothing and 1 was left lying, the order's end is not"
                    + " reached, and the job ends for want of a tree, with 4 logs picked up";
        }

        @Override
        public int timeoutTicks() {
            return 1500;
        }

        @Override
        int wanted() {
            return FIRST_LOGS + SECOND_LOGS;
        }

        @Override
        void scene(Arena arena) {
            firstFoot = plantTree(arena, TREE_DX, FIRST_DZ, FIRST_LOGS);
            secondFoot = plantTree(arena, TREE_DX, SECOND_DZ, SECOND_LOGS);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 1; dy <= WALL_HEIGHT && (dx != 0 || dz != 0); dy++) {
                        arena.block(POCKET_DX + dx, dy, FIRST_DZ + dz, Material.STONE);
                    }
                }
            }
            pocket = arena.at(POCKET_DX, FIRST_DZ, 0.0F);
            startJudged(arena);
            give(Material.IRON_AXE, 1);
            give(Material.OAK_SAPLING, 2);
            plugin.breaks(block -> {
                if (block.getZ() != secondFoot.getZ()) {
                    return Verdict.ALLOW;
                }
                if (!secondTreeDropsItself) {
                    secondTreeDropsItself = true;
                    lay(arena, arena.at(TREE_DX, SECOND_DZ - 1, 0.0F), new ItemStack(block.getType()));
                }
                return Verdict.NO_DROPS;
            });
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            putDownTheFirstTreesDrops(arena);
            for (String line : fresh) {
                if (line.startsWith(GOING) && ++treesGoneTo == 2) {
                    lyingAtTheSecondTree = logsInThePocket(arena);
                }
            }
        }

        /** On the tick it is seen, each drop is put down at rest: the first in the pocket, the others by the trunk. */
        private void putDownTheFirstTreesDrops(Arena arena) {
            Location trunk = firstFoot.getLocation().add(0.5, 0.5, 0.5);
            for (Item drop : arena.world.getNearbyEntitiesByType(Item.class, trunk, NEAR_THE_TRUNK, FIRST_LOGS,
                    item -> item.getItemStack().getType() == Material.OAK_LOG && !isPutDown(item))) {
                boolean isFirst = moved.isEmpty();
                drop.teleport(isFirst ? pocket : arena.at(TREE_DX - 1, FIRST_DZ, 0.0F));
                drop.setVelocity(new Vector());
                (isFirst ? moved : laidBesideTheFirst).add(drop.getUniqueId());
            }
        }

        private boolean isPutDown(Item drop) {
            return moved.contains(drop.getUniqueId()) || laidBesideTheFirst.contains(drop.getUniqueId());
        }

        private int logsInThePocket(Arena arena) {
            return arena.world.getNearbyEntitiesByType(Item.class, pocket, AT_THE_POCKET,
                    item -> item.getItemStack().getType() == Material.OAK_LOG).stream()
                    .mapToInt(item -> item.getItemStack().getAmount()).sum();
        }

        @Override
        Outcome judge(Arena arena) {
            String told = " They picked up 4 logs. They cut 1 more that they had to leave lying. They cut 1 more that"
                    + " dropped nothing.";
            int lying = lyingInArena(arena, Material.OAK_LOG);
            String detail = Checks.fmt("drops the check put out of reach: %d, beside the trunk: %d; trees gone to: %d;"
                            + " logs lying in the"
                            + " pocket when it went to the second: %d; logs standing: %d and %d; %d logs in the"
                            + " pack; %d lying, %d of them in the pocket; the plugin dropped one itself: %b",
                    moved.size(), laidBesideTheFirst.size(), treesGoneTo, lyingAtTheSecondTree,
                    logsStanding(firstFoot, FIRST_LOGS),
                    logsStanding(secondFoot, SECOND_LOGS), inPack(Material.OAK_LOG), lying, logsInThePocket(arena),
                    secondTreeDropsItself);
            return judged(moved.size() == 1 && laidBesideTheFirst.size() == FIRST_LOGS - 1
                    && treesGoneTo == 2 && lyingAtTheSecondTree == 1
                    && timesSaid("left 1 oak_log it could not get to") == 1
                    && logsStanding(firstFoot, FIRST_LOGS) == 0 && logsStanding(secondFoot, SECOND_LOGS) == 0
                    && secondTreeDropsItself && inPack(Material.OAK_LOG) == 4 && lying == 1
                    && logsInThePocket(arena) == 1 && leftLyingAsToldAtTheStop() == 1
                    && owner.told().size() == 1 && lastTold().startsWith(NO_TREE) && lastTold().endsWith(told)
                    && !lastTold().contains("as many logs"), detail);
        }
    }

    /** At each question the log asked for before stands again, so that two would be asked for in turn without end. */
    private static final class LogsPutBackAtEachAsk extends JudgedTree {
        private final boolean takesThemItself;
        private Block askedBefore;

        /** {@code takesThemItself} if the listener takes each log away inside the question, so that none is cut. */
        LogsPutBackAtEachAsk(boolean takesThemItself) {
            this.takesThemItself = takesThemItself;
        }

        @Override
        public String id() {
            return takesThemItself ? "logs_taken_and_put_back_at_each_ask_are_asked_for_twice_each"
                    : "logs_put_back_at_each_ask_are_cut_once_each";
        }

        @Override
        public String claim() {
            return takesThemItself ? "A 4-log oak whose listener takes the log away at each question and puts back the"
                    + " one before: each is asked for twice, none is cut, and the owner reads that the oak was left,"
                    + " and why" : "A 4-log oak that a plugin lets the owner cut without drops, putting the log cut"
                    + " before back at each question: each log is asked for once, and the job ends with 3 told as left"
                    + " standing";
        }

        @Override
        void script() {
            plugin.breaks(block -> {
                if (askedBefore != null) {
                    askedBefore.setType(Material.OAK_LOG, false);
                }
                askedBefore = block;
                if (takesThemItself) {
                    block.setType(Material.AIR, false);
                }
                return takesThemItself ? Verdict.ALLOW : Verdict.NO_DROPS;
            });
        }

        @Override
        Outcome judge(Arena arena) {
            boolean told = takesThemItself ? owner.told().size() == 1 && lastTold().startsWith(NO_TREE)
                    && lastTold().endsWith(" They picked up 0 logs. They left the oak at " + place(foot)
                            + " standing: another plugin changed it each time they were about to break it.")
                    : toldOnly("Ranger has stopped gathering wood: they have cut as many logs as you"
                            + " asked for. They picked up 0 logs. They cut 4 more that dropped nothing. They left 3"
                            + " logs standing in a tree they cut.");
            return judged(told && plugin.breaksAsked().size() == (takesThemItself ? 2 : 1) * LOGS
                    && plugin.breaksAsked().stream().distinct().count() == LOGS
                    && logsStanding(foot, LOGS) == LOGS - 1, treeNow(arena));
        }
    }

    /**
     * A leaf at head height on the way to a tree no log of which is in reach from there, under a spruce log so that it
     * does not decay. Cutting it is not arriving: with the way clear it walks on, with the leaf put back it can't.
     */
    private static final class LeafFarFromTheTree extends JudgedTree {
        private static final int FAR_TREE_DX = 6;
        private static final int LEAF_DX = 0;
        private static final int LEAF_DY = 2;
        private final boolean isPutBack;
        private Block leaf;
        private int putBack;
        private int brokeAt = -1;
        private int gaveUpAt = -1;

        LeafFarFromTheTree(boolean isPutBack) {
            this.isPutBack = isPutBack;
        }

        @Override
        public String id() {
            return isPutBack ? "leaf_in_the_way_put_back_after_the_cut_is_asked_for_once"
                    : "leaf_in_the_way_far_from_the_tree_is_cut_and_the_walk_goes_on";
        }

        @Override
        public String claim() {
            return "A leaf at head height on the way to a 4-log oak that is out of reach from there, "
                    + (isPutBack ? "which a plugin lets the owner cut and puts back each time: it is asked for once,"
                    + " the walk is given up at least 200 ticks later, and the 4 logs stand"
                    : "which the owner may cut: it is cut, the walk goes on, and the oak is felled whole");
        }

        @Override
        int treeDx() {
            return FAR_TREE_DX;
        }

        @Override
        void scene(Arena arena) {
            super.scene(arena);
            leaf = blockAt(arena, LEAF_DX, LEAF_DY, 0);
            placeLeaf(leaf, false);
            arena.block(LEAF_DX, LEAF_DY + 1, 0, Material.SPRUCE_LOG);
        }

        @Override
        void script() {
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            if (isPutBack && leaf.getType() == Material.AIR) {
                placeLeaf(leaf, false);
                putBack++;
            }
            brokeAt = firstTickOf("broke oak_leaves", brokeAt, tick, fresh);
            gaveUpAt = firstTickOf("cannot get to the ", gaveUpAt, tick, fresh);
        }

        @Override
        Outcome judge(Arena arena) {
            return isPutBack ? judgePutBack(arena) : judged(plugin.breaksAsked().size() == 1 + LOGS
                    && plugin.breaksAsked().getFirst().equals(leaf) && timesSaid("broke oak_leaves") == 1
                    && timesSaid("cannot get to the ") == 0 && logsStanding(foot, LOGS) == 0
                    && foot.getType() == Material.OAK_SAPLING && owner.told().size() == 1, treeNow(arena));
        }

        private Outcome judgePutBack(Arena arena) {
            return judged(plugin.breaksAsked().equals(List.of(leaf)) && timesSaid("broke oak_leaves") == 1
                    && putBack == 1 && leaf.getType() == Material.OAK_LEAVES
                    && timesSaid("cannot get to the ") == 1 && logsStanding(foot, LOGS) == LOGS
                    && brokeAt >= 0 && gaveUpAt - brokeAt >= Approach.MOST_WALKING_TICKS
                    && owner.told().size() == 1 && lastTold().startsWith(NO_TREE),
                    treeNow(arena) + Checks.fmt("; leaf broke at tick %d, the walk was given up at tick %d (at least"
                            + " %d ticks after)", brokeAt, gaveUpAt, Approach.MOST_WALKING_TICKS));
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            leaf.setType(Material.AIR);
            arena.block(LEAF_DX, LEAF_DY + 1, 0, Material.AIR);
        }
    }

    /**
     * Every log of the tree is cut and the logs lie 3 blocks from the trunk, out of its work distance. When the last
     * is picked up, the check moves the body 4 blocks from the trunk and puts a leaf at head height between them, under
     * a spruce log so that it does not decay. The leaf holds the body 2.8 blocks from the trunk, since a walk to it
     * starts only beyond 2 (the stand distance and the slack of {@link FollowSteering#closeIn}): nearer than that it
     * has arrived, and plants. Walking back, the body cuts the leaf, a plugin puts it back each time, and the walk is
     * given up: with the tree felled that is no tree to work at, so nothing is planted and the sapling stays in the
     * pack
     * ({@code GatherWood#approach}: it goes to work after a leaf only if a log is in reach). Written to fail on the
     * code that goes to work after the leaf whether or not a log is in reach.
     * Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five.
     */
    private static final class LeafOnTheWayBackAfterTheLastLog extends JudgedTree {
        private static final int LAID_DX = 3;
        private static final double NEAR_THE_TRUNK = 2.5;
        private static final int BODY_DX = 4;
        private static final int LEAF_DX = 2;
        private Block leaf;
        private Block keeper;
        private int putBack;
        private boolean isMoved;
        private int brokeAt = -1;
        private int gaveUpAt = -1;

        @Override
        public String id() {
            return "leaf_in_the_way_back_put_back_after_the_last_log_plants_nothing";
        }

        @Override
        public String claim() {
            return "A 4-log oak all of whose logs are cut and picked up, the body moved 4 blocks from the trunk, and a"
                    + " leaf in the way back that a plugin lets the owner cut and puts back each time: the leaf is"
                    + " asked for once, the walk is given up at least 200 ticks later, no planting is asked for and the"
                    + " sapling stays in the pack";
        }

        @Override
        int wanted() {
            return 2 * LOGS;
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        /** The leaf drops nothing: a sapling from it would be picked up and spoil the count in the pack. */
        @Override
        void script() {
            plugin.breaks(block -> block.getType() == Material.OAK_LEAVES ? JudgesOwnersBlocks.Verdict.NO_DROPS
                    : JudgesOwnersBlocks.Verdict.ALLOW);
        }

        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            Location trunk = foot.getLocation().add(0.5, 0.5, 0.5);
            Location laid = foot.getRelative(LAID_DX, 0, 0).getLocation().add(0.5, 0.0, 0.5);
            for (Item drop : arena.world.getNearbyEntitiesByType(Item.class, trunk, NEAR_THE_TRUNK,
                    item -> item.getItemStack().getType() == Material.OAK_LOG)) {
                drop.teleport(laid);
                drop.setVelocity(new Vector());
            }
            if (leaf == null && inPack(Material.OAK_LOG) == LOGS) {
                putLeafBetween();
            }
            if (leaf != null && leaf.getType() == Material.AIR) {
                placeLeaf(leaf, false);
                putBack++;
            }
            brokeAt = firstTickOf("broke oak_leaves", brokeAt, tick, fresh);
            gaveUpAt = firstTickOf("cannot get to the ", gaveUpAt, tick, fresh);
        }

        /** The body 4 blocks from the trunk, and between them the leaf at head height. */
        private void putLeafBetween() {
            leaf = foot.getRelative(LEAF_DX, 1, 0);
            keeper = leaf.getRelative(0, 1, 0);
            placeLeaf(leaf, false);
            keeper.setType(Material.SPRUCE_LOG, false);
            isMoved = body().teleport(foot.getRelative(BODY_DX, 0, 0).getLocation().add(0.5, 0.0, 0.5));
        }

        @Override
        Outcome judge(Arena arena) {
            boolean walkEnded = brokeAt >= 0 && gaveUpAt - brokeAt >= Approach.MOST_WALKING_TICKS;
            return judged(isMoved && plugin.breaksAsked().size() == LOGS + 1
                    && plugin.breaksAsked().getLast().equals(leaf) && plugin.placesAsked().isEmpty()
                    && timesSaid("broke oak_leaves") == 1
                    && putBack == 1 && leaf.getType() == Material.OAK_LEAVES && walkEnded
                    && timesSaid("cannot get to the ") == 1 && logsStanding(foot, LOGS) == 0
                    && foot.getType() == Material.AIR && inPack(Material.OAK_SAPLING) == 1
                    && inPack(Material.OAK_LOG) == LOGS && owner.told().size() == 1 && lastTold().startsWith(NO_TREE),
                    treeNow(arena) + Checks.fmt("; body moved: %b, leaf put back %d time(s), broke at tick %d, the walk"
                            + " was given up at tick %d (at least %d ticks after)", isMoved, putBack, brokeAt,
                            gaveUpAt, Approach.MOST_WALKING_TICKS));
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            if (leaf != null) {
                leaf.setType(Material.AIR);
                keeper.setType(Material.AIR);
            }
        }
    }

    /** The logs may be cut and the leaves may not, and there is no sapling to replant with. */
    private static final class RefusedLeafAfterTheTree extends JudgedCheck {
        private static final int LOW = 3;
        private Block foot;

        @Override
        public String id() {
            return "refused_leaf_after_a_felled_tree_is_no_refused_tree";
        }

        @Override
        public String claim() {
            return "A 3-log oak whose logs a plugin lets the owner cut and whose leaves it does not, with no sapling in"
                    + " the pack: the tree is felled, one leaf is asked for, and the owner's one line says nothing of a"
                    + " tree they may not cut";
        }

        @Override
        int wanted() {
            return LOW;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOW);
            startJudged(arena);
            give(Material.IRON_AXE, 1);
            plugin.breaks(block -> Tree.isGrownLeaf(block) ? Verdict.CANCEL : Verdict.ALLOW);
        }

        @Override
        Outcome judge(Arena arena) {
            long leaves = plugin.breaksAsked().stream().filter(Tree::isGrownLeaf).count();
            return judged(logsStanding(foot, LOW) == 0 && inPack(Material.OAK_LOG) == LOW && leaves == 1
                            && toldOnly("Ranger has stopped gathering wood: they have the logs you asked for. They"
                                    + " picked"
                                    + " up 3 logs. They could not replant the oak at " + place(foot)
                                    + ": no sapling fell."),
                    Checks.fmt("%d of 3 logs standing, %d in the pack, %d leaves asked for", logsStanding(foot, LOW),
                            inPack(Material.OAK_LOG), leaves));
        }
    }

    /** The listener turns the log it is asked about, each time, so that it is never the block that was asked about. */
    private static final class LogTurnedAtEachAsk extends JudgedTree {
        private final Verdict verdict;

        LogTurnedAtEachAsk(Verdict verdict) {
            this.verdict = verdict;
        }

        @Override
        public String id() {
            return verdict == Verdict.CANCEL ? "log_refused_and_turned_at_each_ask_is_a_refused_tree"
                    : "log_allowed_and_turned_at_each_ask_ends_too";
        }

        @Override
        public String claim() {
            return "A 4-log oak where a listener turns the log on its side or upright again at each question and "
                    + (verdict == Verdict.CANCEL ? "refuses it: it is asked once, and the owner reads that 1 tree may"
                    + " not"
                    + " be cut" : "allows it: it is asked twice, and the owner reads that the tree was left, and why")
                    + "; the 4 logs stand and the job ends";
        }

        @Override
        void script() {
            plugin.breaks(block -> {
                Orientable log = (Orientable) block.getBlockData();
                log.setAxis(log.getAxis() == Axis.Y ? Axis.X : Axis.Y);
                block.setBlockData(log, false);
                return verdict;
            });
        }

        @Override
        Outcome judge(Arena arena) {
            boolean refused = verdict == Verdict.CANCEL;
            String why = refused ? " They may not cut 1 of the trees" + PROTECTED : " They left the oak at "
                    + place(foot) + " standing: another plugin changed it each time they were about to break it.";
            return judged(plugin.breaksAsked().equals(refused ? List.of(foot) : List.of(foot, foot))
                    && logsStanding(foot, LOGS) == LOGS && inPack(Material.OAK_LOG) == 0
                    && lyingInArena(arena, Material.OAK_LOG) == 0 && axeWear() == 0 && owner.told().size() == 1
                    && lastTold().startsWith(NO_TREE) && lastTold().endsWith(" They picked up 0 logs." + why),
                    treeNow(arena));
        }
    }

    private static final class MixedRefusals extends JudgedField {
        private Block harvested;

        @Override
        public String id() {
            return "refused_planting_and_two_refused_plots_end_the_harvest";
        }

        @Override
        public String claim() {
            return "Four ripe plots where a plugin lets the owner harvest the first asked for, not plant it again, and"
                    + " not harvest any other: the third refusal ends the job with 2 plots refused and the fourth never"
                    + " asked for, and the owner reads both kinds in one line";
        }

        @Override
        int wanted() {
            return 4;
        }

        @Override
        void scene(Arena arena) {
            field(arena, RIPE, RIPE, RIPE, RIPE);
            plugin.breaks(block -> {
                harvested = harvested == null ? block : harvested;
                return block.equals(harvested) ? Verdict.ALLOW : Verdict.CANCEL;
            });
            plugin.places(block -> Verdict.CANCEL);
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(plugin.breaksAsked().size() == 3 && plugin.breaksAsked().stream().distinct().count() == 3
                    && plugin.placesAsked().size() == 1 && ages().stream().filter(age -> age == RIPE).count() == 3
                    && toldOnly("Ranger has stopped gathering crops: they may not plant 1 of the crops or harvest 2 of"
                            + " the crops" + PROTECTED + " They harvested 1 plant."), fieldNow(arena));
        }
    }

    /** The saplings lying on this block, not elsewhere in the arena. */
    private static int lyingAt(Block spot) {
        return spot.getWorld().getNearbyEntitiesByType(Item.class, spot.getLocation().add(0.5, 0.5, 0.5), 1.0).stream()
                .map(Item::getItemStack).filter(item -> item.getType() == Material.OAK_SAPLING)
                .mapToInt(ItemStack::getAmount).sum();
    }

    /** A world other than the arena's, or null if the server has only one: the check then fails and says so. */
    private static World anotherWorldThan(World here) {
        return Bukkit.getWorlds().stream().filter(world -> !world.equals(here)).findFirst().orElse(null);
    }

    /** Away before the companion asks, or taken away by a listener inside the question that then allows. */
    private static final class OwnerAwayFromATree extends JudgedTree {
        private final boolean duringTheAsk;
        private World elsewhere;

        OwnerAwayFromATree(boolean duringTheAsk) {
            this.duringTheAsk = duringTheAsk;
        }

        @Override
        public String id() {
            return duringTheAsk ? "tree_of_an_owner_moved_away_during_the_ask_stands"
                    : "tree_of_an_owner_who_cannot_be_asked_stands";
        }

        @Override
        public String claim() {
            return (duringTheAsk ? "A listener moves the player whose rights are asked to another world inside the"
                    + " first"
                    + " question about a tree, and allows the break:" : "The player whose rights are asked is in"
                    + " another"
                    + " world while the companion reaches a tree: no event is raised,") + " the 4 logs stand, and the"
                    + " owner reads that it can only be asked while they are in this world";
        }

        @Override
        void script() {
            elsewhere = anotherWorldThan(foot.getWorld());
            if (elsewhere != null && duringTheAsk) {
                plugin.duringTheNextBreak(() -> player.moveTo(elsewhere.getSpawnLocation()));
            } else if (elsewhere != null) {
                player.moveTo(elsewhere.getSpawnLocation());
            }
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(elsewhere != null && logsStanding(foot, LOGS) == LOGS
                    && plugin.breaksAsked().size() == (duringTheAsk ? 1 : 0)
                    && toldOnly("Ranger has stopped gathering wood: they may not cut trees" + AWAY
                    + " They picked up 0 logs."), treeNow(arena) + "; another world: " + elsewhere);
        }
    }

    /** The same at a furnace. */
    private static final class OwnerAwayFromAFurnace extends JudgedCheck implements Listener {
        private final boolean duringTheAsk;
        private Block furnace;
        private World elsewhere;
        private int clicks;

        OwnerAwayFromAFurnace(boolean duringTheAsk) {
            this.duringTheAsk = duringTheAsk;
        }

        @EventHandler
        public void onClick(PlayerInteractEvent event) {
            if (event.getPlayer().getUniqueId().equals(player.id())) {
                clicks++;
                player.moveTo(elsewhere.getSpawnLocation());
            }
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            HandlerList.unregisterAll(this);
        }

        @Override
        public String id() {
            return duringTheAsk ? "furnace_of_an_owner_moved_away_during_the_ask_is_left_alone"
                    : "furnace_of_an_owner_who_cannot_be_asked_is_left_alone";
        }

        @Override
        public String claim() {
            return (duringTheAsk ? "A listener moves the player whose rights are asked to another world inside the"
                    + " question about the furnace, and does not refuse:" : "The player whose rights are asked is in"
                    + " another world while the companion smelts:") + " the furnace"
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
            if (elsewhere != null && duringTheAsk) {
                Checks.listen(this);
            } else if (elsewhere != null) {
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
            return judged(elsewhere != null && clicks == (duringTheAsk ? 1 : 0) && empty
                            && inPack(Material.OAK_LOG) == wanted()
                            && owner.told().stream().filter(told::equals).count() == 1
                            && owner.told().stream().noneMatch(line -> line.contains("protected")),
                    Checks.fmt("the furnace empty: %b; %d logs in the pack; another world: %s", empty,
                            inPack(Material.OAK_LOG), elsewhere));
        }
    }
}
