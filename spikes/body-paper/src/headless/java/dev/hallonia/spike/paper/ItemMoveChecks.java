package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.paper.errand.Pickup;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Worker;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;

/**
 * An error halfway through a pick-up or a furnace move leaves each item in one place (#269, #450). Staged with a
 * stand-in body and a stand-in furnace slot that throw; the code reads so, and no play has shown it.
 */
final class ItemMoveChecks {
    private static final int WORK_AT = 5;
    private static final String STAGED = "staged for the item-move checks";

    private ItemMoveChecks() {
    }

    static List<Check> all() {
        return List.of(new PickupWhoseAnimationThrows(), new FurnaceSlotThatThrows(), new FurnaceFuelThatThrows());
    }

    private static Worker workerOf(DemoCompanion companion, Mannequin body, StandInOwner owner) {
        return new Worker("Ranger", body, null, companion.pack(), null, owner, line -> { }, null);
    }

    /** True if the work threw what the check staged. */
    private static boolean threw(Runnable work) {
        try {
            work.run();
            return false;
        } catch (IllegalStateException thrown) {
            return STAGED.equals(thrown.getMessage());
        }
    }

    private static int inPack(DemoCompanion companion, String id) {
        return PackStore.of(companion.pack()).stock().count(id);
    }

    private static final class PickupWhoseAnimationThrows extends ScriptedCompanionCheck {
        private static final int LOGS = 5;

        @Override
        public String id() {
            return "pickup_animation_that_throws_leaves_each_item_in_one_place";
        }

        @Override
        public String claim() {
            return "A pick-up whose body throws in the pick-up animation: the error goes out, the items are in the pack"
                    + " and no longer on the ground, and the next tick does not take them again";
        }

        @Override
        public int timeoutTicks() {
            return WORK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < WORK_AT) {
                return null;
            }
            Mannequin real = body();
            Mannequin throwing = (Mannequin) Proxy.newProxyInstance(Mannequin.class.getClassLoader(),
                    new Class<?>[] {Mannequin.class}, (proxy, method, args) -> {
                        if (method.getName().equals("playPickupItemAnimation")) {
                            throw new IllegalStateException(STAGED);
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (InvocationTargetException wrapped) {
                            throw wrapped.getCause();
                        }
                    });
            arena.track(arena.world.dropItem(real.getLocation(), new ItemStack(Material.OAK_LOG, LOGS), dropped -> {
                dropped.setVelocity(new Vector());
                dropped.setPickupDelay(0);
            }));
            Worker worker = workerOf(companion, throwing, owner);
            Pickup pickup = new Pickup();
            int packBefore = inPack(companion, "oak_log");
            int groundBefore = onTheGround(real);
            boolean threw = threw(() -> pickup.tick(worker));
            int packAfter = inPack(companion, "oak_log");
            int groundAfter = onTheGround(real);
            boolean threwAgain = threw(() -> pickup.tick(worker));
            int packAgain = inPack(companion, "oak_log");
            int groundAgain = onTheGround(real);
            boolean pass = threw && !threwAgain && packBefore == 0 && groundBefore == LOGS && packAfter == LOGS
                    && groundAfter == 0 && packAgain == LOGS && groundAgain == 0
                    && pickup.taken(Material.OAK_LOG::equals) == LOGS;
            return verdict(pass, Checks.fmt("the error went out: %b; logs in the pack and on the ground: before %d and"
                            + " %d, after the throw %d and %d, after a second tick %d and %d; counted as taken: %d",
                    threw, packBefore, groundBefore, packAfter, groundAfter, packAgain, groundAgain,
                    pickup.taken(Material.OAK_LOG::equals)));
        }

        private static int onTheGround(Mannequin body) {
            return body.getWorld().getNearbyEntitiesByType(Item.class, body.getLocation(), 4.0).stream()
                    .filter(item -> item.isValid() && item.getItemStack().getType() == Material.OAK_LOG)
                    .mapToInt(item -> item.getItemStack().getAmount())
                    .sum();
        }
    }

    private static final class FurnaceSlotThatThrows extends ScriptedCompanionCheck {
        private static final int LOGS = 5;
        private static final int CHARCOAL = 3;
        /** Named items that sit in the first slots of their kind, before the plain ones. */
        private static final int NAMED = 2;
        private static final int FURNACE_DX = 0;
        private static final int FURNACE_DZ = 2;

        @Override
        public String id() {
            return "smelt_slot_that_throws_leaves_each_item_in_one_place";
        }

        @Override
        public String claim() {
            return "A furnace slot that throws as it is set, before or just after the write takes effect, when the"
                    + " companion loads it or takes the result out: the error goes out, the furnace is as it was and"
                    + " every slot of the pack is as it was, named items included (a named log in"
                    + " the first slot when it loads, a named charcoal in an earlier slot than the plain when it"
                    + " collects); with a slot that works the same move then does all of it";
        }

        @Override
        public int timeoutTicks() {
            return WORK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            PackStore store = PackStore.of(companion.pack());
            store.add(named(Material.OAK_LOG));
            store.add(named(Material.CHARCOAL));
            store.add(Material.OAK_LOG, LOGS);
            arena.block(FURNACE_DX, 1, FURNACE_DZ, Material.FURNACE);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < WORK_AT) {
                return null;
            }
            Worker worker = workerOf(companion, body(), owner);
            PackStore store = PackStore.of(companion.pack());
            SmeltErrand errand = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                    FuelRule.asTheOwnerGaveIt());
            boolean decided = errand.decide(worker);
            Map<String, ItemStack> held = new HashMap<>();
            held.put("result", new ItemStack(Material.CHARCOAL, CHARCOAL));
            List<ItemStack> before = slotsOf(companion);
            boolean loadThrew = threw(() -> errand.load(worker, slots(held, SlotWrite.REFUSED), store));
            boolean loadUndone = slotsOf(companion).equals(before);
            boolean collectThrew = threw(() -> errand.collect(worker, slots(held, SlotWrite.REFUSED), store));
            boolean collectUndone = slotsOf(companion).equals(before);
            boolean lateThrew = threw(() -> errand.load(worker, slots(held, SlotWrite.DONE_THEN_THROWS), store));
            boolean lateUndone = slotsOf(companion).equals(before) && held.get("smelting") == null;
            lateThrew &= threw(() -> errand.collect(worker, slots(held, SlotWrite.DONE_THEN_THROWS), store));
            lateUndone &= slotsOf(companion).equals(before) && held.get("result") != null
                    && held.get("result").getAmount() == CHARCOAL;
            errand.load(worker, slots(held, SlotWrite.WORKS), store);
            errand.collect(worker, slots(held, SlotWrite.WORKS), store);
            int logsAfter = inPack(companion, "oak_log");
            int charcoalAfter = inPack(companion, "charcoal");
            boolean pass = decided && loadThrew && loadUndone && collectThrew && collectUndone
                    && lateThrew && lateUndone
                    && logsAfter == 0 && held.get("smelting").getAmount() == LOGS + NAMED
                    && charcoalAfter == CHARCOAL + NAMED && held.get("result") == null;
            return verdict(pass, Checks.fmt("decided %b; a slot that throws on load: error out %b, every pack"
                            + " slot as it was %b; on taking the result: error out %b, every pack slot as it was %b;"
                            + " a slot that throws once it is set: both errors out %b, pack and furnace as they were %b;"
                            + " then with a working slot: logs in the pack %d, in the slot %s, charcoal in the pack %d"
                            + " (had %d named), result left in the slot %s",
                    decided, loadThrew, loadUndone, collectThrew, collectUndone, lateThrew, lateUndone,
                    logsAfter, held.get("smelting"), charcoalAfter, NAMED, held.get("result")));
        }

        private static ItemStack named(Material type) {
            ItemStack item = new ItemStack(type, NAMED);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text("Keepsake"));
            item.setItemMeta(meta);
            return item;
        }
    }

    /** Every carried slot of the pack as a copy, so that a name or an amount that moved shows. */
    private static List<ItemStack> slotsOf(DemoCompanion companion) {
        List<ItemStack> all = new ArrayList<>();
        for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
            ItemStack item = companion.pack().getInventory().getItem(slot);
            all.add(Items.isNothing(item) ? null : item.clone());
        }
        return all;
    }

    /** What setting a stand-in furnace's slot does. */
    private enum SlotWrite { WORKS, REFUSED, DONE_THEN_THROWS }

    /** "smelting" for getSmelting and setSmelting. */
    private static String slotOf(String method) {
        return method.substring("get".length()).toLowerCase(Locale.ROOT);
    }

    /** A furnace's slots held in a map; setting one does what it is told to. */
    private static FurnaceInventory slots(Map<String, ItemStack> held, SlotWrite write) {
        return (FurnaceInventory) Proxy.newProxyInstance(FurnaceInventory.class.getClassLoader(),
                new Class<?>[] {FurnaceInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getSmelting", "getResult", "getFuel" -> held.get(slotOf(method.getName()));
                    case "setSmelting", "setResult", "setFuel" -> {
                        if (write == SlotWrite.REFUSED) {
                            throw new IllegalStateException(STAGED);
                        }
                        held.put(slotOf(method.getName()), (ItemStack) args[0]);
                        if (write == SlotWrite.DONE_THEN_THROWS) {
                            throw new IllegalStateException(STAGED);
                        }
                        yield null;
                    }
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "a stand-in furnace";
                    default -> null;
                });
    }

    /** The three furnace moves beside loading and collecting: the fuel in, a log back out to burn, and all back out. */
    private static final class FurnaceFuelThatThrows extends ScriptedCompanionCheck {
        private static final int LOGS = 5;

        @Override
        public String id() {
            return "smelt_fuel_and_take_back_that_throw_leave_each_item_in_one_place";
        }

        @Override
        public String claim() {
            return "A furnace slot that throws just after its write, as 1 of 2 charcoal goes in for fuel, as 1 of 5"
                    + " logs in the furnace comes back to be burnt, and as the 5 come back with nothing left to burn:"
                    + " each time the error goes out and the pack and the furnace are as they were";
        }

        @Override
        public int timeoutTicks() {
            return WORK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            arena.block(0, 1, 2, Material.FURNACE);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < WORK_AT) {
                return null;
            }
            Worker worker = workerOf(companion, body(), owner);
            PackStore store = PackStore.of(companion.pack());
            store.add(Material.OAK_LOG, LOGS);
            store.add(Material.CHARCOAL, 2);
            SmeltErrand errand = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                    FuelRule.asTheOwnerGaveIt());
            boolean decided = errand.decide(worker);
            Map<String, ItemStack> held = new HashMap<>();
            FurnaceInventory throwing = slots(held, SlotWrite.DONE_THEN_THROWS);
            List<ItemStack> before = slotsOf(companion);
            boolean fuelThrew = threw(() -> errand.feed(worker, throwing, store));
            boolean fuelUndone = slotsOf(companion).equals(before) && Items.isNothing(held.get("fuel"));
            store.take(Material.OAK_LOG, LOGS);
            store.take(Material.CHARCOAL, 2);
            ItemStack all = new ItemStack(Material.OAK_LOG, LOGS);
            held.put("smelting", all.clone());
            List<ItemStack> without = slotsOf(companion);
            boolean backThrew = threw(() -> errand.feed(worker, throwing, store));
            boolean backUndone = slotsOf(companion).equals(without) && all.equals(held.get("smelting"));
            boolean outThrew = threw(() -> errand.runOutOfFuel(worker, throwing, store));
            boolean outUndone = slotsOf(companion).equals(without) && all.equals(held.get("smelting"));
            return verdict(decided && fuelThrew && fuelUndone && backThrew && backUndone && outThrew && outUndone,
                    Checks.fmt("decided %b; fuel: error out %b, all as it was %b; one log back: error out %b, all as it"
                            + " was %b; all logs back: error out %b, all as it was %b", decided, fuelThrew, fuelUndone,
                            backThrew, backUndone, outThrew, outUndone));
        }
    }
}
