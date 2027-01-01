package dev.hallonia.spike.paper.work;

import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

/**
 * What an errand has put in the companion's main hand, so that it can be put away again. The body shows a
 * copy; the item itself never leaves the pack.
 *
 * <p>Putting away only happens while the hand still shows what the errand put there. If a meal has since
 * put food in that hand, the hand is the meal's, and dressing the body now would take the food away
 * mid-bite.
 */
public final class ToolHand {
    private ItemStack shown;

    /** Shows this tool in the main hand, or an empty hand for null. Does nothing if the hand shows it already. */
    public void hold(Worker worker, ItemStack tool) {
        ItemStack wanted = tool == null ? ItemStack.empty() : tool.clone();
        EntityEquipment equipment = worker.body().getEquipment();
        if (!same(equipment.getItemInMainHand(), wanted)) {
            equipment.setItemInMainHand(wanted);
        }
        shown = wanted;
    }

    /** Puts back in the hands what the pack says they hold. Safe to call on several ticks in a row. */
    public void putAway(Worker worker) {
        if (shown != null && same(worker.body().getEquipment().getItemInMainHand(), shown)) {
            worker.pack().dress(worker.body());
        }
        shown = null;
    }

    private static boolean same(ItemStack a, ItemStack b) {
        return a.isEmpty() ? b.isEmpty() : a.equals(b);
    }
}
