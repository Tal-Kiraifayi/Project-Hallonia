package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.GameMode;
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
 * click is asked and the companion smelts. Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five.
 */
final class ProtectedFurnaceChecks {
    private static final int LOGS = 3;
    private static final int START_AT = 6;
    private static final int LOOK_AT = START_AT + 60;

    private ProtectedFurnaceChecks() {
    }

    static List<Check> all() {
        return List.of(new RefusedFurnaceIsLeftAlone(), new RefusedFurnaceOpensNoScreen(),
                new FurnaceTakenAwayDuringTheAsk(), new ChestOpenedDuringTheAsk(false),
                new ChestOpenedDuringTheAsk(true), new PauseDuringTheAsk(),
                new RefusalThatCannotBeToldIsAskedAgain(), new YesEndsWhenTheJobIsSetAside(),
                new AdventurerUsesAndSpectatorDoesNot(), new FurnaceWaitsForADeadOwner());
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
                if (furnace.getType() == Material.FURNACE) {
                    slots().clear();
                }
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

        /** The sentence with what the errand put in before, read from the lines it said: "put 3 oak_log in the furnace". */
        final String refusalWithWhatWasPutIn() {
            Map<String, Integer> put = new LinkedHashMap<>();
            java.util.regex.Pattern said = java.util.regex.Pattern.compile("^(?:put (\\d+) (\\S+) in the furnace|fuel: (1) (\\S+))$");
            for (String line : log) {
                java.util.regex.Matcher found = said.matcher(line);
                if (found.matches()) {
                    boolean load = found.group(1) != null;
                    put.merge(load ? found.group(2) : found.group(4), Integer.parseInt(load ? found.group(1) : found.group(3)),
                            Integer::sum);
                }
            }
            return ProtectedPlaces.refusal(companion.name(), "the furnace", put);
        }

        /** The three slots and the pack are as they were staged. */
        final void expectLeftAlone() {
            FurnaceInventory slots = slots();
            expect(Items.isNothing(slots.getSmelting()), "the furnace's input slot is not empty: " + slots.getSmelting());
            expect(slots.getFuel() != null && slots.getFuel().getType() == Material.COAL
                    && slots.getFuel().getAmount() == 1, "the furnace's fuel changed: " + slots.getFuel());
            expect(slots.getResult() != null && slots.getResult().getType() == Material.CHARCOAL
                    && slots.getResult().getAmount() == DONE, "the furnace's result changed: " + slots.getResult());
            expectEqual(LOGS, inPack(Material.OAK_LOG), "logs in the pack");
            expectEqual(0, inPack(Material.CHARCOAL), "charcoal in the pack");
        }

        /** Everything the refusal leaves alone: the three slots, the pack, and what the owner was told. */
        final void expectLeftAloneAndToldOnce() {
            expectLeftAlone();
            List<String> told = heardSince(heard);
            String sentence = refusal();
            expectEqual(1L, told.stream().filter(sentence::equals).count(), "times the owner was told \"" + sentence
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
                    + " right click on it, with 2 charcoal and 1 coal already in the furnace: the companion asks once on"
                    + " arrival, before looking inside; the furnace's slots are unchanged (the 2 charcoal, the 1 coal, no"
                    + " input) and the pack still holds the 3 logs and no charcoal; the owner is told once, \"Ranger may"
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
                    + " furnace: the request screen closes as ever, no furnace screen opens, the furnace's slots are"
                    + " unchanged and the pack is as it was when the furnace refused (what the screen handed over before"
                    + " is in the pack already and is no part of the refusal), and the owner is told once for the job";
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
        private static final int AFTER_RESUME = 40;
        private String packBefore;
        private List<ItemStack> slotsBefore;
        private int litAt = -1;
        private int resumedAt = -1;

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
            if (resumedAt < 0) {
                return setAsideOnceItHasLoadedAndFed(tick);
            }
            if (tick < resumedAt + AFTER_RESUME) {
                return null;
            }
            expect(plugin.allowed() >= 1, "the plugin never allowed");
            expect(plugin.refusals() >= 1, "the plugin was not asked again on resume");
            expectEqual(List.of(), plugin.strays(), "other events of the owner");
            expectEqual(packBefore, CraftChecks.carried(companion), "what the pack carries");
            expectEqual(slotsBefore, slotsNow(), "the furnace's slots");
            expect(newItems().isEmpty(), "items lie on the ground: " + newItems());
            List<String> told = heardSince(heard);
            String sentence = refusalWithWhatWasPutIn();
            expectEqual(1L, told.stream().filter(sentence::equals).count(), "times the owner was told \"" + sentence
                    + "\" in " + told);
            expect(!companion.workload().hasErrand(), "the smelt goes on");
            return finish();
        }

        /** Once the logs are in and the fuel is lit, a tick later: follow sets it aside, the plugin turns, resume. */
        private Outcome setAsideOnceItHasLoadedAndFed(int tick) {
            if (log.stream().noneMatch(line -> line.startsWith(SmeltErrand.FUEL_PREFIX))) {
                return tick < LOOK_AT ? null : Outcome.fail("cannot stage: no fuel was put in the furnace; " + log);
            }
            if (litAt < 0) {
                litAt = tick;
            }
            if (tick < litAt + 3) {
                return null;
            }
            type("follow");
            expect(companion.workload().waitingJobs() == 1, "cannot stage: the smelt was not set aside");
            plugin.refuse();
            packBefore = CraftChecks.carried(companion);
            slotsBefore = slotsNow();
            type("resume");
            expect(companion.workload().hasErrand(), "cannot stage: the smelt was not resumed");
            resumedAt = tick;
            return null;
        }

        private List<ItemStack> slotsNow() {
            FurnaceInventory slots = slots();
            return java.util.Arrays.asList(copy(slots.getSmelting()), copy(slots.getFuel()), copy(slots.getResult()));
        }

        private static ItemStack copy(ItemStack item) {
            return item == null ? null : item.clone();
        }
    }

    /** The owner's answer of 2026-12-31: the limits of the owner's game mode, by the mode they are in at the moment. */
    private static final class AdventurerUsesAndSpectatorDoesNot extends RefusedScene {
        private String packBefore;
        private int inputBefore;
        private boolean looksOn;

        @Override
        void stageTheFurnace() {
            PackStore.of(companion.pack()).add(Material.OAK_LOG, LOGS);
        }

        @Override
        public String id() {
            return "furnace_is_used_for_an_adventure_owner_and_left_once_they_are_a_spectator";
        }

        @Override
        public String claim() {
            return "A smelt for an owner in adventure mode, which the plugin allows: the companion loads and lights the"
                    + " furnace. The owner becomes a spectator while it burns: the smelt ends, nothing more goes from"
                    + " or into the pack, the plugin is not asked again, and the owner is told once, with what was put"
                    + " in";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                plugin.allow();
                player.plays(GameMode.ADVENTURE);
                expect(companion.start(new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs())), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (!looksOn) {
                becomeASpectatorOnceItBurns();
                return null;
            }
            if (companion.workload().hasErrand()) {
                return null;
            }
            expectEqual(1, plugin.allowed(), "times the plugin allowed");
            expectEqual(0, plugin.refusals(), "times the plugin refused");
            expectEqual(List.of(), plugin.strays(), "other events of the owner");
            expectEqual(packBefore, CraftChecks.carried(companion), "what the pack carries");
            expectEqual(inputBefore, input(), "logs in the furnace");
            List<String> told = heardSince(heard);
            String sentence = refusalWithWhatWasPutIn();
            expectEqual(1L, told.stream().filter(sentence::equals).count(), "times the owner was told \"" + sentence
                    + "\" in " + told);
            return finish();
        }

        private void becomeASpectatorOnceItBurns() {
            if (input() == 0 || log.stream().noneMatch(line -> line.startsWith(SmeltErrand.FUEL_PREFIX))) {
                return;
            }
            packBefore = CraftChecks.carried(companion);
            inputBefore = input();
            player.plays(GameMode.SPECTATOR);
            looksOn = true;
        }

        private int input() {
            ItemStack smelting = slots().getSmelting();
            return Items.isNothing(smelting) ? 0 : smelting.getAmount();
        }
    }

    /**
     * HAL-DEF-38: the game ignores a dead player's clicks, so nobody is asked for one. Written to fail on the code
     * before the change, which asks for a dead owner, is refused and ends the smelt. Hypothesis: not run yet.
     */
    private static final class FurnaceWaitsForADeadOwner extends RefusedScene {
        private static final int DEAD_FOR = 80;
        private int deadSince = -1;
        private int waits;

        @Override
        public String id() {
            return "furnace_waits_while_its_owner_is_dead_and_is_used_once_they_are_alive";
        }

        @Override
        public String claim() {
            return "A smelt at a furnace whose owner is dead for 80 ticks, where a plugin would refuse: no question is"
                    + " raised, the furnace and the pack are as they were, no refusal is told and the smelt is still in"
                    + " hand. Alive, they are asked for once, die inside the question and are refused: that no is none,"
                    + " and it waits again. Alive again, and now allowed, they are asked for once more, and the 3 logs"
                    + " go into the furnace";
        }

        @Override
        Outcome play(int tick) {
            if (tick < START_AT) {
                // The scene plays from one tick before: its owner is alive then, and no smelt is in hand yet.
                return null;
            }
            if (tick == START_AT) {
                heard = heard();
                player.die();
                expect(companion.start(new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs())), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (player.asPlayer().isDead()) {
                endTheWaitWhenItIsLongEnough(tick);
                return null;
            }
            expect(companion.workload().hasErrand(), "the smelt ended");
            if (companion.workload().hasErrand()
                    && log.stream().noneMatch(line -> line.startsWith(SmeltErrand.PUT_PREFIX))) {
                return null;
            }
            expectEqual(2, waits, "waits for a dead owner");
            expectEqual(1, plugin.refusals(), "times the plugin refused");
            expectEqual(1, plugin.allowed(), "times the plugin allowed");
            expectEqual(List.of(), plugin.strays(), "other events of the owner");
            expectEqual(0, inPack(Material.OAK_LOG), "logs in the pack");
            expectNoRefusalTold();
            return finish();
        }

        private void endTheWaitWhenItIsLongEnough(int tick) {
            deadSince = deadSince < 0 ? tick : deadSince;
            if (tick < deadSince + DEAD_FOR) {
                return;
            }
            expectEqual(waits, plugin.refusals() + plugin.allowed(), "questions by the end of wait " + (waits + 1));
            expectLeftAlone();
            expect(companion.workload().hasErrand(), "the smelt ended while its owner was dead");
            expectNoRefusalTold();
            waits++;
            deadSince = -1;
            if (waits == 1) {
                plugin.duringTheNextAsk(player::die);
            } else {
                plugin.allow();
            }
            player.revive();
        }

        /** The line at the start, "Ranger will smelt all the charcoal they can.", is as ever. */
        private void expectNoRefusalTold() {
            expect(heardSince(heard).stream().noneMatch(line -> line.contains("furnace") || line.contains("cannot")),
                    "the owner was told " + heardSince(heard));
        }
    }

    private static final class FurnaceTakenAwayDuringTheAsk extends RefusedScene {
        private final List<String> logged = new ArrayList<>();

        @Override
        void setUp() {
            super.setUp();
            Handler capture = new Handler() {
                @Override
                public void publish(LogRecord entry) {
                    // Only a failed cast: the checks beside this one stage other errors, and log them here too.
                    if (entry.getThrown() instanceof ClassCastException) {
                        logged.add(entry.getLevel() + " " + entry.getMessage() + " " + entry.getThrown());
                    }
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            };
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().addHandler(capture);
            ending.onEnd(() -> JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(capture));
        }

        @Override
        public String id() {
            return "furnace_taken_away_by_a_listener_during_the_ask_is_gone";
        }

        @Override
        public String claim() {
            return "A smelt the plugin allows, whose listener takes the furnace away inside the question: no cast"
                    + " fails, the errand ends as the furnace being gone, and the pack is as it was";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                plugin.allow();
                plugin.duringTheNextAsk(() -> furnace.setType(Material.AIR));
                expect(companion.start(new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs())), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(1, plugin.allowed(), "times the plugin allowed");
            expectEqual(List.of(), logged, "failed casts in the log (the next tick would hide one)");
            expect(heardSince(heard).stream().anyMatch(line -> line.contains("the furnace is gone")),
                    "the owner was not told the furnace is gone: " + heardSince(heard));
            expectEqual(LOGS, inPack(Material.OAK_LOG), "logs in the pack");
            expect(!companion.workload().hasErrand(), "the smelt goes on");
            return finish();
        }
    }

    private static final class ChestOpenedDuringTheAsk extends RefusedScene {
        private static final int OTHER_SIZE = 27;
        /** Whether the listener's screen has the kind and size of what the owner had open before the question. */
        private final boolean looksTheSame;
        private org.bukkit.inventory.Inventory chest;

        ChestOpenedDuringTheAsk(boolean looksTheSame) {
            this.looksTheSame = looksTheSame;
        }

        @Override
        public String id() {
            return looksTheSame ? "furnace_screen_is_not_opened_over_a_look_alike_of_the_screen_before"
                    : "furnace_screen_is_not_opened_over_a_chest_a_listener_opened_during_the_ask";
        }

        @Override
        public String claim() {
            return "A smelt picked on the request screen, allowed, whose listener opens a chest for the owner inside the"
                    + " question about the screen" + (looksTheSame ? ", of the same kind and size as what was open"
                    + " before the question" : "") + ": the chest stays, and no furnace screen opens over it";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                plugin.allow();
                type("trade");
                int line = firstSmelt();
                expect(line >= 0, "cannot stage: no smelt from the pack alone is on the screen");
                plugin.duringTheNextAsk(() -> {
                    org.bukkit.inventory.Inventory before = top();
                    chest = org.bukkit.Bukkit.createInventory(null, looksTheSame ? before.getSize() : OTHER_SIZE);
                    expectEqual(looksTheSame, chest.getType() == before.getType()
                            && chest.getSize() == before.getSize(), "cannot stage: the chest looks like what was open");
                    player.showsInstead(chest);
                });
                demo.requests().onLineChosen(new TradeSelectEvent(AiOrderChecks.screenOf(player), Math.max(line, 0)));
                expect(companion.workload().hasErrand(), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (tick < START_AT + 4) {
                return null;
            }
            expect(plugin.allowed() >= 1, "cannot stage: the plugin was never asked");
            expect(player.opened().stream().noneMatch(inventory -> inventory.getType() == InventoryType.FURNACE),
                    "a furnace screen was opened over the chest");
            expect(chest != null && top() == chest, "the owner's view is not the listener's chest");
            return finish();
        }

        private org.bukkit.inventory.Inventory top() {
            return player.asPlayer().getOpenInventory().getTopInventory();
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

    private static final class PauseDuringTheAsk extends RefusedScene {
        @Override
        public String id() {
            return "furnace_job_set_aside_by_a_listener_during_the_ask_moves_nothing";
        }

        @Override
        public String claim() {
            return "A smelt the plugin allows, whose listener sets the job aside (follow) inside the question, with 2"
                    + " charcoal waiting in the furnace: the returning yes is not kept and that tick takes nothing out;"
                    + " the furnace's slots and the pack are unchanged and the job waits on the backlog";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                plugin.allow();
                plugin.duringTheNextAsk(() -> type("follow"));
                expect(companion.start(new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs())), "cannot stage: the smelt was not taken on");
                return null;
            }
            if (tick < LOOK_AT) {
                return null;
            }
            expectEqual(1, plugin.allowed(), "times the plugin allowed");
            expectEqual(1, companion.workload().waitingJobs(), "jobs waiting on the backlog");
            expect(!companion.workload().hasErrand(), "the smelt is still in hand");
            expectEqual(0, inPack(Material.CHARCOAL), "charcoal in the pack");
            expectEqual(LOGS, inPack(Material.OAK_LOG), "logs in the pack");
            expect(slots().getResult() != null && slots().getResult().getAmount() == 2, "the result slot changed");
            return finish();
        }
    }
}
