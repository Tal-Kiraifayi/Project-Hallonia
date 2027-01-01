package dev.hallonia.spike;

import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.PackRules.Worn;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The screen of a companion's pack for its owner: the game's own chest of five rows, so a client needs no mod for it.
 * Every move is the game's own click on the pack's and the player's slots; here is only what each slot takes, where a
 * shift-click goes, and what an empty worn slot shows. A marker is never in the pack: a slot shows it between clicks,
 * and while a click is worked out shows what it really holds, so no click can take, copy or place one.
 *
 * @platform.neoforge pack-screen: An AbstractContainerMenu of MenuType.GENERIC_9x5 over the pack, with its own Slot
 *     classes: mayPlace for the worn row's rule, getItem for the markers, quickMoveStack for a shift-click. The server
 *     works each click out by itself and then sends the slots the client guessed wrong. Read in the 26.3 source, not
 *     run yet: Hypothesis (pack_worn_slots_take_what_is_worn_there); what the client draws is NFD-37's.
 * @platform.neoforge hunger-gauge: Not built: the mod's companion has no hunger yet, so slot 44 is a filler.
 */
final class PackMenu extends AbstractContainerMenu {
    private static final int SLOT_PIXELS = 18;
    private static final int PLAYER_ROWS_TOP = 121;

    private final CompanionPack pack;
    private final BooleanSupplier isOpen;
    private boolean inAClick;

    /** @param isOpen whether the companion this screen was opened from is still there with its owner */
    PackMenu(int containerId, Inventory inventory, CompanionPack pack, BooleanSupplier isOpen) {
        super(MenuType.GENERIC_9x5, containerId);
        this.pack = pack;
        this.isOpen = isOpen;
        SimpleContainer nothing = new SimpleContainer(PackRules.SIZE);
        for (int index = 0; index < PackRules.SIZE; index++) {
            int x = 8 + index % PackRules.SLOTS_IN_A_ROW * SLOT_PIXELS;
            int y = SLOT_PIXELS + index / PackRules.SLOTS_IN_A_ROW * SLOT_PIXELS;
            Optional<Worn> worn = Worn.at(index);
            if (worn.isPresent()) {
                addSlot(new WornSlot(worn.get(), x, y));
            } else if (index < PackRules.STORAGE_SLOTS) {
                addSlot(new Slot(pack, index, x, y));
            } else {
                addSlot(new FillerSlot(nothing, index, x, y));
            }
        }
        addStandardInventorySlots(inventory, 8, PLAYER_ROWS_TOP);
    }

    @Override
    public void clicked(int slotIndex, int buttonNum, ContainerInput containerInput, Player player) {
        inAClick = true;
        try {
            super.clicked(slotIndex, buttonNum, containerInput, player);
        } finally {
            inAClick = false;
        }
    }

    /** The game asks this before each click and once a tick, and closes the screen when it is false. */
    @Override
    public boolean stillValid(Player player) {
        return isOpen.getAsBoolean();
    }

    /** As a chest's, but a thing that is worn goes on at once if its own slot is free, as in a player's own screen. */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = slots.get(slotIndex);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = slotIndex < PackRules.SIZE
                ? moveItemStackTo(stack, PackRules.SIZE, slots.size(), true)
                : moveIntoThePack(stack);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    private boolean moveIntoThePack(ItemStack stack) {
        return PackRules.wornByAShiftClick(worn -> CompanionPack.isMadeFor(worn, stack),
                        worn -> pack.getItem(worn.index()).isEmpty())
                .map(worn -> moveItemStackTo(stack, worn.index(), worn.index() + 1, false))
                .orElseGet(() -> moveItemStackTo(stack, 0, PackRules.STORAGE_SLOTS, false));
    }

    private static ItemStack marker(DyeColor color, String says) {
        ItemStack pane = new ItemStack(Items.STAINED_GLASS_PANE.pick(color));
        pane.set(DataComponents.ITEM_NAME, Component.literal(says));
        return pane;
    }

    private final class WornSlot extends Slot {
        private final Worn worn;
        private final ItemStack emptyMarker;

        WornSlot(Worn worn, int x, int y) {
            super(pack, worn.index(), x, y);
            this.worn = worn;
            this.emptyMarker = marker(DyeColor.LIGHT_GRAY, worn.emptyLabel());
        }

        @Override
        public ItemStack getItem() {
            ItemStack held = super.getItem();
            return held.isEmpty() && !inAClick ? emptyMarker : held;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return worn.accepts(CompanionPack.isMadeFor(worn, stack));
        }
    }

    private final class FillerSlot extends Slot {
        private final ItemStack shown = marker(DyeColor.GRAY, PackRules.FILLER_LABEL);

        FillerSlot(SimpleContainer nothing, int index, int x, int y) {
            super(nothing, index, x, y);
        }

        @Override
        public ItemStack getItem() {
            return inAClick ? ItemStack.EMPTY : shown;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }
}
