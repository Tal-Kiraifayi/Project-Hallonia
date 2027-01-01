package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.paper.ShadowRecordChecks.ShadowCheck.Step;
import dev.hallonia.spike.paper.items.Items;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

/**
 * Armour that a dispenser puts on a companion is its pack's (HAL-DEF-42; the owner, 2026-12-31). The dispenser is the
 * game's own block over the companion's head, and it lets go of its one stack by the server's own call for it. Only the
 * redstone before that is not staged. Each piece is another item, so that one that is twice or gone shows. The owner is
 * the game's own player ({@link RealPlayer}), over a demo whose records are live.
 */
final class DispenserChecks {
    private static final int HELMET = JoinChecks.HELMET;
    private static final int CHESTPLATE = 37;
    private static final int LEGGINGS = 38;
    private static final int BOOTS = 39;
    private static final int OFF_HAND = 41;

    private DispenserChecks() {
    }

    /** The floors 172 to 175; no other check has them. */
    static List<Check> all() {
        return List.of(new GoesIntoThePack(), new WithNoFreeSlot(), new OverADeath(), new ThenALeave());
    }

    private static ItemStack one(Material kind) {
        return new ItemStack(kind);
    }

    /** A companion with a dispenser over its head. */
    private abstract static class UnderADispenser extends SecondLoginChecks.SecondLoginCheck {
        private static final Map<Integer, EquipmentSlot> ON_THE_BODY = Map.of(HELMET, EquipmentSlot.HEAD,
                CHESTPLATE, EquipmentSlot.CHEST, LEGGINGS, EquipmentSlot.LEGS, BOOTS, EquipmentSlot.FEET,
                OFF_HAND, EquipmentSlot.OFF_HAND);

        UnderADispenser(int floor) {
            super(floor);
        }

        /** Nothing in the pack, on the body, with the owner or on the ground. */
        final void isBare() {
            self().getInventory().clear();
            packIs(Map.of());
            companion.dress();
            floor.itemsLying().forEach(Item::remove);
            expectOnTheBody("before", Map.of());
        }

        final void dispenses(ItemStack piece) {
            dispenses(piece, companion.body());
        }

        /** A dispenser over this body, pointing down, lets go of this one piece: none is left in it. */
        final void dispenses(ItemStack piece, Mannequin body) {
            Block overIt = body.getLocation().getBlock().getRelative(0, 2, 0);
            Directional down = (Directional) Material.DISPENSER.createBlockData();
            down.setFacing(BlockFace.DOWN);
            overIt.setBlockData(down);
            try {
                Dispenser dispenser = (Dispenser) overIt.getState();
                Inventory inside = dispenser.getInventory();
                inside.setItem(0, piece);
                expect(dispenser.dispense(), "not staged: the dispenser did nothing with " + piece);
                expect(inside.isEmpty(), "left in the dispenser: " + inside.getItem(0));
                inside.clear();
            } finally {
                overIt.setType(Material.AIR);
            }
        }

        /** What lies there, which is then taken up, before anyone can pick it up. */
        final void expectLying(String when, Map<Material, Integer> items) {
            expect(items.equals(onTheGround()), when + ": on the ground is " + onTheGround() + ", and should be "
                    + items);
            floor.itemsLying().forEach(Item::remove);
        }

        /** In the slots of armour and the off hand. */
        final void expectOnTheBody(String when, Map<Integer, ItemStack> items) {
            Map<Integer, ItemStack> worn = new TreeMap<>();
            ON_THE_BODY.forEach((slot, where) -> {
                ItemStack there = companion.body().getEquipment().getItem(where);
                if (!Items.isNothing(there)) {
                    worn.put(slot, there);
                }
            });
            expect(items.equals(worn), when + ": the body wears " + worn + ", and should wear " + items);
        }

        final void expectInTheFile(String when, Map<Integer, ItemStack> items) {
            Player file = fromItsFile();
            Reading read = stored.read(file.getPersistentDataContainer());
            Map<Integer, ItemStack> held = read.record() == null ? Map.of()
                    : PlayerRecord.Items.of(read.record()).slots();
            expect(items.equals(held), when + ": the file's pack holds " + held + ", and should hold " + items);
            expect(inInventory(file).isEmpty(), when + ": the owner has " + inInventory(file) + " in the file");
        }
    }

    private static final class GoesIntoThePack extends UnderADispenser {
        private final Map<Integer, ItemStack> pieces = Map.of(HELMET, wornHelmet(),
                CHESTPLATE, one(Material.DIAMOND_CHESTPLATE), LEGGINGS, one(Material.DIAMOND_LEGGINGS),
                BOOTS, one(Material.DIAMOND_BOOTS), OFF_HAND, one(Material.SHIELD));

        GoesIntoThePack() {
            super(172);
        }

        private static ItemStack wornHelmet() {
            ItemStack helmet = one(Material.DIAMOND_HELMET);
            helmet.editMeta(Damageable.class, meta -> meta.setDamage(7));
            return helmet;
        }

        @Override
        public String id() {
            return "dispenser_armour_goes_into_the_pack";
        }

        @Override
        public String claim() {
            return "Each piece of armour and a shield that a dispenser puts on a bare companion is in its own slot of"
                    + " the pack, its record and its owner's file in the same call, once, as worn as it was, and still"
                    + " on the body after the next dressing";
        }

        @Override
        List<Step> script() {
            return List.of(until(this::hasABody), doIt(() -> {
                isBare();
                pieces.values().forEach(piece -> dispenses(piece.clone()));
                isThePacks("in the call of the last");
            }), ticks(5), doIt(() -> {
                companion.dress();
                isThePacks("after the next dressing");
            }), () -> verdict("in the pack " + carried()));
        }

        private void isThePacks(String when) {
            self().saveData();
            expectPack(when, pieces);
            expectOnTheBody(when, pieces);
            expectRecord(when, pieces);
            expectInTheFile(when, pieces);
            expectLying(when, Map.of());
        }
    }

    private static final class WithNoFreeSlot extends UnderADispenser {
        private static final int SMALL_BOUND = 3_000;
        private static final int TOO_LONG = 12_000;

        WithNoFreeSlot() {
            super(173);
        }

        @Override
        public String id() {
            return "dispenser_armour_with_no_free_slot_lies_on_the_ground";
        }

        @Override
        public String claim() {
            return "A helmet dispensed before the body shows the one its owner put in, boots too heavy for the pack,"
                    + " leggings while the companion leaves and a chestplate with items in doubt lie on the ground,"
                    + " once each, as does a helmet dispensed on one that wears one; the pack and the body keep what"
                    + " its owner put there";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> owners = Map.of(HELMET, one(Material.IRON_HELMET));
            return List.of(until(this::hasABody), doIt(() -> {
                isBare();
                setSlot(HELMET, one(Material.IRON_HELMET));
                dispenses(one(Material.DIAMOND_HELMET));
                expectLying("with the slot filled", Map.of(Material.DIAMOND_HELMET, 1));

                demo.recordBoundTo(login.id(), SMALL_BOUND);
                dispenses(heavy(Material.DIAMOND_BOOTS, TOO_LONG, 7));
                demo.recordBoundTo(login.id(), RecordBound.BYTES);
                expectLying("of what is too heavy", Map.of(Material.DIAMOND_BOOTS, 1));

                companion.dress();
                expectOnTheBody("after the dressing", owners);
                dispenses(one(Material.GOLDEN_HELMET));
                expectLying("with a helmet on", Map.of(Material.GOLDEN_HELMET, 1));

                pack().startsToLeave();
                dispenses(one(Material.DIAMOND_LEGGINGS));
                pack().comesBack();
                expectLying("as it leaves", Map.of(Material.DIAMOND_LEGGINGS, 1));

                OneMoveChecks.putInDoubt(pack());
                dispenses(one(Material.DIAMOND_CHESTPLATE));
                expectLying("with items in doubt", Map.of(Material.DIAMOND_CHESTPLATE, 1));
                expectPack("at the end", owners);
                expectOnTheBody("at the end", owners);
            }), () -> verdict("in the pack " + carried()));
        }
    }

    private static final class OverADeath extends UnderADispenser {
        private Mannequin killed;

        OverADeath() {
            super(174);
        }

        @Override
        public String id() {
            return "dispenser_armour_is_kept_over_its_death";
        }

        @Override
        public String claim() {
            return "A companion killed in the call a dispenser put a helmet on it drops nothing and its new body wears"
                    + " it; boots dispensed on the dead body lie on the ground and are not its pack's";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> helmet = Map.of(HELMET, one(Material.DIAMOND_HELMET));
            return List.of(until(this::hasABody), doIt(() -> {
                self().setRespawnLocation(floor.middle(), true);
                isBare();
                dispenses(one(Material.DIAMOND_HELMET));
                killed = companion.body();
                killed.setHealth(0.0);
                dispenses(one(Material.DIAMOND_BOOTS), killed);
                expectLying("by the dead body", Map.of(Material.DIAMOND_BOOTS, 1));
                expectPack("dead", helmet);
            }), until(() -> hasABody() && !companion.body().equals(killed)), doIt(() -> {
                expectPack("back", helmet);
                expectOnTheBody("back", helmet);
                expectRecord("back", helmet);
                expectLying("back", Map.of());
            }), () -> verdict("in the pack " + carried()));
        }
    }

    private static final class ThenALeave extends UnderADispenser {
        ThenALeave() {
            super(175);
        }

        @Override
        public String id() {
            return "dispenser_armour_is_in_the_file_of_a_leave_right_after";
        }

        @Override
        public String claim() {
            return "An owner who leaves in the call a dispenser put a helmet on their companion has it in their file,"
                    + " once, and the next login's companion wears it; boots dispensed while the companion waits for a"
                    + " second login lie on the ground, as that file is written";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> first = Map.of(HELMET, one(Material.DIAMOND_HELMET));
            Map<Integer, ItemStack> both = Map.of(HELMET, one(Material.DIAMOND_HELMET),
                    LEGGINGS, one(Material.DIAMOND_LEGGINGS));
            return oneAfterTheOther(List.of(until(this::hasABody), doIt(() -> {
                isBare();
                dispenses(one(Material.DIAMOND_HELMET));
                beginTheSecondLogin();
            })), theJoinAfterItsBegin(() -> {
                expectInTheFile("after the first leave", first);
                dispenses(one(Material.DIAMOND_BOOTS));
                expectLying("while it waits", Map.of(Material.DIAMOND_BOOTS, 1));
            }, () -> {
                expectTheSameCompanion("the second login");
                expectPack("the second login", first);
            }), List.of(until(this::hasABody), doIt(() -> {
                companion.dress();
                expectOnTheBody("the second login", first);
                dispenses(one(Material.DIAMOND_LEGGINGS));
                logOut();
            }), until(() -> !isOn()), doIt(() -> {
                expectInTheFile("after the second leave", both);
                expectLying("after the second leave", Map.of());
                logIn();
                expectPack("the third login", both);
            }), until(this::hasABody), doIt(() -> expectOnTheBody("the third login", both)),
                    () -> verdict("in the pack " + carried())));
        }
    }
}
