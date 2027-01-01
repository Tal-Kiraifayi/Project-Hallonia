package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.paper.errand.Pickup;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.player.PlayerOwner;
import dev.hallonia.spike.paper.work.Worker;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntSupplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * What the stored-record page (section 10.7) names as the call sites that step 3 left unproved: a companion at work
 * moves an item between the world, a furnace and its pack, and the move is refused by the record's door, or only part
 * of it finds room. Each check drives one site as the job does (the pick-up, the furnace's result, the one piece
 * taken back to burn, the rest that comes back), as a companion whose record is live ({@link RecordUse#LIVE}), and
 * counts the item in the pack, the furnace, the ground, the owner's inventory and cursor, and in the owner's stored
 * record. The expected values are the page's: a refused stack stays where it was and is told once, a part that does
 * not fit stays where it was, and every kind is as many afterwards as before. A move whose write throws is left to
 * {@link OneMoveChecks} and {@link ItemMoveChecks}, which stage it at these sites. What these checks do not show:
 * a whole job to its ending (the ending's lines of a smelt are read by {@link CraftChecks}), and the saved file (the
 * file after a pick-up is read by {@code join_after_a_write_that_threw}); they read the live record in the owner's
 * container, by name and amount. Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
 */
final class WorkerMoveChecks {
    /** The door's bound for the cases that refuse: a heavy item is far over it, a pack of three stones far under. */
    private static final long SMALL_BOUND = 3_000;
    private static final int HEAVY_CHARACTERS = 12_000;
    private static final int FURNACE_DX = 3;
    private static final String KEEPSAKE = "Keepsake";
    /** How the door's line for a stack that is too heavy ends (PackDoor); the item's name stands before it. */
    private static final String TOO_HEAVY = " is too heavy to keep safely in the pack, so it is not taken in.";

    private WorkerMoveChecks() {
    }

    static List<Check> all() {
        return List.of(new PickupByTheWorker(), new FurnaceResultByTheWorker(), new FurnaceOneBackToBurn(),
                new FurnaceRestComesBack());
    }

    /** Slot 0 holds this, and every other storage slot a full stack of stone: only slot 0 can take more. */
    private static Map<Integer, ItemStack> roomOnlyInTheFirst(ItemStack first) {
        Map<Integer, ItemStack> pack = new TreeMap<>();
        pack.put(0, first);
        for (int slot = 1; slot < CompanionPack.STORAGE_SLOTS; slot++) {
            pack.put(slot, new ItemStack(Material.COBBLESTONE, Material.COBBLESTONE.getMaxStackSize()));
        }
        return pack;
    }

    /** A pack that holds nothing the worker's moves touch, so that a refusal has an empty slot to be wrong about. */
    private static Map<Integer, ItemStack> ofStones() {
        return Map.of(0, new ItemStack(Material.COBBLESTONE, 3));
    }

    private static int amount(Map<Material, Integer> places, Material kind) {
        return places.getOrDefault(kind, 0);
    }

    /** A companion with a live record, a worker's call site, and a furnace on its floor. */
    private abstract static class WorkerMoveCheck extends JoinChecks.JoinCheck {
        private final List<String> said = new ArrayList<>();
        private Block furnace;
        private Map<ItemStack, Integer> before = Map.of();
        private Map<Integer, ItemStack> packAfter = Map.of();
        private String notStaged;

        WorkerMoveCheck(int number) {
            super(number);
        }

        /** A furnace beside the companion; taken away at the check's end, its slots emptied first. */
        final void placeFurnace() {
            furnace = floor.middle().add(FURNACE_DX, 0, 0).getBlock();
            furnace.setType(Material.FURNACE);
            ending.onEnd(() -> {
                slots().clear();
                furnace.setType(Material.AIR);
            });
        }

        final FurnaceInventory slots() {
            return ((Furnace) furnace.getState(false)).getInventory();
        }

        final Worker worker() {
            return new Worker(DemoMode.COMPANION_NAME, companion.body(), null, pack(), null,
                    new PlayerOwner(self()), said::add, null);
        }

        final PackStore store() {
            return PackStore.of(pack());
        }

        /** What the worker has said since the case began. */
        final List<String> said() {
            return said;
        }

        final int inResult() {
            ItemStack done = slots().getResult();
            return Items.isNothing(done) ? 0 : done.getAmount();
        }

        final int inSmelting() {
            ItemStack cooking = slots().getSmelting();
            return Items.isNothing(cooking) ? 0 : cooking.getAmount();
        }

        final int inFuel() {
            ItemStack fuel = slots().getFuel();
            return Items.isNothing(fuel) ? 0 : fuel.getAmount();
        }

        /**
         * Pack, beside it, owner's inventory, cursor, ground and furnace (when the scene has one), each piece by its
         * name and data as well as its kind: a named log is not a plain one.
         */
        private Map<ItemStack, Integer> everyWhere() {
            List<ItemStack> all = new ArrayList<>(carried().values());
            all.addAll(beside());
            all.addAll(Arrays.asList(self().getInventory().getContents()));
            all.add(self().getItemOnCursor());
            floor.itemsLying().forEach(item -> all.add(item.getItemStack()));
            if (furnace != null) {
                FurnaceInventory slots = slots();
                all.addAll(Arrays.asList(slots.getSmelting(), slots.getFuel(), slots.getResult()));
            }
            Map<ItemStack, Integer> found = new HashMap<>();
            for (ItemStack item : all) {
                if (!Items.isNothing(item)) {
                    found.merge(item.asOne(), item.getAmount(), Integer::sum);
                }
            }
            return found;
        }

        private static String describe(Map<ItemStack, Integer> places) {
            List<String> lines = new ArrayList<>();
            places.forEach((one, count) -> lines.add(count + " " + one.getType()
                    + (one.hasItemMeta() ? " (with data)" : "")));
            return lines.stream().sorted().toList().toString();
        }

        final Map<Material, Integer> inTheRecord() {
            Reading read = reading();
            return read.record() == null ? Map.of()
                    : ShadowRecordChecks.tally(PlayerRecord.Items.of(read.record()).slots().values());
        }

        /** A scene part that did not come about ends the check as "not staged" at the end of its case. */
        final void staged(boolean holds, String detail) {
            if (!holds && notStaged == null) {
                notStaged = detail;
            }
        }

        final boolean tooHeavy(ItemStack item) {
            return ItemBytes.write(item).length > SMALL_BOUND;
        }

        final void dropOnTheGround(ItemStack stack) {
            Location at = companion.body().getLocation();
            at.getWorld().dropItem(at, stack, dropped -> {
                dropped.setVelocity(new Vector());
                dropped.setPickupDelay(0);
            });
        }

        final void withTheSmallBound() {
            demo.recordBoundTo(login.id(), SMALL_BOUND);
        }

        /**
         * One case, in four steps: the scene is put together and the record follows it; what lies on the ground is
         * dropped and the move made in one call (the owner, who stands near, gets no tick to take it), and what the
         * move left is looked at right then; the record follows the move; then the record and the counts are judged.
         *
         * @param stage the pack and the furnace, and the bound
         * @param place what lies on the ground; made in the call of the move
         * @param move the worker's call
         * @param atOnce what the places hold as the move returns
         * @param later what the record holds once it follows
         */
        final List<Step> aCase(String when, Runnable stage, Runnable place, Runnable move, Runnable atOnce,
                               Runnable later) {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        if (furnace != null) {
                            slots().clear();
                        }
                        said.clear();
                        demo.recordBoundTo(login.id(), RecordBound.BYTES);
                        stage.run();
                    }),
                    until(() -> recordHolds(carried())),
                    doIt(() -> {
                        place.run();
                        before = everyWhere();
                        move.run();
                        atOnce.run();
                        // Counted in this call: the game lights a fuel, merges drops and eats by itself afterwards.
                        Map<ItemStack, Integer> after = everyWhere();
                        expect(before.equals(after), when + ": by name and amount " + describe(before) + " became "
                                + describe(after));
                        packAfter = new TreeMap<>();
                        carried().forEach((slot, item) -> packAfter.put(slot, item.clone()));
                        floor.itemsLying().forEach(item -> item.setPickupDelay(Short.MAX_VALUE));
                    }),
                    until(() -> recordHolds(packAfter)),
                    () -> {
                        expectRecord(when, packAfter);
                        later.run();
                        demo.recordBoundTo(login.id(), RecordBound.BYTES);
                        return notStaged == null ? null : Outcome.fail("not staged: " + notStaged);
                    });
        }

        /**
         * Five of a kind meeting ten in the pack (merged: fifteen in the pack, none left) and meeting room for three
         * (split: 64 in the pack, two left where they lay).
         *
         * @param putFive puts the five where the worker finds them, in the call of the move
         * @param move the worker's call
         * @param left how many are where they lay
         */
        final List<Step> mergedAndSplit(Material kind, Runnable putFive, Runnable move, IntSupplier left) {
            Runnable place = () -> {
                putFive.run();
                staged(left.getAsInt() == 5, "the five " + kind + " do not lie where the worker looks");
            };
            return oneAfterTheOther(
                    aCase("merged", () -> packIs(Map.of(0, new ItemStack(kind, 10))), place, move, () -> {
                        expect(amount(inPack(), kind) == 15, "merged: the pack holds " + amount(inPack(), kind)
                                + " " + kind + ", not 15");
                        expectOneStack("merged", kind, 15);
                        expect(left.getAsInt() == 0, "merged: " + left.getAsInt() + " lie where they lay");
                    }, () -> expect(amount(inTheRecord(), kind) == 15, "merged: the record holds "
                            + amount(inTheRecord(), kind) + " " + kind + ", not 15")),
                    aCase("split", () -> packIs(roomOnlyInTheFirst(new ItemStack(kind, 61))), place, move, () -> {
                        expect(amount(inPack(), kind) == 64, "split: the pack holds " + amount(inPack(), kind)
                                + " " + kind + ", not 64");
                        expect(left.getAsInt() == 2, "split: " + left.getAsInt() + " lie where they lay, not 2");
                    }, () -> expect(amount(inTheRecord(), kind) == 64, "split: the record holds "
                            + amount(inTheRecord(), kind) + " " + kind + ", not 64")));
        }

        /** The refused case's own expectation: the door's line is among the chat sent to the owner exactly once. */
        final void expectToldOnce(String when) {
            long times = player.told().stream().filter(line -> line.endsWith(TOO_HEAVY)).count();
            expect(times == 1, when + ": the owner was told " + times + " times, not once: " + player.told());
        }

        /** All of this kind lies in the pack's first slot: merged, not laid beside it. */
        final void expectOneStack(String when, Material kind, int amount) {
            List<Integer> slots = carried().entrySet().stream()
                    .filter(slot -> slot.getValue().getType() == kind).map(Map.Entry::getKey).toList();
            expect(slots.equals(List.of(0)) && carried().get(0).getAmount() == amount, when + ": " + amount + " " + kind
                    + " are not one stack in the first slot, but in the slots " + slots + " of " + inPack());
        }
    }

    /** The pick-up of a worker: the door at {@code Pickup.take}. */
    private static final class PickupByTheWorker extends WorkerMoveCheck {
        PickupByTheWorker() {
            super(7);
        }

        @Override
        public String id() {
            return "record_pickup_by_the_worker";
        }

        @Override
        public String claim() {
            return "A worker's pick-up of a stack the record's door refuses, of one that merges into the pack's stack"
                    + " and of one of which only a part finds room: the refused stack lies where it lay and the owner"
                    + " is told once, the part that finds no room lies where it lay, and each item is in the pack,"
                    + " the record or on the ground once";
        }

        @Override
        List<Step> script() {
            ItemStack heavy = heavy(Material.PAPER, HEAVY_CHARACTERS, 7);
            ItemStack five = new ItemStack(Material.OAK_LOG, 5);
            Pickup pickup = new Pickup();
            return oneAfterTheOther(
                    List.of(until(this::hasABody)),
                    aCase("refused", () -> {
                        withTheSmallBound();
                        packIs(ofStones());
                    }, () -> {
                        dropOnTheGround(heavy.clone());
                        staged(tooHeavy(heavy), "the paper is not heavier than the bound");
                        staged(amount(onTheGround(), Material.PAPER) == 1, "the paper does not lie there: "
                                + onTheGround());
                    }, () -> {
                        pickup.tick(worker());
                        pickup.tick(worker());
                    }, () -> {
                        expect(amount(onTheGround(), Material.PAPER) == 1, "refused: the paper does not lie where it"
                                + " lay: " + onTheGround() + " on the ground, " + inPack() + " in the pack");
                        expect(amount(inPack(), Material.PAPER) == 0, "refused: the paper is in the pack");
                        expectToldOnce("refused");
                    }, () -> expect(amount(inTheRecord(), Material.PAPER) == 0, "refused: the record holds the paper")),
                    mergedAndSplit(Material.OAK_LOG, () -> dropOnTheGround(five.clone()),
                            () -> pickup.tick(worker()), () -> amount(onTheGround(), Material.OAK_LOG)),
                    List.of(() -> verdict("refused, merged and split: pack " + inPack() + ", record "
                            + inTheRecord() + ", ground " + onTheGround())));
        }
    }

    /** What a worker takes out of the furnace's result slot: the door at {@code SmeltErrand.collect}. */
    private static final class FurnaceResultByTheWorker extends WorkerMoveCheck {
        private final SmeltErrand errand = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                FuelRule.asTheOwnerGaveIt());
        private final boolean[] took = new boolean[2];

        FurnaceResultByTheWorker() {
            super(8);
        }

        @Override
        public String id() {
            return "record_furnace_result_by_the_worker";
        }

        @Override
        public String claim() {
            return "A worker's taking of the furnace's result that the record's door refuses, that merges into the"
                    + " pack's stack, and of which only a part finds room: the refused stack stays in the furnace and"
                    + " the owner is told once, the part that finds no room stays in the furnace, and each item is in"
                    + " the pack, the record or the furnace once";
        }

        private void collectsTwice() {
            took[0] = errand.collect(worker(), slots(), store());
            took[1] = errand.collect(worker(), slots(), store());
        }

        @Override
        List<Step> script() {
            ItemStack heavy = heavy(Material.CHARCOAL, HEAVY_CHARACTERS, 8);
            return oneAfterTheOther(
                    List.of(doIt(this::placeFurnace), until(this::hasABody)),
                    aCase("refused", () -> {
                        withTheSmallBound();
                        packIs(ofStones());
                        slots().setResult(heavy.clone());
                        staged(tooHeavy(heavy), "the charcoal is not heavier than the bound");
                        staged(inResult() == 1, "the result slot does not hold the charcoal");
                    }, () -> { }, this::collectsTwice, () -> {
                        expect(!took[0] && !took[1], "refused: collect said the pack took it all");
                        expect(heavy.equals(slots().getResult()), "refused: the result is " + slots().getResult()
                                + ", not what it was");
                        expect(amount(inPack(), Material.CHARCOAL) == 0, "refused: the charcoal is in the pack");
                        expectToldOnce("refused");
                    }, () -> expect(amount(inTheRecord(), Material.CHARCOAL) == 0,
                            "refused: the record holds the charcoal")),
                    mergedAndSplit(Material.CHARCOAL, () -> slots().setResult(new ItemStack(Material.CHARCOAL, 5)),
                            () -> errand.collect(worker(), slots(), store()), this::inResult),
                    List.of(() -> verdict("refused, merged and split: pack " + inPack() + ", record "
                            + inTheRecord() + ", furnace result " + inResult())));
        }
    }

    /**
     * The one piece a worker takes back out of the furnace to burn: the door at
     * {@code SmeltErrand.takeBackOneToBurn}, reached through {@code feed}. What the job does after it (it ends with "no
     * fuel" and asks for the whole input) is {@link FurnaceRestComesBack}'s.
     */
    private static final class FurnaceOneBackToBurn extends WorkerMoveCheck {
        private final SmeltErrand errand = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                FuelRule.asTheOwnerGaveIt());
        private final boolean[] fed = new boolean[2];

        FurnaceOneBackToBurn() {
            super(9);
        }

        @Override
        public String id() {
            return "record_furnace_one_back_to_burn";
        }

        @Override
        public String claim() {
            return "A worker with no fuel in its pack, whose furnace holds a log that the record's door refuses: the"
                    + " log stays in the furnace and the owner is told once; one that is let in comes back with its"
                    + " name and is the last to cook, and one of three is burnt as the fuel: each item is in the"
                    + " pack, the record or the furnace once";
        }

        private void feeds(int times) {
            for (int time = 0; time < times; time++) {
                fed[time] = errand.feed(worker(), slots(), store());
            }
        }

        @Override
        List<Step> script() {
            ItemStack heavy = heavy(Material.OAK_LOG, HEAVY_CHARACTERS, 9);
            ItemStack named = JoinChecks.named(Material.OAK_LOG, KEEPSAKE);
            return oneAfterTheOther(
                    List.of(doIt(() -> {
                        placeFurnace();
                    }), until(this::hasABody), doIt(() -> {
                        // The errand has to know what it smelts: decided with a log in the pack, as the job does.
                        packIs(Map.of(0, new ItemStack(Material.OAK_LOG, 2)));
                        staged(errand.decide(worker()), "the errand found no furnace or nothing to smelt");
                    })),
                    aCase("refused", () -> {
                        withTheSmallBound();
                        packIs(ofStones());
                        slots().setSmelting(heavy.clone());
                        staged(tooHeavy(heavy), "the log is not heavier than the bound");
                        staged(inSmelting() == 1, "the furnace's input does not hold the log");
                    }, () -> { }, () -> feeds(2), () -> {
                        expect(!fed[0] && !fed[1], "refused: feed said it fed the fire");
                        expect(heavy.equals(slots().getSmelting()), "refused: the input is " + slots().getSmelting()
                                + ", not what it was");
                        expect(amount(inPack(), Material.OAK_LOG) == 0, "refused: the log is in the pack");
                        expectToldOnce("refused");
                    }, () -> expect(amount(inTheRecord(), Material.OAK_LOG) == 0, "refused: the record holds the log")),
                    aCase("last to cook", () -> {
                        packIs(ofStones());
                        slots().setSmelting(named.clone());
                        staged(inSmelting() == 1, "the furnace's input does not hold the named log");
                    }, () -> { }, () -> feeds(1), () -> {
                        expect(inSmelting() == 0, "last to cook: " + inSmelting() + " logs are still in the furnace");
                        expect(carried().values().stream().anyMatch(item -> item.isSimilar(named)
                                && item.getAmount() == 1), "last to cook: the log is not in the pack with its name: "
                                + carried());
                    }, () -> expect(inTheRecord().getOrDefault(Material.OAK_LOG, 0) == 1,
                            "last to cook: the record holds " + inTheRecord() + ", not a log")),
                    aCase("three, one burnt", () -> {
                        packIs(ofStones());
                        slots().setSmelting(new ItemStack(Material.OAK_LOG, 3));
                        staged(inSmelting() == 3, "the furnace's input does not hold the three logs");
                    }, () -> { }, () -> feeds(1), () -> {
                        expect(fed[0], "three: feed said it did not feed the fire");
                        expect(inSmelting() == 2 && inFuel() == 1, "three: the furnace holds " + inSmelting()
                                + " to cook and " + inFuel() + " as fuel, not 2 and 1");
                        expect(amount(inPack(), Material.OAK_LOG) == 0, "three: a log is in the pack");
                    }, () -> expect(amount(inTheRecord(), Material.OAK_LOG) == 0,
                            "three: the record holds a log")),
                    List.of(() -> verdict("refused, last to cook and one of three: pack " + inPack() + ", record "
                            + inTheRecord() + ", furnace " + inSmelting() + " and " + inFuel())));
        }
    }

    /** The whole input that comes back when nothing is left to burn: the door at {@code SmeltErrand.runOutOfFuel}. */
    private static final class FurnaceRestComesBack extends WorkerMoveCheck {
        private final SmeltErrand errand = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                FuelRule.asTheOwnerGaveIt());

        FurnaceRestComesBack() {
            super(71);
        }

        @Override
        public String id() {
            return "record_furnace_rest_comes_back";
        }

        @Override
        public String claim() {
            return "A worker with no fuel left, whose furnace still holds logs that were not cooked: logs the record's"
                    + " door refuses stay in the furnace, and the line says where; logs that merge come back, and of"
                    + " logs of which only a part finds room the rest stays: each item is in the pack, the record or"
                    + " the furnace once";
        }

        @Override
        List<Step> script() {
            ItemStack heavy = heavy(Material.OAK_LOG, HEAVY_CHARACTERS, 71);
            return oneAfterTheOther(
                    List.of(doIt(this::placeFurnace), until(this::hasABody)),
                    aCase("refused", () -> {
                        withTheSmallBound();
                        packIs(ofStones());
                        slots().setSmelting(heavy.clone());
                        staged(tooHeavy(heavy), "the log is not heavier than the bound");
                        staged(inSmelting() == 1, "the furnace's input does not hold the log");
                    }, () -> { }, () -> errand.runOutOfFuel(worker(), slots(), store()), () -> {
                        expect(heavy.equals(slots().getSmelting()), "refused: the input is " + slots().getSmelting()
                                + ", not what it was");
                        expect(amount(inPack(), Material.OAK_LOG) == 0, "refused: the log is in the pack");
                        expect(said().stream().filter(line -> line.contains("stay in the furnace")).count() == 1,
                                "refused: the line that says where it stays was not said once: " + said());
                        expectToldOnce("refused");
                    }, () -> expect(amount(inTheRecord(), Material.OAK_LOG) == 0, "refused: the record holds the log")),
                    mergedAndSplit(Material.OAK_LOG, () -> slots().setSmelting(new ItemStack(Material.OAK_LOG, 5)),
                            () -> errand.runOutOfFuel(worker(), slots(), store()), this::inSmelting),
                    List.of(() -> verdict("refused, merged and split: pack " + inPack() + ", record "
                            + inTheRecord() + ", furnace " + inSmelting())));
        }
    }
}
