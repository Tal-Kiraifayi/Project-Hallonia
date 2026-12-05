package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Plural;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/**
 * The errand "gather crops": harvest ripe crops near the owner and plant each one again.
 *
 * <p>One plant at a time, the nearest first. The companion walks up to it, breaks it as a player would
 * (a crop breaks at once), picks up what dropped, and plants the same crop back from the seed it now
 * carries. It never touches a plant that is not fully grown, so the field keeps growing.
 *
 * <p>It stops when it has harvested the plants asked for, when its pack has no empty slot left, when no
 * ripe crop is left in range, or when its owner has walked away.
 *
 * <p>Known limits: it walks in a straight line across the field; a jump onto farmland can trample it, as
 * any mob's can. Wheat sometimes drops no seed, and then that plot stays empty unless the pack had a seed.
 *
 * @platform.paper crop-plant: Block#canPlace(BlockData) for the game's own "can this grow here", then
 *     setBlockData with the crop at age 0, and one seed taken from the pack. Tested for wheat.
 * @platform.neoforge crop-plant: BlockState.canSurvive(level, pos) and level.setBlockAndUpdate with the
 *     crop's default state, as the game's HarvestFarmland does. Not built.
 */
final class HarvestCrops implements Errand {
    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    enum Stop {
        COUNT_REACHED("count reached", "it has harvested the plants you asked for"),
        PACK_FULL("pack full", "its pack has no empty slot left"),
        NO_CROP("no ripe crop in range", "there is no ripe crop within " + (int) WorkArea.SEARCH_RANGE + " blocks of you"),
        OWNER_FAR("owner too far", "you are more than " + (int) WorkArea.LEASH + " blocks away");

        private final String forLog;
        private final String forOwner;

        Stop(String forLog, String forOwner) {
            this.forLog = forLog;
            this.forOwner = forOwner;
        }

        String forLog() {
            return forLog;
        }
    }

    private enum Step { SEEK, APPROACH, HARVEST, COLLECT }

    private static final double STAND_DISTANCE = 1.5;
    private static final double PICKUP_DISTANCE = 0.5;
    private static final double COLLECT_RADIUS = 2.5;
    private static final int COLLECT_BUDGET = 60;

    private final int wanted;
    private final BlockBreaker breaker = new BlockBreaker();
    private final Pickup pickup = new Pickup();
    private final Set<Block> skippedPlots = new HashSet<>();
    private final Set<UUID> ignoredItems = new HashSet<>();
    private Step step = Step.SEEK;
    private int stepTicks;
    private Block plot;
    private WalkToSpot walk;
    private Material crop;
    private int harvested;

    HarvestCrops(int wanted) {
        this.wanted = wanted;
    }

    @Override
    public String name() {
        return "gather crops";
    }

    @Override
    public boolean tick(Worker worker) {
        pickup.tick(worker);
        if (WorkArea.ownerIsFar(worker)) {
            return stop(worker, Stop.OWNER_FAR);
        }
        stepTicks++;
        return switch (step) {
            case SEEK -> seek(worker);
            case APPROACH -> approach(worker);
            case HARVEST -> harvest(worker);
            case COLLECT -> collect(worker);
        };
    }

    /** Whatever interrupted it may have walked it away from the plant, so it walks back before it goes on. */
    @Override
    public void pause(Worker worker) {
        breaker.pause(worker);
        if (step == Step.HARVEST) {
            walk.restartClock();
            go(Step.APPROACH);
        }
    }

    private boolean seek(Worker worker) {
        if (harvested >= wanted) {
            return stop(worker, Stop.COUNT_REACHED);
        }
        if (worker.pack().getInventory().firstEmpty() < 0) {
            return stop(worker, Stop.PACK_FULL);
        }
        plot = Crops.nearestRipe(worker.body().getLocation(), worker.owner().location(), WorkArea.SEARCH_RANGE, skippedPlots);
        if (plot == null) {
            return stop(worker, Stop.NO_CROP);
        }
        crop = plot.getType();
        walk = new WalkToSpot(middleOf(plot), STAND_DISTANCE, WalkToSpot.STEERING);
        go(Step.APPROACH);
        return true;
    }

    private boolean approach(Worker worker) {
        switch (walk.tick(worker)) {
            case NO_WAY -> {
                worker.say().accept("cannot get to the " + describe());
                return giveUpOnPlot();
            }
            case THERE -> go(Step.HARVEST);
            case WALKING, GONE -> { }
        }
        return true;
    }

    /** A crop breaks on the tick the hand touches it; the loop is there for a plant that would not. */
    private boolean harvest(Worker worker) {
        worker.steering().stop();
        if (!breaker.isBusy() && !Crops.isRipe(plot)) {
            go(Step.SEEK);
            return true;
        }
        BlockBreaker.Result result = breaker.isBusy() ? breaker.tick(worker) : breaker.start(worker, plot);
        if (result == BlockBreaker.Result.BROKE) {
            harvested++;
            go(Step.COLLECT);
        } else if (result == BlockBreaker.Result.REFUSED) {
            worker.say().accept("not allowed to harvest the " + describe());
            return giveUpOnPlot();
        }
        return true;
    }

    /** Walks to what dropped, nearest first, then plants the plot again and looks for the next plant. */
    private boolean collect(Worker worker) {
        List<Item> lying = Pickup.lyingNear(worker, middleOf(plot), COLLECT_RADIUS, ignoredItems);
        if (!lying.isEmpty() && stepTicks > COLLECT_BUDGET) {
            lying.forEach(item -> ignoredItems.add(item.getUniqueId()));
            worker.say().accept("left " + Plural.of(lying.size(), "item") + " it could not get to");
            lying = List.of();
        }
        if (!lying.isEmpty()) {
            worker.steering().closeIn(lying.getFirst().getLocation(), PICKUP_DISTANCE);
            return true;
        }
        replant(worker);
        go(Step.SEEK);
        return true;
    }

    /** The same crop goes back on the plot, if the pack has its seed and the game lets it grow there. */
    private void replant(Worker worker) {
        Material seed = Crops.seedFor(crop);
        BlockData young = crop.createBlockData();
        if (!worker.pack().getInventory().contains(seed)) {
            worker.say().accept("no " + Toolbelt.name(new ItemStack(seed)) + " to replant the " + describe());
            return;
        }
        if (!plot.getType().isAir() || !plot.canPlace(young) || !BlockChanges.allowed(worker.body(), plot, young)) {
            worker.say().accept("could not replant the " + describe());
            return;
        }
        worker.pack().getInventory().removeItem(new ItemStack(seed));
        plot.setBlockData(young);
        worker.body().swingMainHand();
        plot.getWorld().playSound(plot.getLocation(), young.getSoundGroup().getPlaceSound(), 1.0F, 1.0F);
        worker.say().accept("replanted the " + describe());
    }

    private boolean giveUpOnPlot() {
        skippedPlots.add(plot);
        go(Step.SEEK);
        return true;
    }

    private boolean stop(Worker worker, Stop why) {
        breaker.pause(worker);
        worker.steering().stop();
        worker.say().accept("harvest stopped: " + why.forLog + "; " + Plural.of(harvested, "plant") + " harvested");
        worker.owner().tell(DemoCompanion.NAME + " has stopped gathering crops: " + why.forOwner
                + ". It harvested " + Plural.of(harvested, "plant") + ".");
        return false;
    }

    /** For the log, for example "wheat at 104 101 8". */
    private String describe() {
        return Toolbelt.name(new ItemStack(Crops.seedFor(crop))).replace("_seeds", "") + " at "
                + plot.getX() + " " + plot.getY() + " " + plot.getZ();
    }

    private static Location middleOf(Block block) {
        return block.getLocation().add(0.5, 0.0, 0.5);
    }

    private void go(Step next) {
        step = next;
        stepTicks = 0;
    }
}
