package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.JudgesOwnersBlocks.Verdict;
import dev.hallonia.spike.paper.world.Tree;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * A companion picks items up only where its owner may (issue 511, the design of 2026-12-29, check P1): the owner is
 * asked with an {@code EntityPickupItemEvent}, a refused item once in a job, and all that made the item one to take is
 * looked at again after the listeners ran. The scene is a field with one ripe wheat plant, whose drop is the item asked
 * about, or items laid at the companion's feet as it sets off for wood. Written to fail on the code before the change
 * each is about. Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five.
 */
final class PickupAskChecks {
    private static final String PROTECTED = " here: this place is protected, or you may not build here.";
    /** Longer than any of these jobs lasts. */
    private static final int LONG_DELAY = 1000;

    private PickupAskChecks() {
    }

    static List<Check> all() {
        return List.of(new RefusedPickupLeavesTheItem(), new PickupGoesOnWhereOnlyItsBodyIsRefused(),
                new ItemRemovedDuringTheAsk(), new ItemChangedDuringTheAsk(), new ThirdRefusedItemEndsTheJob(),
                new BodyKilledDuringTheAsk(),
                new ItemReservedDuringTheAsk("pickup_item_a_listener_delays_during_the_ask_lies_there",
                        "sets the wheat a pickup delay of 1000 ticks", item -> item.setPickupDelay(LONG_DELAY)),
                new ItemReservedDuringTheAsk("pickup_item_a_listener_reserves_during_the_ask_lies_there",
                        "reserves the wheat for somebody else", item -> item.setOwner(UUID.randomUUID())),
                new ItemMovedToARefusedPlaceDuringTheAsk(), new ThreeRefusedItemsBeforeTheFirstTree(),
                new ThirdRefusedItemOnTheWayToATree(),
                new OtherItemMovedAwayDuringTheAsk(), new SaplingLyingIsNotNoSapling(false),
                new SaplingLyingIsNotNoSapling(true),
                new NothingWaitedForAfterTheLastRefusal(false), new NothingWaitedForAfterTheLastRefusal(true),
                new ThirdRefusedItemTellsOfALogThatKeptChanging());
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
                    && lastTold().endsWith(" They harvested 1 plant. They may not pick up " + pickups.asked().size()
                            + " of the items here: this place is protected, or you may not build here."));
        }
    }

    /** Three plots of ripe wheat, each dropping wheat and seeds, none of which the owner may take. */
    private static final class ThirdRefusedItemEndsTheJob extends PickupCheck {
        private static final int RIPE = 7;

        @Override
        public String id() {
            return "third_refused_item_ends_the_harvest_with_one_line";
        }

        @Override
        public String claim() {
            return "Three ripe plots where a plugin cancels every pickup of the owner: the third item refused ends the"
                    + " job, each item entity was asked about once, the third plot still stands ripe, nothing is in"
                    + " the pack, and the owner reads one line: \"Ranger has stopped gathering crops: they may not"
                    + " pick up 3 of the items here: this place is protected, or you may not build here.\" and what"
                    + " was harvested";
        }

        @Override
        int wanted() {
            return 3;
        }

        @Override
        void scene(Arena arena) {
            field(arena, RIPE, RIPE, RIPE);
            pickups = new JudgesOwnersPickups(player.id()).refusesOwner(item -> true);
            pickups.listen();
        }

        @Override
        void script() {
        }

        @Override
        Outcome judge(Arena arena) {
            return picked(arena, pickups.asked().size() == 3 && toldOnly(lastTold())
                    && lastTold().startsWith("Ranger has stopped gathering crops: they may not pick up 3 of the items"
                            + " here: this place is protected, or you may not build here. They harvested ")
                    && ages().contains(RIPE) && inPack(Material.WHEAT) == 0);
        }
    }

    private static final class PickupGoesOnWhereOnlyItsBodyIsRefused extends PickupCheck {
        @Override
        public String id() {
            return "pickup_goes_on_where_a_plugin_refuses_only_the_companions_body";
        }

        @Override
        public String claim() {
            return "A control: where a plugin cancels each pickup in the companion's own name but lets its owner pick up,"
                    + " the wheat is picked up, and every question about the wheat names the owner and none the"
                    + " companion";
        }

        @Override
        void script() {
            pickups.refusesBody();
        }

        @Override
        Outcome judge(Arena arena) {
            return picked(arena, wheatAskedAbout() == 1 && inPack(Material.WHEAT) == 1
                    && lyingInArena(arena, Material.WHEAT) == 0 && pickups.onlyTheOwnerWasNamed());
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
            return "Where a listener makes the wheat 3 inside the question and allows the pickup: a yes holds for the"
                    + " stack it was given for and that tick, so the 3 are asked about again, and are in the pack once,"
                    + " none lies there";
        }

        @Override
        void script() {
            pickups.duringTheFirstQuestionAbout(Material.WHEAT,
                    item -> item.setItemStack(new ItemStack(Material.WHEAT, MADE)));
        }

        @Override
        Outcome judge(Arena arena) {
            return judged(wheatAskedAbout() == 2 && inPack(Material.WHEAT) == MADE
                    && lyingInArena(arena, Material.WHEAT) == 0 && pickups.strays().isEmpty(),
                    fieldNow(arena) + "; asked of the owner: " + pickups.asked());
        }
    }

    private static final class BodyKilledDuringTheAsk extends PickupCheck {
        @Override
        public String id() {
            return "pickup_a_listener_kills_the_body_during_the_ask_loses_no_item";
        }

        @Override
        public String claim() {
            return "Where a listener kills the companion's body inside the question and allows the pickup: the wheat"
                    + " is not written into the dead body's pack and taken off the ground, so that on the ground, in"
                    + " the pack and in what the death dropped there is exactly the 1 wheat there was";
        }

        @Override
        void script() {
            pickups.duringTheFirstQuestionAbout(Material.WHEAT, item -> companion.body().setHealth(0.0));
        }

        /** The job goes on after the death, which is not judged here: the verdict falls as the body is let go. */
        @Override
        String overLine() {
            return "errand kept over the death: ";
        }

        @Override
        Outcome judge(Arena arena) {
            return picked(arena, wheatAskedAbout() == 1 && inPack(Material.WHEAT) == 0
                    && lyingInArena(arena, Material.WHEAT) == 1);
        }
    }

    /** The listener allows the pickup and makes the item one that nobody may take now. */
    private static final class ItemReservedDuringTheAsk extends PickupCheck {
        private final String id;
        private final String what;
        private final Consumer<Item> listenersWork;

        ItemReservedDuringTheAsk(String id, String what, Consumer<Item> listenersWork) {
            this.id = id;
            this.what = what;
            this.listenersWork = listenersWork;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Where a listener " + what + " inside the question and allows the pickup: the wheat lies there, none"
                    + " of it is in the pack, and it is asked about once";
        }

        @Override
        void script() {
            pickups.duringTheFirstQuestionAbout(Material.WHEAT, listenersWork);
        }

        @Override
        Outcome judge(Arena arena) {
            return picked(arena, wheatAskedAbout() == 1 && inPack(Material.WHEAT) == 0
                    && lyingInArena(arena, Material.WHEAT) == 1);
        }
    }

    /** The place beside the plot is refused from the moment the listener has moved the wheat there. */
    private static final class ItemMovedToARefusedPlaceDuringTheAsk extends PickupCheck {
        private Block refusedPlace;
        private boolean moved;

        @Override
        public String id() {
            return "pickup_item_a_listener_moves_to_a_refused_place_during_the_ask_lies_there";
        }

        @Override
        public String claim() {
            return "Where a listener allows the pickup of the wheat and moves it, inside the question, one block to a"
                    + " place where pickups are refused: a yes is not kept, so it is asked about once more, there, and"
                    + " lies there; none is in the pack";
        }

        @Override
        void script() {
            refusedPlace = plots.getFirst().getRelative(BlockFace.SOUTH);
            pickups.refusesOwner(item -> moved && isInTheRefusedPlace(item));
            pickups.duringTheFirstQuestionAbout(Material.WHEAT, item -> {
                item.setVelocity(new Vector());
                moved = item.teleport(refusedPlace.getLocation().add(0.5, 0.0, 0.5));
            });
        }

        private boolean isInTheRefusedPlace(Entity item) {
            return item.getLocation().getBlock().equals(refusedPlace);
        }

        @Override
        Outcome judge(Arena arena) {
            JudgesOwnersPickups.Asked wheat = wheatAsked();
            return judged(moved && wheatAskedAbout() == 2 && stillLyingAsAsked(wheat)
                    && isInTheRefusedPlace(Bukkit.getEntity(wheat.item())) && inPack(Material.WHEAT) == 0
                    && lyingInArena(arena, Material.WHEAT) == 1 && pickups.strays().isEmpty(),
                    fieldNow(arena) + "; moved: " + moved + "; asked of the owner: " + pickups.asked());
        }
    }

    /**
     * Items of kinds that do not merge, laid at the companion's feet with no pickup delay, so that the first tick of
     * its errand for wood asks about them.
     */
    private abstract static class LaidItemsCheck extends ProtectedBlockChecks.JudgedCheck {
        static final int LOGS = 4;
        static final String THREE_REFUSED_ITEMS = "Ranger has stopped gathering wood: they may not pick up 3 of the"
                + " items here: this place is protected, or you may not build here. They picked up 0 logs.";
        final List<Item> laid = new ArrayList<>();
        JudgesOwnersPickups pickups;

        @Override
        int wanted() {
            return LOGS;
        }

        final void startWithItemsAtItsFeet(Arena arena, Material... kinds) {
            startJudged(arena);
            pickups = new JudgesOwnersPickups(player.id()).listen();
            for (Material kind : kinds) {
                layAt(arena, OWNER_DX + 2.0, kind);
            }
        }

        final void layAt(Arena arena, double dx, Material kind) {
            Item item = lay(arena, arena.at(dx, 0, 0.0F), new ItemStack(kind));
            item.setPickupDelay(0);
            laid.add(item);
        }

        /** An item with no delay where the companion stands, as a listener might drop it there inside a question. */
        final void layAtTheBody(Arena arena, Material kind) {
            Item item = lay(arena, companion.body().getLocation(), new ItemStack(kind));
            item.setPickupDelay(0);
            laid.add(item);
        }

        final long askedAbout(Material kind) {
            return pickups.asked().stream().filter(asked -> asked.kind() == kind).count();
        }

        final List<Item> stillLying() {
            return laid.stream().filter(Item::isValid).toList();
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            pickups.stop();
        }

        final Outcome judgedItems(boolean asExpected, String detail) {
            return judged(asExpected && pickups.askedOncePerItem() && pickups.strays().isEmpty(), detail + "; "
                    + stillLying().size() + " of " + laid.size() + " items lying; pickups asked of the owner: "
                    + pickups.asked() + "; wrong questions about items: " + pickups.strays());
        }
    }

    private static final class ThreeRefusedItemsBeforeTheFirstTree extends LaidItemsCheck {
        private Block foot;

        @Override
        public String id() {
            return "three_refused_items_before_the_first_tree_end_the_gathering";
        }

        @Override
        public String claim() {
            return "Three items at the companion's feet that a plugin does not let its owner pick up, and a whole 4-log"
                    + " oak in range: the third refusal ends the job before a tree is gone to, the 4 logs stand,"
                    + " nothing was asked for them, and the owner reads one line: \"Ranger has stopped gathering wood:"
                    + " they may not pick up 3 of the items here: this place is protected, or you may not build here."
                    + " They picked up 0 logs.\"";
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startWithItemsAtItsFeet(arena, Material.FLINT, Material.BRICK, Material.FEATHER);
            give(Material.IRON_AXE, 1);
            pickups.refusesOwner(item -> true);
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = logsStanding(foot, LOGS);
            return judgedItems(standing == LOGS && plugin.breaksAsked().isEmpty() && timesSaid("going to the ") == 0
                    && pickups.asked().size() == 3 && stillLying().size() == 3
                    && toldOnly(THREE_REFUSED_ITEMS),
                    standing + " of 4 logs standing");
        }
    }

    /** The third lies on its straight way to the tree, out of reach from its start and from the trunk. */
    private static final class ThirdRefusedItemOnTheWayToATree extends LaidItemsCheck {
        private static final double ON_THE_WAY_DX = -1.5;
        private Block foot;

        @Override
        public String id() {
            return "third_refused_item_on_the_way_to_a_tree_ends_the_gathering";
        }

        @Override
        public String claim() {
            return "Two items at the companion's feet and a third on the way to a whole 4-log oak, none of which a"
                    + " plugin lets its owner pick up: the job goes to the tree, and the third refusal ends it before"
                    + " the first cut: the 4 logs stand, nothing was asked for them, and the owner reads the one line"
                    + " of three refused items";
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startWithItemsAtItsFeet(arena, Material.FLINT, Material.BRICK);
            layAt(arena, ON_THE_WAY_DX, Material.FEATHER);
            give(Material.IRON_AXE, 1);
            pickups.refusesOwner(item -> true);
        }

        @Override
        Outcome judge(Arena arena) {
            int standing = logsStanding(foot, LOGS);
            return judgedItems(standing == LOGS && plugin.breaksAsked().isEmpty() && timesSaid("going to the ") == 1
                    && pickups.asked().size() == 3 && stillLying().size() == 3 && toldOnly(THREE_REFUSED_ITEMS),
                    standing + " of 4 logs standing");
        }
    }

    /** Whichever of the two is asked about first, the listener moves the other: the order is the server's. */
    private static final class OtherItemMovedAwayDuringTheAsk extends LaidItemsCheck {
        private static final double AWAY_DX = -11.0;
        private static final double AWAY_DZ = 3.0;
        private static final double AT_THE_PLACE = 1.0;
        private Location away;

        @Override
        public String id() {
            return "pickup_other_item_a_listener_moves_away_during_the_ask_lies_there";
        }

        @Override
        public String claim() {
            return "Two items at the companion's feet, where a listener allows the pickup of the first one asked about"
                    + " and moves the other out of reach inside that question: the first is in the pack, the other lies"
                    + " where it was moved to and is not asked about";
        }

        @Override
        void scene(Arena arena) {
            away = arena.at(AWAY_DX, AWAY_DZ, 0.0F);
            startWithItemsAtItsFeet(arena, Material.FLINT, Material.BRICK);
            pickups.duringTheFirstQuestion(item -> true, asked -> laid.stream()
                    .filter(item -> !item.getUniqueId().equals(asked.getUniqueId()))
                    .forEach(other -> other.teleport(away)));
        }

        @Override
        Outcome judge(Arena arena) {
            List<Item> lying = stillLying();
            int flint = inPack(Material.FLINT);
            int bricks = inPack(Material.BRICK);
            boolean onlyTheAskedOne = pickups.asked().size() == 1
                    && flint == (pickups.asked().getFirst().kind() == Material.FLINT ? 1 : 0) && flint + bricks == 1
                    && lying.size() == 1 && !lying.getFirst().getUniqueId().equals(pickups.asked().getFirst().item());
            return judgedItems(onlyTheAskedOne && lying.getFirst().getLocation().distance(away) < AT_THE_PLACE,
                    flint + " flint and " + bricks + " bricks in the pack");
        }
    }

    /**
     * The sapling lies at the tree and the owner may not pick it up, or a listener reserves it inside the question:
     * "no sapling fell" would be untrue.
     */
    private static final class SaplingLyingIsNotNoSapling extends LaidItemsCheck {
        private static final int SHORT = 3;
        private final boolean reserved;
        private Block foot;
        private boolean laidOnce;

        SaplingLyingIsNotNoSapling(boolean reserved) {
            this.reserved = reserved;
        }

        @Override
        public String id() {
            return reserved ? "reserved_sapling_lying_at_the_tree_is_not_told_as_no_sapling_fell"
                    : "refused_sapling_lying_at_the_tree_is_not_told_as_no_sapling_fell";
        }

        @Override
        public String claim() {
            return "A 3-log oak felled with no sapling in the pack, and a sapling lying at the tree that "
                    + (reserved ? "a listener reserves for somebody else inside the question, allowing the pickup"
                    : "a plugin does not let the owner pick up")
                    + ": it is asked about once and lies there, the pack holds no sapling, the foot is bare, and the"
                    + " owner reads \"They could not replant the oak at X Y Z.\" and not that no sapling fell";
        }

        @Override
        int wanted() {
            return SHORT;
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, SHORT);
            startJudged(arena);
            pickups = new JudgesOwnersPickups(player.id());
            if (reserved) {
                pickups.duringTheFirstQuestionAbout(Material.OAK_SAPLING, item -> item.setOwner(UUID.randomUUID()));
            } else {
                pickups.refusesOwner(item -> item.getItemStack().getType() == Material.OAK_SAPLING);
            }
            pickups.listen();
            give(Material.IRON_AXE, 1);
            plugin.breaks(block -> {
                if (!Tree.isGrownLeaf(block) && !laidOnce) {
                    laidOnce = true;
                    layAtTheBody(arena, Material.OAK_SAPLING);
                }
                return Tree.isGrownLeaf(block) ? Verdict.CANCEL : Verdict.ALLOW;
            });
        }

        @Override
        Outcome judge(Arena arena) {
            String told = lastTold();
            return judgedItems(logsStanding(foot, SHORT) == 0 && inPack(Material.OAK_LOG) == SHORT
                    && owner.told().size() == 1 && askedAbout(Material.OAK_SAPLING) == 1 && stillLying().size() == 1
                    && inPack(Material.OAK_SAPLING) == 0 && foot.getType().isAir()
                    && lyingInArena(arena, Material.OAK_SAPLING) == 1 && !told.contains("no sapling fell")
                    && told.endsWith(" They could not replant the oak at " + place(foot) + "."
                            + (reserved ? "" : " They may not pick up 1 of the items" + PROTECTED)),
                    logsStanding(foot, SHORT) + " of 3 logs standing; owner told: " + owner.told());
        }
    }

    /**
     * Three items refused at the first cut end the asking. The tree is felled whole all the same (the pack is not full
     * here), but nothing is trimmed or waited for, and the body comes no nearer than 2 blocks to the item lying out of
     * reach; a sapling in the pack is still planted.
     */
    private static final class NothingWaitedForAfterTheLastRefusal extends LaidItemsCheck {
        private static final int SHORT = 3;
        private static final double FAR_DX = TREE_DX + 3.0;
        /** A walk to the far item would end within the pickup's reach, about 1.4; standing at the tree it is 4 away. */
        private static final double WALK_WOULD_COME_WITHIN = 2.0;
        private final boolean saplingInPack;
        private Block foot;
        private Item far;
        private double nearest = Double.MAX_VALUE;
        private boolean laidOnce;

        NothingWaitedForAfterTheLastRefusal(boolean saplingInPack) {
            this.saplingInPack = saplingInPack;
        }

        @Override
        public String id() {
            return saplingInPack ? "after_the_last_refusal_a_sapling_in_the_pack_is_still_planted"
                    : "after_the_last_refusal_no_leaf_is_trimmed_no_sapling_waited_for_no_item_walked_to";
        }

        @Override
        public String claim() {
            return "A 3-log oak, the third refused item coming at the first cut, and one more item lying out of reach"
                    + " that nobody asked about: the tree is felled whole, its 3 logs lie and are"
                    + " told as left lying, the body never comes within 2 blocks of the far item, "
                    + (saplingInPack ? "and the sapling in the pack is planted where the trunk stood"
                    : "no leaf is asked for, no wait for a sapling is said, and the lying sapling is not told as one"
                    + " that did not fall");
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, SHORT);
            startJudged(arena);
            pickups = new JudgesOwnersPickups(player.id()).refusesOwner(item -> true).listen();
            give(Material.IRON_AXE, 1);
            if (saplingInPack) {
                give(Material.OAK_SAPLING, 1);
            }
            layAt(arena, FAR_DX, saplingInPack ? Material.CLAY_BALL : Material.OAK_SAPLING);
            far = laid.getLast();
            plugin.breaks(block -> {
                if (!laidOnce) {
                    laidOnce = true;
                    layAtTheBody(arena, Material.FLINT);
                    layAtTheBody(arena, Material.BRICK);
                    layAtTheBody(arena, Material.FEATHER);
                }
                return Verdict.ALLOW;
            });
        }

        /** The body's nearest approach to the far item, over every tick of the job. */
        @Override
        void watch(Arena arena, int tick, List<String> fresh) {
            Location body = body().getLocation();
            Location item = far.getLocation();
            nearest = Math.min(nearest, Math.hypot(body.getX() - item.getX(), body.getZ() - item.getZ()));
        }

        @Override
        Outcome judge(Arena arena) {
            String replant = saplingInPack ? "" : " They could not replant the oak at " + place(foot) + ".";
            boolean planted = foot.getType() == Material.OAK_SAPLING;
            return judgedItems(logsStanding(foot, SHORT) == 0 && plugin.breaksAsked().size() == SHORT
                    && pickups.asked().size() == 3 && timesSaid("waiting up to") == 0
                    && !log().contains("it could not get to") && planted == saplingInPack
                    && nearest > WALK_WOULD_COME_WITHIN && lyingInArena(arena, Material.OAK_LOG) == SHORT
                    && inPack(Material.OAK_SAPLING) == 0
                    && toldOnly("Ranger has stopped gathering wood: they may not pick up 3 of the items" + PROTECTED
                            + " They picked up 0 logs. They cut 3 more that they had to leave lying." + replant),
                    logsStanding(foot, SHORT) + " of 3 logs standing, " + plugin.breaksAsked().size()
                            + " blocks asked of the owner, planted: " + planted + ", nearest to the far item "
                            + Checks.fmt("%.1f", nearest) + "; " + lyingInArena(arena, Material.OAK_LOG)
                            + " logs lying; owner told: " + owner.told());
        }
    }

    /**
     * The foot log is taken away at each of its two questions and put back, and the third refused item comes before
     * the tree is left: the owner is told why the oak was left, once.
     */
    private static final class ThirdRefusedItemTellsOfALogThatKeptChanging extends LaidItemsCheck {
        private Block foot;
        private Block askedBefore;
        private int footAsks;
        private boolean laidOnce;

        @Override
        public String id() {
            return "third_refused_item_after_a_log_that_kept_changing_still_tells_why_the_oak_was_left";
        }

        @Override
        public String claim() {
            return "A 4-log oak whose foot log a listener takes away at both its questions and puts back, and three"
                    + " items that appear at the next question and that the owner may not pick up: the job ends at the"
                    + " third, and the owner reads, once, that the oak was left standing because another plugin"
                    + " changed it each time they were about to break it, after the line of three refused items";
        }

        @Override
        void scene(Arena arena) {
            foot = plantTree(arena, TREE_DX, 0, LOGS);
            startJudged(arena);
            pickups = new JudgesOwnersPickups(player.id()).refusesOwner(item -> true).listen();
            give(Material.IRON_AXE, 1);
            plugin.breaks(block -> {
                if (askedBefore != null) {
                    askedBefore.setType(Material.OAK_LOG, false);
                }
                askedBefore = block;
                block.setType(Material.AIR, false);
                footAsks += block.equals(foot) ? 1 : 0;
                if (footAsks == 2 && !block.equals(foot) && !laidOnce) {
                    laidOnce = true;
                    layAtTheBody(arena, Material.FLINT);
                    layAtTheBody(arena, Material.BRICK);
                    layAtTheBody(arena, Material.FEATHER);
                }
                return Verdict.ALLOW;
            });
        }

        @Override
        Outcome judge(Arena arena) {
            return judgedItems(logsStanding(foot, LOGS) == LOGS - 1 && plugin.breaksAsked().size() == 4
                    && pickups.asked().size() == 3
                    && toldOnly("Ranger has stopped gathering wood: they may not pick up 3 of the items" + PROTECTED
                            + " They picked up 0 logs. They left the oak at " + place(foot) + " standing: another"
                            + " plugin changed it each time they were about to break it."),
                    logsStanding(foot, LOGS) + " of 4 logs standing, " + plugin.breaksAsked().size()
                            + " blocks asked of the owner; owner told: " + owner.told());
        }
    }
}
