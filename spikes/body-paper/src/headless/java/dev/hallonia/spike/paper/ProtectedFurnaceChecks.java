package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import dev.hallonia.spike.paper.items.Items;

/**
 * A companion does only what its owner may do at a furnace (issue 511, the design of 2026-12-29, section 6, checks F1
 * and F2). A stand-in for a protection plugin ({@link RefusesOwner}) refuses the owner's right click on a block, as
 * GriefPrevention and Towny do, and says nothing of a mob. Written to fail on the code before the change, where no
 * click is asked and the companion smelts: Hypothesis until run.
 */
final class ProtectedFurnaceChecks {
    private static final int LOGS = 3;
    private static final int START_AT = 6;
    private static final int LOOK_AT = START_AT + 60;

    private ProtectedFurnaceChecks() {
    }

    static List<Check> all() {
        return List.of(new RefusedFurnaceIsLeftAlone(), new RefusedFurnaceOpensNoScreen(),
                new RefusalThatCannotBeToldIsAskedAgain(), new YesEndsWhenTheJobIsSetAside());
    }

    /** A scene with a furnace in reach, logs in the pack, and a plugin that refuses what the owner clicks on. */
    private abstract static class RefusedScene extends PutAwayChecks.Scene {
        private static final int DONE = 2;
        RefusesOwner plugin;
        Block furnace;
        int heard;

        @Override
        void setUp() {
            PackStore.of(companion.pack()).add(Material.OAK_LOG, LOGS);
            arena.block(0, 1, 2, Material.FURNACE);
            furnace = arena.at(0, 2, 0.0F).getBlock();
            furnaces.add(furnace);
            ending.onEnd(() -> {
                slots().clear();
                furnace.setType(Material.AIR);
            });
            plugin = RefusesOwner.guarding(furnace, player.id(), ending);
            stageTheFurnace();
        }

        /** Finished pieces and fuel already in the furnace: what a companion that looked inside would take or use. */
        void stageTheFurnace() {
            slots().setResult(new ItemStack(Material.CHARCOAL, DONE));
            slots().setFuel(new ItemStack(Material.COAL, 1));
        }

        final FurnaceInventory slots() {
            return ((Furnace) furnace.getState(false)).getInventory();
        }

        final String refusal() {
            return ProtectedPlaces.refusal(companion.name(), "the furnace");
        }

        /** Everything the refusal leaves alone: the three slots, the pack, and what the owner was told. */
        final void expectLeftAloneAndToldOnce() {
            FurnaceInventory slots = slots();
            expect(Items.isNothing(slots.getSmelting()), "the furnace's input slot is not empty: " + slots.getSmelting());
            expect(slots.getFuel() != null && slots.getFuel().getType() == Material.COAL
                    && slots.getFuel().getAmount() == 1, "the furnace's fuel changed: " + slots.getFuel());
            expect(slots.getResult() != null && slots.getResult().getType() == Material.CHARCOAL
                    && slots.getResult().getAmount() == DONE, "the furnace's result changed: " + slots.getResult());
            expectEqual(LOGS, inPack(Material.OAK_LOG), "logs in the pack");
            expectEqual(0, inPack(Material.CHARCOAL), "charcoal in the pack");
            List<String> told = heardSince(heard);
            expectEqual(1L, told.stream().filter(refusal()::equals).count(), "times the owner was told \"" + refusal()
                    + "\" in " + told);
            expect(told.stream().noneMatch(line -> line.contains("cannot smelt")),
                    "the owner was told it cannot smelt as well: " + told);
            expect(!companion.workload().hasErrand(), "the smelt goes on");
        }
    }

    private static final class RefusedFurnaceIsLeftAlone extends RefusedScene {
        @Override
        public String id() {
            return "refused_furnace_is_left_alone_and_the_owner_told_once";
        }

        @Override
        public String claim() {
            return "A smelt of charcoal from 3 logs, the furnace in reach, where a protection plugin refuses the owner's"
                    + " right click on it: the companion asks once on arrival, before looking inside; the furnace's"
                    + " three slots are empty and the pack still holds the 3 logs; the owner is told once, \"Ranger may"
                    + " not use the furnace here: this place is protected, or you may not build here.\"; the smelt is over";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                expect(companion.start(new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs())), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(1, plugin.refusals(), "times the plugin refused the owner's click");
            expectEqual(List.of(), plugin.strays(), "other events of the owner");
            expectLeftAloneAndToldOnce();
            seen.add("the plugin refused " + plugin.refusals() + " click");
            return finish();
        }
    }

    private static final class RefusedFurnaceOpensNoScreen extends RefusedScene {
        private int closed;

        @Override
        public String id() {
            return "refused_furnace_opens_no_screen_for_the_owner";
        }

        @Override
        public String claim() {
            return "A smelt picked on the request screen where a protection plugin refuses the owner's right click on the"
                    + " furnace: the request screen closes as ever, no furnace screen opens, the furnace and the pack are"
                    + " as they were, and the owner is told once for the job";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                type("trade");
                int line = firstSmelt();
                expect(line >= 0, "cannot stage: no smelt from the pack alone is on the screen");
                closed = player.screensClosed();
                demo.requests().onLineChosen(new TradeSelectEvent(AiOrderChecks.screenOf(player), Math.max(line, 0)));
                expect(companion.workload().hasErrand(), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(1, player.screensClosed() - closed, "request screens closed by the callback");
            expect(player.opened().stream().noneMatch(inventory -> inventory.getType() == InventoryType.FURNACE),
                    "a furnace screen was opened for the owner");
            expect(plugin.refusals() >= 1, "the plugin was never asked");
            expectEqual(List.of(), plugin.strays(), "other events of the owner");
            expectLeftAloneAndToldOnce();
            seen.add("furnace screens opened " + player.opened().size());
            return finish();
        }

        private int firstSmelt() {
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(player.asPlayer().getInventory().getStorageContents()), RecipeBook.ofServer())
                    .offers();
            for (int line = 0; line < offers.size(); line++) {
                if (!offers.get(line).needsOwnersItems() && offers.get(line).smelted()) {
                    return line;
                }
            }
            return -1;
        }
    }
    private static final class RefusalThatCannotBeToldIsAskedAgain extends RefusedScene {
        @Override
        public String id() {
            return "refused_furnace_whose_refusal_cannot_be_told_is_refused_again";
        }

        @Override
        public String claim() {
            return "A smelt where the plugin refuses the owner's click and the first message to the owner throws: the"
                    + " errand stays in hand, asks again on the next tick, is refused again, and the furnace and the pack"
                    + " are as they were; the owner is told once";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                player.throwOnTheNextMessage("staged: the owner's chat throws");
                expect(companion.start(new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs())), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(1, player.messagesThrown(), "messages that threw");
            expect(plugin.refusals() >= 2, "the plugin was asked " + plugin.refusals() + " times, not again");
            expectEqual(List.of(), plugin.strays(), "other events of the owner");
            expectLeftAloneAndToldOnce();
            return finish();
        }
    }

    private static final class YesEndsWhenTheJobIsSetAside extends RefusedScene {
        private String packBefore;

        @Override
        void stageTheFurnace() {
            PackStore.of(companion.pack()).add(Material.OAK_LOG, LOGS);
        }

        @Override
        public String id() {
            return "furnace_yes_ends_when_the_job_is_set_aside_and_asks_again_on_resume";
        }

        @Override
        public String claim() {
            return "A smelt the plugin allows, set aside by follow once logs are in the furnace, and then the furnace"
                    + " claimed by a neighbour: on resume the companion asks again, is refused, moves nothing in the pack"
                    + " and tells the owner once";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                plugin.allow();
                expect(companion.start(new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs())), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (packBefore == null) {
                if (log.stream().anyMatch(line -> line.startsWith("put "))) {
                    type("follow");
                    expect(companion.workload().waitingJobs() == 1, "cannot stage: the smelt was not set aside");
                    plugin.refuse();
                    packBefore = CraftChecks.carried(companion);
                    type("resume");
                    expect(companion.workload().hasErrand(), "cannot stage: the smelt was not resumed");
                    return null;
                }
                return tick < LOOK_AT ? null : Outcome.fail("cannot stage: nothing was put in the furnace; " + log);
            }
            if (tick < LOOK_AT + 60) {
                return null;
            }
            expect(plugin.allowed() >= 1, "the plugin never allowed");
            expect(plugin.refusals() >= 1, "the plugin was not asked again on resume");
            expectEqual(packBefore, CraftChecks.carried(companion), "what the pack carries");
            expectEqual(1L, heardSince(heard).stream().filter(refusal()::equals).count(), "times the owner was told");
            expect(!companion.workload().hasErrand(), "the smelt goes on");
            return finish();
        }
    }
}
