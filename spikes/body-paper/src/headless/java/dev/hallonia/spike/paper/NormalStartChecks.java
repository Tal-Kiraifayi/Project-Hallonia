package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.paper.items.Items;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Owner decision of 2026-12-29 (relayed): in a normal start a new companion has empty hands and an empty pack, with no
 * iron kit, no bread, and no refill of bread later; what a companion already holds is never taken. The set-up is the
 * plugin's own: the starting items are the ones the normal start's mode names ({@link StartingItems#of}), the
 * companion is made as a join makes one, and the items that are put in afterwards are put in by the check.
 */
final class NormalStartChecks {
    private static final int LOOKS_AT = 150;
    private static final int PUT_IN_AT = 40;
    private static final int DIRT = 3;

    private NormalStartChecks() {
    }

    static List<Check> all() {
        return List.of(new NewCompanionHasNothing());
    }

    private static final class NewCompanionHasNothing extends ScriptedCompanionCheck {
        private String atFirst = "";
        private boolean putIn;

        @Override
        public String id() {
            return "normal_start_new_companion_has_empty_hands_and_pack";
        }

        @Override
        public String claim() {
            return "A new companion of a normal start has nothing in its hands, on its body or in its pack, still has"
                    + " nothing after 150 ticks (no bread comes later), and a second login with no record leaves 3 dirt"
                    + " that it was given exactly where it is";
        }

        @Override
        public int timeoutTicks() {
            return LOOKS_AT + 20;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X), StartingItems.of(StartMode.NORMAL));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick >= PUT_IN_AT && !putIn && body() != null) {
                putIn = true;
                atFirst = whatIsHeld();
                companion.pack().getInventory().setItem(0, new ItemStack(Material.DIRT, DIRT));
                companion.startsAnew(PackHandOver.PLAIN, PackHandOver.PLAIN_LOOK,
                        StartingItems.of(StartMode.NORMAL));
            }
            if (tick < LOOKS_AT) {
                return null;
            }
            String later = whatIsHeld();
            boolean pass = atFirst.isEmpty() && later.equals(DIRT + " DIRT");
            return pass ? Outcome.pass("at the start: nothing; after the login with no record: " + later)
                    : Outcome.fail("held at the start: [" + atFirst + "]; after the login with no record: [" + later
                            + "]; log: " + log());
        }

        /** Everything on the body and in the pack, by kind and amount, as one line; empty if there is nothing. */
        private String whatIsHeld() {
            List<String> each = new ArrayList<>();
            Inventory pack = companion.pack().getInventory();
            for (int slot : CompanionPack.CARRIED_SLOTS) {
                ItemStack item = pack.getItem(slot);
                if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
                    each.add(item.getAmount() + " " + item.getType());
                }
            }
            EntityEquipment worn = body().getEquipment();
            for (ItemStack item : List.of(worn.getHelmet(), worn.getChestplate(), worn.getLeggings(), worn.getBoots(),
                    worn.getItemInMainHand(), worn.getItemInOffHand())) {
                if (!Items.isNothing(item)) {
                    each.add("on the body: " + item.getAmount() + " " + item.getType());
                }
            }
            return String.join(", ", each);
        }
    }
}
