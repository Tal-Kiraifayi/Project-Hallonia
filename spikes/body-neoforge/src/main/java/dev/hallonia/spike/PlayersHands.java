package dev.hallonia.spike;

import dev.hallonia.spike.core.OwnersHands;
import dev.hallonia.spike.core.PutAwayLines.Place;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * A player who is given what their companion cannot keep. The leave event comes before the game writes their file
 * (PlayerList#remove), and the stop's before it writes everybody's, so what goes into their inventory then is in the
 * file, once. A dead player's inventory is passed over, as on Paper: it would be lost as they respawn.
 */
record PlayersHands(ServerPlayer player) implements OwnersHands<ItemStack> {
    private static final int NONE = -1;

    @Override
    public Place take(ItemStack piece, Consumer<ItemStack> refused) {
        ItemStack left = piece.copy();
        if (!player.isDeadOrDying()) {
            intoTheInventory(left);
        }
        if (left.isEmpty()) {
            return Place.INVENTORY;
        }
        try {
            ItemDrop.atTheFeetOf(player, left);
            return Place.GROUND;
        } catch (RuntimeException notTaken) {
            refused.accept(left);
            return Place.KEPT;
        }
    }

    /** Slot by slot, and not by the game's Inventory#add: for a creative player that destroys what finds no room. */
    private void intoTheInventory(ItemStack left) {
        Inventory inventory = player.getInventory();
        for (int slot = slotFor(left); slot != NONE && !left.isEmpty(); slot = slotFor(left)) {
            int there = inventory.getItem(slot).getCount();
            int fits = Math.min(left.getCount(), inventory.getMaxStackSize(left) - there);
            inventory.setItem(slot, left.copyWithCount(there + fits));
            left.shrink(fits);
        }
    }

    private int slotFor(ItemStack left) {
        Inventory inventory = player.getInventory();
        int begun = inventory.getSlotWithRemainingSpace(left);
        return begun == NONE ? inventory.getFreeSlot() : begun;
    }
}
