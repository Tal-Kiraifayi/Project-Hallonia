package dev.hallonia.spike.paper;

import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;

/**
 * Issue 115, the part that matters most: a request screen closed by the tick because the companion went out of
 * reach gives back every item in its price slots, once. A real player, a real merchant menu with real items in its own
 * price slots, the companion's body sent 40 blocks away; the tick closes the screen with {@code closeInventory}. Two
 * cases: room in the inventory (all of it is there, none on the ground), and a full inventory (what does not fit lies
 * on the ground, counted once in all). Both also show that the menu's merchant is the very object the screen was
 * opened with, which {@code RequestScreens} compares by identity.
 * Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
 */
final class RequestScreenReachItemsChecks {
    private static final Material PAID = Material.COBBLESTONE;
    private static final Material OTHER = Material.DIRT;
    private static final int IN_THE_SLOT = 5;
    private static final int IN_THE_OTHER_SLOT = 3;
    private static final double FAR = 40.0;

    private RequestScreenReachItemsChecks() {
    }

    /** The floors 169 to 171 (70 to 72 and the live 99); no other check has them. */
    static List<Check> all() {
        return List.of(new WithRoom(), new WithAFullInventory(), new CompanionDies());
    }

    private abstract static class ClosedByTheTick extends ShadowRecordChecks.ShadowCheck {
        private Map<Material, Integer> totalBefore = Map.of();
        private Map<Material, Integer> ownerBefore = Map.of();
        private Map<Integer, ItemStack> packBefore = Map.of();
        private MerchantInventory slots;

        ClosedByTheTick(int number) {
            super(number, RecordUse.LIVE);
        }

        /** The owner's inventory when the screen is opened, before the price slots are filled. */
        abstract void stockTheOwner();

        /** What the ground and the inventory must hold once the screen is closed, by kind. */
        abstract void judgeWhereTheItemsAre(Map<Material, Integer> inTheSlots);

        @Override
        final List<Step> script() {
            return List.of(doIt(this::openTheScreen), until(this::screenIsOpen), doIt(this::fillTheSlotsAndGoFar),
                    until(() -> !screenIsOpen()), doIt(this::look), () -> verdict("the screen closed by the tick; "
                            + "inventory " + inInventory(self()) + ", ground " + onTheGround()));
        }

        private boolean screenIsOpen() {
            return self().getOpenInventory().getTopInventory() instanceof MerchantInventory;
        }

        private Inventory screen() {
            return self().getOpenInventory().getTopInventory();
        }

        private Map<Material, Integer> inTheScreen() {
            return screenIsOpen() ? ShadowRecordChecks.tally(List.of(screen().getItem(0), screen().getItem(1)).stream()
                    .filter(java.util.Objects::nonNull).toList()) : Map.of();
        }

        private Map<Material, Integer> total() {
            return ShadowRecordChecks.plus(everything(), inTheScreen());
        }

        private void openTheScreen() {
            clearScene();
            // The list needs something the owner carries: three cobblestone make the slab.
            self().getInventory().setItem(0, new ItemStack(PAID, IN_THE_SLOT));
            demo.requests().open(self(), companion);
        }

        private void fillTheSlotsAndGoFar() {
            expect(((MerchantInventory) screen()).getMerchant() == demo.requests().merchantOf(self()),
                    "the menu's merchant is not the one the screen was opened with: the tick would never close it");
            slots = (MerchantInventory) screen();
            self().getInventory().clear();
            stockTheOwner();
            screen().setItem(0, new ItemStack(PAID, IN_THE_SLOT));
            screen().setItem(1, new ItemStack(PAID, IN_THE_OTHER_SLOT));
            totalBefore = total();
            ownerBefore = inInventory(self());
            packBefore = new java.util.TreeMap<>(carried());
            putOutOfReach();
        }

        /** What takes the companion out of the screen's keeping: their body sent 40 blocks away. */
        void putOutOfReach() {
            Location far = floor.middle().clone().add(FAR, 0, 0);
            companion.body().teleport(far);
        }

        private void look() {
            Map<Material, Integer> inTheSlots = Map.of(PAID, IN_THE_SLOT + IN_THE_OTHER_SLOT);
            expect(everything().equals(totalBefore), "all that is in play is " + everything() + ", and was "
                    + totalBefore + " with the items in the price slots");
            expect(carried().equals(packBefore), "the pack is " + carried() + ", and was " + packBefore);
            expect(onTheCursor().isEmpty(), "the cursor holds " + onTheCursor());
            for (int slot = 0; slot < 2; slot++) {
                ItemStack left = slots.getItem(slot);
                expect(left == null || left.getType().isAir(), "price slot " + slot + " still holds " + left);
            }
            judgeWhereTheItemsAre(inTheSlots);
        }

        final Map<Material, Integer> ownerBefore() {
            return ownerBefore;
        }
    }

    private static final class WithRoom extends ClosedByTheTick {
        WithRoom() {
            super(70);
        }

        @Override
        public String id() {
            return "request_screen_closed_by_the_tick_gives_every_item_back_once_with_room";
        }

        @Override
        public String claim() {
            return "A request screen with 5 and 3 cobblestone in its price slots, the companion's body sent 40 blocks"
                    + " away: the tick closes it, all 8 are in the owner's inventory once, none on the ground, none"
                    + " left in the menu, the pack unchanged; and the menu's merchant is the one it was opened with";
        }

        @Override
        void stockTheOwner() {
            self().getInventory().setItem(20, new ItemStack(Material.APPLE, 4));
        }

        @Override
        void judgeWhereTheItemsAre(Map<Material, Integer> inTheSlots) {
            expect(inInventory(self()).equals(ShadowRecordChecks.plus(ownerBefore(), inTheSlots)),
                    "the owner holds " + inInventory(self()) + ", not what they held and the slots' items");
            expect(onTheGround().isEmpty(), "on the ground lies " + onTheGround());
        }
    }

    private static final class WithAFullInventory extends ClosedByTheTick {
        WithAFullInventory() {
            super(71);
        }

        @Override
        public String id() {
            return "request_screen_closed_by_the_tick_with_a_full_inventory_puts_the_rest_on_the_ground_once";
        }

        @Override
        public String claim() {
            return "The same with every slot of the owner's inventory full of another kind: nothing fits, the 8"
                    + " cobblestone of the price slots lie on the ground beside the owner, counted once in all, the"
                    + " inventory as it was, none left in the menu, the pack unchanged";
        }

        @Override
        void stockTheOwner() {
            fillInventoryWith(OTHER);
        }

        @Override
        void judgeWhereTheItemsAre(Map<Material, Integer> inTheSlots) {
            expect(inInventory(self()).equals(ownerBefore()), "the owner holds " + inInventory(self())
                    + ", and held " + ownerBefore());
            expect(onTheGround().equals(inTheSlots), "on the ground lies " + onTheGround() + ", not " + inTheSlots);
        }
    }

    /** The companion dies with the screen open and their corpse in reach: the tick closes it all the same. */
    private static final class CompanionDies extends ClosedByTheTick {
        CompanionDies() {
            super(72);
        }

        @Override
        public String id() {
            return "request_screen_closed_by_the_tick_when_the_companion_dies_gives_every_item_back_once";
        }

        @Override
        public String claim() {
            return "A request screen with 5 and 3 cobblestone in its price slots, the companion killed beside the"
                    + " owner: the tick closes it, all 8 are in the owner's inventory once, none on the ground, none"
                    + " left in the menu, the pack unchanged";
        }

        @Override
        void putOutOfReach() {
            companion.body().setHealth(0.0);
        }

        @Override
        void stockTheOwner() {
            self().getInventory().setItem(20, new ItemStack(Material.APPLE, 4));
        }

        @Override
        void judgeWhereTheItemsAre(Map<Material, Integer> inTheSlots) {
            expect(inInventory(self()).equals(ShadowRecordChecks.plus(ownerBefore(), inTheSlots)),
                    "the owner holds " + inInventory(self()) + ", not what they held and the slots' items");
            expect(onTheGround().isEmpty(), "on the ground lies " + onTheGround());
        }
    }
}
