package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * The hand-over of a pack, slot by slot, over strings for items. Expected values are the rules: each slot ends in the
 * same slot of the new pack, on the ground beside the owner, on the ground where the companion stands, or lost; the old
 * slot is cleared once the item is safe; one slot's throw never stops the next; nothing is in two places.
 */
class SlotHandOverTest {
    private static final List<Integer> SLOTS = List.of(0, 1, 2, 3);

    private final Map<Integer, String> oldPack = new TreeMap<>();
    private final Map<Integer, String> newPack = new TreeMap<>();
    private final List<String> besideOwner = new ArrayList<>();
    private final List<String> whereItStands = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private final List<Integer> cleared = new ArrayList<>();
    private Consumer<Integer> onRead = slot -> {
    };
    private Consumer<Integer> onPut = slot -> {
    };
    private Consumer<Integer> onLook = slot -> {
    };
    private Consumer<Integer> onClear = slot -> {
    };
    private boolean dropBesideThrows;
    private boolean dropWhereThrows;
    /** A put that throws after the item landed, as a write that did its work and then failed. */
    private boolean putLandsThenThrows;

    private SlotHandOver.Result carry() {
        return carry(SLOTS);
    }

    private SlotHandOver.Result carry(List<Integer> slots) {
        return SlotHandOver.carry(slots, new SlotHandOver.Ports<>(
                slot -> {
                    onRead.accept(slot);
                    return oldPack.get(slot);
                },
                String::isEmpty,
                item -> item.startsWith("marker"),
                item -> "copy of " + item,
                (item, slot) -> {
                    if (putLandsThenThrows) {
                        newPack.put(slot, item);
                    }
                    onPut.accept(slot);
                    newPack.put(slot, item);
                },
                (slot, item) -> {
                    onLook.accept(slot);
                    return ("copy of " + item).equals(newPack.get(slot));
                },
                item -> {
                    if (dropBesideThrows) {
                        throw new IllegalStateException("beside");
                    }
                    besideOwner.add(item);
                },
                item -> {
                    if (dropWhereThrows) {
                        throw new IllegalStateException("where");
                    }
                    whereItStands.add(item);
                },
                slot -> {
                    onClear.accept(slot);
                    cleared.add(slot);
                    oldPack.remove(slot);
                },
                item -> "item " + item,
                log::add));
    }

    private static Consumer<Integer> throwsAt(int bad) {
        return slot -> {
            if (slot == bad) {
                throw new IllegalStateException("slot " + bad + " throws");
            }
        };
    }

    @Test
    void everyItemGoesToTheSameSlotOfTheNewPackAsACopyAndLeavesTheOldSlot() {
        oldPack.put(0, "sword");
        oldPack.put(2, "bread");
        oldPack.put(3, "helmet");
        SlotHandOver.Result result = carry();
        assertEquals(Map.of(0, "copy of sword", 2, "copy of bread", 3, "copy of helmet"), newPack, "the new pack");
        assertEquals(Map.of(), oldPack, "the old pack");
        assertEquals(new SlotHandOver.Result(0, 0), result, "the answer");
        assertEquals(List.of(), besideOwner, "dropped beside the owner");
        assertEquals(List.of(), whereItStands, "dropped where it stands");
        assertEquals(List.of(), log, "the log");
    }

    /** "For each slot, in the order given": the order is the caller's list, not the slots' numbers. */
    @Test
    void theSlotsAreHandedOverInTheOrderGiven() {
        oldPack.put(0, "sword");
        oldPack.put(1, "bread");
        oldPack.put(2, "helmet");
        SlotHandOver.Result result = carry(List.of(2, 0, 1));
        assertEquals(List.of(2, 0, 1), cleared, "the slots cleared, in the order they were handed over");
        assertEquals(Map.of(0, "copy of sword", 1, "copy of bread", 2, "copy of helmet"), newPack, "the new pack");
        assertEquals(new SlotHandOver.Result(0, 0), result, "the answer");
    }

    @Test
    void nothingAndMarkersAreNotHandedOverAndTheirSlotsAreNotTouched() {
        oldPack.put(0, "");
        oldPack.put(1, "marker: helmet (empty)");
        oldPack.put(3, "bread");
        SlotHandOver.Result result = carry();
        assertEquals(Map.of(3, "copy of bread"), newPack, "the new pack");
        assertEquals(List.of(3), cleared, "the slots cleared");
        assertEquals(new SlotHandOver.Result(0, 0), result, "the answer");
    }

    @Test
    void aSlotThatRefusesTheItemDropsItBesideTheOwnerOnceAndTheNextSlotIsStillHandedOver() {
        oldPack.put(1, "sword");
        oldPack.put(2, "bread");
        onPut = throwsAt(1);
        SlotHandOver.Result result = carry();
        assertEquals(List.of("sword"), besideOwner, "dropped beside the owner");
        assertEquals(List.of(), whereItStands, "dropped where it stands");
        assertEquals(Map.of(2, "copy of bread"), newPack, "the new pack");
        assertEquals(Map.of(), oldPack, "the old pack: the dropped item left its slot too");
        assertEquals(new SlotHandOver.Result(1, 0), result, "the answer");
        assertEquals(1, log.stream().filter(line -> line.startsWith("slot 1 could not be put")).count(), "the log");
    }

    @Test
    void aPutThatThrowsAfterTheItemLandedIsNotDroppedAsWell() {
        oldPack.put(1, "sword");
        putLandsThenThrows = true;
        onPut = throwsAt(1);
        SlotHandOver.Result result = carry();
        assertEquals(Map.of(1, "copy of sword"), newPack, "the new pack");
        assertEquals(List.of(), besideOwner, "dropped beside the owner");
        assertEquals(Map.of(), oldPack, "the old pack");
        assertEquals(new SlotHandOver.Result(0, 0), result, "the answer");
    }

    @Test
    void ifLookingAtTheNewSlotThrowsTheItemIsDroppedBesideTheOwner() {
        oldPack.put(1, "sword");
        onPut = throwsAt(1);
        onLook = throwsAt(1);
        SlotHandOver.Result result = carry();
        assertEquals(List.of("sword"), besideOwner, "dropped beside the owner");
        assertEquals(new SlotHandOver.Result(1, 0), result, "the answer");
        assertTrue(log.stream().anyMatch(line -> line.startsWith("slot 1 of the new pack could not be looked at")),
                "the log " + log);
    }

    @Test
    void ifTheDropBesideTheOwnerThrowsItIsDroppedWhereTheCompanionStands() {
        oldPack.put(1, "sword");
        onPut = throwsAt(1);
        dropBesideThrows = true;
        SlotHandOver.Result result = carry();
        assertEquals(List.of(), besideOwner, "dropped beside the owner");
        assertEquals(List.of("sword"), whereItStands, "dropped where it stands");
        assertEquals(Map.of(), oldPack, "the old pack");
        assertEquals(new SlotHandOver.Result(1, 0), result, "the answer");
    }

    @Test
    void ifBothDropsThrowTheItemIsLostTheLogNamesTheSlotAndTheItemAndTheOldSlotKeepsIt() {
        oldPack.put(1, "sword");
        oldPack.put(2, "bread");
        onPut = throwsAt(1);
        dropBesideThrows = true;
        dropWhereThrows = true;
        SlotHandOver.Result result = carry();
        assertEquals(new SlotHandOver.Result(0, 1), result, "the answer");
        assertTrue(log.contains("slot 1 is lost: item sword"), "the log " + log);
        assertEquals(Map.of(1, "sword"), oldPack, "the old pack keeps what is nowhere else");
        assertEquals(Map.of(2, "copy of bread"), newPack, "the next slot was still handed over");
        assertEquals(List.of(), besideOwner, "dropped beside the owner");
        assertEquals(List.of(), whereItStands, "dropped where it stands");
    }

    @Test
    void aSlotThatCannotBeReadIsLoggedWithItsNumberCountedAsLostAndTheNextSlotIsHandedOver() {
        oldPack.put(0, "sword");
        oldPack.put(1, "bread");
        onRead = throwsAt(0);
        SlotHandOver.Result result = carry();
        assertTrue(log.stream().anyMatch(line -> line.startsWith("slot 0 could not be read")), "the log " + log);
        assertEquals(new SlotHandOver.Result(0, 1), result, "the answer");
        assertEquals(Map.of(1, "copy of bread"), newPack, "the new pack");
        assertEquals(List.of(1), cleared, "the slots cleared");
    }

    @Test
    void aClearThatThrowsIsLoggedAndTheItemIsNotDroppedAndTheNextSlotIsHandedOver() {
        oldPack.put(0, "sword");
        oldPack.put(1, "bread");
        onClear = throwsAt(0);
        SlotHandOver.Result result = carry();
        assertTrue(log.stream().anyMatch(line -> line.startsWith("slot 0 of the old pack could not be cleared")),
                "the log " + log);
        assertEquals(Map.of(0, "copy of sword", 1, "copy of bread"), newPack, "the new pack");
        assertEquals(List.of(), besideOwner, "dropped beside the owner");
        assertEquals(new SlotHandOver.Result(0, 0), result, "the answer");
        assertTrue(cleared.contains(1), "the next slot was cleared");
    }

    @Test
    void theNewPackHoldsACopyAndNotTheOldItem() {
        oldPack.put(0, "sword");
        carry();
        assertFalse(newPack.containsValue("sword"), "the new pack holds the old item itself");
    }

    @Test
    void aLogThatThrowsStopsNothing() {
        oldPack.put(0, "sword");
        oldPack.put(1, "bread");
        onPut = throwsAt(0);
        SlotHandOver.Result result = SlotHandOver.carry(SLOTS, new SlotHandOver.Ports<>(oldPack::get, String::isEmpty,
                item -> false, item -> "copy of " + item, (item, slot) -> {
                    onPut.accept(slot);
                    newPack.put(slot, item);
                }, (slot, item) -> false, besideOwner::add, whereItStands::add, oldPack::remove, item -> item,
                line -> {
                    throw new IllegalStateException("log");
                }));
        assertEquals(List.of("sword"), besideOwner, "dropped beside the owner");
        assertEquals(Map.of(1, "copy of bread"), newPack, "the new pack");
        assertEquals(new SlotHandOver.Result(1, 0), result, "the answer");
    }
}
