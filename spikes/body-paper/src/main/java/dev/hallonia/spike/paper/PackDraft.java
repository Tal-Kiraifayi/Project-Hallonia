package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.ChangedSlots;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.RecordKeeper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.function.Function;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * A companion's pack as a record would hold it, for whichever record is written from it. It keeps what a login has
 * under way in the pack (section 10.4 of the stored-record page), and the bytes of what has not changed since the last
 * draft, so that they are not made again.
 */
final class PackDraft {
    /**
     * The pack as a record would hold it.
     *
     * @param withoutBytes the places of the pieces whose bytes cannot be made, in words
     * @param piecesWithoutBytes copies of those pieces
     * @param pieceAt a copy of the piece at a place of the record
     */
    record Draft(CompanionRecord record, List<String> withoutBytes, List<ItemStack> piecesWithoutBytes,
                 Function<CompanionRecord.LeftOut, ItemStack> pieceAt) {
        /** @param settled as {@link RecordKeeper.Pack} has it: no click, drag or other move is under way */
        RecordKeeper.Pack<ItemStack> asPack(boolean settled) {
            return new RecordKeeper.Pack<>(record, piecesWithoutBytes, pieceAt, settled);
        }
    }

    private ChangedSlots<ItemStack> changes = ItemBytes.changes();
    private ChangedSlots<ItemStack> besideChanges = ItemBytes.changes();
    /** Section 10.4: a click that can put the cursor into the pack is under way until its end; a drag has its image. */
    private boolean clickUnderWay;
    private DragImage<ItemStack> drag;
    /**
     * What the last record was made from (issue 478): while nothing differs, the same record is handed on, so that an
     * idle look copies no bytes. The sign of a change is the one that is already made at every look: each filled slot
     * is compared with the copy kept of the item as it was encoded ({@code ItemStack#equals}, all its data), so a stack
     * altered in place, by a wear or by another plugin's component, is not equal to its copy at the next look. Nothing
     * is encoded for that, and no interval is needed as a net.
     */
    private Built lastBuilt;

    /** The record made last, and what it was made from. */
    private record Built(CompanionRecord record, List<Integer> failedSlots, List<Integer> failedBeside, int food,
                          double saturation, OptionalDouble health) {
    }

    /** See {@link OwnerRecord#beginClick}. */
    void beginClick() {
        clickUnderWay = true;
        drag = null;
    }

    /** See {@link OwnerRecord#beginDrag}. */
    void beginDrag(DragImage<ItemStack> image) {
        clickUnderWay = false;
        drag = image;
    }

    /** See {@link OwnerRecord#endClick}. */
    boolean endClick() {
        boolean was = clickUnderWay;
        clickUnderWay = false;
        return was;
    }

    /** See {@link OwnerRecord#endMove}. */
    boolean endMove() {
        boolean was = clickUnderWay || drag != null;
        clickUnderWay = false;
        drag = null;
        return was;
    }

    /** Every piece is made into bytes again at the next draft, as for a new login. */
    void forgetTheBytes() {
        changes = ItemBytes.changes();
        besideChanges = ItemBytes.changes();
        lastBuilt = null;
    }

    /** The pack as it is now, for a door's measure: nothing under way is in it. */
    Draft asItIs(DemoCompanion companion) {
        return drawn(companion, carriedBy(companion), besideThePackOf(companion));
    }

    /** The pack for a write: what is under way is in it, the cursor of this login or the end state of a drag. */
    Draft forAWrite(DemoCompanion companion, Player login) {
        Map<Integer, ItemStack> beside = besideThePackOf(companion);
        if (clickUnderWay && !Items.isNothing(login.getItemOnCursor())) {
            beside.put(beside.size(), login.getItemOnCursor().clone());
        }
        return drawn(companion, asTheDragLeavesIt(carriedBy(companion)), beside);
    }

    private static Map<Integer, ItemStack> carriedBy(DemoCompanion companion) {
        Inventory inventory = companion.pack().getInventory();
        Map<Integer, ItemStack> carried = new TreeMap<>();
        for (int slot : CompanionPack.CARRIED_SLOTS) {
            ItemStack item = inventory.getItem(slot);
            if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
                carried.put(slot, item);
            }
        }
        return carried;
    }

    /** What the companion has in no slot, by its place in the list: what is kept for the pack, and a meal in hand. */
    private static Map<Integer, ItemStack> besideThePackOf(DemoCompanion companion) {
        Map<Integer, ItemStack> beside = new TreeMap<>();
        for (ItemStack kept : companion.keptForThePack()) {
            beside.put(beside.size(), kept);
        }
        ItemStack inHand = companion.mealInHand();
        if (inHand != null) {
            beside.put(beside.size(), inHand);
        }
        return beside;
    }

    /** A drag that has filled one of its slots is over for good, and the pack is taken as it is. */
    private Map<Integer, ItemStack> asTheDragLeavesIt(Map<Integer, ItemStack> carried) {
        if (drag == null) {
            return carried;
        }
        Optional<Map<Integer, ItemStack>> end = drag.endState(carried);
        if (end.isEmpty()) {
            drag = null;
        }
        return end.orElse(carried);
    }

    /** The pieces beside the pack are compared first, as the slots are: only a changed one is made into bytes again. */
    private Draft drawn(DemoCompanion companion, Map<Integer, ItemStack> carried, Map<Integer, ItemStack> besideNow) {
        ChangedSlots.Result slots = changes.update(carried);
        ChangedSlots.Result beside = besideChanges.update(besideNow);
        List<String> without = new ArrayList<>();
        List<ItemStack> pieces = new ArrayList<>();
        slots.failed().forEach(slot -> {
            without.add("slot " + slot);
            pieces.add(carried.get(slot).clone());
        });
        beside.failed().forEach(index -> {
            without.add("beside " + index);
            pieces.add(besideNow.get(index).clone());
        });
        // The record's own list beside the pack leaves out those without bytes, so its places are counted anew.
        List<ItemStack> besideInTheRecord = beside.slots().keySet().stream().map(besideNow::get).toList();
        boolean dead = companion.presence() == Presence.DEAD;
        int food = dead ? HungerRules.MAX_FOOD : companion.hunger().foodLevel();
        double saturation = dead ? HungerRules.START_SATURATION : companion.hunger().saturation();
        OptionalDouble health = dead ? OptionalDouble.empty() : companion.healthToStore();
        boolean nothingDiffers = lastBuilt != null && !slots.changed() && !beside.changed()
                && slots.failed().equals(lastBuilt.failedSlots()) && beside.failed().equals(lastBuilt.failedBeside())
                && food == lastBuilt.food() && saturation == lastBuilt.saturation()
                && health.equals(lastBuilt.health());
        if (!nothingDiffers) {
            CompanionRecord made = new CompanionRecord(slots.slots(), new ArrayList<>(beside.slots().values()),
                    List.of(), food, saturation, health);
            lastBuilt = new Built(made, List.copyOf(slots.failed()), List.copyOf(beside.failed()), food, saturation,
                    health);
        }
        return new Draft(lastBuilt.record(), without, pieces, place -> (place.besideIndex() < 0
                ? carried.get(place.slot()) : besideInTheRecord.get(place.besideIndex())).clone());
    }
}
