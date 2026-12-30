package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/**
 * A companion picks items up only where its owner may (issue 511, the design of 2026-12-29, check P1): the owner is
 * asked with an {@code EntityPickupItemEvent}, once for each item entity in a job, and what is asked is looked at again
 * after the listeners ran. The scene is a field with one ripe wheat plant, whose drop is the item asked about. Written
 * to fail on the code before the change, which raises no such event: Hypothesis until run.
 */
final class PickupAskChecks {
    private PickupAskChecks() {
    }

    static List<Check> all() {
        return List.of(new RefusedPickupLeavesTheItem(), new PickupGoesOnWhereOnlyItsBodyIsRefused(),
                new ItemRemovedDuringTheAsk(), new ItemChangedDuringTheAsk());
    }

    /** One ripe plant, an owner whose pickups a stand-in plugin judges. */
    private abstract static class PickupCheck extends ProtectedBlockChecks.JudgedField {
        JudgesOwnersPickups pickups;

        @Override
        int wanted() {
            return 1;
        }

        @Override
        void scene(Arena arena) {
            field(arena, 7);
            pickups = new JudgesOwnersPickups(player.id());
            script();
            pickups.listen();
        }

        abstract void script();

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            pickups.stop();
        }

        /** The one wheat entity asked about, or null. */
        final JudgesOwnersPickups.Asked wheatAsked() {
            return pickups.asked().stream().filter(asked -> asked.kind() == Material.WHEAT).findFirst().orElse(null);
        }

        final int wheatAskedAbout() {
            return (int) pickups.asked().stream().filter(asked -> asked.kind() == Material.WHEAT).count();
        }

        /** The item entity is still there, valid, with the amount it had when it was asked about. */
        final boolean stillLyingAsAsked(JudgesOwnersPickups.Asked asked) {
            Entity entity = Bukkit.getEntity(asked.item());
            return entity instanceof Item lying && lying.isValid() && lying.getItemStack().getAmount() == asked.amount();
        }

        final Outcome picked(Arena arena, boolean asExpected) {
            return judged(asExpected && pickups.askedOncePerItem() && pickups.strays().isEmpty(),
                    fieldNow(arena) + "; asked of the owner: " + pickups.asked() + "; wrong questions: "
                            + pickups.strays());
        }
    }

    private static final class RefusedPickupLeavesTheItem extends PickupCheck {
        @Override
        public String id() {
            return "refused_pickup_leaves_the_item_and_asks_once_per_item";
        }

        @Override
        public String claim() {
            return "Where a plugin cancels the owner's pickup, the wheat that dropped lies where it fell with the same"
                    + " count, is not in the pack, is asked about exactly once, and the job still ends with its count";
        }

        @Override
        void script() {
            pickups.refusesOwner(item -> true);
        }

        @Override
        Outcome judge(Arena arena) {
            JudgesOwnersPickups.Asked wheat = wheatAsked();
            return picked(arena, wheat != null && wheatAskedAbout() == 1 && stillLyingAsAsked(wheat)
                    && inPack(Material.WHEAT) == 0 && lyingInArena(arena, Material.WHEAT) == wheat.amount()
                    && lastTold().endsWith("They harvested 1 plant."));
        }
    }

    private static final class PickupGoesOnWhereOnlyItsBodyIsRefused extends PickupCheck {
        @Override
        public String id() {
            return "pickup_goes_on_where_a_plugin_refuses_only_the_companions_body";
        }

        @Override
        public String claim() {
            return "Where a plugin cancels each pickup in the companion's own name but lets its owner pick up, the wheat"
                    + " is picked up, and no question names the companion";
        }

        @Override
        void script() {
            pickups.refusesBody();
        }

        @Override
        Outcome judge(Arena arena) {
            return picked(arena, wheatAskedAbout() == 1 && inPack(Material.WHEAT) == 1
                    && lyingInArena(arena, Material.WHEAT) == 0);
        }
    }

    private static final class ItemRemovedDuringTheAsk extends PickupCheck {
        @Override
        public String id() {
            return "pickup_item_a_listener_removes_during_the_ask_is_not_doubled";
        }

        @Override
        public String claim() {
            return "Where a listener removes the wheat inside the question and allows the pickup: none of it is in the"
                    + " pack, none lies there, and it is asked about once";
        }

        @Override
        void script() {
            pickups.duringTheFirstQuestionAbout(Material.WHEAT, Item::remove);
        }

        @Override
        Outcome judge(Arena arena) {
            return picked(arena, wheatAskedAbout() == 1 && inPack(Material.WHEAT) == 0
                    && lyingInArena(arena, Material.WHEAT) == 0);
        }
    }

    private static final class ItemChangedDuringTheAsk extends PickupCheck {
        private static final int MADE = 3;

        @Override
        public String id() {
            return "pickup_item_a_listener_changes_during_the_ask_is_taken_once_as_it_is";
        }

        @Override
        public String claim() {
            return "Where a listener makes the wheat 3 inside the question and allows the pickup: it is asked about"
                    + " once, and the 3 are in the pack once, none lies there";
        }

        @Override
        void script() {
            pickups.duringTheFirstQuestionAbout(Material.WHEAT,
                    item -> item.setItemStack(new ItemStack(Material.WHEAT, MADE)));
        }

        @Override
        Outcome judge(Arena arena) {
            return picked(arena, wheatAskedAbout() == 1 && inPack(Material.WHEAT) == MADE
                    && lyingInArena(arena, Material.WHEAT) == 0);
        }
    }
}
