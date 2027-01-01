package dev.hallonia.spike.paper.player;

import dev.hallonia.spike.core.AskedOnce.Answer;
import dev.hallonia.spike.paper.owner.GameLimits;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * The server's answer to what a player may do: the other plugins are asked in the player's name, with the event they
 * hear when that player acts. GriefPrevention and Towny listen for a player's click and ignore a mob's change of a
 * block, and WorldGuard judges a mob by where it stands, so only the owner's name asks them what the owner may do.
 *
 * <p>Using a block is asked as a player does it: no item in the hand, a right click on the top of the block, the main
 * hand; of a bed, its head block. Refused if any plugin sets {@code useInteractedBlock()} to DENY, which cancelling the
 * event does. The owner cannot be asked if they are offline or in another world than the block (Towny first looks at
 * the world the player is in, so an ask from elsewhere could skip its rules): then the answer is no, and no event is
 * raised. A listener may move them away inside the question, and a later one then judges the wrong place: that answer
 * is no too. A crafting table is never asked (design of 2026-12-29, section 4): a click on it with a golden shovel in
 * hand could change a claim in GriefPrevention, and using it harms nobody; the answer is yes and no event is raised.
 *
 * <p>Breaking and planting are asked with the events of a player's own breaking and placing, so what counts or pays for
 * those, or logs them, takes them for the owner's (the owner's ruling of 2026-12-29).
 *
 * <p>What the game itself refuses the owner, by the spawn's protection or their game mode, is a no before any event is
 * raised, as it is for the owner ({@link GameLimits}); a crafting table is no exception there.
 *
 * @platform.paper protected-places: PlayerInteractEvent(owner, RIGHT_CLICK_BLOCK, no item, block, UP, HAND) raised with
 *     callEvent and read back through useInteractedBlock. Its constructor is marked internal by Paper (read in the API
 *     of 26.3 build 273, not API in Paper's own words); the loop contract's count of Paper internals (net.minecraft,
 *     craftbukkit, com.mojang, reflection) is not changed by it. Written and compiled, not run on a server with a
 *     protection plugin: Hypothesis. Headless with a stand-in listener that cancels the owner's click.
 * @platform.neoforge protected-places: PlayerInteractEvent.RightClickBlock for the owner's ServerPlayer, posted on the
 *     game's event bus and read back through isCanceled and getUseBlock: for a door only, in the mod's LevelDoors.
 *     Tested
 *     headless for a door with a stand-in listener (GitHub run 53077029701); with a real protection mod not run:
 *     Hypothesis. For other blocks: not built.
 * @platform.paper respawn-point-kept: on a bed the click is raised inside {@link RespawnPointKept}, which cancels the
 *     owner's PlayerSetSpawnEvent (Paper API, priority HIGHEST) while the question is open; EssentialsX sets a respawn
 *     point on that click. A cancel makes ServerPlayer#setRespawnPosition return before it changes anything (read in
 *     Paper 26.3). Not run beside EssentialsX: Hypothesis.
 * @platform.neoforge respawn-point-kept: the game's own player set-spawn event, cancelled while the click on a bed is
 *     posted. Not looked up, not built.
 * @platform.paper owner-takes-item: EntityPickupItemEvent(owner, the item, 0 remaining) raised with callEvent, the
 *     owner as the entity and never the companion; a cancel is a no. The item is not touched by asking. The constructor
 *     EntityPickupItemEvent(LivingEntity, Item, int) is marked internal by Paper too (@ApiStatus.Internal, read with
 *     javap in the API 26.3.build.273-stable). Written and compiled, not run on a server with a protection plugin:
 *     Hypothesis.
 * @platform.neoforge owner-takes-item: ItemEntityPickupEvent.Pre for the owner's ServerPlayer, read back through its
 *     result. Not looked up in full, not built.
 * @platform.paper owner-breaks-block: a marked subclass of BlockBreakEvent ({@link CompanionBreaksBlockEvent}) with the
 *     owner as its player, raised with callEvent before Block#breakNaturally, which raises none itself. A cancel is a
 *     no, isDropItems() false a yes without drops, and getExpToDrop() is ignored. The subclass has no handler list of
 *     its own, so BlockBreakEvent's listeners hear it (read in the API of 26.3 build 273, whose constructor is marked
 *     internal). Written and compiled, not run: Hypothesis.
 * @platform.neoforge owner-breaks-block: the game's break event (BlockEvent.BreakEvent) for the owner's ServerPlayer,
 *     posted before the block is removed and read back through isCanceled. Not looked up in full, not built.
 * @platform.paper owner-plants-block: BlockPlaceEvent(spot, the state before, the block below, one seed, owner, true,
 *     HAND), raised while the plant stands there, set without physics and taken back the same way. A cancel or
 *     canBuild() false is a no. The constructor is marked internal too. Written and compiled, not run: Hypothesis.
 * @platform.neoforge owner-plants-block: BlockEvent.EntityPlaceEvent with the owner's ServerPlayer as its entity and a
 *     snapshot of the spot. Not looked up in full, not built.
 */
public record AskedPlaces(Player owner) implements ProtectedPlaces {
    @Override
    public boolean mayUse(Block block) {
        return whileHere(block, false, () -> game().allowsUse(block)
                && (block.getType() == Material.CRAFTING_TABLE || noPluginObjectsToAClickOn(block)));
    }

    /**
     * In either hand, as a sign goes up from both: GriefPrevention's claim tool, a golden shovel, as it comes, and any
     * sign, which BlockLocker puts on a door. Not GriefPrevention's stick nor WorldEdit's wooden axe and compass:
     * everyday items, whose click changes no block. Tools renamed in a plugin's settings are not known here.
     *
     * @platform.paper held-tools: PlayerInventory#getItemInMainHand and #getItemInOffHand, and the item tags
     *     Tag.ITEMS_SIGNS and Tag.ITEMS_HANGING_SIGNS. Tested headless at a door (GitHub run 53057686986, 5 of 5) for
     *     a golden shovel in the main hand and a sign in the other, and that a stick and a wooden axe are none; hanging
     *     signs are not run: Hypothesis.
     * @platform.neoforge held-tools: LivingEntity#getMainHandItem and #getOffhandItem, ItemTags.SIGNS and
     *     ItemTags.HANGING_SIGNS, in the mod's LevelDoors. Tested headless for a golden shovel and a sign
     *     (GitHub run 53077029701); a mod's tool: Hypothesis.
     */
    @Override
    public boolean holdsWhatAClickUses() {
        PlayerInventory held = owner.getInventory();
        return isUsedByAClick(held.getItemInMainHand().getType()) || isUsedByAClick(held.getItemInOffHand().getType());
    }

    @Override
    public boolean ignoresClicks() {
        return owner.isDead();
    }

    private static boolean isUsedByAClick(Material item) {
        return item == Material.GOLDEN_SHOVEL || Tag.ITEMS_SIGNS.isTagged(item)
                || Tag.ITEMS_HANGING_SIGNS.isTagged(item);
    }

    @Override
    public boolean mayGoOnUsing(Block block) {
        return !canBeAskedAbout(block) || !game().looksOn();
    }

    @Override
    public BreakAnswer mayBreak(Block block) {
        return whileHere(block, BreakAnswer.NO,
                () -> game().allowsBreak(block) ? breakAnswer(block) : BreakAnswer.NO);
    }

    private BreakAnswer breakAnswer(Block block) {
        BlockBreakEvent breaking = new CompanionBreaksBlockEvent(block, owner);
        if (!breaking.callEvent()) {
            return BreakAnswer.NO;
        }
        return breaking.isDropItems() ? BreakAnswer.YES : BreakAnswer.YES_WITHOUT_DROPS;
    }

    @Override
    public PlantAnswer mayPlant(Block spot, BlockData plant, ItemStack seed) {
        if (!canBeAskedAbout(spot) || !game().allowsPlanting(spot, seed)) {
            return PlantAnswer.NO;
        }
        BlockState before = spot.getState();
        return onTrial(spot, plant, () -> whileHere(spot, false, () -> noPluginObjectsToPlacing(spot, before, seed)));
    }

    /**
     * The plant stands on the spot while the question is asked, and is taken back whatever a listener did, also if it
     * unloaded the chunk: a plant saved with the chunk would be one more than the seeds that were paid. Taking it back
     * then loads the chunk once. A block of another kind that a listener left there is the listener's, and stays: the
     * plant was broken or grew, and its seed is spent.
     */
    static PlantAnswer onTrial(Block spot, BlockData plant, BooleanSupplier question) {
        BlockData ground = spot.getBlockData();
        boolean allowed;
        boolean stillStands = false;
        try {
            spot.setBlockData(plant, false);
            allowed = question.getAsBoolean();
        } finally {
            stillStands = spot.getType() == plant.getMaterial();
            if (stillStands) {
                spot.setBlockData(ground, false);
            }
        }
        return new PlantAnswer(allowed, !stillStands);
    }

    /**
     * The answer, or this no if the owner cannot be asked about the block, before the question or once it is over.
     * One who left and came back within it is not noticed, which is harmless: they are here to be asked again.
     */
    <A> A whileHere(Block block, A no, Supplier<A> question) {
        if (!canBeAskedAbout(block)) {
            return no;
        }
        A answer = question.get();
        return canBeAskedAbout(block) ? answer : no;
    }

    @Override
    public Answer mayTake(Item item) {
        return taken(item.getWorld(),
                () -> !game().looksOn() && new EntityPickupItemEvent(owner, item, 0).callEvent());
    }

    /**
     * No answer if the owner cannot be asked before the question, or has gone by the time it is over (a later listener
     * judged the wrong place); else a yes or a real no.
     */
    Answer taken(World where, BooleanSupplier question) {
        if (!canBeAskedIn(where)) {
            return Answer.NO_ANSWER;
        }
        boolean allowed = question.getAsBoolean();
        if (!canBeAskedIn(where)) {
            return Answer.NO_ANSWER;
        }
        return allowed ? Answer.YES : Answer.NO;
    }

    @Override
    public boolean canBeAskedAbout(Block block) {
        return canBeAskedIn(block.getWorld());
    }

    private GameLimits game() {
        return new GameLimits(owner);
    }

    private boolean canBeAskedIn(World where) {
        return owner.isOnline() && owner.getWorld().equals(where);
    }

    private boolean noPluginObjectsToPlacing(Block placed, BlockState before, ItemStack seed) {
        BlockPlaceEvent placing = new BlockPlaceEvent(placed, before, placed.getRelative(BlockFace.DOWN), seed,
                owner, true, EquipmentSlot.HAND);
        return placing.callEvent() && placing.canBuild();
    }

    private boolean noPluginObjectsToAClickOn(Block block) {
        PlayerInteractEvent click = new PlayerInteractEvent(owner, Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.UP,
                EquipmentSlot.HAND);
        if (block.getBlockData() instanceof Bed) {
            RespawnPointKept.during(owner.getUniqueId(), click::callEvent);
        } else {
            click.callEvent();
        }
        return click.useInteractedBlock() != Event.Result.DENY;
    }
}
