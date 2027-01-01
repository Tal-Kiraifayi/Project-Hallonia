package dev.hallonia.spike;

import dev.hallonia.spike.core.ComesIntoPack;
import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.PackRules.Worn;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Prediction;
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
 * shift-click goes, what an empty worn slot shows, and what may not come in ({@link PackDoor}). A marker is never in
 * the pack: a slot shows it between clicks, and while a click is worked out shows what it really holds, so no click can
 * take, copy or place one.
 *
 * @platform.neoforge pack-screen: An AbstractContainerMenu of MenuType.GENERIC_9x5 over the pack, with its own Slot
 *     classes: getItem for the markers, clicked for the worn row's rule, quickMoveStack for a shift-click. The server
 *     works each click out by itself and then sends the slots the client guessed wrong. Read in the 26.3 source; Tested
 *     headless, on the server side (pack_worn_slots_take_what_is_worn_there, pack_puts_a_wrong_piece_right, GitHub run
 *     53094152712); what the client draws is NFD-08's: Hypothesis.
 * @platform.neoforge hunger-gauge: Slot 44 shows an item whose count is the food level, as the markers are shown: the
 *     slot's getItem, asked by the game once a tick, answers with it between clicks. Tested headless by hunger_gauge
 *     (GitHub run 53094152712): the last slot read 20 and 6
 *     and no click took it; what a client draws: Hypothesis.
 */
final class PackMenu extends AbstractContainerMenu {
    private static final int SLOT_PIXELS = 18;
    private static final int PLAYER_ROWS_TOP = 121;
    /** The last of a drag's packets, by the game's own numbers: the items are then shared out. */
    private static final int DRAG_ENDS = 2;
    /** The key that swaps with the off hand, as the game numbers it beside the hotbar's 0 to 8. */
    private static final int OFF_HAND_KEY = 40;

    /** The companion whose pack this is, as its screen needs it. */
    interface Host {
        /** False once the companion this screen was opened from is no longer there with its owner. */
        boolean isOpen();

        /** What shows its hunger now. */
        ItemStack gauge();

        /** Its owner clicked in this screen, or it closed while it was open to them. */
        void isClicked();
    }

    private final CompanionPack pack;
    private final PackDoor door;
    private final Host host;
    /** The pack's slots the drag under way has reached. */
    private final Set<Slot> dragged = new LinkedHashSet<>();
    private boolean inAClick;

    PackMenu(int containerId, Inventory inventory, CompanionPack pack, PackDoor door, Host host) {
        super(MenuType.GENERIC_9x5, containerId);
        this.pack = pack;
        this.door = door;
        this.host = host;
        SimpleContainer nothing = new SimpleContainer(PackRules.SIZE);
        for (int index = 0; index < PackRules.SIZE; index++) {
            int x = 8 + index % PackRules.SLOTS_IN_A_ROW * SLOT_PIXELS;
            int y = SLOT_PIXELS + index / PackRules.SLOTS_IN_A_ROW * SLOT_PIXELS;
            Optional<Worn> worn = Worn.at(index);
            if (worn.isPresent()) {
                addSlot(new WornSlot(worn.get(), x, y));
            } else if (index < PackRules.STORAGE_SLOTS) {
                addSlot(new Slot(pack, index, x, y, Slot.Section.CONTAINER));
            } else if (index == PackRules.HUNGER_GAUGE_SLOT) {
                addSlot(new GaugeSlot(nothing, index, x, y));
            } else {
                addSlot(new FillerSlot(nothing, index, x, y));
            }
        }
        addStandardInventorySlots(inventory, 8, PLAYER_ROWS_TOP);
    }

    /**
     * The game's own click, with Paper's three rules: nothing comes in that the pack cannot keep, and its owner is
     * told; any click on an empty worn slot puts the cursor's stack there if it belongs there, and does nothing else;
     * and a piece swapped onto an armour slot it is not made for is put right at once, what finds no room going to the
     * owner.
     */
    @Override
    public void clicked(int slotIndex, int buttonNum, ContainerInput containerInput, Player player) {
        inAClick = true;
        try {
            Optional<Worn> emptyWorn = containerInput == ContainerInput.QUICK_CRAFT ? Optional.empty()
                    : Worn.at(slotIndex).filter(worn -> pack.getItem(worn.index()).isEmpty());
            if (emptyWorn.isPresent()) {
                wearTheCursor(emptyWorn.get(), player);
            } else if (mayComeIn(refusal(slotIndex, buttonNum, containerInput, player), player)) {
                super.clicked(slotIndex, buttonNum, containerInput, player);
            } else {
                resetQuickCraft();
            }
            pack.putRight(noRoom ->
                    player.getInventory().placeItemBackInInventory(noRoom, Prediction.SERVER_ONLY));
        } finally {
            inAClick = false;
            host.isClicked();
        }
    }

    /** As on Paper, closing the screen counts as a click: the companion is dressed anew, and a meal ends. */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (host.isOpen()) {
            host.isClicked();
        }
    }

    private void wearTheCursor(Worn worn, Player player) {
        ItemStack carried = getCarried();
        boolean belongsThere = !carried.isEmpty() && worn.accepts(CompanionPack.isMadeFor(worn, carried));
        if (belongsThere && mayComeIn(door.refusal(List.of(carried), List.of()), player)) {
            pack.setItem(worn.index(), carried.split(pack.getMaxStackSize(carried)));
        }
    }

    /** Whether the door let it in; if not, the player is told why. */
    private static boolean mayComeIn(Optional<String> refusal, Player player) {
        refusal.ifPresent(why -> player.sendSystemMessage(Component.literal(why)));
        return refusal.isEmpty();
    }

    /** Why this click may not be: what it brings into the pack by the core's rule, asked of the door. */
    private Optional<String> refusal(int slotIndex, int button, ContainerInput input, Player player) {
        if (input == ContainerInput.QUICK_CRAFT) {
            return refusalOfADrag(getQuickcraftHeader(button));
        }
        if (slotIndex < 0 || slots.get(slotIndex) instanceof FillerSlot) {
            return Optional.empty();
        }
        boolean isAKey = input == ContainerInput.SWAP
                && (Inventory.isHotbarSlot(button) || button == OFF_HAND_KEY);
        ItemStack forTheKey = isAKey ? player.getInventory().getItem(button) : null;
        return ComesIntoPack.of(clickOf(input, button), slotIndex < PackRules.SIZE, slots.get(slotIndex).getItem(),
                        getCarried(), forTheKey, ItemStack::isEmpty, PackMenu::isABundle)
                .flatMap(move -> move.shift() ? door.refusalOfAShiftClick(move.incoming())
                        : door.refusal(List.of(move.incoming()), Stream.ofNullable(move.displaced()).toList()));
    }

    /** All the slots of a drag together, each as if it got the whole stack: a stack's size adds next to nothing. */
    private Optional<String> refusalOfADrag(int header) {
        if (header != DRAG_ENDS || getCarried().isEmpty()) {
            return Optional.empty();
        }
        return door.refusal(Collections.nCopies(dragged.size(), getCarried()),
                dragged.stream().map(Slot::getItem).filter(there -> !there.isEmpty()).toList());
    }

    /** The off-hand key is asked as a number key: both swap with a slot of the player's. */
    private static ComesIntoPack.Click clickOf(ContainerInput input, int button) {
        return switch (input) {
            case PICKUP -> button == 0 ? ComesIntoPack.Click.LEFT : ComesIntoPack.Click.RIGHT;
            case QUICK_MOVE -> ComesIntoPack.Click.SHIFT_LEFT;
            case SWAP -> ComesIntoPack.Click.NUMBER_KEY;
            default -> ComesIntoPack.Click.OTHER;
        };
    }

    private static boolean isABundle(ItemStack stack) {
        return stack.has(DataComponents.BUNDLE_CONTENTS);
    }

    @Override
    protected void resetQuickCraft() {
        super.resetQuickCraft();
        dragged.clear();
    }

    /** Asked by the game for each slot a drag reaches. An empty worn slot is passed over, as its marker is on Paper. */
    @Override
    public boolean canDragTo(Slot slot) {
        if (slot.index >= PackRules.SIZE) {
            return true;
        }
        if (slot instanceof WornSlot && !slot.hasItem()) {
            return false;
        }
        dragged.add(slot);
        return true;
    }

    /** The game asks this before each click and once a tick, and closes the screen when it is false. */
    @Override
    public boolean stillValid(Player player) {
        return host.isOpen();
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
        if (slotIndex < PackRules.SIZE) {
            moveItemStackTo(stack, PackRules.SIZE, slots.size(), true);
        } else {
            pack.takeIn(stack);
        }
        if (stack.getCount() == before.getCount()) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    private static ItemStack marker(DyeColor color, String says) {
        ItemStack pane = new ItemStack(Items.STAINED_GLASS_PANE.pick(color));
        pane.set(DataComponents.ITEM_NAME, Component.literal(says));
        return pane;
    }

    private final class WornSlot extends Slot {
        private final ItemStack emptyMarker;

        WornSlot(Worn worn, int x, int y) {
            super(pack, worn.index(), x, y, Slot.Section.EQUIPMENT);
            this.emptyMarker = marker(DyeColor.LIGHT_GRAY, worn.emptyLabel());
        }

        @Override
        public ItemStack getItem() {
            ItemStack held = super.getItem();
            return held.isEmpty() && !inAClick ? emptyMarker : held;
        }
    }

    private class FillerSlot extends Slot {
        private final ItemStack shown = marker(DyeColor.GRAY, PackRules.FILLER_LABEL);

        FillerSlot(SimpleContainer nothing, int index, int x, int y) {
            super(nothing, index, x, y, Slot.Section.CONTAINER);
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

    private final class GaugeSlot extends FillerSlot {
        GaugeSlot(SimpleContainer nothing, int index, int x, int y) {
            super(nothing, index, x, y, Slot.Section.CONTAINER);
        }

        @Override
        public ItemStack getItem() {
            return inAClick ? super.getItem() : host.gauge();
        }
    }
}
