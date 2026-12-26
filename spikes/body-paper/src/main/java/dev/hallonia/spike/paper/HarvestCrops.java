package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.loop.Order;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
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
 * ripe crop is left in range, or when its owner has walked away; between harvesting a plot and planting it
 * again, its owner walking away sets the errand aside instead, to be finished later ({@link Workload}).
 *
 * <p>Known limits: it walks in a straight line across the field; a jump onto farmland can trample it, as
 * any mob's can. Wheat sometimes drops no seed, and then that plot stays empty unless the pack had a seed.
 * The planting itself, and its platform notes, are in {@link Planting}.
 */
final class HarvestCrops implements Errand {
    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    enum Stop {
        COUNT_REACHED("count reached", "they have harvested the plants you asked for"),
        PACK_FULL("pack full", "their pack has no empty slot left"),
        NO_CROP("no ripe crop in range", "there is no ripe crop within " + (int) WorkArea.SEARCH_RANGE + " blocks of you"),
        OWNER_FAR(GatherStop.OWNER_FAR);

        private final GatherStop.Reason reason;

        Stop(String forLog, String forOwner) {
            this(new GatherStop.Reason(forLog, forOwner));
        }

        Stop(GatherStop.Reason reason) {
            this.reason = reason;
        }

        String forLog() {
            return reason.forLog();
        }
    }

    private enum Step { SEEK, APPROACH, HARVEST, COLLECT }

    private static final double STAND_DISTANCE = 1.5;
    private static final double PICKUP_DISTANCE = 0.5;
    private static final double COLLECT_RADIUS = 2.5;
    /** For all that dropped from one plant together, not for each drop as in {@link TreeDrops}. */
    private static final int COLLECT_BUDGET = 60;
    private static final GatherStop STOPPED = new GatherStop(GatherStop.HARVEST_WORD, "gathering crops");

    private final int wanted;
    private final BlockBreaker breaker = new BlockBreaker();
    private final Pickup pickup = new Pickup();
    private final Set<Block> skippedPlots = new HashSet<>();
    private final NearbyDrops drops = new NearbyDrops(COLLECT_RADIUS);
    private Step step = Step.SEEK;
    private int stepTicks;
    private Block plot;
    private WalkToSpot walk;
    private Material crop;
    private int harvested;
    /** Set when it stops; null until then. */
    private ErrandEnding ending;

    HarvestCrops(int wanted) {
        this.wanted = wanted;
    }

    @Override
    public String name() {
        return "gather crops";
    }

    @Override
    public String orderWord() {
        return "gather";
    }

    /** The order's kind and how many plants are wanted, as the decision log writes them. */
    @Override
    public Map<String, Object> arguments() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(Order.KIND, "crops");
        arguments.put(Order.COUNT, wanted);
        return arguments;
    }

    @Override
    public String doing() {
        return "gathering crops";
    }

    @Override
    public String progress() {
        return harvested + " of " + Plural.of(wanted, "plant");
    }

    /** A plot it has harvested and not yet planted again: from the break until the replanting after the pickup. */
    @Override
    public Optional<PartDone> partDone() {
        if (step != Step.COLLECT) {
            return Optional.empty();
        }
        return Optional.of(new PartDone("the " + describe().replace(" at ", " plot at "), "is harvested and not planted again",
                middleOf(plot), true));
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

    @Override
    public ErrandEnding ending() {
        return Objects.requireNonNull(ending, "asked how it ended before it ended");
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
        crop = plot.getType(); // Found this tick by Crops.nearestRipe, which reads only a column that is loaded.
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
        List<Item> lying = drops.lyingNear(worker, middleOf(plot));
        if (!lying.isEmpty() && stepTicks > COLLECT_BUDGET) {
            lying.forEach(drops::giveUp);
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
        worker.say().accept(switch (Planting.plant(worker, plot, seed, crop.createBlockData())) {
            case NOTHING_TO_PLANT -> "no " + Toolbelt.name(new ItemStack(seed)) + " to replant the " + describe();
            case CANNOT_GROW_THERE -> "could not replant the " + describe();
            case PLANTED -> "replanted the " + describe();
        });
    }

    private boolean giveUpOnPlot() {
        skippedPlots.add(plot);
        go(Step.SEEK);
        return true;
    }

    /** Tells why it stopped and keeps that as its ending. Always returns false: the errand is over. */
    private boolean stop(Worker worker, Stop why) {
        String plants = Plural.of(harvested, "plant");
        ending = STOPPED.report(worker, breaker::pause, StopReasons.of(why), why.reason, plants + " harvested",
                "They harvested " + plants + ".");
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
