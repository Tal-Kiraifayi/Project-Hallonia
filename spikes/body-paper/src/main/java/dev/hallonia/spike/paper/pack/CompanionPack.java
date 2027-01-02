package dev.hallonia.spike.paper.pack;

import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.HungerGauge;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.ItemMoves;
import dev.hallonia.spike.core.OwnerPages;
import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.core.loop.LifeBook;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.items.ItemPlaces;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.owner.Owner;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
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
 * @platform.paper pack-screen: Bukkit.createInventory with this class as the holder; clicks arrive as
 *     inventory events (see DemoMode). Seen in a client.
 * @platform.paper equipment: getEquipment().setItem(slot, item) puts worn and held items on the body. Seen in a client.
 * @platform.paper starting-kit: The pack gives the six items (giveIronKit; what was in those slots goes to the pack,
 *     the owner or the ground first) and the body wears them from the pack: one
 *     helmet, chestplate, leggings, boots, sword and shield, as the game makes them new. Only a new companion gets
 *     them, with its rations: one that takes the place of another has only what the other had.
 */
public final class CompanionPack implements InventoryHolder {
    /** The worn and held slots of {@link PackRules}, each with the body's slot it dresses. */
    private enum Worn {
        HELMET(PackRules.Worn.HELMET, EquipmentSlot.HEAD),
        CHESTPLATE(PackRules.Worn.CHESTPLATE, EquipmentSlot.CHEST),
        LEGGINGS(PackRules.Worn.LEGGINGS, EquipmentSlot.LEGS),
        BOOTS(PackRules.Worn.BOOTS, EquipmentSlot.FEET),
        MAIN_HAND(PackRules.Worn.MAIN_HAND, EquipmentSlot.HAND),
        OFF_HAND(PackRules.Worn.OFF_HAND, EquipmentSlot.OFF_HAND);

        private final PackRules.Worn rule;
        private final int index;
        private final EquipmentSlot slot;
        private final String label;

        Worn(PackRules.Worn rule, EquipmentSlot slot) {
            this.rule = rule;
            this.index = rule.index();
            this.slot = slot;
            this.label = rule.label();
        }

        boolean accepts(ItemStack item) {
            return rule.accepts(isMadeFor(item));
        }

        private boolean isMadeFor(ItemStack item) {
            return item.getType().getEquipmentSlot() == slot;
        }

        static Worn of(PackRules.Worn rule) {
            return at(rule.index());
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
    public interface Door {
        /** Where an item comes in: into a named slot by a click, by a job's own add, or by a hand-over's. */
        enum Move { CLICK, JOB, HAND_OVER, SHIFT_CLICK }

        /**
         * @param incoming what would come in, all of it in one move (a drag or a hand-over has several parts)
         * @param displaced what the move takes out of the pack in the same move
         * @param move how it comes in; a job's refusal is told once, not each time
         * @return why it may not come in, a line for the owner; null if it may
         */
        String refusal(List<ItemStack> incoming, List<ItemStack> displaced, Move move);
    }

    private static final int SIZE = PackRules.SIZE;
    /** The carried slots, every row above the bottom one. Pickup and the crafting store ask here. */
    public static final int STORAGE_SLOTS = PackRules.STORAGE_SLOTS;
    public static final int HUNGER_GAUGE_SLOT = PackRules.HUNGER_GAUGE_SLOT;
    public static final int BOOK_SLOT = PackRules.BOOK_SLOT;
    private static final NamespacedKey MARKER = new NamespacedKey("hallonia", "marker");
    /** The key of the earlier test builds: a filler item saved under it is still a filler item. */
    private static final NamespacedKey EARLIER_MARKER = new NamespacedKey("hallonia_spike", "marker");

    /** What the hunger gauge shows; saturation to one decimal place, as it is written. */
    private record GaugeReading(int foodLevel, int saturationTenths, boolean hungerEffect) {
    }

    /** The slots that hold what the companion has: the carried rows and the worn row, not the fillers or the gauge. */
    public static final List<Integer> CARRIED_SLOTS = PackRules.CARRIED_SLOTS;

    private final Inventory inventory;
    private final ItemMoves moves = new ItemMoves();
    private final String bookTitle;
    private OwnerPages ownerPages = OwnerPages.BLANK;
    private GaugeReading gaugeShown;
    private Door door = (incoming, displaced, move) -> null;
    private Supplier<Optional<Standstill>> standstill = Optional::empty;
    /** True once its items are a new companion's: no screen or tidying writes to it again. */
    private boolean handedOver;
    /** True while its companion is leaving by itself or put away: no click moves anything in it. */
    private boolean shut;
    /** Counts up as its companion leaves and as it comes back; see {@link #number}. */
    private int number;

    public CompanionPack(String companionName) {
        this(companionName, made -> made);
    }

    /** For the checks only: its inventory is what {@code standIn} makes of the real one, so that one can throw. */
    public CompanionPack(String companionName, UnaryOperator<Inventory> standIn) {
        inventory = standIn.apply(Bukkit.createInventory(this, SIZE, Component.text(PackRules.title(companionName))));
        ItemStack filler = marker(Material.GRAY_STAINED_GLASS_PANE, PackRules.FILLER_LABEL);
        PackRules.FILLER_SLOTS.forEach(slot -> inventory.setItem(slot, filler));
        bookTitle = LifeBook.title(companionName);
        ItemStack book = marker(Material.WRITTEN_BOOK, bookTitle);
        book.editMeta(meta -> meta.lore(LifeBook.HOW_TO_USE.stream().<Component>map(Component::text).toList()));
        inventory.setItem(BOOK_SLOT, book);
        showHunger(HungerRules.MAX_FOOD, HungerRules.START_SATURATION, false);
        markEmptySlots();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public String bookTitle() {
        return bookTitle;
    }

    /** What the owner wrote in the Book of Life: kept with the pack, as it goes where the pack goes. */
    public OwnerPages ownerPages() {
        return ownerPages;
    }

    public void ownerPagesAre(OwnerPages pages) {
        ownerPages = pages;
    }

    /** What every move into, out of or within this pack goes through; it says whether items are in doubt. */
    public ItemMoves moves() {
        return moves;
    }

    /** The door of the owner's record; the demo attaches it to each companion made. */
    public void attach(Door door) {
        this.door = door;
    }

    /** What says why its companion stands still now, if it does; the demo attaches it with the door. */
    public void standsStillWhile(Supplier<Optional<Standstill>> why) {
        standstill = why;
    }

    /**
     * Why its companion stands still now; empty if it doesn't. The one question for all that then keeps still: the
     * tick, the clicks, the tidying, what goes to the owner, and every order.
     */
    public Optional<Standstill> standstill() {
        return standstill.get();
    }

    /**
     * The one way to the door. Whether items are in doubt comes first: then the door is not asked and says nothing, as
     * no move of ours is begun ({@link ItemMoves}) and the game's plain clicks go on.
     */
    private String askTheDoor(List<ItemStack> incoming, List<ItemStack> displaced, Door.Move move) {
        return moves.inDoubt() ? null : door.refusal(incoming, displaced, move);
    }

    /** Why this item may not come into the pack from outside (a click, a hand-over); null if it may. */
    public String refusalFor(ItemStack incoming, ItemStack displaced) {
        return refusalForAll(java.util.Collections.singletonList(incoming),
                java.util.Collections.singletonList(displaced));
    }

    /** As {@link #refusalFor}, for a move of several parts: the sum of all of them is judged, not each alone. */
    public String refusalForAll(List<ItemStack> incoming, List<ItemStack> displaced) {
        return askTheDoor(incoming, displaced, Door.Move.CLICK);
    }

    /** As {@link #refusalFor}, for a shift-click into the pack: added as the pack's own add does, tried on a copy. */
    public String refusalForShiftIn(ItemStack incoming) {
        return askTheDoor(java.util.Collections.singletonList(incoming), java.util.Collections.singletonList(null),
                Door.Move.SHIFT_CLICK);
    }

    /** As {@link #refusalFor}, for the parts of a hand-over, put in by the pack's own add, all of them together. */
    public String refusalForHandOver(List<ItemStack> incoming) {
        return askTheDoor(incoming, java.util.Collections.nCopies(incoming.size(), null), Door.Move.HAND_OVER);
    }

    /** As {@link #refusalFor}, for a companion's own work: a pick-up or a furnace. The owner is told once. */
    public String refusalForAJob(ItemStack incoming) {
        return askTheDoor(java.util.Collections.singletonList(incoming), java.util.Collections.singletonList(null),
                Door.Move.JOB);
    }

    /**
     * Why this item may not be put on by a shift-click (or a click on a marker): it goes where it really goes, and
     * that is asked. Its own free worn slot takes it as one more row, with nothing displaced; with none it goes to
     * the storage, as the pack's own add does it. Null if it may.
     */
    public String refusalForShiftClick(ItemStack incoming) {
        return freeArmourSlotFor(incoming) == null ? refusalForShiftIn(incoming) : refusalFor(incoming, null);
    }

    /** Why this item may not be put on the worn slot at this index by a click on its marker; null if it may. */
    public String refusalForWearing(int index, ItemStack incoming) {
        ItemStack there = inventory.getItem(index);
        return refusalFor(incoming, isMarker(there) ? null : there);
    }

    /** Puts an item in; what found no room. If it throws, nothing went in ({@link PackStore#addWhole}). */
    public Collection<ItemStack> takeIn(ItemStack item) {
        List<ItemStack> noRoom = new ArrayList<>();
        moves.run(item + " into the pack", () -> noRoom.addAll(PackStore.addWhole(inventory, SIZE, item)));
        return noRoom;
    }

    /** Takes out one stack that is this very piece, data and amount too, whichever slot it is in; false if none is. */
    public boolean takeOut(ItemStack piece) {
        for (int slot : CARRIED_SLOTS) {
            if (piece.equals(inventory.getItem(slot))) {
                inventory.setItem(slot, null);
                markEmptySlots();
                return true;
            }
        }
        return false;
    }

    /** The carried slots only, every row above the worn one. */
    public ItemStack[] storage() {
        return Arrays.copyOf(inventory.getContents(), STORAGE_SLOTS);
    }

    /** Counts a row of slots by item id, skipping empty slots and the pack's slot markers. */
    public static Stock stockOf(ItemStack[] slots) {
        Stock stock = new Stock();
        for (ItemStack item : slots) {
            if (!Items.isNothing(item) && !isMarker(item)) {
                stock.add(Items.id(item.getType()), item.getAmount());
            }
        }
        return stock;
    }

    public static boolean isMarker(ItemStack item) {
        return item != null && item.hasItemMeta()
                && (item.getItemMeta().getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE)
                || item.getItemMeta().getPersistentDataContainer().has(EARLIER_MARKER, PersistentDataType.BYTE));
    }

    /** Its companion is replaced and what it holds goes to the new one's: no screen or tidying writes to it again. */
    public void handedOver() {
        handedOver = true;
        // What a screen put off to a later tick noted is over: it must not close or show anything of the next stay.
        number++;
    }

    /** What is put off to a later tick for this pack's screens is over, as the owner's quit tidies it at once. */
    public void supersedeQueued() {
        number++;
    }

    /** Its companion begins to leave by itself: from now on no click is taken, whether or not its screens close. */
    public void startsToLeave() {
        shut = true;
        number++;
    }

    /** Its companion comes back: clicks are taken again. */
    public void comesBack() {
        shut = false;
        number++;
    }

    /** True if no click may move anything in it: its companion was replaced, is leaving by itself or is put away. */
    public boolean takesNothing() {
        return handedOver || shut;
    }

    /** True if nothing goes into it or out of it now: {@link #takesNothing}, or its companion stands still. */
    public boolean movesNothing() {
        return takesNothing() || standstill().isPresent();
    }

    /** {@link GiveToOwner#give}; but while its companion stands still nothing is given, and all of it comes back. */
    public GiveToOwner.Given giveToOwner(Owner owner, ItemStack piece, Consumer<String> say) {
        return standstill().isPresent() ? GiveToOwner.Given.nothingOf(piece) : GiveToOwner.give(owner, piece, moves, say);
    }

    /**
     * What is put off to a later tick for this pack's screens notes this number and does nothing under another: it
     * belongs to a stay that has ended, and must not touch a screen or an item of the next.
     */
    public int number() {
        return number;
    }

    /** Puts an item into the worn slot at this index if it belongs there. Returns false if it does not. */
    public boolean wear(int index, ItemStack item) {
        Worn worn = Worn.at(index);
        if (worn == null || !worn.accepts(item)) {
            return false;
        }
        inventory.setItem(index, item);
        return true;
    }

    /** True if {@link #wearIfFree} would take it: asked before the move, as the answer decides who makes it. */
    public boolean hasFreeSlotFor(ItemStack item) {
        return !Items.isNothing(item) && freeArmourSlotFor(item) != null;
    }

    /** Puts a wearable item straight into its own slot, as a shift-click does for a player. */
    public boolean wearIfFree(ItemStack item) {
        Worn home = freeArmourSlotFor(item);
        if (home == null) {
            return false;
        }
        inventory.setItem(home.index, item);
        return true;
    }

    /**
     * Puts the worn row right after a click: a piece in the wrong worn slot moves to its own armour slot if that is
     * free, else into the carried slots, never into another worn or held slot, and empty worn slots get their marker
     * back. What finds no room stays in the slot it lies in. Each piece moves on its own ({@link ItemMoves}): one that
     * throws is where it was, and those after it are not touched. With items in doubt, or while its companion stands
     * still, nothing is moved or tidied; the next click or close after that does it.
     *
     * @return the worn slots that still hold a piece which does not belong there, for {@link #handOut}
     */
    public List<Integer> tidy() {
        List<Integer> stayed = new ArrayList<>();
        if (handedOver || moves.inDoubt() || standstill().isPresent()) {
            return stayed;
        }
        for (Worn worn : Worn.values()) {
            ItemStack item = inventory.getItem(worn.index);
            if (item == null || isMarker(item) || worn.accepts(item)) {
                continue;
            }
            int[] left = {item.getAmount()};
            moves.run(item + " out of the wrong slot", () -> left[0] = moveHome(worn, item.clone()), asItIs());
            if (left[0] > 0) {
                stayed.add(worn.index);
            }
        }
        markEmptySlots();
        return stayed;
    }

    /** How many of the piece found no home and are still in its slot. */
    private int moveHome(Worn worn, ItemStack item) {
        Worn home = freeArmourSlotFor(item);
        int left = 0;
        if (home != null) {
            inventory.setItem(home.index, item);
        } else {
            left = PackStore.of(this).add(item);
        }
        if (left < item.getAmount()) {
            inventory.setItem(worn.index, left == 0 ? emptyMarker(worn) : item.asQuantity(left));
        }
        return left;
    }

    /**
     * Takes what lies in this worn slot out of the pack and hands it to {@code to}, whose it is from then on, to give on
     * or to keep ({@link GiveToOwner}). If the slot throws as it is emptied, {@code to} is not asked.
     */
    public void handOut(int wornSlot, Consumer<ItemStack> to) {
        ItemStack piece = inventory.getItem(wornSlot).clone();
        moves.run(piece + " out of its slot, to be handed out",
                () -> inventory.setItem(wornSlot, emptyMarker(Worn.at(wornSlot))), asItIs());
        to.accept(piece);
    }

    /** What puts every carried and worn slot back as it is now: the undo of a move into, out of or within this pack. */
    public PutBack asItIs() {
        return ItemPlaces.slots("the pack", inventory, CARRIED_SLOTS.size());
    }

    /** Where what a companion wore or held went when the kit came: the worst place, if it went to several. */
    public enum Where {
        PACK("in their pack"),
        INVENTORY("in your inventory"),
        GROUND("on the ground beside you"),
        /** Nobody took it: it is still in its slot, and that slot got no kit piece. */
        KEPT("stays where it was, in its slot, as nothing took it");

        private final String words;

        Where(String words) {
            this.words = words;
        }

        public String words() {
            return words;
        }
    }

    /** What was in a worn or held slot before the kit, and where it is now. */
    public record Moved(ItemStack item, Where where, String slot) {
    }

    /**
     * Puts the six kit pieces in the worn row and hands. What was in a slot goes first to a storage slot of the pack
     * (never one of the six: {@link PackStore#add} reaches only the carried rows), else to the owner, else to the
     * ground beside them ({@link GiveToOwner}); only then is the kit piece set. A piece that is already the kit's own
     * kind is moved like any other. If nothing takes a piece, it stays in its slot and that slot gets no kit piece.
     *
     * <p>Order, per slot: the home is found and filled first, then the kit piece is set over the old item. A throw
     * while the pack is being filled is undone from a snapshot, so the item is in its slot only. The one step after
     * the home is the write of the kit piece, a direct write outside {@link ItemMoves}: if the setter throws before it
     * took effect, the old item is in its slot and at its home, doubled rather than lost, which is the side to err on;
     * if it throws after, the kit piece is there and the old item at its home, each in one place. The slots before it
     * are done, those after are untouched, and the throw goes on to the caller. A server's own throw there, or one of
     * {@code remove()} after a refused drop, is not guarded. A write that throws and whose undo throws too leaves items
     * in doubt ({@link ItemMoves}): the command stops at that slot, gives the piece nowhere else, and logs what it had
     * moved. The slot keeps what the pack did not take (all of it, with a full pack; see {@link #findHome}); the
     * slots after it are untouched, and the caller asks {@link ItemMoves#inDoubt}.
     *
     * @return what was moved, for the caller to tell the owner; empty if the slots held nothing
     */
    public List<Moved> giveIronKit(Owner owner, Consumer<String> say) {
        List<Moved> moved = new ArrayList<>();
        try {
            for (Worn worn : Worn.values()) {
                ItemStack old = inventory.getItem(worn.index);
                if (!Items.isNothing(old) && !isMarker(old)) {
                    List<Moved> homes = findHome(worn, old.clone(), owner, say);
                    moved.addAll(homes);
                    if (moves.inDoubt()) {
                        new TickParts().run(() -> say.accept("the kit stopped at " + worn.label
                                + "; moved before that: " + moved));
                        break;
                    }
                    if (homes.stream().anyMatch(each -> each.where() == Where.KEPT)) {
                        continue;
                    }
                }
                inventory.setItem(worn.index, kitPiece(worn));
            }
        } finally {
            markEmptySlots();
        }
        return moved;
    }

    private static ItemStack kitPiece(Worn worn) {
        return new ItemStack(switch (worn) {
            case HELMET -> Material.IRON_HELMET;
            case CHESTPLATE -> Material.IRON_CHESTPLATE;
            case LEGGINGS -> Material.IRON_LEGGINGS;
            case BOOTS -> Material.IRON_BOOTS;
            case MAIN_HAND -> Material.IRON_SWORD;
            case OFF_HAND -> Material.SHIELD;
        });
    }

    /**
     * Gives the item a home outside the six slots and says where each part of it is: what the pack took, what the owner
     * or the ground took, and what nobody took. What nobody took is put back in the slot, exactly that amount, so that
     * what was moved is not also in the slot; the answer then has a KEPT part, and the caller sets no kit piece there.
     * The item stays in its slot as well, until the caller overwrites it, when nobody refused any of it.
     */
    private List<Moved> findHome(Worn worn, ItemStack old, Owner owner, Consumer<String> say) {
        PackStore store = PackStore.of(this);
        int[] noRoom = {old.getAmount()};
        try {
            moves.run(old + " into the pack for the kit", () -> noRoom[0] = store.add(old.clone()), store.snapshot());
        } catch (GiveBack.UndoFailed inDoubt) {
            return List.of();
        } catch (RuntimeException packThrew) {
            noRoom[0] = old.getAmount();
        }
        List<Moved> moved = new ArrayList<>();
        int inPack = old.getAmount() - noRoom[0];
        if (inPack > 0) {
            moved.add(new Moved(old.asQuantity(inPack), Where.PACK, worn.label));
        }
        if (noRoom[0] == 0) {
            return moved;
        }
        ItemStack left = old.asQuantity(noRoom[0]);
        GiveToOwner.Given given;
        try {
            given = giveToOwner(owner, left, say);
        } catch (GiveBack.UndoFailed inDoubt) {
            // A direct write outside ItemMoves, made when items are already in doubt, to finish this slot: the pack
            // took part of the item (8 less 3 stored leaves 5), so the slot gets what the pack did not take, and the
            // 3 are not in both places. What the owner's side did with the 5 is unknown: that doubt is what the line
            // to the owner is about. If this setter throws before it took effect, the slot still holds all 8 and the
            // 3 stored are in both places; after, nothing more is doubled. Either way the throw leaves findHome, and
            // the moved list, the 3 among it, is lost to the log.
            inventory.setItem(worn.index, left);
            return moved;
        }
        int refused = given.refused().stream().mapToInt(ItemStack::getAmount).sum();
        int inInventory = given.inInventory();
        int onGround = left.getAmount() - refused - inInventory;
        if (inInventory > 0) {
            moved.add(new Moved(left.asQuantity(inInventory), Where.INVENTORY, worn.label));
        }
        if (onGround > 0) {
            moved.add(new Moved(left.asQuantity(onGround), Where.GROUND, worn.label));
        }
        if (refused > 0) {
            ItemStack stays = left.asQuantity(refused);
            // A direct write outside ItemMoves: the slot gets what nobody took. If the setter throws before it took
            // effect, the slot holds all of the item and what the pack, the owner or the ground took is doubled.
            inventory.setItem(worn.index, stays);
            moved.add(new Moved(stays, Where.KEPT, worn.label));
        }
        return moved;
    }

    /** Bread to eat when hurt, unless the pack already has some. */
    public void giveRations() {
        if (!inventory.contains(Material.BREAD)) {
            takeIn(new ItemStack(Material.BREAD, PackRules.RATION_PIECES));
        }
    }

    /**
     * One piece of the first food in the pack that the companion wants now, or null if there is none.
     * The piece stays in the pack until it has been eaten.
     *
     * @platform.paper food-values: item.getData(DataComponentTypes.FOOD) gives the item's own nutrition,
     *     saturation and "can always eat". Tested.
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
    public void showHunger(int foodLevel, float saturation, boolean hungerEffect) {
        GaugeReading reading = new GaugeReading(foodLevel, Math.round(saturation * 10.0F), hungerEffect);
        if (reading.equals(gaugeShown)) {
            return;
        }
        gaugeShown = reading;
        String detail = HungerGauge.detail(foodLevel, saturation, hungerEffect);
        ItemStack gauge = marker(hungerEffect ? Material.ROTTEN_FLESH : Material.COOKED_CHICKEN,
                HungerGauge.name(foodLevel));
        gauge.editMeta(meta -> meta.lore(List.of(Component.text(detail))));
        gauge.setAmount(HungerGauge.pieces(foodLevel));
        inventory.setItem(HUNGER_GAUGE_SLOT, gauge);
    }

    /** Puts the worn and held items on the body. */
    public void dress(Mannequin body) {
        EntityEquipment equipment = body.getEquipment();
        for (Worn worn : Worn.values()) {
            ItemStack item = inventory.getItem(worn.index);
            equipment.setItem(worn.slot, isMarker(item) ? null : item);
        }
    }

    /**
     * The game used up one of what the body held in this hand, a totem that saved it (HAL-DEF-41): the body holds
     * copies of the pack's items ({@link #dress}), so the pack must be told. One of that kind goes from the slot of
     * that hand; if that slot no longer holds it (the pack was changed and the body not yet dressed again), from the
     * first stack of that kind in the carried rows, not the worn row: the other hand's copy is still on the body. It
     * does not go through {@link #moves()}: the game has done it already, so it cannot be refused or left undone.
     *
     * @return false if the pack held none to take
     */
    public boolean usedUpOne(EquipmentSlot hand, Material kind) {
        int slot = slotOfUsed(hand == EquipmentSlot.OFF_HAND ? Worn.OFF_HAND : Worn.MAIN_HAND, kind);
        if (slot < 0) {
            return false;
        }
        ItemStack item = inventory.getItem(slot);
        if (item.getAmount() > 1) {
            ItemStack fewer = item.clone();
            fewer.setAmount(item.getAmount() - 1);
            inventory.setItem(slot, fewer);
        } else {
            inventory.setItem(slot, null);
            markEmptySlots();
        }
        return true;
    }

    private int slotOfUsed(Worn inHand, Material kind) {
        if (isUsable(inventory.getItem(inHand.index), kind)) {
            return inHand.index;
        }
        for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
            if (isUsable(inventory.getItem(slot), kind)) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean isUsable(ItemStack item, Material kind) {
        return !Items.isNothing(item) && !isMarker(item) && item.getType() == kind;
    }

    private Worn freeArmourSlotFor(ItemStack item) {
        return PackRules.wornByAShiftClick(rule -> Worn.of(rule).isMadeFor(item), rule -> isFree(Worn.of(rule)))
                .map(Worn::of).orElse(null);
    }

    private boolean isFree(Worn worn) {
        ItemStack item = inventory.getItem(worn.index);
        return item == null || isMarker(item);
    }

    /** Gives every empty worn slot its marker, as when the tool in the hand broke. Moves nothing. */
    public void markEmptySlots() {
        for (Worn worn : Worn.values()) {
            if (inventory.getItem(worn.index) == null) {
                inventory.setItem(worn.index, emptyMarker(worn));
            }
        }
    }

    private static ItemStack emptyMarker(Worn worn) {
        return marker(Material.LIGHT_GRAY_STAINED_GLASS_PANE, worn.rule.emptyLabel());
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
