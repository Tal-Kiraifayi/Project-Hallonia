package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.Stock;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * An item that moves from one place to another is in one of them at every moment a throw can come, and a part that
 * the target does not take stays where it was (issue 450). Each check drives the call site itself, with name, amount
 * and metadata compared on both sides, and a pack whose inventory throws at a write it is told to. The expected
 * values are the issue's ("a home first, then the old place; storage slots only for what is carried"), not read from
 * the code. Not yet run on a server: Hypothesis.
 *
 * <p>Faults that each make a check fail, to be put into the code for a run: in {@code RequestMenu#move} the slot
 * emptied before the pack is written; in {@code Pickup#take} {@code PackStore.of(...).add} replaced by
 * {@code addItem} on the whole inventory; in {@code CompanionPack#tidy} the slot emptied before its piece is given a
 * home, and {@code addItem} for the home; in {@code PackScreens#handOut} the refused drop not returned.
 */
final class OneMoveChecks {
    private static final String STAGED = "staged for the one-move checks";
    private static final int WORK_AT = 5;
    private static final String NAME = "Keepsake";

    private OneMoveChecks() {
    }

    static List<Check> all() {
        return List.of(new HandOverThatThrows(), new PickupWithAHeldStack(), new PickupThatThrows(),
                new TidyWithNoRoom(), new TidyThatThrows(), new HandOutWhoseDropIsRefused(),
                new HandOverOfTwoPartsThatThrowsAtTheSecond(), new HandOverWhoseUndoThrowsToo(),
                new PickupWhoseUndoThrowsToo(), new TidyWhoseUndoThrowsToo(), new TidyKeepsWhatFoundNoRoom(),
                new PackScreenTidyKeepsWhatNobodyTook(), new TidyWhoseHandOutThrows(),
                new TidyLowersTheSlotByWhatWasTaken());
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

    private static boolean threw(Runnable work) {
        try {
            work.run();
            return false;
        } catch (IllegalStateException thrown) {
            return STAGED.equals(thrown.getMessage());
        }
    }

    /** True if the work ended in {@link GiveBack.UndoFailed} whose cause and undo throw are the one object. */
    private static boolean undoFailed(Runnable work) {
        try {
            work.run();
            return false;
        } catch (GiveBack.UndoFailed failed) {
            return failed.getCause() == SAME && failed.undoThrew() == SAME;
        }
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
            return "tidy_gives_a_misplaced_piece_a_carried_slot_or_hands_back_what_found_none";
        }

        @Override
        public String claim() {
            return "A piece in the wrong worn slot with the carried slots full and no free slot of its own: it is"
                    + " handed back whole and the slot it lay in is empty again; 8 snowballs there with room for 3:"
                    + " 3 in a carried stack, 5 handed back, the main hand's stack of 4 snowballs untouched";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack full = new CompanionPack("Ranger");
            fillStorage(full.getInventory());
            full.getInventory().setItem(36, new ItemStack(Material.DIAMOND_BOOTS));
            full.getInventory().setItem(39, new ItemStack(Material.IRON_BOOTS));
            List<ItemStack> handedBack = full.tidy();
            boolean wholeBack = handedBack.size() == 1 && handedBack.getFirst().getType() == Material.DIAMOND_BOOTS
                    && CompanionPack.isMarker(full.getInventory().getItem(36))
                    && full.getInventory().getItem(39).getType() == Material.IRON_BOOTS;
            CompanionPack part = new CompanionPack("Ranger");
            fillStorage(part.getInventory());
            part.getInventory().setItem(0, new ItemStack(Material.SNOWBALL, 13));
            part.getInventory().setItem(38, new ItemStack(Material.SNOWBALL, 8));
            part.getInventory().setItem(40, new ItemStack(Material.SNOWBALL, 4));
            List<ItemStack> rest = part.tidy();
            int restAmount = rest.stream().mapToInt(ItemStack::getAmount).sum();
            boolean partRight = restAmount == 5 && part.getInventory().getItem(0).getAmount() == 16
                    && CompanionPack.isMarker(part.getInventory().getItem(38))
                    && part.getInventory().getItem(40).getAmount() == 4;
            return verdict(wholeBack && partRight, Checks.fmt("a boot piece handed back whole and its slot empty: %b"
                    + " (handed back %s); snowballs handed back %d (wanted 5), carried stack %s, main hand %s, the slot"
                    + " they lay in %s", wholeBack, handedBack, restAmount, part.getInventory().getItem(0),
                    part.getInventory().getItem(40), part.getInventory().getItem(38)));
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

    private static final class HandOutWhoseDropIsRefused extends OnceCheck {
        @Override
        public String id() {
            return "pack_screen_hand_out_keeps_what_the_world_refuses_to_drop";
        }

        @Override
        public String claim() {
            return "8 snowballs that fit nowhere in the pack, an owner with a full inventory and another plugin"
                    + " refusing the drop: they are kept, whole, by the companion and none lies on the ground";
        }

        @Override
        Outcome run(Arena arena) {
            StandInOwner viewer = new StandInOwner(arena.at(0, 0, Arena.FACING_PLUS_X));
            Inventory carried = Bukkit.createInventory(null, 36);
            for (int slot = 0; slot < 36; slot++) {
                carried.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            viewer.carries(carried);
            KitChecks.RefusesSnowballs refusal = new KitChecks.RefusesSnowballs(viewer.location());
            Checks.listen(refusal);
            List<ItemStack> kept = new ArrayList<>();
            Set<UUID> seen = new java.util.HashSet<>();
            viewer.location().getWorld().getNearbyEntitiesByType(Item.class, viewer.location(), 20.0)
                    .forEach(item -> seen.add(item.getUniqueId()));
            PackScreens.handOut(new ItemStack(Material.SNOWBALL, 8), viewer, line -> { }, kept::add);
            HandlerList.unregisterAll(refusal);
            Map<String, Integer> lying = new java.util.TreeMap<>();
            viewer.location().getWorld().getNearbyEntitiesByType(Item.class, viewer.location(), 20.0).stream()
                    .filter(item -> !seen.contains(item.getUniqueId()))
                    .peek(arena::track)
                    .forEach(item -> lying.merge(Items.id(item.getItemStack().getType()),
                            item.getItemStack().getAmount(), Integer::sum));
            boolean pass = kept.size() == 1 && kept.getFirst().getAmount() == 8
                    && kept.getFirst().getType() == Material.SNOWBALL && lying.isEmpty();
            return verdict(pass, Checks.fmt("kept by the companion %s; new on the ground %s", kept, lying));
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
                    + " back, so what goes out is the undo's failure, with that object as its cause and as the undo's"
                    + " throw, not the plain error";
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
            return verdict(failed, Checks.fmt("the undo's failure went out, with the one object: %b (writes %d)",
                    failed, writes[0]));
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
                    + " throw the very same object: the undo's failure goes out and the 5 logs are still on the ground";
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
            Worker worker = new Worker("Ranger", real, null, pack, null, owner, line -> { }, null);
            armed[0] = true;
            boolean failed = undoFailed(() -> new Pickup().tick(worker));
            armed[0] = false;
            int onGround = real.getWorld().getNearbyEntitiesByType(Item.class, real.getLocation(), 4.0).stream()
                    .filter(item -> item.isValid() && item.getItemStack().getType() == Material.OAK_LOG)
                    .mapToInt(item -> item.getItemStack().getAmount()).sum();
            return verdict(failed && onGround == 5, Checks.fmt("the undo's failure went out, with the one object: %b"
                    + " (writes %d); logs on the ground %d (wanted 5)", failed, writes[0], onGround));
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

    private static final class TidyKeepsWhatFoundNoRoom extends OnceCheck {
        @Override
        public String id() {
            return "tidy_hands_out_what_found_no_room_before_the_next_piece_throws";
        }

        @Override
        public String claim() {
            return "8 snowballs in the helmet slot with room for 3, and 4 logs in the chestplate slot whose write"
                    + " throws: the 5 snowballs that found no room were handed on before the logs, so that the stack of"
                    + " 13 has become 16, 5 were handed out (21 in all, as before), and the 4 logs are in their slot";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = throwingPack(armed, writes, 2);
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(0, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(1, new ItemStack(Material.OAK_LOG, 61));
            pack.getInventory().setItem(36, new ItemStack(Material.SNOWBALL, 8));
            pack.getInventory().setItem(37, new ItemStack(Material.OAK_LOG, 4));
            List<ItemStack> handedOut = new ArrayList<>();
            armed[0] = true;
            boolean threw = threw(() -> pack.tidy(piece -> {
                handedOut.add(piece);
                return null;
            }));
            armed[0] = false;
            int out = handedOut.stream().filter(piece -> piece.getType() == Material.SNOWBALL)
                    .mapToInt(ItemStack::getAmount).sum();
            int carried = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.SNOWBALL);
            int logsInSlot = pack.getInventory().getItem(37).getType() == Material.OAK_LOG
                    ? pack.getInventory().getItem(37).getAmount() : 0;
            ItemStack helmetSlot = pack.getInventory().getItem(36);
            boolean emptied = Items.isNothing(helmetSlot) || CompanionPack.isMarker(helmetSlot);
            boolean pass = threw && out == 5 && carried == 16 && logsInSlot == 4 && emptied;
            return verdict(pass, Checks.fmt("the error went out: %b; snowballs handed out %d (wanted 5), in the carried"
                    + " slots %d (wanted 16), logs in the chestplate slot %d (wanted 4), helmet slot empty again %b",
                    threw, out, carried, logsInSlot, emptied));
        }
    }

    private static final class PackScreenTidyKeepsWhatNobodyTook extends OnceCheck {
        @Override
        public String id() {
            return "pack_screen_tidy_keeps_what_nobody_took_and_leaves_it_in_its_slot_when_nobody_can_keep_it";
        }

        @Override
        public String claim() {
            return "The tidying of the next tick (PackScreens.tidyNow) with 8 snowballs that fit nowhere: for an owner"
                    + " with a full inventory and a refused drop, and for a viewer who is not a player, the companion"
                    + " keeps all 8 and is dressed once; where nobody can keep them they stay in the slot they lay in"
                    + " and the body is dressed all the same";
        }

        private static CompanionPack packWithSnowballs() {
            CompanionPack pack = new CompanionPack("Ranger");
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(36, new ItemStack(Material.SNOWBALL, 8));
            return pack;
        }

        @Override
        Outcome run(Arena arena) {
            StandInOwner viewer = new StandInOwner(arena.at(0, 0, Arena.FACING_PLUS_X));
            Inventory carried = Bukkit.createInventory(null, 36);
            for (int slot = 0; slot < 36; slot++) {
                carried.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            viewer.carries(carried);
            KitChecks.RefusesSnowballs refusal = new KitChecks.RefusesSnowballs(viewer.location());
            Checks.listen(refusal);
            List<ItemStack> keptByPlayer = new ArrayList<>();
            int[] dressed = {0};
            CompanionPack one = packWithSnowballs();
            PackScreens.tidyNow(one, one.number(), viewer, line -> { }, keptByPlayer::add, () -> dressed[0]++);
            List<ItemStack> keptWithNoViewer = new ArrayList<>();
            CompanionPack two = packWithSnowballs();
            PackScreens.tidyNow(two, two.number(), null, line -> { }, keptWithNoViewer::add, () -> dressed[0]++);
            CompanionPack three = packWithSnowballs();
            PackScreens.tidyNow(three, three.number(), null, line -> { }, piece -> {
                throw new IllegalStateException(STAGED);
            }, () -> dressed[0]++);
            HandlerList.unregisterAll(refusal);
            boolean pass = keptByPlayer.size() == 1 && keptByPlayer.getFirst().getAmount() == 8
                    && keptWithNoViewer.size() == 1 && keptWithNoViewer.getFirst().getAmount() == 8
                    && three.getInventory().getItem(36).getType() == Material.SNOWBALL
                    && three.getInventory().getItem(36).getAmount() == 8 && dressed[0] == 3
                    && CompanionPack.isMarker(one.getInventory().getItem(36))
                    && CompanionPack.isMarker(two.getInventory().getItem(36));
            return verdict(pass, Checks.fmt("kept for a player %s; kept with no viewer %s; the slot where nobody"
                    + " could keep it %s; dressed %d times (wanted 3)", keptByPlayer, keptWithNoViewer,
                    three.getInventory().getItem(36), dressed[0]));
        }
    }

    private static final class TidyWhoseHandOutThrows extends OnceCheck {
        @Override
        public String id() {
            return "tidy_puts_the_piece_back_in_its_slot_when_the_hand_out_throws";
        }

        @Override
        public String claim() {
            return "8 snowballs with room for 3 in the helmet slot and a hand-out that throws: the error goes out and"
                    + " the 5 are in the slot again, so that 3 are in the pack and 5 in the slot, 8 in all";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(0, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(36, new ItemStack(Material.SNOWBALL, 8));
            boolean threw = threw(() -> pack.tidy(piece -> {
                throw new IllegalStateException(STAGED);
            }));
            int inSlot = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6, Material.SNOWBALL)
                    - amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.SNOWBALL);
            int carried = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.SNOWBALL);
            return verdict(threw && inSlot == 5 && carried == 16, Checks.fmt("the error went out: %b; snowballs in the"
                    + " worn slots %d (wanted 5), in the carried slots %d (wanted 16)", threw, inSlot, carried));
        }
    }

    private static final class TidyLowersTheSlotByWhatWasTaken extends OnceCheck {
        @Override
        public String id() {
            return "tidy_leaves_in_the_slot_what_the_hand_out_says_nobody_took";
        }

        @Override
        public String claim() {
            return "8 snowballs with room for 3 in the helmet slot and a hand-out that takes 2 of the 5 and returns 3:"
                    + " 3 are in the slot, 16 in the carried slots and 2 were taken: 21 in all, none twice";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            fillStorage(pack.getInventory());
            pack.getInventory().setItem(0, new ItemStack(Material.SNOWBALL, 13));
            pack.getInventory().setItem(36, new ItemStack(Material.SNOWBALL, 8));
            int[] taken = {0};
            pack.tidy(piece -> {
                taken[0] = 2;
                return piece.asQuantity(piece.getAmount() - 2);
            });
            int inSlot = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6, Material.SNOWBALL)
                    - amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.SNOWBALL);
            int carried = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.SNOWBALL);
            return verdict(inSlot == 3 && carried == 16 && taken[0] == 2, Checks.fmt("in the helmet slot %d (wanted 3),"
                    + " in the carried slots %d (wanted 16), taken %d (wanted 2)", inSlot, carried, taken[0]));
        }
    }
}
