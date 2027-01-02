package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.Aim;
import dev.hallonia.spike.core.BreakTime;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HungerExertion;
import dev.hallonia.spike.core.Pauses;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.owner.ProtectedPlaces.BreakAnswer;
import dev.hallonia.spike.paper.work.ToolHand;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.Crops;
import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Tree;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A companion's hand breaking blocks one after another as a player's does: the right tool from the pack in
 * hand, facing the block, swinging, for as many ticks as {@link BreakTime} says, then a short rest.
 *
 * <p>{@link #finish} is the one place where a companion's errand breaks a block. Anything a broken block
 * should cost the companion (hunger, for one) is charged there.
 *
 * @platform.both break-time: The game times block breaking for players only: the client counts the damage
 *     and the server checks it. A companion's breaking is timed by the core's own copy of that rule on both
 *     platforms. Tested on Paper: a log took 10 ticks with an iron axe and 61 by hand.
 * @platform.paper block-break: Block#breakNaturally(tool, true, false) drops what that tool would drop for a
 *     player, plays the break effect and removes the block. Tested.
 * @platform.neoforge block-break: Block.dropResources(state, level, pos, blockEntity, body, tool), the break
 *     level event, then level.removeBlock. Not built.
 * @platform.paper break-cracks: Player#sendBlockDamage(location, progress, body) to each player within 32
 *     blocks, since the API has no call that shows the cracks to everyone. Untested: no client has looked.
 * @platform.neoforge break-cracks: level.destroyBlockProgress(body id, pos, stage), which the game sends to
 *     everyone near. Not built.
 */
public final class BlockBreaker {
    /** The log line of a break starts with this; the headless checks match by it. */
    public static final String BROKE_PREFIX = "broke ";

    public enum Result {
        /** The block is taking damage, or has taken enough and waits for its owner ({@link #waitsForTheOwner}). */
        WORKING,
        /** The hand is resting after the last block. */
        RESTING,
        /** The block broke this tick. */
        BROKE,
        /** The block broke this tick and nothing dropped, as a plugin that let it be broken asked. */
        BROKE_WITHOUT_DROPS,
        /** The block still stands and this hand will not break it: it cannot be broken, or the game left it there. */
        REFUSED,
        /** The block still stands: another plugin does not let the owner break it. */
        PROTECTED,
        /** The block still stands: the owner cannot be asked now, offline or in another world. */
        OWNER_AWAY,
        /** The block changed into something else before it broke. */
        GONE,
        /** The block went while the owner was asked, for the second time: a plugin can put it back without end. */
        GONE_AGAIN,
        /** The block still stands: another plugin allows the break and changes the block, for the second time. */
        KEEPS_CHANGING,
        /**
         * The job was paused, or its body gone, while the owner was asked: the answer is not used and nothing broke.
         */
        CANCELLED
    }

    /** The game restarts a swing once it is half over, which is every fourth tick of mining. */
    private static final int TICKS_BETWEEN_SWINGS = 4;
    /** How far the game shows a block's cracks. */
    private static final double CRACK_VIEW_DISTANCE = 32.0;
    private static final int NO_CRACKS = -1;
    private static final int CRACK_STAGES = 9;

    private final ToolHand hand = new ToolHand();
    private final Pauses pauses = new Pauses();
    /** The blocks a listener changed while it was asked about them: no block is asked for a third time. */
    private final Set<Block> changedOnce = new HashSet<>();
    private Block block;
    private Material kind;
    private float damage;
    private int ticks;
    private int rest;
    private int shownStage = NO_CRACKS;
    /** What the block was when it had been hit enough and its owner was dead; null while it waits for nobody. */
    private BlockData due;
    private int restWhenDue;

    /** True while a block is being broken or the hand is resting; false when it is free to start another. */
    public boolean isBusy() {
        return block != null || rest > 0;
    }

    /**
     * True while its block would break but for the question, which waits as the owner is dead
     * ({@link ProtectedPlaces#mustWaitToAskAbout}): the hand stays at the block, and no time allowed for the work
     * should run meanwhile.
     */
    boolean waitsForTheOwner() {
        return due != null;
    }

    /**
     * The tick the hand first touches a block. Only an instant block breaks on it. The block is handed by a search that
     * takes only a block whose column is loaded ({@link LoadedColumn}): a log or a leaf of a {@link Tree}, a plot from
     * {@link Crops}, a leaf in the way or under a drop ({@link Tree#isGrownLeaf}).
     */
    public Result start(Worker worker, Block target) {
        block = target;
        kind = target.getType();
        damage = 0.0F;
        ticks = 0;
        float perTick = aimAndMeasure(worker);
        if (BreakTime.cannotBreak(perTick)) {
            letGo(worker);
            return Result.REFUSED;
        }
        return BreakTime.isInstant(perTick) ? finish(worker, 0) : Result.WORKING;
    }

    /**
     * One tick of hitting or of resting. Call only while {@link #isBusy}. A block whose column is no longer loaded is gone,
     * as a block someone broke is, and is not read ({@link LoadedColumn}).
     */
    public Result tick(Worker worker) {
        if (rest > 0) {
            rest--;
            return Result.RESTING;
        }
        if (!LoadedColumn.isLoaded(block) || block.getType() != kind) {
            letGo(worker);
            return Result.GONE;
        }
        if (due != null) {
            return breakWhatIsDue(worker);
        }
        if (ticks % TICKS_BETWEEN_SWINGS == 0) {
            worker.body().swingMainHand();
        }
        float perTick = aimAndMeasure(worker);
        if (BreakTime.cannotBreak(perTick)) {
            letGo(worker);
            return Result.REFUSED;
        }
        damage += perTick;
        ticks++;
        if (damage < 1.0F) {
            showCracks(worker);
            return Result.WORKING;
        }
        return finish(worker, BreakTime.REST_AFTER_BLOCK);
    }

    /** Asks once the owner is alive; a block that changed while it waited is another one, and is gone. */
    private Result breakWhatIsDue(Worker worker) {
        if (!block.getBlockData().equals(due)) {
            letGo(worker);
            return Result.GONE;
        }
        return finish(worker, restWhenDue);
    }

    /** Drops the block it was on, as a player who looks away loses their progress, and puts the tool away. */
    void pause(Worker worker) {
        pauses.note();
        if (block != null) {
            letGo(worker);
        }
        rest = 0;
        hand.putAway(worker);
    }

    /** Holds the best tool, faces the block, and returns the damage this tick does. */
    private float aimAndMeasure(Worker worker) {
        Mannequin body = worker.body();
        ItemStack tool = Toolbelt.bestFor(worker.pack(), block);
        hand.hold(worker, tool);
        face(body, block);
        ItemStack inHand = tool == null ? ItemStack.empty() : tool;
        return BreakTime.damagePerTick(kind.getHardness(), block.getDestroySpeed(inHand, true),
                block.isPreferredTool(inHand), body.isUnderWater(), body.isOnGround());
    }

    /**
     * The one place an errand breaks a block: ask as the owner, look again, break it, see that it is gone, wear the
     * tool, report. Nothing is charged for a block that still stands. The hand lets go before it asks, so that a pause
     * inside the question finds nothing half done. Nobody is asked for a dead owner: the block stays in hand until
     * they are alive, and a no that came as they died inside the question is none.
     */
    private Result finish(Worker worker, int restAfter) {
        Block asked = block;
        ProtectedPlaces owners = worker.owner().protectedPlaces();
        BlockData before = asked.getBlockData();
        if (owners.mustWaitToAskAbout(asked)) {
            return waitForTheOwner(worker, asked, before, restAfter);
        }
        int took = ticks;
        letGo(worker);
        BooleanSupplier paused = pauses.sinceNow();
        BreakAnswer answer = owners.mayBreak(asked);
        if (paused.getAsBoolean() || !worker.body().isValid()) {
            return Result.CANCELLED;
        }
        // The no before the look: a listener that refuses and turns the block each time would else never be heard.
        if (answer == BreakAnswer.NO && owners.mustWaitToAskAbout(asked)) {
            return waitForTheOwner(worker, asked, before, restAfter);
        }
        if (answer == BreakAnswer.NO) {
            return owners.canBeAskedAbout(asked) ? Result.PROTECTED : Result.OWNER_AWAY;
        }
        // The whole data, not the kind: a listener that harvests a crop itself puts the same crop back, younger.
        if (!LoadedColumn.isLoaded(asked) || !asked.getBlockData().equals(before)) {
            boolean stands = LoadedColumn.isLoaded(asked) && !asked.isEmpty() && !asked.isLiquid();
            return changedDuringTheAsk(stands, !changedOnce.add(asked));
        }
        return breakAllowed(worker, asked, answer == BreakAnswer.YES, took, restAfter);
    }

    /** Comes back on each tick until they are alive; only the first of them, as the wait begins, is logged. */
    private Result waitForTheOwner(Worker worker, Block waitedAt, BlockData as, int restAfter) {
        if (due == null) {
            worker.say().accept("waits to break " + name(kind) + " at " + waitedAt.getX() + " " + waitedAt.getY() + " "
                    + waitedAt.getZ() + ": " + ProtectedPlaces.WHY_IT_WAITS);
        }
        block = waitedAt;
        due = as;
        restWhenDue = restAfter;
        return Result.WORKING;
    }

    /**
     * The second time ends it: no block is asked for a third time. Only one that stands there changed keeps changing.
     */
    static Result changedDuringTheAsk(boolean stands, boolean notTheFirstTime) {
        if (!notTheFirstTime) {
            return Result.GONE;
        }
        return stands ? Result.KEEPS_CHANGING : Result.GONE_AGAIN;
    }

    /**
     * @platform.paper block-break-result: Block#breakNaturally answers false both for a block it could not
     *     remove and for one it removed without drops (the wrong tool), so its answer is not used: the block
     *     is looked at again. Read from Paper's CraftBlock; the still-standing case is Tested with a block
     *     another plugin puts back. Known limit: breakNaturally drops the block's items before it removes
     *     the block, so a block that something puts back has still dropped its items once.
     * @platform.neoforge block-break-result: level.removeBlock answers only whether the block changed, so the
     *     adapter looks at the block again in the same way. Not built.
     */
    private Result breakAllowed(Worker worker, Block broken, boolean drops, int took, int restAfter) {
        ItemStack tool = Toolbelt.bestFor(worker.pack(), broken);
        String with = tool == null ? "by hand" : "with " + Toolbelt.name(tool);
        if (drops) {
            // Wood, leaves and crops hold no experience; an errand that mines ore will have to decide who gets it.
            broken.breakNaturally(tool == null ? ItemStack.empty() : tool, true, false);
        } else {
            removeWithoutDrops(broken);
        }
        if (broken.getType() == kind) {
            return Result.REFUSED;
        }
        worker.hunger().exert(HungerExertion.MINE_BLOCK);
        if (tool != null) {
            Toolbelt.wear(worker, tool, kind.getHardness());
        }
        rest = restAfter;
        worker.say().accept(String.format(Locale.ROOT, BROKE_PREFIX + "%s %s in %d ticks%s", name(kind), with, took,
                drops ? "" : ", without drops"));
        return drops ? Result.BROKE : Result.BROKE_WITHOUT_DROPS;
    }

    /**
     * @platform.paper block-break-no-drops: the API has no break without drops, so the effect breakNaturally plays
     *     (Effect.DESTROY_BLOCK, the game's level event 2014, read in CraftBlock of 26.3) and then setType with
     *     physics. A waterlogged leaf leaves its water, as removeBlock does. Written and compiled, not run: Hypothesis.
     * @platform.neoforge block-break-no-drops: the same level event, then level.removeBlock without dropResources. Not
     *     built.
     */
    private static void removeWithoutDrops(Block broken) {
        BlockData data = broken.getBlockData();
        broken.getWorld().playEffect(broken.getLocation(), Effect.DESTROY_BLOCK, data);
        broken.setType(data instanceof Waterlogged wet && wet.isWaterlogged() ? Material.WATER : Material.AIR);
    }

    private void letGo(Worker worker) {
        clearCracks(worker);
        block = null;
        due = null;
    }

    /** The game shows stage {@code damage * 10 - 1}: nothing for the first tenth, then ten steps of cracks. */
    private void showCracks(Worker worker) {
        int stage = (int) (damage * 10.0F) - 1;
        if (stage != shownStage && stage > NO_CRACKS) {
            sendCracks(worker, (stage + 0.5F) / CRACK_STAGES);
            shownStage = stage;
        }
    }

    private void clearCracks(Worker worker) {
        if (shownStage != NO_CRACKS) {
            sendCracks(worker, 0.0F);
            shownStage = NO_CRACKS;
        }
    }

    private void sendCracks(Worker worker, float progress) {
        Location at = block.getLocation();
        for (Player viewer : at.getWorld().getNearbyPlayers(at, CRACK_VIEW_DISTANCE)) {
            viewer.sendBlockDamage(at, progress, worker.body());
        }
    }

    private static void face(Mannequin body, Block target) {
        Location eye = body.getEyeLocation();
        Location centre = target.getLocation().add(0.5, 0.5, 0.5);
        Facing facing = Aim.at(Locations.position(eye), Locations.position(centre));
        body.setRotation(facing.yaw(), facing.pitch());
        body.setBodyYaw(facing.yaw());
    }

    private static String name(Material material) {
        return material.name().toLowerCase(Locale.ROOT);
    }
}
