package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.Article;
import dev.hallonia.spike.core.AskedOnce;
import dev.hallonia.spike.core.Bearing;
import dev.hallonia.spike.core.LogTally;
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
import dev.hallonia.spike.paper.world.Tree;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;

/**
 * The errand "gather wood": fell trees near the owner until the pack holds the logs asked for.
 *
 * <p>One tree at a time, the nearest first, and only a tree it may take whole ({@link TreeChoice}): one
 * with something a player put on it, one whose trunk is tall enough to be kept, or one with a log it cannot
 * reach from the ground, it leaves standing and tells its owner why, once. The companion walks to the trunk and breaks the logs, lowest first, each in the
 * time a player would need. It then picks up what fell, and plants one sapling where the trunk stood. If it
 * has no sapling of that tree it breaks leaves until one drops, then waits a while for the leaves it cannot
 * reach to decay and drop one. It keeps the other saplings, the sticks and whatever else it walked over:
 * those are fuel.
 *
 * <p>It finishes the tree it started, so it can come back with a few logs more than it was asked for.
 * It stops when it has the logs, when the pack cannot take another log, when no tree it can cut is left in
 * range, or when its owner has walked away; in the middle of a tree, its owner walking away sets the errand
 * aside instead, to be finished later ({@link Workload}). With no tree in range it tells its owner where the nearest one
 * it could cut is, if it sees one further off. Its last line to its owner also says how many logs it left
 * standing in a tree it cut, and which tree it could not replant for want of a sapling.
 *
 * <p>Leaves in its way it breaks ({@link ThroughLeaves}). It fetches the logs before anything else that
 * fell, and leaves a drop it cannot get to ({@link TreeDrops}). When it stops it says how many of the logs it
 * cut it had to leave. The work at the trunk is {@link Felling}, the hand there {@link TreeHands}, and the
 * planting, with its platform notes, {@link Planting}. This class is the order of the work.
 *
 * <p>It cuts and plants only what its owner may (issue 511). A refused tree is left and another tried; the third
 * refusal, of a tree or of a planting, ends the errand at once: what still lies there of a log it cut stays
 * ({@link RefusedWork}). A refused leaf at a tree it has cut is no refused tree. Of a log that another plugin lets it
 * cut without drops nothing may come: that one counts toward the logs asked for, as it would fell the whole wood
 * otherwise, and its last line says how many those were. One that the plugin drops itself counts when it is picked up,
 * as any other ({@link LogTally}).
 *
 * <p>Known limits: it walks to a trunk in a straight line and gives up on a tree it cannot walk to that way (a walk to
 * a drop can go round, {@link TreeDrops}); it does not check that it can see a block before breaking it.
 */
public final class GatherWood implements Errand {
    /** Log lines start with these; the headless checks match by them. */
    public static final String GOING_TO_THE_PREFIX = "going to the ";
    public static final String REPLANTED_PREFIX = "replanted ";

    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    public enum Stop {
        COUNT_REACHED("count reached", "they have the logs you asked for"),
        PACK_FULL("pack full", "their pack is full"),
        NO_TREE("no tree in range", "there is no tree they can cut within " + (int) WorkArea.SEARCH_RANGE + " blocks of you"),
        OWNER_FAR(GatherStop.OWNER_FAR),
        /** The owner is offline or in another world, so nobody can be asked what they may do here. */
        OWNER_AWAY("owner cannot be asked", ProtectedPlaces.mayNotWhileAway("they", "cut trees")),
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

    private enum Step { SEEK, APPROACH, WORK, COLLECT }

    /** The count was cut, but another plugin kept drops back, so the pack does not hold it. */
    private static final GatherStop.Reason CUT_BUT_NOT_DROPPED =
            new GatherStop.Reason("count reached", "they have cut as many logs as you asked for");

    private static final Deed CUT_TREE = new Deed("cut", "trees");
    private static final Deed PLANT_SAPLING = new Deed("plant", "saplings");
    private static final GatherStop STOPPED = new GatherStop(GatherStop.GATHER_WORD, "gathering wood");

    private final int wanted;
    private final AskedOnce asked = new AskedOnce();
    private final RefusedWork refusedWork = new RefusedWork();
    private final Pauses pauses = new Pauses();
    private final Pickup pickup = new Pickup(this::pickedUp, asked, refusedWork, pauses);
    private final TreeHands hands = new TreeHands(this::madeHeadway, this::treeRefused);
    private final ThroughLeaves leaves = new ThroughLeaves(hands);
    private final TreeDrops drops = new TreeDrops(hands, leaves, asked, pickup::asksNoMore);
    private final Felling felling = new Felling(hands, drops);
    private final Set<Block> skippedFeet = new HashSet<>();
    /** The trees of which the owner has been told that they kept changing, by foot. */
    private final Set<Block> toldKeptChanging = new HashSet<>();
    /** True from the log's line that it waits for a dead owner to replant until that wait is over. */
    private boolean waitsToReplant;
    /** Sentences for the owner's last line, about trees it could not finish as it should. */
    private final List<String> notesForOwner = new ArrayList<>();
    private int logsLeftStanding;
    private Step step = Step.SEEK;
    private Tree tree;
    private WalkToSpot walk;
    /** Set when it stops; null until then. */
    private ErrandEnding ending;

    public GatherWood(int wanted) {
        this.wanted = wanted;
    }

    @Override
    public String name() {
        return "gather wood";
    }

    @Override
    public String orderWord() {
        return TypedWord.GATHER.wire();
    }

    /** The order's kind and how many logs are wanted, as the decision log writes them. */
    @Override
    public Map<String, Object> arguments() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(Order.KIND, "wood");
        arguments.put(Order.COUNT, wanted);
        return arguments;
    }

    @Override
    public String doing() {
        return "gathering wood";
    }

    @Override
    public String progress() {
        return gathered() + " of " + Plural.of(wanted, "log");
    }

    /** A tree it has cut a log of and not yet finished: felled whole and replanted, unless its pack is full first. */
    @Override
    public Optional<PartDone> partDone() {
        if (tree == null || hands.cutFromTree() == 0) {
            return Optional.empty();
        }
        String state = tree.logsStanding() > 0 ? "is part cut" : "is down and not yet replanted";
        return Optional.of(new PartDone("the " + tree.describeForOwner(), state, tree.standPoint()));
    }

    @Override
    public boolean tick(Worker worker) {
        if (!pickup.tick(worker)) {
            // Set aside, or its body dead, inside a question about an item: this tick does nothing more.
            return true;
        }
        // Its own rule (E-06, row 3a): far from its owner it begins nothing. A tree it has cut into it finishes;
        // whether a far owner stops it before that is the events table's to say (stopForOwnerFar).
        if (WorkArea.ownerIsFar(worker) && partDone().isEmpty()) {
            return stop(worker, Stop.OWNER_FAR);
        }
        // Asked as a tree was left too, but an item refused since then, or before the first, counts as well.
        if (hasNoTreeBegun() && hasStoppedForItsOwner(worker)) {
            return false;
        }
        return switch (step) {
            case SEEK -> seek(worker);
            case APPROACH -> approach(worker);
            case WORK -> work(worker);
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

    /**
     * Whatever interrupted it, or set it aside, may have walked it away from the tree, so it walks back before it
     * goes on, with a fresh allowance for the walk.
     */
    @Override
    public void pause(Worker worker) {
        pauses.note();
        refusedWork.pause();
        hands.pause(worker);
        drops.pause(worker);
        if (step == Step.WORK) {
            walkBack();
        } else if (step == Step.APPROACH) {
            walk.restartClock();
        }
    }

    private boolean seek(Worker worker) {
        tree = Tree.nearest(worker.body().getLocation(), worker.owner().location(), WorkArea.SEARCH_RANGE, skippedFeet);
        if (tree == null) {
            return stop(worker, Stop.NO_TREE, noTreeInRange(worker));
        }
        TreeChoice.Refusal refusal = TreeChoice.refusal(worker.name(), tree, worker.body().getEyeHeight());
        if (refusal != null) {
            leaveStanding(worker, refusal);
            return true;
        }
        hands.newTree(tree);
        felling.newTree();
        worker.say().accept(GOING_TO_THE_PREFIX + tree.describe());
        walk = new WalkToSpot(tree.standPoint(), Tree.STAND_DISTANCE, leaves);
        go(Step.APPROACH);
        return true;
    }

    /** A tree it may not take is skipped for the rest of the errand, so its owner hears of it once. */
    private void leaveStanding(Worker worker, TreeChoice.Refusal why) {
        worker.say().accept("left the " + tree.describe() + " standing: " + why.forLog());
        worker.owner().tell(worker.name() + " left the " + tree.describeForOwner() + " standing: " + why.forOwner() + ".");
        skippedFeet.add(tree.foot());
        tree = null;
    }

    /** No tree to take in range: the owner also hears where the nearest one it could take is, if it sees one. */
    private GatherStop.Reason noTreeInRange(Worker worker) {
        Location owner = worker.owner().location();
        double eyeHeight = worker.body().getEyeHeight();
        Tree nearest = Tree.nearest(owner, owner, WorkArea.FAR_SIGHT, skippedFeet,
                candidate -> TreeChoice.refusal(worker.name(), candidate, eyeHeight) == null);
        if (nearest == null) {
            return Stop.NO_TREE.reason;
        }
        Location foot = nearest.standPoint();
        Bearing bearing = Bearing.of(owner.getX(), owner.getZ(), foot.getX(), foot.getZ());
        int blocks = bearing.blocks();
        String way = bearing.way();
        worker.say().accept("nearest tree it could cut: the " + nearest.describe() + ", " + blocks + " blocks " + way + " of its owner");
        return Stop.NO_TREE.reason.and("The nearest they can see is " + Article.of(nearest.kindForOwner()) + " "
                + blocks + " blocks to the " + way);
    }

    private boolean approach(Worker worker) {
        BooleanSupplier paused = pauses.sinceNow();
        boolean stoodAtALeaf = hands.isBusy();
        Approach.State state = walk.tick(worker);
        if (paused.getAsBoolean()) {
            // A leaf in the way was asked for, and a listener set the errand aside: this tick does nothing more.
            return true;
        }
        if (hands.refused() && hands.cutFromTree() == 0) {
            return leaveTree(worker);
        }
        if (state == Approach.State.NO_WAY) {
            worker.say().accept("cannot get to the " + tree.describe());
            return leaveTree(worker);
        }
        if (state == Approach.State.THERE && !hands.isBusy() && (!stoodAtALeaf || reachesALog(worker))) {
            go(Step.WORK);
        }
        return true;
    }

    /**
     * It stands still while it cuts a leaf in the way, which reads as having arrived. It has only if a log is in
     * reach from there; otherwise the tree would be left as one with nothing to cut, so it walks on.
     */
    private boolean reachesALog(Worker worker) {
        return tree.lowestLogInReach(worker.body().getEyeLocation(), hands::leavesAlone) != null;
    }

    /** Back to the trunk, with a fresh allowance for the walk. */
    private void walkBack() {
        walk.restartClock();
        go(Step.APPROACH);
    }

    /** At the trunk: fell, wait for drops, trim for a sapling, or move on. */
    private boolean work(Worker worker) {
        return switch (felling.tick(worker, tree)) {
            case WORKING -> true;
            case FETCH -> {
                go(Step.COLLECT);
                yield true;
            }
            case PACK_FULL -> stop(worker, Stop.PACK_FULL);
            case TREE_DONE -> finishTree(worker);
        };
    }

    /** Fetches what fell, then walks back to the trunk. */
    private boolean collect(Worker worker) {
        if (!drops.fetch(worker, tree)) {
            walkBack();
        }
        return true;
    }

    private boolean finishTree(Worker worker) {
        // Counted before the replanting: a sapling that another plugin grows at once is not a tree left standing.
        int standing = logsLeftInTreeInHand();
        // After the last refusal of a tree, a plot or a planting nothing more is asked of blocks, so nothing is planted
        // either; refused items alone do not stop it, and a planting is still asked.
        if (!tree.footStands() && !refusedWork.blocksAreTooMuch() && isStillToPlant(replant(worker))) {
            return true;
        }
        worker.say().accept(String.format(Locale.ROOT, "finished the %s: cut %s, left %d out of reach",
                tree.describe(), Plural.of(hands.cutFromTree(), "log"), standing));
        Material cut = tree.trunk();
        // Judged after the replanting, which needs no room and so comes first.
        boolean logLeftForWantOfRoom = drops.logLyingWithoutRoom(worker, tree);
        if (!leaveTree(worker, standing)) {
            return false;
        }
        // When this tree brought the count, leaveTree has already ended the errand on the count, which comes first.
        // Otherwise a full pack ends it here (E-06, row 7): a log lying at this tree that it cannot carry, or no room
        // for a log to set off for another tree with. The room judged is room for one more log of the wood just cut,
        // not of whatever tree might be next.
        boolean packFull = logLeftForWantOfRoom || !Pickup.hasRoomFor(worker.pack(), cut, 1);
        return !packFull || stop(worker, Stop.PACK_FULL);
    }

    /** Set aside inside the question, or its owner dead: the sapling is in the pack, and it plants once it goes on. */
    private static boolean isStillToPlant(Planting.Result planted) {
        return planted == Planting.Result.CANCELLED || planted == Planting.Result.OWNER_DEAD;
    }

    /** A tree left with its foot standing is not tried again in this errand. */
    private boolean leaveTree(Worker worker) {
        return leaveTree(worker, logsLeftInTreeInHand());
    }

    private boolean leaveTree(Worker worker, int standing) {
        hands.pause(worker);
        noteLogsLeft(worker);
        if (tree.footStands()) {
            skippedFeet.add(tree.foot());
            noteKeptChangingAtTheTree();
        }
        logsLeftStanding += standing;
        tree = null;
        if (gathered() >= wanted) {
            return stop(worker, Stop.COUNT_REACHED);
        }
        if (tally().towardTheOrder() >= wanted) {
            return stop(worker, Stop.COUNT_REACHED, CUT_BUT_NOT_DROPPED);
        }
        if (hasStoppedForItsOwner(worker)) {
            return false;
        }
        go(Step.SEEK);
        return true;
    }

    /** With no log of a tree cut yet; one that was refused is still to be left with its line ({@link #leaveTree}). */
    private boolean hasNoTreeBegun() {
        return tree == null || (hands.cutFromTree() == 0 && !hands.refused());
    }

    /** Stops the errand, and is true, if its owner cannot be asked or its last refusal has come. */
    private boolean hasStoppedForItsOwner(Worker worker) {
        if (refusedWork.isOwnerAway()) {
            stop(worker, Stop.OWNER_AWAY);
        } else if (refusedWork.isOwnerAwayForItems()) {
            stop(worker, Stop.OWNER_AWAY, RefusedWork.ITEMS_AWAY);
        } else if (refusedWork.isTooMuch()) {
            // Before the line is written: the tree it was about to leave is told of as the others are.
            noteKeptChangingAtTheTree();
            stop(worker, Stop.PROTECTED_PLACE, refusedWork.tooMany());
        } else {
            return false;
        }
        return true;
    }

    /** A tree whose foot log went at both questions with nothing cut: told once, whether it is left or the job ends. */
    private void noteKeptChangingAtTheTree() {
        if (tree != null && tree.footStands() && hands.cutFromTree() == 0 && hands.leavesAlone(tree.foot())) {
            noteKeptChanging();
        }
    }

    /** Once for each tree refused. A block that cannot be broken at all is no refusal of the owner's. */
    private void treeRefused(TreeHands.Refusal refusal) {
        if (refusal.why() == BlockBreaker.Result.OWNER_AWAY) {
            refusedWork.ownerIsAway();
        } else if (refusal.why() == BlockBreaker.Result.PROTECTED && refusal.leavesTheTree()) {
            refusedWork.refused(CUT_TREE);
        } else if (refusal.why() == BlockBreaker.Result.KEEPS_CHANGING && refusal.aLog()
                && refusal.leavesTheTreeWhole()) {
            noteKeptChanging();
        }
    }

    /** "They left the oak standing: ..." at most once for a tree, and only for a log that kept changing. */
    private void noteKeptChanging() {
        if (toldKeptChanging.add(tree.foot())) {
            notesForOwner.add(RefusedWork.keptChanging("the " + tree.describeForOwner()));
        }
    }

    /** At every tree it cut from: a later log's drops may be switched off, and the tally then needs all that lies. */
    private void noteLogsLeft(Worker worker) {
        if (hands.cutFromTree() > 0) {
            drops.noteLogsLeft(worker, tree);
        }
    }

    private LogTally tally() {
        return new LogTally(hands.cutInAll(), hands.cutWithoutDrops(), gathered(), drops.logsLeft());
    }

    /** One sapling of the tree's kind goes where its foot stood, if the pack has one and it can grow there. */
    private Planting.Result replant(Worker worker) {
        Material sapling = tree.sapling();
        Block foot = tree.foot();
        String name = Toolbelt.name(new ItemStack(sapling));
        Planting.Result planted = Planting.plant(worker, foot, sapling, sapling.createBlockData(), pauses);
        if (planted == Planting.Result.OWNER_DEAD) {
            // Comes back on each tick until they are alive: nothing to tell, and one line in the log as it begins.
            if (!waitsToReplant) {
                waitsToReplant = true;
                worker.say().accept("waits to replant where the trunk stood: " + ProtectedPlaces.WHY_IT_WAITS);
            }
            return planted;
        }
        waitsToReplant = false;
        worker.say().accept(switch (planted) {
            case NOTHING_TO_PLANT -> "no " + name + " to replant";
            case CANNOT_GROW_THERE -> "could not replant where the trunk stood";
            case PROTECTED, OWNER_AWAY -> "not allowed to replant where the trunk stood";
            case CANCELLED, OWNER_DEAD -> "set aside before it replanted";
            case SEED_SPENT -> "another plugin changed the " + name + " as it was planted";
            case PLANTED -> REPLANTED_PREFIX + name + " at " + foot.getX() + " " + foot.getY() + " " + foot.getZ();
        });
        if (planted == Planting.Result.NOTHING_TO_PLANT) {
            notesForOwner.add(couldNotReplant(worker));
        } else if (planted == Planting.Result.PROTECTED) {
            refusedWork.refused(PLANT_SAPLING);
        } else if (planted == Planting.Result.OWNER_AWAY) {
            refusedWork.ownerIsAway();
        }
        return planted;
    }

    /**
     * "No sapling fell" only when that is known: no sapling of the tree lies near it, whoever may take it, and the
     * companion looked, which after the last refusal it did not.
     */
    private String couldNotReplant(Worker worker) {
        String sentence = "They could not replant the " + tree.describeForOwner();
        boolean unknown = drops.asksNoMore() || drops.saplingLiesNear(worker, tree);
        return unknown ? sentence + "." : sentence + ": no sapling fell.";
    }

    private boolean stop(Worker worker, Stop why) {
        return stop(worker, why, why.reason);
    }

    /**
     * Tells why it stopped, in these words, and keeps that as its ending, with the code its stop has in the table of stop
     * reasons. Always returns false: the errand is over.
     */
    private boolean stop(Worker worker, Stop stop, GatherStop.Reason why) {
        if (tree != null) {
            noteLogsLeft(worker);
        }
        LogTally tally = tally();
        int logs = tally.pickedUp();
        int withoutDrops = tally.droppedNothing();
        int left = tally.leftLying();
        int standing = logsLeftStanding + logsLeftInTreeInHand();
        List<String> forOwner = new ArrayList<>();
        forOwner.add("They picked up " + Plural.of(logs, "log") + ".");
        if (left > 0) {
            forOwner.add("They cut " + left + " more that they had to leave lying.");
        }
        if (withoutDrops > 0) {
            forOwner.add("They cut " + withoutDrops + " more that dropped nothing.");
        }
        if (standing > 0) {
            forOwner.add("They left " + Plural.of(standing, "log") + " standing in a tree they cut.");
        }
        forOwner.addAll(notesForOwner);
        if (stop != Stop.PROTECTED_PLACE) {
            refusedWork.note().ifPresent(forOwner::add);
        }
        ending = STOPPED.report(worker, hands::pause, StopReasons.of(stop), why,
                Plural.of(logs, "log") + " gathered" + (left > 0 ? ", " + left + " left lying" : ""),
                String.join(" ", forOwner));
        return false;
    }

    /** The logs still standing in the tree it is at, if it has cut any of that tree; 0 otherwise. */
    private int logsLeftInTreeInHand() {
        return tree != null && hands.cutFromTree() > 0 ? tree.logsStanding() : 0;
    }

    /** How many drops it has walked round to in this errand ({@link TreeDrops}), for the checks. */
    public int walksRound() {
        return drops.walksRound();
    }

    /**
     * True while its hand holds a block it is breaking, or rests after breaking one ({@link BlockBreaker#isBusy}).
     * Public for its check, which stands in another package; no behaviour.
     */
    public boolean isHandBusy() {
        return hands.isBusy();
    }

    private void pickedUp(UUID item, int amount) {
        drops.pickedUp(item, amount);
    }

    private int gathered() {
        return pickup.taken(Tree::isTrunk);
    }

    /**
     * A leaf broken out of the way, or the hand waiting for a dead owner: the time allowed for the walk or for the drop
     * starts again.
     */
    private void madeHeadway() {
        walk.restartClock();
        drops.restartClock();
    }

    private void go(Step next) {
        step = next;
        drops.restart();
        leaves.restart();
    }
}
