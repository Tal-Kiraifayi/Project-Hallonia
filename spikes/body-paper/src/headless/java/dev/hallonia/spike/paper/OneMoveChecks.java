package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Stock;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.util.Vector;

/**
 * An item that moves from one place to another is in one of them at every moment a throw can come, and a part that
 * the target does not take stays where it was or is kept (issue 450). Each check drives the call site itself, with
 * amounts, and names where they matter, compared on both sides, and an inventory, a ground item or a cursor that throws
 * at a write it is told to: before the write takes effect, or after it. The expected values are the issue's ("a home
 * first, then the old place; storage slots only for what is carried"), not read from the code. A check catches whatever
 * the work throws and judges it, so that a broken rule reads as this check's own FAIL. Not yet run on a server in this
 * form: Hypothesis.
 */
final class OneMoveChecks {
    private static final String STAGED = "staged for the one-move checks";
    private static final int WORK_AT = 5;
    private static final String NAME = "Keepsake";

    private OneMoveChecks() {
    }

    static List<Check> all() {
        return List.of(new HandOverThatThrows(), new PickupWithAHeldStack(), new PickupThatThrows(),
                new TidyWithNoRoom(), new TidyThatThrows(), new PackScreenTidyGivesAndKeeps(),
                new HandOverOfTwoPartsThatThrowsAtTheSecond(), new HandOverWhoseUndoThrowsToo(),
                new PickupWhoseUndoThrowsToo(), new TidyWhoseUndoThrowsToo(), new TidyWhoseSecondPieceThrows(),
                new PackScreenTidyWithNobodyToGiveTo(), new TidyWhoseSlotWriteLandsAndThrows(),
                new HandOutWhoseSlotWriteLandsAndThrows(), new ToolBreaksBeforeTheTidying(),
                new PickupWhoseGroundWriteLandsAndThrows(), new KeptPieceWhoseUndoThrowsToo(),
                new ClickWhoseCursorThrows(), new PackScreenTidyWhoseOwnersUndoThrowsToo(), new CraftThatThrows());
    }

    /** One object for a write that throws and for its undo that throws too. */
    private static final IllegalStateException SAME = new IllegalStateException(STAGED + ", one object");

    /** A pack whose inventory throws once, at the write of this number (counted from arming) to a carried slot. */
    private static CompanionPack throwingPack(boolean[] armed, int[] writes, int throwAt) {
        return throwingPack(armed, writes, throwAt, false);
    }

    /**
     * As above; with {@code stayDown} every carried write from that one on throws the one object {@link #SAME}, the
     * undo's among them. Without it a new exception is thrown once.
     */
    private static CompanionPack throwingPack(boolean[] armed, int[] writes, int throwAt, boolean stayDown) {
        return new CompanionPack("Ranger", real -> (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                new Class<?>[] {Inventory.class}, (proxy, method, args) -> {
                    boolean carried = method.getName().equals("setItem") && (int) args[0] < CompanionPack.STORAGE_SLOTS;
                    if (armed[0] && carried && stayDown && ++writes[0] >= throwAt) {
                        throw SAME;
                    }
                    if (armed[0] && carried && !stayDown && ++writes[0] == throwAt) {
                        throw new IllegalStateException(STAGED);
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException wrapped) {
                        throw wrapped.getCause();
                    }
                }));
    }

    private static List<ItemStack> slotsOf(Inventory inventory, int count) {
        List<ItemStack> all = new ArrayList<>();
        for (int slot = 0; slot < count; slot++) {
            ItemStack item = inventory.getItem(slot);
            all.add(Items.isNothing(item) ? null : item.clone());
        }
        return all;
    }

    private static void fillStorage(Inventory inventory) {
        for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
            inventory.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
        }
    }

    /** What the work threw, whatever it was; null if it did not. */
    private static RuntimeException thrownBy(Runnable work) {
        try {
            work.run();
            return null;
        } catch (RuntimeException thrown) {
            return thrown;
        }
    }

    /** True if the work threw what the check staged, and that itself, not the failure of an undo. */
    private static boolean threw(Runnable work) {
        RuntimeException thrown = thrownBy(work);
        return thrown != null && STAGED.equals(thrown.getMessage());
    }

    /** True if the work ended in {@link GiveBack.UndoFailed}, the one object behind the move's throw and the undo's. */
    private static boolean undoFailed(Runnable work) {
        return thrownBy(work) instanceof GiveBack.UndoFailed failed && failed.getCause() == SAME
                && failed.undoThrew().getCause() == SAME;
    }

    /** The real one in everything but the methods named, which are answered as given. */
    private static <T> T standIn(Class<T> type, T real, Map<String, Function<Object[], Object>> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Function<Object[], Object> answer = answers.get(method.getName());
            if (answer != null) {
                return answer.apply(args);
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException wrapped) {
                throw wrapped.getCause();
            }
        }));
    }

    /** A pack whose next write to this slot, once armed, takes effect and then throws; the writes after it work. */
    private static CompanionPack packThatThrowsAfterWriting(int slot, boolean[] armed) {
        return new CompanionPack("Ranger", real -> standIn(Inventory.class, real, Map.of("setItem", args -> {
            real.setItem((int) args[0], (ItemStack) args[1]);
            if (armed[0] && (int) args[0] == slot) {
                armed[0] = false;
                throw new IllegalStateException(STAGED);
            }
            return null;
        })));
    }

    /** While armed, {@code addItem} takes effect and throws, and no slot can be put back: all with the one object. */
    private static Inventory thatCannotBePutBack(Inventory real, boolean[] armed) {
        return standIn(Inventory.class, real, Map.of("addItem", args -> {
            Object noRoom = real.addItem((ItemStack[]) args[0]);
            if (armed[0]) {
                throw SAME;
            }
            return noRoom;
        }, "setItem", args -> {
            if (armed[0]) {
                throw SAME;
            }
            real.setItem((int) args[0], (ItemStack) args[1]);
            return null;
        }));
    }

    /** An owner's 36 slots with room for so many snowballs only: stone in all but the last. */
    private static Inventory withRoomForSnowballs(int room) {
        Inventory carried = Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS);
        fillStorage(carried);
        carried.setItem(CompanionPack.STORAGE_SLOTS - 1, new ItemStack(Material.SNOWBALL, 16 - room));
        return carried;
    }

    /** How many of a kind a slot holds; 0 for an empty slot, a marker or another kind. */
    private static int amountAt(Inventory inventory, int slot, Material type) {
        ItemStack item = inventory.getItem(slot);
        return Items.isNothing(item) || item.getType() != type ? 0 : item.getAmount();
    }

    private static int amountIn(List<ItemStack> items, Material type) {
        return items.stream().filter(item -> item.getType() == type).mapToInt(ItemStack::getAmount).sum();
    }

    /** How many of a kind lie within 4 blocks of the body. */
    private static int onTheGround(Mannequin body, Material type) {
        return amountIn(body.getWorld().getNearbyEntitiesByType(Item.class, body.getLocation(), 4.0).stream()
                .filter(Item::isValid).map(Item::getItemStack).toList(), type);
    }

    private static Item dropLogs(Arena arena, Mannequin body, int amount) {
        return arena.track(arena.world.dropItem(body.getLocation(), new ItemStack(Material.OAK_LOG, amount), dropped -> {
            dropped.setVelocity(new Vector());
            dropped.setPickupDelay(0);
        }));
    }

    private static Worker workerOf(Mannequin body, CompanionPack pack, Owner owner, List<String> said) {
        return new Worker("Ranger", body, null, pack, null, owner, said::add, null);
    }

    private static int amountOf(Inventory inventory, int slots, Material type) {
        int amount = 0;
        for (int slot = 0; slot < slots; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (!Items.isNothing(item) && item.getType() == type) {
                amount += item.getAmount();
            }
        }
        return amount;
    }

    private abstract static class OnceCheck implements Check {
        @Override
        public int timeoutTicks() {
            return 10;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public final Outcome tick(Arena arena, int tick) {
            return run(arena);
        }

        abstract Outcome run(Arena arena);

        static Outcome verdict(boolean pass, String detail) {
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /** A check of one moment, beside a companion that stands there. */
    private abstract static class OnceWithACompanion extends ScriptedCompanionCheck {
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
            return tick < WORK_AT ? null : run(arena);
        }

        abstract Outcome run(Arena arena);
    }

    private static final class HandOverThatThrows extends OnceCheck {
        @Override
        public String id() {
            return "request_hand_over_whose_pack_throws_leaves_the_items_in_the_trade_slots";
        }

        @Override
        public String claim() {
            return "A named plank handed over on the request screen to a pack that throws as the plank is written: the"
                    + " error goes out, the trade slot still holds the named plank, and the pack is as it was";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 1);
            // A stick needs two planks: one from the pack, as CraftChecks has it, and the named one from the owner.
            pack.getInventory().setItem(0, new ItemStack(Material.OAK_PLANKS));
            Stock ownerCarries = new Stock();
            ownerCarries.add("oak_planks", 1);
            RequestMenu menu = RequestMenu.of("Ranger", pack, ownerCarries, RecipeBook.ofServer());
            Inventory tradeSlots = Bukkit.createInventory(null, 9);
            ItemStack plank = new ItemStack(Material.OAK_PLANKS);
            plank.editMeta(meta -> meta.customName(Component.text(NAME)));
            tradeSlots.setItem(0, plank);
            List<ItemStack> slotsBefore = slotsOf(tradeSlots, 9);
            List<ItemStack> packBefore = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS);
            armed[0] = true;
            boolean threw = threw(() -> menu.handOver(Material.STICK, tradeSlots, pack));
            armed[0] = false;
            boolean slotsSame = slotsOf(tradeSlots, 9).equals(slotsBefore);
            boolean packSame = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS).equals(packBefore);
            return verdict(threw && slotsSame && packSame, Checks.fmt("the error went out: %b; trade slots as they were"
                    + " (name, amount, metadata): %b; pack as it was: %b; trade slot 0 now %s", threw, slotsSame,
                    packSame, tradeSlots.getItem(0)));
        }
    }

    private static final class PickupWithAHeldStack extends ScriptedCompanionCheck {
        @Override
        public String id() {
            return "pickup_with_room_for_part_takes_that_part_and_leaves_the_held_stack_alone";
        }

        @Override
        public String claim() {
            return "5 logs on the ground, the carried slots full but room for 3 logs, and 10 logs in the main hand: 3"
                    + " go to the carried slots, 2 stay on the ground, the main hand still holds 10";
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
            Inventory pack = companion.pack().getInventory();
            fillStorage(pack);
            pack.setItem(0, new ItemStack(Material.OAK_LOG, 61));
            pack.setItem(40, new ItemStack(Material.OAK_LOG, 10));
            Mannequin real = body();
            arena.track(arena.world.dropItem(real.getLocation(), new ItemStack(Material.OAK_LOG, 5), dropped -> {
                dropped.setVelocity(new Vector());
                dropped.setPickupDelay(0);
            }));
            Worker worker = new Worker("Ranger", real, null, companion.pack(), null, owner, line -> { }, null);
            new Pickup().tick(worker);
            int inCarried = PackStore.of(companion.pack()).stock().count("oak_log");
            int inHand = pack.getItem(40).getAmount();
            int onGround = real.getWorld().getNearbyEntitiesByType(Item.class, real.getLocation(), 4.0).stream()
                    .filter(item -> item.isValid() && item.getItemStack().getType() == Material.OAK_LOG)
                    .mapToInt(item -> item.getItemStack().getAmount()).sum();
            boolean pass = inCarried == 64 && inHand == 10 && onGround == 2;
            return verdict(pass, Checks.fmt("logs in the carried slots %d (wanted 64), in the main hand %d (wanted 10),"
                    + " on the ground %d (wanted 2)", inCarried, inHand, onGround));
        }
    }

    private static final class PickupThatThrows extends ScriptedCompanionCheck {
        @Override
        public String id() {
            return "pickup_whose_pack_throws_half_way_leaves_every_log_on_the_ground_only";
        }

        @Override
        public String claim() {
            return "5 logs on the ground and a pack with room for 3 in each of two stacks, which throws at the second"
                    + " write:"
                    + " the error goes out, the pack is as it was, and the 5 are still on the ground";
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
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 2);
            fillStorage(pack.getInventory());
            // 61 of 64 twice: room for 3 in each, so that 5 logs are two writes and the second throws.
            pack.getInventory().setItem(0, new ItemStack(Material.OAK_LOG, 61));
            pack.getInventory().setItem(1, new ItemStack(Material.OAK_LOG, 61));
            Mannequin real = body();
            arena.track(arena.world.dropItem(real.getLocation(), new ItemStack(Material.OAK_LOG, 5), dropped -> {
                dropped.setVelocity(new Vector());
                dropped.setPickupDelay(0);
            }));
            Worker worker = new Worker("Ranger", real, null, pack, null, owner, line -> { }, null);
            List<ItemStack> before = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS);
            armed[0] = true;
            boolean threw = threw(() -> new Pickup().tick(worker));
            armed[0] = false;
            boolean packSame = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS).equals(before);
            int onGround = real.getWorld().getNearbyEntitiesByType(Item.class, real.getLocation(), 4.0).stream()
                    .filter(item -> item.isValid() && item.getItemStack().getType() == Material.OAK_LOG)
                    .mapToInt(item -> item.getItemStack().getAmount()).sum();
            return verdict(threw && packSame && onGround == 5, Checks.fmt("the error went out: %b; pack as it was:"
                    + " %b; logs on the ground %d (wanted 5)", threw, packSame, onGround));
        }
    }

    private static final class TidyWithNoRoom extends OnceCheck {
        @Override
        public String id() {
            return "tidy_gives_a_misplaced_piece_a_carried_slot_or_leaves_what_found_none";
        }

        @Override
        public String claim() {
            return "A piece in the wrong worn slot with the carried slots full and no free slot of its own stays there,"
                    + " whole, and that slot is named; 8 snowballs there with room for 3: 3 in a carried stack, 5 still"
                    + " in the slot, the main hand's stack of 4 snowballs untouched";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack full = new CompanionPack("Ranger");
            fillStorage(full.getInventory());
            full.getInventory().setItem(36, new ItemStack(Material.DIAMOND_BOOTS));
            full.getInventory().setItem(39, new ItemStack(Material.IRON_BOOTS));
            List<Integer> stayed = full.tidy();
            boolean whole = stayed.equals(List.of(36)) && amountAt(full.getInventory(), 36, Material.DIAMOND_BOOTS) == 1
                    && amountAt(full.getInventory(), 39, Material.IRON_BOOTS) == 1;
            CompanionPack part = new CompanionPack("Ranger");
            Inventory slots = part.getInventory();
            fillStorage(slots);
            slots.setItem(0, new ItemStack(Material.SNOWBALL, 13));
            slots.setItem(38, new ItemStack(Material.SNOWBALL, 8));
            slots.setItem(40, new ItemStack(Material.SNOWBALL, 4));
            List<Integer> restIn = part.tidy();
            boolean partRight = restIn.equals(List.of(38)) && amountAt(slots, 0, Material.SNOWBALL) == 16
                    && amountAt(slots, 38, Material.SNOWBALL) == 5 && amountAt(slots, 40, Material.SNOWBALL) == 4;
            return verdict(whole && partRight, Checks.fmt("the boots stayed whole in their slot: %b (slots named %s);"
                    + " snowballs: carried %d (wanted 16), in the slot %d (wanted 5), in the main hand %d (wanted 4),"
                    + " slots named %s", whole, stayed, amountAt(slots, 0, Material.SNOWBALL),
                    amountAt(slots, 38, Material.SNOWBALL), amountAt(slots, 40, Material.SNOWBALL), restIn));
        }
    }

    private static final class TidyThatThrows extends OnceCheck {
        @Override
        public String id() {
            return "tidy_whose_pack_throws_half_way_leaves_the_piece_where_it_lay";
        }

        @Override
        public String claim() {
            return "8 snowballs in the chestplate slot, room for 3 in each of two carried stacks, and a pack that"
                    + " throws at the second write: the error goes out, the 8 are still in that slot and both stacks"
                    + " are as they were";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 2);
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(0, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(1, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(37, new ItemStack(Material.SNOWBALL, 8));
            List<ItemStack> before = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6);
            armed[0] = true;
            boolean threw = threw(pack::tidy);
            armed[0] = false;
            boolean same = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6).equals(before);
            return verdict(threw && same, Checks.fmt("the error went out: %b; every carried and worn slot as it was"
                    + " (name, amount, metadata): %b", threw, same));
        }
    }

    private static final class PackScreenTidyGivesAndKeeps extends OnceWithACompanion {
        private KitChecks.RefusesSnowballs refusal;

        @Override
        public String id() {
            return "pack_screen_tidy_gives_what_the_owner_takes_and_keeps_what_the_world_refuses";
        }

        @Override
        public String claim() {
            return "8 snowballs in the helmet slot, room for 3 in the pack and for 2 with the owner, and another plugin"
                    + " refusing the drop: 3 are in the pack, 2 with the owner, 3 kept beside the pack, none on the"
                    + " ground and none in the slot: 8, each once";
        }

        @Override
        public void onThrow(Arena arena) {
            if (refusal != null) {
                HandlerList.unregisterAll(refusal);
            }
        }

        @Override
        Outcome run(Arena arena) {
            Inventory pack = companion.pack().getInventory();
            fillStorage(pack);
            pack.setItem(0, new ItemStack(Material.SNOWBALL, 13));
            pack.setItem(36, new ItemStack(Material.SNOWBALL, 8));
            Inventory carried = withRoomForSnowballs(2);
            owner.carries(carried);
            refusal = new KitChecks.RefusesSnowballs(owner.location());
            Checks.listen(refusal);
            RuntimeException thrown = thrownBy(() -> companion.tidyPackFor(owner, companion.pack().number()));
            HandlerList.unregisterAll(refusal);
            int inPack = amountOf(pack, CompanionPack.STORAGE_SLOTS, Material.SNOWBALL) - 13;
            int withOwner = amountOf(carried, CompanionPack.STORAGE_SLOTS, Material.SNOWBALL) - 14;
            int kept = amountIn(companion.keptForThePack(), Material.SNOWBALL);
            int inSlot = amountAt(pack, 36, Material.SNOWBALL);
            int lying = onTheGround(body(), Material.SNOWBALL);
            return verdict(thrown == null && inPack == 3 && withOwner == 2 && kept == 3 && inSlot == 0 && lying == 0,
                    Checks.fmt("of 8 snowballs: into the pack %d (wanted 3), to the owner %d (wanted 2), kept %d (wanted"
                            + " 3), in the slot %d and on the ground %d (wanted 0); thrown %s", inPack, withOwner, kept,
                            inSlot, lying, thrown));
        }
    }

    private static final class HandOverOfTwoPartsThatThrowsAtTheSecond extends OnceCheck {
        @Override
        public String id() {
            return "request_hand_over_of_two_parts_whose_second_write_throws_puts_both_back";
        }

        @Override
        public String claim() {
            return "A coal and a stick handed over for torches to an empty pack that throws at the write of the second"
                    + " part: the error goes out, both trade slots hold what they held and the pack is empty again, so"
                    + " that the coal is not in both places";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 2);
            Stock ownerCarries = new Stock();
            ownerCarries.add("coal", 1);
            ownerCarries.add("stick", 1);
            RequestMenu menu = RequestMenu.of("Ranger", pack, ownerCarries, RecipeBook.ofServer());
            Inventory tradeSlots = Bukkit.createInventory(null, 9);
            tradeSlots.setItem(0, new ItemStack(Material.COAL));
            tradeSlots.setItem(1, new ItemStack(Material.STICK));
            List<ItemStack> slotsBefore = slotsOf(tradeSlots, 9);
            List<ItemStack> packBefore = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS);
            armed[0] = true;
            boolean threw = threw(() -> menu.handOver(Material.TORCH, tradeSlots, pack));
            armed[0] = false;
            boolean slotsSame = slotsOf(tradeSlots, 9).equals(slotsBefore);
            boolean packSame = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS).equals(packBefore);
            return verdict(threw && slotsSame && packSame, Checks.fmt("the error went out: %b (writes %d); trade"
                    + " slots as they were: %b; pack as it was: %b", threw, writes[0], slotsSame, packSame));
        }
    }

    private static final class HandOverWhoseUndoThrowsToo extends OnceCheck {
        @Override
        public String id() {
            return "request_hand_over_whose_pack_write_and_undo_throw_one_object_says_the_undo_failed";
        }

        @Override
        public String claim() {
            return "A coal and a stick handed over for torches to a pack whose second write, and every write after"
                    + " it, throws the very same exception object: the coal was written and the undo has it to put"
                    + " back, so what goes out is the undo's failure, with that object behind both, not the plain"
                    + " error; and the trade slots, which work, are put back all the same";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 2, true);
            Stock ownerCarries = new Stock();
            ownerCarries.add("coal", 1);
            ownerCarries.add("stick", 1);
            RequestMenu menu = RequestMenu.of("Ranger", pack, ownerCarries, RecipeBook.ofServer());
            Inventory tradeSlots = Bukkit.createInventory(null, 9);
            tradeSlots.setItem(0, new ItemStack(Material.COAL));
            tradeSlots.setItem(1, new ItemStack(Material.STICK));
            armed[0] = true;
            boolean failed = undoFailed(() -> menu.handOver(Material.TORCH, tradeSlots, pack));
            armed[0] = false;
            boolean slotsBack = amountAt(tradeSlots, 0, Material.COAL) == 1
                    && amountAt(tradeSlots, 1, Material.STICK) == 1;
            return verdict(failed && slotsBack, Checks.fmt("the undo's failure went out, with the one object: %b"
                    + " (writes %d); trade slots as they were: %b", failed, writes[0], slotsBack));
        }
    }

    private static final class PickupWhoseUndoThrowsToo extends ScriptedCompanionCheck {
        @Override
        public String id() {
            return "pickup_whose_pack_write_and_undo_throw_one_object_says_the_undo_failed";
        }

        @Override
        public String claim() {
            return "5 logs on the ground and a pack with room for 3 in each of two stacks whose second write and undo"
                    + " throw the very same object: the undo's failure goes out, the 5 logs are still on the ground, the"
                    + " log says what is not known, and the next tick, with a pack that works, does not take them again";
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
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 2, true);
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(0, new ItemStack(Material.OAK_LOG, 61));
            pack.getInventory().setItem(1, new ItemStack(Material.OAK_LOG, 61));
            Mannequin real = body();
            arena.track(arena.world.dropItem(real.getLocation(), new ItemStack(Material.OAK_LOG, 5), dropped -> {
                dropped.setVelocity(new Vector());
                dropped.setPickupDelay(0);
            }));
            List<String> lines = new ArrayList<>();
            Worker worker = workerOf(real, pack, owner, lines);
            Pickup pickup = new Pickup();
            armed[0] = true;
            boolean failed = undoFailed(() -> pickup.tick(worker));
            armed[0] = false;
            int inPack = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            RuntimeException again = thrownBy(() -> pickup.tick(worker));
            int inPackAgain = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            boolean told = lines.size() == 1 && lines.getFirst().contains("OAK_LOG x 5");
            int onGround = real.getWorld().getNearbyEntitiesByType(Item.class, real.getLocation(), 4.0).stream()
                    .filter(item -> item.isValid() && item.getItemStack().getType() == Material.OAK_LOG)
                    .mapToInt(item -> item.getItemStack().getAmount()).sum();
            boolean leftAlone = again == null && inPackAgain == inPack;
            return verdict(failed && onGround == 5 && leftAlone && told, Checks.fmt("the undo's failure went out, with"
                    + " the one object: %b (writes %d); logs on the ground %d (wanted 5); not taken again: %b (%d in the"
                    + " pack, then %d); the log %s", failed, writes[0], onGround, leftAlone, inPack, inPackAgain,
                    lines));
        }
    }

    private static final class TidyWhoseUndoThrowsToo extends OnceCheck {
        @Override
        public String id() {
            return "tidy_whose_pack_write_and_undo_throw_one_object_says_the_undo_failed";
        }

        @Override
        public String claim() {
            return "8 snowballs in the chestplate slot, room for 3 in each of two carried stacks, and a pack whose"
                    + " second write and undo throw the very same object: the undo's failure goes out and the 8 are"
                    + " still in their slot";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 2, true);
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(0, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(1, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(37, new ItemStack(Material.SNOWBALL, 8));
            armed[0] = true;
            boolean failed = undoFailed(pack::tidy);
            armed[0] = false;
            int inSlot = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6, Material.SNOWBALL)
                    - amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.SNOWBALL);
            return verdict(failed && inSlot == 8, Checks.fmt("the undo's failure went out, with the one object: %b"
                    + " (writes %d); snowballs in the worn slots %d (wanted 8)", failed, writes[0], inSlot));
        }
    }

    private static final class TidyWhoseSecondPieceThrows extends OnceCheck {
        @Override
        public String id() {
            return "tidy_whose_second_piece_throws_leaves_what_found_no_room_in_its_slot";
        }

        @Override
        public String claim() {
            return "8 snowballs in the helmet slot with room for 3, and 4 logs in the chestplate slot whose write"
                    + " throws: the error goes out, 3 snowballs are in the pack and 5 in their slot, 8 in all, and the 4"
                    + " logs are in theirs";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            CompanionPack pack = throwingPack(armed, new int[] {0}, 2);
            Inventory slots = pack.getInventory();
            fillStorage(slots);
            slots.setItem(0, new ItemStack(Material.SNOWBALL, 13));
            slots.setItem(1, new ItemStack(Material.OAK_LOG, 61));
            slots.setItem(36, new ItemStack(Material.SNOWBALL, 8));
            slots.setItem(37, new ItemStack(Material.OAK_LOG, 4));
            armed[0] = true;
            boolean threw = threw(pack::tidy);
            armed[0] = false;
            int carried = amountAt(slots, 0, Material.SNOWBALL);
            int inSlot = amountAt(slots, 36, Material.SNOWBALL);
            int logs = amountAt(slots, 37, Material.OAK_LOG);
            int carriedLogs = amountAt(slots, 1, Material.OAK_LOG);
            return verdict(threw && carried == 16 && inSlot == 5 && logs == 4 && carriedLogs == 61,
                    Checks.fmt("the error went out: %b; snowballs in the carried stack %d (wanted 16), in the helmet"
                            + " slot %d (wanted 5), logs in the chestplate slot %d (wanted 4), carried %d (wanted 61)",
                            threw, carried, inSlot, logs, carriedLogs));
        }
    }

    private static final class PackScreenTidyWithNobodyToGiveTo extends OnceWithACompanion {
        @Override
        public String id() {
            return "pack_screen_tidy_with_nobody_to_give_to_leaves_the_piece_in_its_slot";
        }

        @Override
        public String claim() {
            return "8 snowballs in the helmet slot and a full pack: the tidying of a click made before the companion"
                    + " left and came back touches nothing, and one for a viewer who is not a player leaves the 8 in"
                    + " their slot; the owner, with room for all, is given none";
        }

        @Override
        Outcome run(Arena arena) {
            Inventory pack = companion.pack().getInventory();
            fillStorage(pack);
            pack.setItem(36, new ItemStack(Material.SNOWBALL, 8));
            Inventory carried = Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS);
            owner.carries(carried);
            RuntimeException old = thrownBy(() -> companion.tidyPackFor(owner, companion.pack().number() - 1));
            int afterOld = amountAt(pack, 36, Material.SNOWBALL);
            RuntimeException nobody = thrownBy(() -> companion.tidyPackFor(null, companion.pack().number()));
            int afterNobody = amountAt(pack, 36, Material.SNOWBALL);
            int elsewhere = amountOf(carried, CompanionPack.STORAGE_SLOTS, Material.SNOWBALL)
                    + amountIn(companion.keptForThePack(), Material.SNOWBALL) + onTheGround(body(), Material.SNOWBALL);
            return verdict(old == null && nobody == null && afterOld == 8 && afterNobody == 8 && elsewhere == 0,
                    Checks.fmt("snowballs in the slot after the old tidying %d and after one with nobody to give to %d"
                            + " (wanted 8 each); with the owner, kept or on the ground %d (wanted 0); thrown %s, %s",
                            afterOld, afterNobody, elsewhere, old, nobody));
        }
    }

    private static final class TidyWhoseSlotWriteLandsAndThrows extends OnceCheck {
        @Override
        public String id() {
            return "tidy_whose_slot_write_takes_effect_and_throws_puts_every_slot_back";
        }

        @Override
        public String claim() {
            return "8 snowballs in the chestplate slot, room for 3 in the pack, and a pack that throws just after the"
                    + " chestplate slot was lowered to 5: the error goes out, the slot holds 8 again and the pack is as"
                    + " it was; likewise a helmet in the boots slot whose own slot throws just after it took it";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            CompanionPack pack = packThatThrowsAfterWriting(37, armed);
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(0, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(37, new ItemStack(Material.SNOWBALL, 8));
            List<ItemStack> before = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6);
            armed[0] = true;
            boolean threw = threw(pack::tidy);
            boolean same = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6).equals(before);
            boolean[] armedToo = {false};
            CompanionPack wearing = packThatThrowsAfterWriting(36, armedToo);
            wearing.getInventory().setItem(39, new ItemStack(Material.IRON_HELMET));
            armedToo[0] = true;
            boolean helmetThrew = threw(wearing::tidy);
            int inBoots = amountAt(wearing.getInventory(), 39, Material.IRON_HELMET);
            int inHelmet = amountAt(wearing.getInventory(), 36, Material.IRON_HELMET);
            return verdict(threw && same && helmetThrew && inBoots == 1 && inHelmet == 0, Checks.fmt("the error went"
                    + " out: %b; every carried and worn slot as it was: %b, snowballs in the chestplate slot %d (wanted"
                    + " 8); a helmet's error went out: %b, helmets in the boots slot %d (wanted 1), in their own %d"
                    + " (wanted 0)", threw, same, amountAt(pack.getInventory(), 37, Material.SNOWBALL), helmetThrew,
                    inBoots, inHelmet));
        }
    }

    private static final class HandOutWhoseSlotWriteLandsAndThrows extends OnceCheck {
        @Override
        public String id() {
            return "hand_out_whose_slot_write_takes_effect_and_throws_gives_nothing_out";
        }

        @Override
        public String claim() {
            return "8 snowballs to be handed out of the helmet slot, which throws just after it was emptied: the error"
                    + " goes out, the 8 are in the slot again and nobody was given any; once the slot works, the 8 are"
                    + " given once and the slot is empty";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            CompanionPack pack = packThatThrowsAfterWriting(36, armed);
            pack.getInventory().setItem(36, new ItemStack(Material.SNOWBALL, 8));
            List<ItemStack> given = new ArrayList<>();
            armed[0] = true;
            boolean threw = threw(() -> pack.handOut(36, given::add));
            int inSlot = amountAt(pack.getInventory(), 36, Material.SNOWBALL);
            int givenThen = amountIn(given, Material.SNOWBALL);
            RuntimeException again = thrownBy(() -> pack.handOut(36, given::add));
            int givenAtLast = amountIn(given, Material.SNOWBALL);
            boolean emptied = CompanionPack.isMarker(pack.getInventory().getItem(36));
            return verdict(threw && inSlot == 8 && givenThen == 0 && again == null && givenAtLast == 8 && emptied,
                    Checks.fmt("the error went out: %b; in the slot %d (wanted 8), given %d (wanted 0); with a slot that"
                            + " works given %d (wanted 8), the slot empty %b, thrown %s", threw, inSlot, givenThen,
                            givenAtLast, emptied, again));
        }
    }

    private static final class ToolBreaksBeforeTheTidying extends OnceWithACompanion {
        @Override
        public String id() {
            return "tool_that_breaks_before_the_tidying_leaves_a_misplaced_piece_in_its_slot";
        }

        @Override
        public String claim() {
            return "8 snowballs just put in the helmet slot, a full pack, and the axe in the main hand breaking before"
                    + " the tick that tidies: the 8 are still in the helmet slot, for that tidying to give back, and the"
                    + " main hand has its empty marker";
        }

        @Override
        Outcome run(Arena arena) {
            Inventory pack = companion.pack().getInventory();
            fillStorage(pack);
            pack.setItem(36, new ItemStack(Material.SNOWBALL, 8));
            ItemStack axe = new ItemStack(Material.IRON_AXE);
            axe.editMeta(Damageable.class, meta -> meta.setDamage(Material.IRON_AXE.getMaxDurability() - 1));
            pack.setItem(40, axe);
            List<String> lines = new ArrayList<>();
            RuntimeException thrown = thrownBy(() -> Toolbelt.wear(workerOf(body(), companion.pack(), owner, lines),
                    pack.getItem(40), 2.0F));
            int inSlot = amountAt(pack, 36, Material.SNOWBALL);
            boolean marked = CompanionPack.isMarker(pack.getItem(40));
            return verdict(thrown == null && lines.equals(List.of("its iron_axe broke")) && inSlot == 8 && marked,
                    Checks.fmt("snowballs in the helmet slot %d (wanted 8); the main hand's marker is back %b; the log"
                            + " %s; thrown %s", inSlot, marked, lines, thrown));
        }
    }

    private static final class PickupWhoseGroundWriteLandsAndThrows extends OnceWithACompanion {
        @Override
        public String id() {
            return "pickup_whose_ground_write_takes_effect_and_throws_has_each_log_once";
        }

        @Override
        public String claim() {
            return "5 logs on the ground and room for 3, the item on the ground throwing just after it was lowered to 2:"
                    + " the error goes out, 3 logs are in the pack and 2 on the ground; with room for all and an item"
                    + " that throws just after it was removed, all are in the pack and none on the ground";
        }

        /** Picks up one item that throws once it is changed, and says what is in the pack and on the ground then. */
        private static String pickUp(Item real, Mannequin body, CompanionPack pack, Owner owner) {
            Item throwing = standIn(Item.class, real, Map.of("remove", args -> {
                real.remove();
                throw new IllegalStateException(STAGED);
            }, "setItemStack", args -> {
                real.setItemStack((ItemStack) args[0]);
                throw new IllegalStateException(STAGED);
            }));
            World world = standIn(World.class, body.getWorld(), Map.of("getNearbyEntities", args -> List.of(throwing)));
            // The animation wants the game's own item, and is not what this check asks about.
            Mannequin beside = standIn(Mannequin.class, body, Map.of("getWorld", args -> world,
                    "playPickupItemAnimation", args -> null));
            Pickup pickup = new Pickup();
            boolean threw = threw(() -> pickup.tick(workerOf(beside, pack, owner, new ArrayList<>())));
            return Checks.fmt("threw %b, pack %d, ground %d, counted %d", threw,
                    amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG),
                    real.isValid() ? real.getItemStack().getAmount() : 0, pickup.taken(Material.OAK_LOG::equals));
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack part = new CompanionPack("Ranger");
            fillStorage(part.getInventory());
            part.getInventory().setItem(0, new ItemStack(Material.OAK_LOG, 61));
            String lowered = pickUp(dropLogs(arena, body(), 5), body(), part, owner);
            String removed = pickUp(dropLogs(arena, body(), 5), body(), new CompanionPack("Ranger"), owner);
            boolean pass = lowered.equals("threw true, pack 64, ground 2, counted 3")
                    && removed.equals("threw true, pack 5, ground 0, counted 5");
            return verdict(pass, Checks.fmt("room for 3 of 5 beside 61: %s (wanted pack 64, ground 2, counted 3); room"
                    + " for all: %s (wanted pack 5, ground 0, counted 5)", lowered, removed));
        }
    }

    private static final class KeptPieceWhoseUndoThrowsToo extends OnceCheck {
        @Override
        public String id() {
            return "meal_kept_piece_whose_undo_throws_too_is_set_aside_and_not_offered_again";
        }

        @Override
        public String claim() {
            return "3 logs kept beside a pack that takes them, throws, and throws as it is put back: it is not known"
                    + " where they are, so they are set aside and the log says so with the amount; on the next tick,"
                    + " with a pack that works, they do not go in a second time";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            CompanionPack pack = new CompanionPack("Ranger", real -> thatCannotBePutBack(real, armed));
            List<String> lines = new ArrayList<>();
            Meal meal = new Meal(pack, new Hunger(), lines::add, "Ranger", lines::add);
            Mannequin body = arena.mannequin(0, 0);
            meal.keepUntilThereIsRoom(new ItemStack(Material.OAK_LOG, 3));
            armed[0] = true;
            boolean failed = undoFailed(() -> meal.tick(body));
            armed[0] = false;
            RuntimeException again = thrownBy(() -> meal.tick(body));
            int inPack = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            int kept = amountIn(meal.keptForThePack(), Material.OAK_LOG);
            int aside = amountIn(meal.inDoubt(), Material.OAK_LOG);
            boolean told = lines.size() == 1 && lines.getFirst().contains("OAK_LOG x 3");
            return verdict(failed && again == null && inPack == 3 && kept == 0 && aside == 3 && told, Checks.fmt("the"
                    + " undo's failure went out, with the one object: %b; after a second tick in the pack %d (wanted 3),"
                    + " kept for it %d (wanted 0), set aside %d (wanted 3), thrown %s; the log %s", failed, inPack, kept,
                    aside, again, lines));
        }
    }

    private static final class ClickWhoseCursorThrows extends OnceCheck {
        @Override
        public String id() {
            return "pack_screen_click_whose_cursor_throws_leaves_the_piece_on_the_cursor_only";
        }

        @Override
        public String claim() {
            return "An iron helmet on the cursor clicked onto the empty helmet slot, and a cursor that throws as it is"
                    + " emptied: the error goes out, the helmet is on the cursor and the slot has its marker; once the"
                    + " cursor works, the helmet is in the slot and the cursor is empty";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            ItemStack[] cursor = {new ItemStack(Material.IRON_HELMET)};
            boolean[] armed = {true};
            Runnable click = () -> PackScreens.putOn(pack, held -> pack.wear(36, held), ItemPlaces.place("the cursor",
                    () -> cursor[0], item -> {
                        if (armed[0]) {
                            armed[0] = false;
                            throw new IllegalStateException(STAGED);
                        }
                        cursor[0] = item;
                    }));
            boolean threw = threw(click);
            boolean onCursorOnly = !Items.isNothing(cursor[0])
                    && CompanionPack.isMarker(pack.getInventory().getItem(36));
            RuntimeException again = thrownBy(click);
            boolean inSlotOnly = Items.isNothing(cursor[0])
                    && amountAt(pack.getInventory(), 36, Material.IRON_HELMET) == 1;
            return verdict(threw && onCursorOnly && again == null && inSlotOnly, Checks.fmt("the error went out: %b; the"
                    + " helmet on the cursor only: %b; with a cursor that works in the slot only: %b, thrown %s", threw,
                    onCursorOnly, inSlotOnly, again));
        }
    }

    private static final class PackScreenTidyWhoseOwnersUndoThrowsToo extends OnceWithACompanion {
        @Override
        public String id() {
            return "pack_screen_tidy_whose_owners_undo_throws_too_sets_the_piece_aside";
        }

        @Override
        public String claim() {
            return "8 snowballs in the helmet slot, a full pack, and an owner whose inventory takes 3, throws, and"
                    + " throws as it is put back: it is not known where they are, so none is dropped or put in the pack"
                    + " later, the 8 are set aside, the slot is empty and the log names them";
        }

        @Override
        Outcome run(Arena arena) {
            Inventory pack = companion.pack().getInventory();
            fillStorage(pack);
            pack.setItem(36, new ItemStack(Material.SNOWBALL, 8));
            Inventory carried = withRoomForSnowballs(3);
            boolean[] armed = {true};
            owner.carries(thatCannotBePutBack(carried, armed));
            RuntimeException thrown = thrownBy(() -> companion.tidyPackFor(owner, companion.pack().number()));
            armed[0] = false;
            int aside = amountIn(companion.inDoubt(), Material.SNOWBALL);
            int kept = amountIn(companion.keptForThePack(), Material.SNOWBALL);
            int lying = onTheGround(body(), Material.SNOWBALL);
            int inSlot = amountAt(pack, 36, Material.SNOWBALL);
            boolean told = said.stream().anyMatch(line -> line.startsWith("the owner's inventory threw")
                    && line.contains("SNOWBALL x 8"));
            return verdict(thrown == null && aside == 8 && kept == 0 && lying == 0 && inSlot == 0 && told,
                    Checks.fmt("set aside %d (wanted 8), kept for the pack %d, on the ground %d, in the slot %d (wanted"
                            + " 0 each); the log names them %b; thrown %s", aside, kept, lying, inSlot, told, thrown));
        }
    }

    private static final class CraftThatThrows extends OnceCheck {
        @Override
        public String id() {
            return "craft_whose_pack_throws_half_way_puts_the_ingredients_back";
        }

        @Override
        public String claim() {
            return "Sticks from two planks in a pack that throws as the sticks are written, the planks taken already:"
                    + " the error goes out and the two planks are in the pack, with no stick; once the pack works, the"
                    + " sticks are made";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            CompanionPack pack = throwingPack(armed, new int[] {0}, 3);
            Inventory slots = pack.getInventory();
            slots.setItem(0, new ItemStack(Material.OAK_PLANKS, 2));
            PackStore store = PackStore.of(pack);
            CraftPlan plan = RecipeBook.ofServer().planner().plan("stick", 1, store.stock());
            armed[0] = true;
            boolean threw = threw(() -> PackCrafter.craft(plan, store, arena.world));
            armed[0] = false;
            int planks = amountOf(slots, CompanionPack.STORAGE_SLOTS, Material.OAK_PLANKS);
            int sticks = amountOf(slots, CompanionPack.STORAGE_SLOTS, Material.STICK);
            Optional<PackCrafter.Refusal> refusal = PackCrafter.craft(plan, store, arena.world);
            int planksAfter = amountOf(slots, CompanionPack.STORAGE_SLOTS, Material.OAK_PLANKS);
            int sticksAfter = amountOf(slots, CompanionPack.STORAGE_SLOTS, Material.STICK);
            boolean undone = threw && planks == 2 && sticks == 0;
            return verdict(undone && refusal.isEmpty() && planksAfter == 0 && sticksAfter == 4,
                    Checks.fmt("the error went out: %b; planks %d (wanted 2), sticks %d (wanted 0); with a pack that"
                            + " works planks %d (wanted 0), sticks %d (wanted 4), refused %s", threw, planks, sticks,
                            planksAfter, sticksAfter, refusal));
        }
    }
}
