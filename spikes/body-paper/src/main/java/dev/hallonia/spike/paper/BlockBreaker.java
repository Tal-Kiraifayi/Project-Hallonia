package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BreakTime;
import dev.hallonia.spike.core.HungerExertion;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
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
final class BlockBreaker {
    enum Result {
        /** The block is taking damage. */
        WORKING,
        /** The hand is resting after the last block. */
        RESTING,
        /** The block broke this tick. */
        BROKE,
        /**
         * The block still stands and this hand will not break it: another plugin refused, the block cannot
         * be broken at all, or the game left it where it was.
         */
        REFUSED,
        /** The block changed into something else before it broke. */
        GONE
    }

    /** The game restarts a swing once it is half over, which is every fourth tick of mining. */
    private static final int TICKS_BETWEEN_SWINGS = 4;
    /** How far the game shows a block's cracks. */
    private static final double CRACK_VIEW_DISTANCE = 32.0;
    private static final int NO_CRACKS = -1;
    private static final int CRACK_STAGES = 9;

    private final ToolHand hand = new ToolHand();
    private Block block;
    private Material kind;
    private float damage;
    private int ticks;
    private int rest;
    private int shownStage = NO_CRACKS;

    /** True while a block is being broken or the hand is resting; false when it is free to start another. */
    boolean isBusy() {
        return block != null || rest > 0;
    }

    /**
     * The tick the hand first touches a block. Only an instant block breaks on it. The block is handed by a search that
     * takes only a block whose column is loaded ({@link LoadedColumn}): a log or a leaf of a {@link Tree}, a plot from
     * {@link Crops}, a leaf in the way or under a drop ({@link Tree#isGrownLeaf}).
     */
    Result start(Worker worker, Block target) {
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
    Result tick(Worker worker) {
        if (rest > 0) {
            rest--;
            return Result.RESTING;
        }
        if (!LoadedColumn.isLoaded(block) || block.getType() != kind) {
            letGo(worker);
            return Result.GONE;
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

    /** Drops the block it was on, as a player who looks away loses their progress, and puts the tool away. */
    void pause(Worker worker) {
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
     * The one place an errand breaks a block: ask the other plugins, break it, see that it is gone, wear the
     * tool, report. Nothing is charged for a block that still stands.
     *
     * @platform.paper block-break-result: Block#breakNaturally answers false both for a block it could not
     *     remove and for one it removed without drops (the wrong tool), so its answer is not used: the block
     *     is looked at again. Read from Paper's CraftBlock; the still-standing case is Tested with a block
     *     another plugin puts back. Known limit: breakNaturally drops the block's items before it removes
     *     the block, so a block that something puts back has still dropped its items once.
     * @platform.neoforge block-break-result: level.removeBlock answers only whether the block changed, so the
     *     adapter looks at the block again in the same way. Not built.
     */
    private Result finish(Worker worker, int restAfter) {
        Block broken = block;
        int took = ticks;
        letGo(worker);
        if (!BlockChanges.allowed(worker.body(), broken, Material.AIR.createBlockData())) {
            return Result.REFUSED;
        }
        ItemStack tool = Toolbelt.bestFor(worker.pack(), broken);
        String with = tool == null ? "by hand" : "with " + Toolbelt.name(tool);
        // Wood, leaves and crops hold no experience; an errand that mines ore will have to decide who gets it.
        broken.breakNaturally(tool == null ? ItemStack.empty() : tool, true, false);
        if (broken.getType() == kind) {
            return Result.REFUSED;
        }
        worker.hunger().exert(HungerExertion.MINE_BLOCK);
        if (tool != null) {
            Toolbelt.wear(worker, tool, kind.getHardness());
        }
        rest = restAfter;
        worker.say().accept(String.format(Locale.ROOT, "broke %s %s in %d ticks", name(kind), with, took));
        return Result.BROKE;
    }

    private void letGo(Worker worker) {
        clearCracks(worker);
        block = null;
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
        float yaw = FollowSteering.yawTowards(eye, centre);
        double rise = centre.getY() - eye.getY();
        double run = Math.max(FollowSteering.horizontalDistance(eye, centre), 0.001);
        body.setRotation(yaw, (float) -Math.toDegrees(Math.atan2(rise, run)));
        body.setBodyYaw(yaw);
    }

    private static String name(Material material) {
        return material.name().toLowerCase(Locale.ROOT);
    }
}
