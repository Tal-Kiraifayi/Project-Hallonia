package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * The request screen only when near (issue 115, the owner 2026-12-25: "Only when near (Recommended)"): it opens within
 * the reach of a chest ({@code ScreenReach}) and closes when the owner or the companion is out of it. The stand-in
 * notes each {@code closeInventory}; that the game gives a closed screen's slots back, and what a real client shows,
 * is the manual cases REQ-17 and REQ-18. The checks are Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
 */
final class RequestReachChecks {
    private static final String TOO_FAR_AWAY = "Ranger is too far away";
    /** Well beyond 8.5 blocks; the companion follows, but not 30 blocks in the few ticks that are looked at. */
    private static final double FAR = 40.0;
    private static final int OPEN_AT = 6;
    private static final int LOOK_AT = OPEN_AT + 3;

    private RequestReachChecks() {
    }

    static List<Check> all() {
        return List.of(new OpensWhenNear(), new DoesNotOpenFar(), new ClosesWhenTheOwnerWalksAway(),
                new ClosesWhenTheCompanionIsPutAway(), new LeavesAnotherPluginsChestOpen(),
                new DoesNotOpenBesideACorpse(), new OrderThenAChestIsOpen());
    }

    /** A scene whose owner has 2 oak logs in the companion's pack and a coal and a stick of their own. */
    private abstract static class ReachScene extends PutAwayChecks.Scene {
        private String ownerHeld;
        private String packHeld;

        @Override
        void setUp() {
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            player.carry(new ItemStack(Material.COAL, 1), new ItemStack(Material.STICK, 1));
            ownerHeld = ownerHolds();
            packHeld = packHolds();
        }

        private String ownerHolds() {
            return CompanionPack.stockOf(player.asPlayer().getInventory().getStorageContents()).toString();
        }

        private String packHolds() {
            return CompanionPack.stockOf(companion.pack().storage()).toString();
        }

        final void ownerWalksAway() {
            Location here = player.asPlayer().getLocation();
            player.moveTo(here.clone().add(FAR, 0, 0));
        }

        final void expectTheOwnerHoldsWhatHeld() {
            expectEqual(ownerHeld, ownerHolds(), "what the owner holds");
            expectEqual(packHeld, packHolds(), "what the pack holds");
            expect(newItems().isEmpty(), "items lie on the ground: " + newItems());
        }
    }

    private static final class OpensWhenNear extends ReachScene {
        @Override
        public String id() {
            return "request_screen_opens_when_the_owner_is_near";
        }

        @Override
        public String claim() {
            return "A typed trade with the owner within the reach of a chest of their companion opens the request"
                    + " screen once and says nothing";
        }

        @Override
        Outcome play(int tick) {
            if (tick < OPEN_AT) {
                return null;
            }
            int heard = heard();
            type("trade");
            expectEqual(1, player.tradeScreensOpened(), "request screens opened");
            expectEqual(List.of(), heardSince(heard), "lines told");
            return finish();
        }
    }

    private static final class DoesNotOpenFar extends ReachScene {
        @Override
        public String id() {
            return "request_screen_does_not_open_when_the_owner_is_far";
        }

        @Override
        public String claim() {
            return "A typed trade with the owner beyond the reach of a chest of their companion opens no screen and"
                    + " tells the owner \"Ranger is too far away\" once";
        }

        @Override
        Outcome play(int tick) {
            if (tick < OPEN_AT) {
                return null;
            }
            ownerWalksAway();
            int heard = heard();
            type("trade");
            expectEqual(0, player.tradeScreensOpened(), "request screens opened");
            expectEqual(List.of(TOO_FAR_AWAY), heardSince(heard), "lines told");
            return finish();
        }
    }

    private static final class ClosesWhenTheOwnerWalksAway extends ReachScene {
        private int closedBefore;

        @Override
        public String id() {
            return "request_screen_closes_when_the_owner_walks_away_and_touches_no_item";
        }

        @Override
        public String claim() {
            return "The request screen open, the owner walks beyond the reach of a chest: the screen is closed once,"
                    + " by closeInventory as when the owner closes it, and the plugin moves no item: the owner's, the"
                    + " pack's and the ground are as they were (what the game gives back is manual case REQ-18)";
        }

        @Override
        Outcome play(int tick) {
            if (tick == OPEN_AT) {
                type("trade");
                expectEqual(1, player.tradeScreensOpened(), "cannot stage: request screens opened");
                countAnew();
                closedBefore = player.screensClosed();
                ownerWalksAway();
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(closedBefore + 1, player.screensClosed(), "screens closed");
            expectTheOwnerHoldsWhatHeld();
            expectNoItemLostOrDoubled("after the screen closed");
            return finish();
        }
    }

    private static final class ClosesWhenTheCompanionIsPutAway extends ReachScene {
        @Override
        public String id() {
            return "request_screen_closes_once_when_the_companion_is_put_away";
        }

        @Override
        public String claim() {
            return "The request screen open, the companion put away: the screen is closed once, and the ticks after,"
                    + " when its reach is asked again, close it no second time; no item is lost or doubled";
        }

        @Override
        Outcome play(int tick) {
            if (tick == OPEN_AT) {
                type("trade");
                expectEqual(1, player.tradeScreensOpened(), "cannot stage: request screens opened");
                leave();
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expect(demo.isPutAway(player.id()), "not put away");
            expectEqual(1, player.screensClosed(), "screens closed");
            expectTheOwnerHoldsWhatHeld();
            return finish();
        }
    }

    private static final class LeavesAnotherPluginsChestOpen extends ReachScene {
        private static final int CHEST_SLOTS = 27;
        private Inventory chest;

        @Override
        public String id() {
            return "request_screen_cancelled_opening_leaves_the_chest_open_when_out_of_reach";
        }

        @Override
        public String claim() {
            return "Another plugin cancels the opening of the request screen and opens a chest instead: no screen is"
                    + " recorded, and when the companion is then out of reach the tick closes nothing, the chest stays"
                    + " open for the owner";
        }

        @Override
        Outcome play(int tick) {
            if (tick == OPEN_AT) {
                player.cancelOpenings(true);
                type("trade");
                player.cancelOpenings(false);
                expectEqual(0, player.tradeScreensOpened(), "request screens opened");
                chest = Bukkit.createInventory(null, CHEST_SLOTS);
                player.showsInstead(chest);
                ownerWalksAway();
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(0, player.screensClosed(), "screens closed: the chest was closed");
            expect(player.asPlayer().getOpenInventory().getTopInventory() == chest, "the chest is not open any more");
            return finish();
        }
    }

    private static final class DoesNotOpenBesideACorpse extends ReachScene {
        private int heard;

        @Override
        public String id() {
            return "request_screen_does_not_open_beside_a_dead_companion_and_tells_it_is_dead";
        }

        @Override
        public String claim() {
            return "A typed trade with the companion dead, their corpse in reach, opens no screen and tells the owner"
                    + " once what come tells them then: \"Ranger is dead. Resurrection at ...\"";
        }

        @Override
        Outcome play(int tick) {
            if (tick == OPEN_AT) {
                companion.body().setHealth(0.0);
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expect(companion.presence() == dev.hallonia.spike.core.Presence.DEAD, "cannot stage: not dead");
            heard = heard();
            type("trade");
            expectEqual(0, player.tradeScreensOpened(), "request screens opened");
            List<String> told = heardSince(heard);
            expect(told.size() == 1 && told.get(0).startsWith("Ranger is dead. Resurrection at "),
                    "lines told: " + told);
            return finish();
        }
    }

    /** An order given on the screen queues a close for the next tick: it closes its own screen, not a chest. */
    private static final class OrderThenAChestIsOpen extends ReachScene {
        private static final int CHEST_SLOTS = 27;
        private Inventory chest;

        @Override
        void setUp() {
            super.setUp();
            // A furnace in reach, so that the smelt is taken on and its task has a furnace screen to show.
            org.bukkit.block.Block furnace = companion.body().getLocation().getBlock().getRelative(2, 0, 0);
            furnace.setType(Material.FURNACE);
            ending.onEnd(() -> furnace.setType(Material.AIR));
        }

        @Override
        public String id() {
            return "request_screen_order_task_leaves_a_chest_open_that_replaced_the_screen";
        }

        @Override
        public String claim() {
            return "A smelt picked on the request screen queues its close and its furnace screen for the next tick; the"
                    + " screen is gone and the owner has a chest open when that task runs: the chest stays open, and no"
                    + " furnace screen opens over it";
        }

        @Override
        Outcome play(int tick) {
            if (tick == OPEN_AT) {
                type("trade");
                expectEqual(1, player.tradeScreensOpened(), "cannot stage: request screens opened");
                TradeSelectEvent picked = new TradeSelectEvent(AiOrderChecks.screenOf(player), smeltLine());
                demo.requests().onLineChosen(picked);
                // The smelt was taken on (the event is cancelled and the errand stands): a pick that did nothing
                // would leave the chest alone too.
                expect(picked.isCancelled() && companion.workload().hasErrand(),
                        "not staged: the smelt line was not taken on");
                chest = Bukkit.createInventory(null, CHEST_SLOTS);
                player.showsInstead(chest);
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(0, player.screensClosed(), "screens closed: the chest was closed");
            expect(player.asPlayer().getOpenInventory().getTopInventory() == chest, "the chest is not open any more");
            expect(player.opened().stream().noneMatch(inventory -> inventory.getType() == InventoryType.FURNACE),
                    "the furnace's screen was opened over the chest");
            return finish();
        }

        /** The first line a smelt from the pack alone makes. */
        private int smeltLine() {
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(player.asPlayer().getInventory().getStorageContents()), RecipeBook.ofServer())
                    .offers();
            for (int line = 0; line < offers.size(); line++) {
                if (!offers.get(line).needsOwnersItems() && offers.get(line).smelted()) {
                    return line;
                }
            }
            wrong.add("cannot stage: no smelt from the pack alone is on the screen");
            return 0;
        }
    }
}
