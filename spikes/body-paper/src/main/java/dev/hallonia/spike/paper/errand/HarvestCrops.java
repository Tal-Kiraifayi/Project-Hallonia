package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.AskedOnce;
import dev.hallonia.spike.core.Pauses;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.RefusedDeeds.Deed;
import dev.hallonia.spike.core.TypedWord;
import dev.hallonia.spike.core.loop.Order;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.workload.Workload;
import dev.hallonia.spike.paper.world.Crops;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
 * <p>It harvests and plants only what its owner may (issue 511). A refused plot is left and another tried; the third
 * refusal, of a harvest or of a planting, ends the errand ({@link RefusedWork}). With only refused crops left ripe it
 * does not say that there is none. While its owner is dead it asks nobody: it waits at the plot, without end, until
 * they are alive or gone.
 *
 * <p>It walks in a straight line across the field. A jump or a drop onto farmland does not trample it
 * ({@link dev.hallonia.spike.paper.body.FarmlandRule}).
 *
 * <p>Known limit: wheat sometimes drops no seed, and then that plot stays empty unless the pack had a seed.
 * The planting itself, and its platform notes, are in {@link Planting}.
 */
public final class HarvestCrops implements Errand {
    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    public enum Stop {
        COUNT_REACHED("count reached", "they have harvested the plants you asked for"),
        PACK_FULL("pack full", "their pack has no empty slot left"),
        NO_CROP("no ripe crop in range", "there is no ripe crop within " + (int) WorkArea.SEARCH_RANGE + " blocks of you"),
        OWNER_FAR(GatherStop.OWNER_FAR),
        /** The owner is offline or in another world, so nobody can be asked what they may do here. */
        OWNER_AWAY("owner cannot be asked", ProtectedPlaces.mayNotWhileAway("they", "harvest crops")),
        /** The last refusal the job takes; the owner reads what was refused ({@link RefusedWork#tooMany}). */
        PROTECTED_PLACE(RefusedWork.TOO_MANY_FOR_LOG, ProtectedPlaces.WHY_REFUSED);

        private final GatherStop.Reason reason;

        Stop(String forLog, String forOwner) {
            this(new GatherStop.Reason(forLog, forOwner));
        }

        Stop(GatherStop.Reason reason) {
            this.reason = reason;
        }

        GatherStop.Reason reason() {
            return reason;
        }

        public String forLog() {
            return reason.forLog();
        }
    }

    private enum Step { SEEK, APPROACH, HARVEST, COLLECT }

    /** Ripe crops are left, and each of them it may not harvest, or cannot. */
    private static final GatherStop.Reason NO_CROP_FOR_THEM = new GatherStop.Reason("no ripe crop it may harvest",
            "there is no ripe crop they can harvest within " + (int) WorkArea.SEARCH_RANGE + " blocks of you");
    private static final double STAND_DISTANCE = 1.5;
    private static final double PICKUP_DISTANCE = 0.5;
    private static final double COLLECT_RADIUS = 2.5;
    /** For all that dropped from one plant together, not for each drop as in {@link TreeDrops}. */
    private static final int COLLECT_BUDGET = 60;
    private static final Deed HARVEST_CROP = new Deed("harvest", "crops");
    private static final Deed PLANT_CROP = new Deed("plant", "crops");
    private static final GatherStop STOPPED = new GatherStop(GatherStop.HARVEST_WORD, "gathering crops");

    private final int wanted;
    private final BlockBreaker breaker = new BlockBreaker();
    private final AskedOnce asked = new AskedOnce();
    private final RefusedWork refusedWork = new RefusedWork();
    private final Pauses pauses = new Pauses();
    private final Pickup pickup = new Pickup((item, amount) -> { }, asked, refusedWork, pauses);
    private final Set<Block> skippedPlots = new HashSet<>();
    /** Those of the skipped plots that would not be harvested, not the ones it could not get to. */
    private final Set<Block> refusedPlots = new HashSet<>();
    /** Those that went at two questions, and what each was: told at the end if it stands there again. */
    private final Map<Block, String> goneAgain = new LinkedHashMap<>();
    /** Sentences for the owner's last line, about plants it had to leave. */
    private final List<String> notesForOwner = new ArrayList<>();
    private final NearbyDrops drops = new NearbyDrops(COLLECT_RADIUS, asked, pickup::asksNoMore);
    private Step step = Step.SEEK;
    private int stepTicks;
    private Block plot;
    private WalkToSpot walk;
    private Material crop;
    private int harvested;
    /** True from the log's line that it waits for a dead owner to replant until that wait is over. */
    private boolean waitsToReplant;
    /** Set when it stops; null until then. */
    private ErrandEnding ending;

    public HarvestCrops(int wanted) {
        this.wanted = wanted;
    }

    @Override
    public String name() {
        return "gather crops";
    }

    @Override
    public String orderWord() {
        return TypedWord.GATHER.wire();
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
                Workplaces.middleOf(plot), true));
    }

    @Override
    public boolean tick(Worker worker) {
        if (!pickup.tick(worker)) {
            // Set aside, or its body dead, inside a question about an item: this tick does nothing more.
            return true;
        }
        // Its own rule (E-06, row 3a): far from its owner it begins nothing. A plot it has harvested it plants;
        // whether a far owner stops it before that is the events table's to say (stopForOwnerFar).
        if (WorkArea.ownerIsFar(worker) && partDone().isEmpty()) {
            return stop(worker, Stop.OWNER_FAR);
        }
        stepTicks++;
        if ((step == Step.APPROACH || step == Step.HARVEST) && hasStoppedForItsOwner(worker)) {
            return false;
        }
        return switch (step) {
            case SEEK -> seek(worker);
            case APPROACH -> approach(worker);
            case HARVEST -> harvest(worker);
            case COLLECT -> collect(worker);
        };
    }

    /** As at the start of a {@link #tick}, what lies in reach is picked up first, so that the tally counts it. */
    @Override
    public OwnerFarStop stopForOwnerFar(Worker worker) {
        if (!pickup.tick(worker)) {
            return OwnerFarStop.NOT_NOW;
        }
        stop(worker, Stop.OWNER_FAR);
        return OwnerFarStop.STOPPED;
    }

    @Override
    public ErrandEnding ending() {
        return Objects.requireNonNull(ending, "asked how it ended before it ended");
    }

    /** Whatever interrupted it may have walked it away from the plant, so it walks back before it goes on. */
    @Override
    public void pause(Worker worker) {
        pauses.note();
        refusedWork.pause();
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
        if (hasStoppedForItsOwner(worker)) {
            return false;
        }
        if (worker.pack().getInventory().firstEmpty() < 0) {
            return stop(worker, Stop.PACK_FULL);
        }
        plot = Crops.nearestRipe(worker.body().getLocation(), worker.owner().location(), WorkArea.SEARCH_RANGE, skippedPlots);
        if (plot == null) {
            return stop(worker, Stop.NO_CROP, noCropLeft(refusedPlots.stream().anyMatch(Crops::isRipe)));
        }
        crop = plot.getType(); // Found this tick by Crops.nearestRipe, which reads only a column that is loaded.
        walk = new WalkToSpot(Workplaces.middleOf(plot), STAND_DISTANCE, WalkToSpot.STEERING);
        go(Step.APPROACH);
        return true;
    }

    /** Stops the errand, and is true, if its owner cannot be asked or its last refusal has come. */
    private boolean hasStoppedForItsOwner(Worker worker) {
        if (refusedWork.isOwnerAway()) {
            stop(worker, Stop.OWNER_AWAY);
        } else if (refusedWork.isOwnerAwayForItems()) {
            stop(worker, Stop.OWNER_AWAY, RefusedWork.ITEMS_AWAY);
        } else if (refusedWork.isTooMuch()) {
            stop(worker, Stop.PROTECTED_PLACE, refusedWork.tooMany());
        } else {
            return false;
        }
        return true;
    }

    /** Why it stops with no crop to go to; {@code refusedOnesStandRipe} if one it may not harvest is still ripe. */
    static GatherStop.Reason noCropLeft(boolean refusedOnesStandRipe) {
        return refusedOnesStandRipe ? NO_CROP_FOR_THEM : Stop.NO_CROP.reason;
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
        return switch (result) {
            case BROKE, BROKE_WITHOUT_DROPS -> {
                harvested++;
                go(Step.COLLECT);
                yield true;
            }
            case PROTECTED -> {
                refusedWork.refused(HARVEST_CROP);
                yield leavePlotUnharvested(worker);
            }
            case OWNER_AWAY -> {
                refusedWork.ownerIsAway();
                yield leavePlotUnharvested(worker);
            }
            case KEEPS_CHANGING -> {
                notesForOwner.add(RefusedWork.keptChanging("the " + describe()));
                yield leavePlotUnharvested(worker);
            }
            case GONE_AGAIN -> {
                goneAgain.put(plot, describe());
                yield leavePlotUnharvested(worker);
            }
            case REFUSED -> leavePlotUnharvested(worker);
            // CANCELLED: the pause has already sent it back to the walk.
            case WORKING, RESTING, GONE, CANCELLED -> true;
        };
    }

    private boolean leavePlotUnharvested(Worker worker) {
        worker.say().accept("not allowed to harvest the " + describe());
        refusedPlots.add(plot);
        return giveUpOnPlot();
    }

    /** Walks to what dropped, nearest first, then plants the plot again and looks for the next plant. */
    private boolean collect(Worker worker) {
        if (worker.owner().protectedPlaces().mustWaitToAskAbout(plot)) {
            // What dropped may not be picked up while its owner is dead, so the time for it does not run.
            stepTicks--;
        }
        List<Item> lying = drops.lyingNear(worker, Workplaces.middleOf(plot));
        if (!lying.isEmpty() && stepTicks > COLLECT_BUDGET) {
            lying.forEach(drops::giveUp);
            worker.say().accept("left " + Plural.of(lying.size(), "item") + " it could not get to");
            lying = List.of();
        }
        if (!lying.isEmpty()) {
            worker.steering().closeIn(lying.getFirst().getLocation(), PICKUP_DISTANCE);
            return true;
        }
        // Set aside inside the question, or its owner dead: the seed is in the pack, and it plants once it goes on.
        if (!isStillToPlant(replant(worker))) {
            go(Step.SEEK);
        }
        return true;
    }

    private static boolean isStillToPlant(Planting.Result planted) {
        return planted == Planting.Result.CANCELLED || planted == Planting.Result.OWNER_DEAD;
    }

    /** The same crop goes back on the plot, if the pack has its seed and the game lets it grow there. */
    private Planting.Result replant(Worker worker) {
        Material seed = Crops.seedFor(crop);
        Planting.Result planted = Planting.plant(worker, plot, seed, crop.createBlockData(), pauses);
        if (planted == Planting.Result.OWNER_DEAD) {
            // Comes back on each tick until they are alive: nothing to tell, and one line in the log as it begins.
            if (!waitsToReplant) {
                waitsToReplant = true;
                worker.say().accept("waits to replant the " + describe() + ": " + ProtectedPlaces.WHY_IT_WAITS);
            }
            return planted;
        }
        waitsToReplant = false;
        worker.say().accept(switch (planted) {
            case NOTHING_TO_PLANT -> "no " + Toolbelt.name(new ItemStack(seed)) + " to replant the " + describe();
            case CANNOT_GROW_THERE -> "could not replant the " + describe();
            case PROTECTED, OWNER_AWAY -> "not allowed to replant the " + describe();
            case CANCELLED, OWNER_DEAD -> "set aside before it replanted the " + describe();
            case SEED_SPENT -> "another plugin changed what was planted: the " + describe();
            case PLANTED -> "replanted the " + describe();
        });
        if (planted == Planting.Result.PROTECTED) {
            refusedWork.refused(PLANT_CROP);
        } else if (planted == Planting.Result.OWNER_AWAY) {
            refusedWork.ownerIsAway();
        }
        return planted;
    }

    private boolean giveUpOnPlot() {
        skippedPlots.add(plot);
        go(Step.SEEK);
        return true;
    }

    private boolean stop(Worker worker, Stop why) {
        return stop(worker, why, why.reason);
    }

    /** Tells why it stopped, in these words, and keeps that as its ending. Always returns false: the errand is over. */
    private boolean stop(Worker worker, Stop stop, GatherStop.Reason why) {
        String plants = Plural.of(harvested, "plant");
        List<String> forOwner = new ArrayList<>(List.of("They harvested " + plants + "."));
        forOwner.addAll(notesForOwner);
        goneAgain.forEach((block, crop) -> {
            if (Crops.isRipe(block)) {
                forOwner.add(RefusedWork.keptChanging("the " + crop));
            }
        });
        if (stop != Stop.PROTECTED_PLACE) {
            refusedWork.note().ifPresent(forOwner::add);
        }
        ending = STOPPED.report(worker, breaker::pause, StopReasons.of(stop), why, plants + " harvested",
                String.join(" ", forOwner));
        return false;
    }

    /** For the log, for example "wheat at 104 101 8". */
    private String describe() {
        return Toolbelt.name(new ItemStack(Crops.seedFor(crop))).replace("_seeds", "") + " at "
                + plot.getX() + " " + plot.getY() + " " + plot.getZ();
    }

    private void go(Step next) {
        step = next;
        stepTicks = 0;
    }
}
