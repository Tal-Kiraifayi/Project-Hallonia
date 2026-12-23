package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * An error halfway through a pick-up or a furnace move leaves each item in one place (#269). Staged with a stand-in
 * body and a stand-in furnace slot that throw; the code reads so, and no play has shown it.
 */
final class ItemMoveChecks {
    private static final int WORK_AT = 5;
    private static final String STAGED = "staged for the item-move checks";

    private ItemMoveChecks() {
    }

    static List<Check> all() {
        return List.of(new PickupWhoseAnimationThrows(), new FurnaceSlotThatThrows());
    }

    private static Worker workerOf(DemoCompanion companion, Mannequin body, StandInOwner owner) {
        return new Worker("Ranger", body, null, companion.pack(), null, owner, line -> { }, null);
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
            boolean threw = false;
            try {
                pickup.tick(worker);
            } catch (IllegalStateException thrown) {
                threw = STAGED.equals(thrown.getMessage());
            }
            int packAfter = inPack(companion, "oak_log");
            int groundAfter = onTheGround(real);
            pickup.tick(worker);
            int packAgain = inPack(companion, "oak_log");
            int groundAgain = onTheGround(real);
            boolean pass = threw && packBefore == 0 && groundBefore == LOGS && packAfter == LOGS && groundAfter == 0
                    && packAgain == LOGS && groundAgain == 0 && pickup.taken(Material.OAK_LOG::equals) == LOGS;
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
        private static final int FURNACE_DX = 0;
        private static final int FURNACE_DZ = 2;

        @Override
        public String id() {
            return "smelt_slot_that_throws_leaves_each_item_in_one_place";
        }

        @Override
        public String claim() {
            return "A furnace slot that throws as it is set, when the companion loads it or takes the result out: the"
                    + " error goes out and the pack is as it was; with a slot that works the same move then does all"
                    + " of it";
        }

        @Override
        public int timeoutTicks() {
            return WORK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            PackStore.of(companion.pack()).add(Material.OAK_LOG, LOGS);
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
            boolean loadThrew = threw(() -> errand.load(worker, slots(held, true), store));
            int logsAfterThrow = inPack(companion, "oak_log");
            boolean collectThrew = threw(() -> errand.collect(worker, slots(held, true), store));
            int charcoalAfterThrow = inPack(companion, "charcoal");
            errand.load(worker, slots(held, false), store);
            errand.collect(worker, slots(held, false), store);
            int logsAfter = inPack(companion, "oak_log");
            int charcoalAfter = inPack(companion, "charcoal");
            boolean pass = decided && loadThrew && collectThrew && logsAfterThrow == LOGS && charcoalAfterThrow == 0
                    && logsAfter == 0 && held.get("smelting").getAmount() == LOGS && charcoalAfter == CHARCOAL
                    && held.get("result") == null;
            return verdict(pass, Checks.fmt("decided %b; a slot that throws on load: error out %b, logs in the pack %d"
                            + " (had %d); on taking the result: error out %b, charcoal in the pack %d (had 0); then"
                            + " with a working slot: logs in the pack %d, in the slot %s, charcoal in the pack %d,"
                            + " result left in the slot %s",
                    decided, loadThrew, logsAfterThrow, LOGS, collectThrew, charcoalAfterThrow, logsAfter,
                    held.get("smelting"), charcoalAfter, held.get("result")));
        }

        private static boolean threw(Runnable work) {
            try {
                work.run();
                return false;
            } catch (IllegalStateException thrown) {
                return STAGED.equals(thrown.getMessage());
            }
        }

        /** A furnace's slots held in a map; setting the smelting or the result slot throws when told to. */
        private static FurnaceInventory slots(Map<String, ItemStack> held, boolean throwing) {
            return (FurnaceInventory) Proxy.newProxyInstance(FurnaceInventory.class.getClassLoader(),
                    new Class<?>[] {FurnaceInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "getSmelting" -> held.get("smelting");
                        case "getResult" -> held.get("result");
                        case "setSmelting", "setResult" -> {
                            if (throwing) {
                                throw new IllegalStateException(STAGED);
                            }
                            held.put(method.getName().equals("setResult") ? "result" : "smelting", (ItemStack) args[0]);
                            yield null;
                        }
                        case "equals" -> proxy == args[0];
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "toString" -> "a stand-in furnace";
                        default -> null;
                    });
        }
    }
}
