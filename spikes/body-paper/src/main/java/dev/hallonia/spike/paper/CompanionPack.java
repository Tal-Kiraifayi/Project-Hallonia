package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.HungerRules;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * A companion's inventory, laid out like a player's: four rows of pack, then a row of worn and held items.
 * What sits in the worn and held slots is what the body shows.
 *
 * <p>A chest screen cannot draw a player's empty-slot icons, so every empty worn slot holds a named marker
 * pane that says what goes there. Markers are not items: they never leave the screen and the body never
 * wears one.
 *
 * <p>A mannequin has no hunger bar, so the last slot of the worn row is a gauge: a marker whose count is
 * the companion's food level.
 *
 * @platform.paper hunger-gauge: A marker item in the pack screen, renamed and recounted when the food level
 *     changes. Tested for the item; not yet seen in a client.
 * @platform.neoforge hunger-gauge: The same slot in the chest menu's container. Not built.
 * @platform.paper pack-screen: Bukkit.createInventory with this class as the holder; clicks arrive as
 *     inventory events (see DemoMode). Seen in a client.
 * @platform.neoforge pack-screen: A SimpleContainer shown through one of the game's chest menus, with the
 *     click rules in the menu. Not built.
 * @platform.paper equipment: getEquipment().setItem(slot, item) puts worn and held items on the body. Seen in a client.
 * @platform.paper starting-kit: The pack gives the six items (giveIronKit) and the body wears them from the pack: one
 *     helmet, chestplate, leggings, boots, sword and shield, as the game makes them new. Only a new companion gets
 *     them, with its rations: one that takes the place of another has only what the other had.
 */
final class CompanionPack implements InventoryHolder {
    /** The worn and held slots, in the order they sit in the bottom row. */
    private enum Worn {
        HELMET(36, EquipmentSlot.HEAD, "Helmet"),
        CHESTPLATE(37, EquipmentSlot.CHEST, "Chestplate"),
        LEGGINGS(38, EquipmentSlot.LEGS, "Leggings"),
        BOOTS(39, EquipmentSlot.FEET, "Boots"),
        MAIN_HAND(40, EquipmentSlot.HAND, "Main hand"),
        OFF_HAND(41, EquipmentSlot.OFF_HAND, "Off hand");

        private final int index;
        private final EquipmentSlot slot;
        private final String label;

        Worn(int index, EquipmentSlot slot, String label) {
            this.index = index;
            this.slot = slot;
            this.label = label;
        }

        /** Either hand holds anything; an armour slot takes only what a player could wear there. */
        boolean accepts(ItemStack item) {
            return this == MAIN_HAND || this == OFF_HAND || item.getType().getEquipmentSlot() == slot;
        }

        static Worn at(int index) {
            for (Worn worn : values()) {
                if (worn.index == index) {
                    return worn;
                }
            }
            return null;
        }
    }

    /**
     * What decides whether an item may come into the pack from outside: the stored record's doors (step 3 of the fix
     * for #434, section 5 of its page). A door that is not attached takes everything, as before.
     */
    @FunctionalInterface
    interface Door {
        /** Where an item comes in: into a named slot by a click, by a job's own add, or by a hand-over's. */
        enum Move { CLICK, JOB, HAND_OVER }

        /**
         * @param incoming what would come in, all of it in one move (a drag or a hand-over has several parts)
         * @param displaced what the move takes out of the pack in the same move
         * @param move how it comes in; a job's refusal is told once, not each time
         * @return why it may not come in, a line for the owner; null if it may
         */
        String refusal(List<ItemStack> incoming, List<ItemStack> displaced, Move move);
    }

    private static final int SIZE = 45;
    /** The carried slots, every row above the bottom one. Pickup and the crafting store ask here. */
    static final int STORAGE_SLOTS = 36;
    private static final int RATION_PIECES = 8;
    private static final List<Integer> FILLER_SLOTS = List.of(42, 43);
    static final int HUNGER_GAUGE_SLOT = 44;
    private static final NamespacedKey MARKER = new NamespacedKey("hallonia_spike", "marker");

    /** What the hunger gauge shows; saturation to one decimal place, as it is written. */
    private record GaugeReading(int foodLevel, int saturationTenths, boolean hungerEffect) {
    }

    /** The slots that hold what the companion has: the carried rows and the worn row, not the fillers or the gauge. */
    static final List<Integer> CARRIED_SLOTS = IntStream.range(0, Worn.OFF_HAND.index + 1).boxed().toList();

    private final Inventory inventory;
    private GaugeReading gaugeShown;
    private Door door = (incoming, displaced, move) -> null;
    /** True once its items are a new companion's: no screen or tidying writes to it again. */
    private boolean handedOver;
    /** True while its companion is leaving by itself or put away: no click moves anything in it. */
    private boolean shut;
    /** Counts up as its companion leaves and as it comes back; see {@link #number}. */
    private int number;

    CompanionPack(String companionName) {
        this(companionName, made -> made);
    }

    /** For the checks only: its inventory is what {@code standIn} makes of the real one, so that one can throw. */
    CompanionPack(String companionName, UnaryOperator<Inventory> standIn) {
        inventory = standIn.apply(Bukkit.createInventory(this, SIZE, Component.text(companionName + "'s pack")));
        ItemStack filler = marker(Material.GRAY_STAINED_GLASS_PANE, "Worn and held items are in this row");
        FILLER_SLOTS.forEach(slot -> inventory.setItem(slot, filler));
        showHunger(HungerRules.MAX_FOOD, HungerRules.START_SATURATION, false);
        markEmptySlots();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    /** The door of the stored record's shadow; the demo attaches it to each companion made. */
    void attach(Door door) {
        this.door = door;
    }

    /** Why this item may not come into the pack from outside (a click, a hand-over); null if it may. */
    String refusalFor(ItemStack incoming, ItemStack displaced) {
        return refusalForAll(java.util.Collections.singletonList(incoming),
                java.util.Collections.singletonList(displaced));
    }

    /** As {@link #refusalFor}, for a move of several parts: the sum of all of them is judged, not each alone. */
    String refusalForAll(List<ItemStack> incoming, List<ItemStack> displaced) {
        return door.refusal(incoming, displaced, Door.Move.CLICK);
    }

    /** As {@link #refusalFor}, for a shift-click into the pack: added as the pack's own add does, tried on a copy. */
    String refusalForShiftIn(ItemStack incoming) {
        return refusalForHandOver(java.util.Collections.singletonList(incoming));
    }

    /** As {@link #refusalFor}, for the parts of a hand-over, put in by the pack's own add, all of them together. */
    String refusalForHandOver(List<ItemStack> incoming) {
        return door.refusal(incoming, java.util.Collections.nCopies(incoming.size(), null), Door.Move.HAND_OVER);
    }

    /** As {@link #refusalFor}, for a companion's own work: a pick-up or a furnace. The owner is told once. */
    String refusalForAJob(ItemStack incoming) {
        return door.refusal(java.util.Collections.singletonList(incoming), java.util.Collections.singletonList(null),
                Door.Move.JOB);
    }

    /**
     * Why this item may not be put on by a shift-click (or a click on a marker): it goes where it really goes, and
     * that is asked. Its own free worn slot takes it as one more row, with nothing displaced; with none it goes to
     * the storage, as the pack's own add does it. Null if it may.
     */
    String refusalForShiftClick(ItemStack incoming) {
        return freeArmourSlotFor(incoming) == null ? refusalForShiftIn(incoming) : refusalFor(incoming, null);
    }

    /** True if a shift-click of this item puts it straight into a free worn slot of its own. */
    boolean wearsOnShiftClick(ItemStack item) {
        return freeArmourSlotFor(item) != null;
    }

    /** Why this item may not be put on the worn slot at this index by a click on its marker; null if it may. */
    String refusalForWearing(int index, ItemStack incoming) {
        ItemStack there = inventory.getItem(index);
        return refusalFor(incoming, isMarker(there) ? null : there);
    }

    /** Puts an item in; what found no room. If it throws, nothing went in ({@link PackStore#addWhole}). */
    Collection<ItemStack> takeIn(ItemStack item) {
        return PackStore.addWhole(inventory, SIZE, item);
    }

    /** The carried slots only, every row above the worn one. */
    ItemStack[] storage() {
        return Arrays.copyOf(inventory.getContents(), STORAGE_SLOTS);
    }

    static boolean isMarker(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE);
    }

    /** Its companion is replaced and what it holds goes to the new one's: no screen or tidying writes to it again. */
    void handedOver() {
        handedOver = true;
        // What a screen put off to a later tick noted is over: it must not close or show anything of the next stay.
        number++;
    }

    /** What is put off to a later tick for this pack's screens is over, as the owner's quit tidies it at once. */
    void supersedeQueued() {
        number++;
    }

    /** Its companion begins to leave by itself: from now on no click is taken, whether or not its screens close. */
    void startsToLeave() {
        shut = true;
        number++;
    }

    /** Its companion comes back: clicks are taken again. */
    void comesBack() {
        shut = false;
        number++;
    }

    /** True if no click may move anything in it: its companion was replaced, is leaving by itself or is put away. */
    boolean takesNothing() {
        return handedOver || shut;
    }

    /**
     * What is put off to a later tick for this pack's screens notes this number and does nothing under another: it
     * belongs to a stay that has ended, and must not touch a screen or an item of the next.
     */
    int number() {
        return number;
    }

    /** Puts an item into the worn slot at this index if it belongs there. Returns false if it does not. */
    boolean wear(int index, ItemStack item) {
        Worn worn = Worn.at(index);
        if (worn == null || !worn.accepts(item)) {
            return false;
        }
        inventory.setItem(index, item);
        return true;
    }

    /** Puts a wearable item straight into its own slot, as a shift-click does for a player. */
    boolean wearIfFree(ItemStack item) {
        Worn home = freeArmourSlotFor(item);
        if (home == null) {
            return false;
        }
        inventory.setItem(home.index, item);
        return true;
    }

    /**
     * Puts the worn row right after a click: a piece in the wrong worn slot moves to its own slot, or into the
     * pack, and empty worn slots get their marker back. Returns what did not fit anywhere.
     */
    List<ItemStack> tidy() {
        if (handedOver) {
            return List.of();
        }
        List<ItemStack> homeless = new ArrayList<>();
        for (Worn worn : Worn.values()) {
            ItemStack item = inventory.getItem(worn.index);
            if (item == null || isMarker(item) || worn.accepts(item)) {
                continue;
            }
            inventory.setItem(worn.index, null);
            if (!wearIfFree(item)) {
                homeless.addAll(inventory.addItem(item).values());
            }
        }
        markEmptySlots();
        return homeless;
    }

    void giveIronKit() {
        inventory.setItem(Worn.HELMET.index, new ItemStack(Material.IRON_HELMET));
        inventory.setItem(Worn.CHESTPLATE.index, new ItemStack(Material.IRON_CHESTPLATE));
        inventory.setItem(Worn.LEGGINGS.index, new ItemStack(Material.IRON_LEGGINGS));
        inventory.setItem(Worn.BOOTS.index, new ItemStack(Material.IRON_BOOTS));
        inventory.setItem(Worn.MAIN_HAND.index, new ItemStack(Material.IRON_SWORD));
        inventory.setItem(Worn.OFF_HAND.index, new ItemStack(Material.SHIELD));
    }

    /** Bread to eat when hurt, unless the pack already has some. */
    void giveRations() {
        if (!inventory.contains(Material.BREAD)) {
            inventory.addItem(new ItemStack(Material.BREAD, RATION_PIECES));
        }
    }

    /**
     * One piece of the first food in the pack that the companion wants now, or null if there is none.
     * The piece stays in the pack until it has been eaten.
     *
     * @platform.paper food-values: item.getData(DataComponentTypes.FOOD) gives the item's own nutrition,
     *     saturation and "can always eat". Tested.
     * @platform.neoforge food-values: stack.get(DataComponents.FOOD), the same record. Not built.
     */
    ItemStack firstFood(Predicate<ItemStack> wanted) {
        for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && item.hasData(DataComponentTypes.FOOD) && wanted.test(item)) {
                return item.asOne();
            }
        }
        return null;
    }

    /** Shows the food level as the count of the gauge item, which turns to rotten flesh under the Hunger effect. */
    void showHunger(int foodLevel, float saturation, boolean hungerEffect) {
        GaugeReading reading = new GaugeReading(foodLevel, Math.round(saturation * 10.0F), hungerEffect);
        if (reading.equals(gaugeShown)) {
            return;
        }
        gaugeShown = reading;
        String name = String.format(Locale.ROOT, "Food %d of %d", foodLevel, HungerRules.MAX_FOOD);
        String detail = String.format(Locale.ROOT, "Saturation %.1f%s%s", saturation,
                foodLevel <= HungerRules.SPRINT_LEVEL ? ", too hungry to sprint" : "", hungerEffect ? ", Hunger effect" : "");
        ItemStack gauge = marker(hungerEffect ? Material.ROTTEN_FLESH : Material.COOKED_CHICKEN, name);
        gauge.editMeta(meta -> meta.lore(List.of(Component.text(detail))));
        gauge.setAmount(Math.max(1, foodLevel));
        inventory.setItem(HUNGER_GAUGE_SLOT, gauge);
    }

    /** Puts the worn and held items on the body. */
    void dress(Mannequin body) {
        EntityEquipment equipment = body.getEquipment();
        for (Worn worn : Worn.values()) {
            ItemStack item = inventory.getItem(worn.index);
            equipment.setItem(worn.slot, isMarker(item) ? null : item);
        }
    }

    private Worn freeArmourSlotFor(ItemStack item) {
        for (Worn worn : Worn.values()) {
            boolean ownSlot = worn != Worn.MAIN_HAND && item.getType().getEquipmentSlot() == worn.slot;
            if (ownSlot && isFree(worn)) {
                return worn;
            }
        }
        return null;
    }

    private boolean isFree(Worn worn) {
        ItemStack item = inventory.getItem(worn.index);
        return item == null || isMarker(item);
    }

    private void markEmptySlots() {
        for (Worn worn : Worn.values()) {
            if (inventory.getItem(worn.index) == null) {
                inventory.setItem(worn.index, marker(Material.LIGHT_GRAY_STAINED_GLASS_PANE, worn.label + " (empty)"));
            }
        }
    }

    private static ItemStack marker(Material material, String name) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(name));
            meta.getPersistentDataContainer().set(MARKER, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }
}
