package dev.hallonia.spike.paper.work;

import dev.hallonia.spike.paper.pack.CompanionPack;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Tool;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;

/**
 * The tools in a companion's pack: which one suits a block, and what breaking a block costs it.
 *
 * <p>Only the right kind of tool is taken out: an axe for what the game says an axe mines, and so on. With
 * none in the pack the block is broken with an empty hand, never with the sword, which the game would wear
 * down twice as fast as a tool.
 *
 * @platform.paper tool-speed: Block#getDestroySpeed(item, true) gives the item's speed against the block with
 *     its Efficiency enchantment, and Block#isPreferredTool says whether the block drops for it. Tested for an
 *     iron axe and a bare hand on a log.
 * @platform.neoforge tool-speed: ItemStack.getDestroySpeed(state) plus the mining-efficiency attribute, and
 *     ItemStack.isCorrectToolForDrops(state). Not built.
 * @platform.both tool-wear: The game wears a tool down only when a player breaks the block
 *     (Item.mineBlock is called from the player's game mode), so a companion's tool wear is applied by Hallonia
 *     on both platforms, by the amount the item's own tool data names.
 * @platform.paper tool-wear: ItemStack#damage(amount, LivingEntity) on the stack in the pack. Tested: an iron
 *     axe lost 1 durability per log.
 * @platform.neoforge tool-wear: ItemStack.hurtAndBreak(amount, entity, EquipmentSlot.MAINHAND). Not built.
 */
public final class Toolbelt {
    /** What the game says each kind of tool mines, and the items that are that kind of tool. */
    private static final Map<Tag<Material>, Tag<Material>> TOOLS_BY_WHAT_THEY_MINE = Map.of(
            Tag.MINEABLE_AXE, Tag.ITEMS_AXES,
            Tag.MINEABLE_PICKAXE, Tag.ITEMS_PICKAXES,
            Tag.MINEABLE_SHOVEL, Tag.ITEMS_SHOVELS,
            Tag.MINEABLE_HOE, Tag.ITEMS_HOES);

    private Toolbelt() {
    }

    /**
     * The fastest tool of the right kind in the pack for this block, or null if a bare hand has to do.
     * What is returned is the stack in the pack itself, so wear on it is wear on the pack's tool. The block is the one in
     * {@link dev.hallonia.spike.paper.errand.BlockBreaker}'s hand, handed by a search that takes only a block whose
     * column is loaded.
     */
    public static ItemStack bestFor(CompanionPack pack, Block block) {
        Tag<Material> rightKind = toolKindFor(block.getType());
        if (rightKind == null) {
            return null;
        }
        ItemStack best = null;
        float bestSpeed = 1.0F;
        for (ItemStack item : pack.getInventory().getContents()) {
            if (item == null || !rightKind.isTagged(item.getType())) {
                continue;
            }
            float speed = block.getDestroySpeed(item, true);
            if (speed > bestSpeed) {
                best = item;
                bestSpeed = speed;
            }
        }
        return best;
    }

    /** Wears the tool as the game wears a player's: by the amount its tool data names, and not for a block with no hardness. */
    public static void wear(Worker worker, ItemStack tool, float hardness) {
        Tool rule = tool.getData(DataComponentTypes.TOOL);
        if (rule == null || hardness == 0.0F || rule.damagePerBlock() <= 0) {
            return;
        }
        String name = name(tool);
        tool.damage(rule.damagePerBlock(), worker.body());
        if (tool.isEmpty()) {
            worker.say().accept("its " + name + " broke");
            // If it sat in the main-hand slot, that slot gets its empty marker back.
            worker.pack().markEmptySlots();
        }
    }

    public static String name(ItemStack item) {
        return item.getType().name().toLowerCase(Locale.ROOT);
    }

    private static Tag<Material> toolKindFor(Material block) {
        return TOOLS_BY_WHAT_THEY_MINE.entrySet().stream()
                .filter(entry -> entry.getKey().isTagged(block))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }
}
