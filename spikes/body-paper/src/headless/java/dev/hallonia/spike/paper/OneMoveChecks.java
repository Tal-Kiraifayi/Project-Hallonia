package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.CraftPlan;
import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.ItemMoves;
import dev.hallonia.spike.core.Pauses;
import dev.hallonia.spike.core.PutAwayLines;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.PackCrafter;
import dev.hallonia.spike.paper.errand.Pickup;
import dev.hallonia.spike.paper.errand.Planting;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.items.ItemPlaces;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.GiveToOwner;
import dev.hallonia.spike.paper.pack.Meal;
import dev.hallonia.spike.paper.pack.PackHandOver;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.workload.WorkOutcome;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

/**
 * An item that moves from one place to another is in one of them at every moment a throw can come, and a part that
 * the target does not take stays where it was or is kept (issue 450). Each check drives the call site itself, with
 * amounts, and names where they matter, compared on both sides, and an inventory, a ground item or a cursor that throws
 * at a write it is told to: before the write takes effect, or after it. The expected values are the issue's ("a home
 * first, then the old place; storage slots only for what is carried"), not read from the code. A check catches whatever
 * the work throws and judges it, so that a broken rule reads as this check's own FAIL. Where the undo throws as well,
 * items are in doubt and nothing is moved after it (issue 450, Confirmed: the owner, 2026-12-27, "Yes, finish
 * (Recommended)"). Tested in GitHub run 53142802017, five of five passes.
 */
final class OneMoveChecks {
    private static final String STAGED = "staged for the one-move checks";
    private static final int WORK_AT = 5;
    private static final String NAME = "Keepsake";

    private static final String IN_DOUBT_START =
            "Something went wrong as Ranger moved items, so some may be missing or doubled. Ranger ";
    /** With the 120 seconds a second login has by default. The words on logging out: the owner, 2026-12-28. */
    private static final String IN_DOUBT_END = " If you are an operator, /companion fresh ends this and keeps the pack,"
            + " once it says \"Ranger is as new\". Logging out and back in ends it too, and keeps the pack as it was"
            + " last saved; after a second login, once the server stops waiting for you (120 seconds).";
    /** The owner's line with items in doubt (Confirmed, 2026-12-27, issue 450). */
    static final String IN_DOUBT_LINE = IN_DOUBT_START + "has stopped work and moves no more items; they still follow"
            + " and fight. Take what you need from their pack." + IN_DOUBT_END;
    /** The same of one who is dead (Proposed): their pack can be opened, but they do not follow or fight. */
    private static final String IN_DOUBT_WHILE_DEAD_LINE = IN_DOUBT_START + "is dead, and moves no more items when they"
            + " are back. Take what you need from their pack." + IN_DOUBT_END;
    /** The same from one who is leaving by themselves (Proposed): they do not follow, and nobody reaches their pack. */
    private static final String IN_DOUBT_AS_THEY_LEAVE_LINE = IN_DOUBT_START + "is leaving with what is in their pack,"
            + " and moves no items when they are back either." + IN_DOUBT_END;

    private OneMoveChecks() {
    }

    /** One move of this pack's that throws and whose undo throws too, and moves nothing: its items are in doubt. */
    static void putInDoubt(CompanionPack pack) {
        thrownBy(() -> pack.moves().run("staged", () -> {
            throw SAME;
        }, () -> {
            throw SAME;
        }));
    }

    static List<Check> all() {
        return List.of(new HandOverThatThrows(), new PickupWithAHeldStack(), new PickupThatThrows(),
                new TidyWithNoRoom(), new TidyThatThrows(), new PackScreenTidyGivesAndKeeps(),
                new HandOverOfTwoPartsThatThrowsAtTheSecond(), new HandOverWhoseUndoThrowsToo(),
                new PickupWhoseUndoThrowsToo(), new TidyWhoseUndoThrowsToo(), new TidyWhoseSecondPieceThrows(),
                new PackScreenTidyWithNobodyToGiveTo(), new TidyWhoseSlotWriteLandsAndThrows(),
                new HandOutWhoseSlotWriteLandsAndThrows(), new ToolBreaksBeforeTheTidying(),
                new PickupWhoseGroundWriteLandsAndThrows(), new KeptPieceWhoseUndoThrowsToo(),
                new ClickWhoseCursorThrows(), new ItemsInDoubtStopTheWork(), new CraftThatThrows(),
                new HandOutWhoseSlotCannotBePutBack(), new ShiftClickWhoseSlotThrows(), new PlantingTakesANamedOne(),
                new PlantingWhoseBlockThrows(), new MealWhosePackThrowsAtTheStart(),
                new PickupWhoseGroundRefuses(), new DropThatThrowsOnceItLies(), new HungerGiveInDoubt(),
                new MarkerClickInDoubt(), new MealInHandAsTheDoubtComes(), new ResumeBeforeTheNextTick(),
                new GiveToOwnerInDoubt(), new DoubtAsItLeaves(), new DoubtOfADeadOne(), new DoorWithItemsInDoubt(),
                new DoorThenMoveThenRecord(), new OffHandKeyThatThrows());
    }

    /** Apart, for the end of the list of all checks: a check's arena is by its place there. */
    static List<Check> last() {
        return List.of(new GiveToOwnerWhoseUndoAndNoticeThrow());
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

    /** The click handed to both of the pack screen's handlers, as the server does: the last hears no cancelled one. */
    private static void click(PackScreens screens, InventoryClickEvent event) {
        screens.onPackClick(event);
        if (!event.isCancelled()) {
            screens.onPackClickLast(event);
        }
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
            return "A named plank handed over on the request screen to a pack that throws just after the plank was"
                    + " written: the error goes out, the trade slot still holds the named plank, and the pack is as it"
                    + " was, without it";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            // The named plank does not stack with the plain one, so it goes to the second slot.
            CompanionPack pack = packThatThrowsAfterWriting(1, armed);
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
                    + " it, throws the very same exception object: the coal was written and cannot be taken out again,"
                    + " so what goes out is the undo's failure, with that object behind both; counted over the pack and"
                    + " the trade slots there is at most the 1 coal of this move too many and 1 stick; and handed over"
                    + " again, to a pack that works, nothing more is moved";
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
            String after = inBoth(pack, tradeSlots);
            thrownBy(() -> menu.handOver(Material.TORCH, tradeSlots, pack));
            String again = inBoth(pack, tradeSlots);
            return verdict(failed && after.equals("coal 1 and 1, stick 0 and 1") && again.equals(after)
                    && pack.moves().inDoubt(), Checks.fmt("the undo's failure went out, with the one object: %b (writes"
                    + " %d); in the pack and in the trade slots: %s (wanted coal 1 and 1, stick 0 and 1); handed over"
                    + " again: %s; items in doubt: %b", failed, writes[0], after, again, pack.moves().inDoubt()));
        }

        private static String inBoth(CompanionPack pack, Inventory tradeSlots) {
            Inventory slots = pack.getInventory();
            return Checks.fmt("coal %d and %d, stick %d and %d",
                    amountOf(slots, CompanionPack.STORAGE_SLOTS, Material.COAL), amountOf(tradeSlots, 9, Material.COAL),
                    amountOf(slots, CompanionPack.STORAGE_SLOTS, Material.STICK),
                    amountOf(tradeSlots, 9, Material.STICK));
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
                    + " log says once what was to move and what the slot holds, and another job's pick-up, with a pack"
                    + " that works, does not take them again";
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
            pack.moves().whenInDoubt(lines::add);
            Worker worker = workerOf(real, pack, owner, lines);
            armed[0] = true;
            boolean failed = undoFailed(() -> new Pickup().tick(worker));
            armed[0] = false;
            int inPack = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            thrownBy(() -> new Pickup().tick(worker));
            int inPackAgain = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            boolean told = lines.size() == 1 && lines.getFirst().contains("OAK_LOG x 5")
                    && lines.getFirst().contains("slot 0 of the pack could not be put back");
            int onGround = real.getWorld().getNearbyEntitiesByType(Item.class, real.getLocation(), 4.0).stream()
                    .filter(item -> item.isValid() && item.getItemStack().getType() == Material.OAK_LOG)
                    .mapToInt(item -> item.getItemStack().getAmount()).sum();
            boolean leftAlone = inPack == 125 && inPackAgain == inPack;
            return verdict(failed && onGround == 5 && leftAlone && told, Checks.fmt("the undo's failure went out, with"
                    + " the one object: %b (writes %d); logs on the ground %d (wanted 5); not taken again: %b (%d in the"
                    + " pack, then %d, wanted 125 twice); the log %s", failed, writes[0], onGround, leftAlone,
                    inPack, inPackAgain, lines));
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
                    + " still in their slot; tidied again, with a pack that works, nothing is moved";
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
            int inSlot = amountAt(pack.getInventory(), 37, Material.SNOWBALL);
            List<ItemStack> after = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6);
            RuntimeException again = thrownBy(pack::tidy);
            boolean same = slotsOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS + 6).equals(after);
            return verdict(failed && inSlot == 8 && again == null && same, Checks.fmt("the undo's failure went out,"
                    + " with the one object: %b (writes %d); snowballs in the chestplate slot %d (wanted 8); tidied"
                    + " again every slot as it was: %b, thrown %s", failed, writes[0], inSlot, same, again));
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
            return "meal_kept_piece_whose_undo_throws_too_is_not_offered_again";
        }

        @Override
        public String claim() {
            return "3 logs kept beside a pack that takes them, throws, and throws as it is put back: the undo's failure"
                    + " goes out, the log names them once, and on the next tick, with a pack that works, they do not go"
                    + " in a second time; 2 more logs kept after that stay beside the pack, which has room for them";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            CompanionPack pack = new CompanionPack("Ranger", real -> thatCannotBePutBack(real, armed));
            List<String> lines = new ArrayList<>();
            pack.moves().whenInDoubt(lines::add);
            Meal meal = new Meal(pack, new Hunger(), lines::add, "Ranger", lines::add);
            Mannequin body = arena.mannequin(0, 0);
            meal.keepUntilThereIsRoom(new ItemStack(Material.OAK_LOG, 3));
            armed[0] = true;
            boolean failed = undoFailed(() -> meal.tick(body));
            armed[0] = false;
            int keptOfThe3 = amountIn(meal.keptForThePack(), Material.OAK_LOG);
            meal.keepUntilThereIsRoom(new ItemStack(Material.OAK_LOG, 2));
            RuntimeException again = thrownBy(() -> meal.tick(body));
            int inPack = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            int kept = amountIn(meal.keptForThePack(), Material.OAK_LOG);
            boolean told = lines.size() == 1 && lines.getFirst().contains("OAK_LOG x 3");
            boolean pass = failed && again == null && inPack == 3 && keptOfThe3 == 0 && kept == 2 && told;
            return verdict(pass, Checks.fmt("the undo's failure went out, with the one object: %b; of the 3 still kept"
                    + " %d (wanted 0); after 2 more were kept and a second tick in the pack %d (wanted 3), kept for it"
                    + " %d (wanted 2), thrown %s; the log %s", failed, keptOfThe3, inPack, kept, again, lines));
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

    /** The whole of the state, on a companion that ticks: what ends, what is refused, what goes on and who hears. */
    private static final class ItemsInDoubtStopTheWork extends ScriptedCompanionCheck {
        private static final int LOOK_AT = WORK_AT + 3;
        private Inventory carried;
        private boolean hadJob;
        private RuntimeException thrown;
        private List<String> toldAtOnce;

        @Override
        public String id() {
            return "items_in_doubt_end_the_job_in_hand_refuse_the_next_and_tell_the_owner_once";
        }

        @Override
        public String claim() {
            return "A companion with a job in hand, 8 snowballs in the helmet slot, a full pack, and an owner whose"
                    + " inventory takes 3, throws, and throws as it is put back: the owner hears one line, which claims"
                    + " no place, the log has one, the 8 are dropped and kept nowhere, and on the next ticks the job is"
                    + " over; a new job and a hand-over are refused, each with that line again,"
                    + " the AI's gather is answered refused_items_in_doubt, and a hold is obeyed";
        }

        @Override
        public int timeoutTicks() {
            return LOOK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        private void giveInDoubt() {
            companion.start(new LoopChecks.Chores("chores"));
            hadJob = companion.workload().hasErrand();
            Inventory pack = companion.pack().getInventory();
            fillStorage(pack);
            pack.setItem(36, new ItemStack(Material.SNOWBALL, 8));
            carried = withRoomForSnowballs(3);
            boolean[] armed = {true};
            owner.carries(thatCannotBePutBack(carried, armed));
            int before = owner.told().size();
            thrown = thrownBy(() -> companion.tidyPackFor(owner, companion.pack().number()));
            armed[0] = false;
            toldAtOnce = List.copyOf(owner.told().subList(before, owner.told().size()));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == WORK_AT) {
                giveInDoubt();
            }
            if (tick < LOOK_AT) {
                return null;
            }
            String line = IN_DOUBT_LINE;
            boolean jobOver = hadJob && !companion.workload().hasErrand();
            boolean refused = !companion.start(new LoopChecks.Chores("more chores"))
                    && !companion.roomForAnErrand(new LoopChecks.Chores("a hand-over"))
                    && !companion.workload().hasErrand();
            boolean holds = companion.order(Stance.Order.HOLD).filter(WorkOutcome::carriedOut).isPresent();
            // What the AI's gather is answered (loop contract, section 3): the code of its own, not a full backlog.
            String answered = companion.schedule(new LoopChecks.Chores("a gather")).map(w -> w.outcome().wire())
                    .orElse("not weighed");
            long told = owner.told().stream().filter(line::equals).count();
            int logged = timesSaid("items are in doubt");
            int withOwner = amountOf(carried, CompanionPack.STORAGE_SLOTS, Material.SNOWBALL) - 13;
            int elsewhere = amountAt(companion.pack().getInventory(), 36, Material.SNOWBALL)
                    + amountIn(companion.keptForThePack(), Material.SNOWBALL) + onTheGround(body(), Material.SNOWBALL);
            boolean pass = thrown instanceof GiveBack.UndoFailed && toldAtOnce.equals(List.of(line)) && told == 4
                    && logged == 1 && jobOver && refused && holds && answered.equals("refused_items_in_doubt")
                    && withOwner == 3 && elsewhere == 0;
            return verdict(pass, Checks.fmt("thrown %s; the owner heard at once %s, that line in all %d times (wanted"
                    + " 4); logged %d times (wanted 1); the job in hand is over %b; a job and a hand-over refused %b;"
                    + " hold obeyed %b; the AI's gather answered %s (wanted refused_items_in_doubt); snowballs with the"
                    + " owner %d (wanted 3), in the slot, kept or on the ground %d (wanted 0); log: %s", thrown,
                    toldAtOnce, told, logged, jobOver, refused, holds, answered, withOwner, elsewhere, log()));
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

    private static final class HandOutWhoseSlotCannotBePutBack extends OnceCheck {
        @Override
        public String id() {
            return "hand_out_whose_slot_cannot_be_put_back_gives_nothing_and_stops_there";
        }

        @Override
        public String claim() {
            return "8 snowballs to be handed out of the helmet slot, which is emptied, throws, and throws as it is put"
                    + " back: the undo's failure goes out, nobody is given any, the log says once that the slot held 8;"
                    + " asked again, with a slot that works, nothing is handed out";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = new CompanionPack("Ranger", real -> standIn(Inventory.class, real, Map.of("setItem",
                    args -> {
                        boolean refuses = armed[0] && (int) args[0] == 36;
                        if (!refuses || ++writes[0] == 1) {
                            real.setItem((int) args[0], (ItemStack) args[1]);
                        }
                        if (refuses) {
                            throw SAME;
                        }
                        return null;
                    })));
            pack.getInventory().setItem(36, new ItemStack(Material.SNOWBALL, 8));
            List<String> lines = new ArrayList<>();
            pack.moves().whenInDoubt(lines::add);
            List<ItemStack> given = new ArrayList<>();
            armed[0] = true;
            boolean failed = undoFailed(() -> pack.handOut(36, given::add));
            armed[0] = false;
            pack.getInventory().setItem(36, new ItemStack(Material.SNOWBALL, 2));
            thrownBy(() -> pack.handOut(36, given::add));
            int inSlot = amountAt(pack.getInventory(), 36, Material.SNOWBALL);
            boolean told = lines.size() == 1 && lines.getFirst().contains("it held")
                    && lines.getFirst().contains("SNOWBALL x 8");
            return verdict(failed && given.isEmpty() && inSlot == 2 && told, Checks.fmt("the undo's failure went out,"
                    + " with the one object: %b; given out %s (wanted none); 2 put in the slot since are still there:"
                    + " %d; the log %s", failed, given, inSlot, lines));
        }
    }

    /** Through the listener's own event, as a client's shift-click reaches it: cancelled, the game moves nothing. */
    private static final class ShiftClickWhoseSlotThrows extends OnceCheck {
        private static final int HELMET_SLOT = 36;

        @Override
        public String id() {
            return "pack_screen_shift_click_whose_slot_throws_is_not_left_to_the_game_as_well";
        }

        @Override
        public String claim() {
            return "An iron helmet shift-clicked in the player's own slots, which throw as it is taken out: the error"
                    + " goes out, the click is cancelled, so that the game does not move it too, and the helmet is in"
                    + " the player's slot only; clicked again it is worn, once; with items in doubt the"
                    + " plugin puts nothing on for a shift-click and does not cancel it (what the game does with the"
                    + " click then is not asked here)";
        }

        /** The pack above and the player's slots below, whose next change throws before it takes effect if armed. */
        private static InventoryView view(StandInPlayer player, Inventory above, Inventory below, boolean[] armed) {
            return view(player, above, below, armed, null);
        }

        /** As above, with this item on the cursor. */
        static InventoryView view(StandInPlayer player, Inventory above, Inventory below, boolean[] armed,
                                  ItemStack cursor) {
            int size = above.getSize();
            return (InventoryView) Proxy.newProxyInstance(InventoryView.class.getClassLoader(),
                    new Class<?>[] {InventoryView.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "getPlayer" -> player.asPlayer();
                        case "getCursor" -> cursor;
                        case "getTopInventory" -> above;
                        case "getBottomInventory" -> below;
                        case "getInventory" -> (int) args[0] < size ? above : below;
                        case "convertSlot" -> (int) args[0] < size ? args[0] : (int) args[0] - size;
                        case "getItem" -> (int) args[0] < size ? above.getItem((int) args[0])
                                : below.getItem((int) args[0] - size);
                        case "setItem" -> {
                            if (armed[0]) {
                                armed[0] = false;
                                throw new IllegalStateException(STAGED);
                            }
                            boolean inPack = (int) args[0] < size;
                            (inPack ? above : below).setItem((int) args[0] - (inPack ? 0 : size), (ItemStack) args[1]);
                            yield null;
                        }
                        case "equals" -> proxy == args[0];
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "toString" -> "a stand-in pack screen with the player's slots";
                        default -> method.getReturnType() == boolean.class ? Boolean.FALSE
                                : method.getReturnType() == int.class ? Integer.valueOf(0) : null;
                    });
        }

        /** Nobody has the pack any more by the time of the tidying, a tick later: it does nothing here. */
        private static CompanionRoster nobody() {
            return nobody(() -> { });
        }

        /** As above, its records shadows; {@code recorded} is run each time the record is to be written. */
        static CompanionRoster nobody(Runnable recorded) {
            return (CompanionRoster) Proxy.newProxyInstance(CompanionRoster.class.getClassLoader(),
                    new Class<?>[] {CompanionRoster.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "all" -> List.of();
                        case "ownsPack", "letsMoveOn" -> Boolean.TRUE;
                        case "recordNow" -> {
                            recorded.run();
                            yield null;
                        }
                        default -> method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    });
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            Inventory above = pack.getInventory();
            Inventory below = Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS);
            below.setItem(0, new ItemStack(Material.IRON_HELMET));
            boolean[] armed = {true};
            InventoryView view = view(new StandInPlayer(arena.at(-6.0, 0, Arena.FACING_PLUS_X)), above, below, armed);
            PackScreens screens = new PackScreens(JavaPlugin.getPlugin(SpikePlugin.class), nobody(), null);
            Supplier<InventoryClickEvent> shiftClick = () -> new InventoryClickEvent(view,
                    InventoryType.SlotType.CONTAINER, above.getSize(), ClickType.SHIFT_LEFT,
                    InventoryAction.MOVE_TO_OTHER_INVENTORY);
            InventoryClickEvent first = shiftClick.get();
            boolean threw = threw(() -> click(screens, first));
            String afterThrow = helmets(above, below);
            InventoryClickEvent second = shiftClick.get();
            RuntimeException again = thrownBy(() -> click(screens, second));
            String afterWorking = helmets(above, below);
            above.setItem(HELMET_SLOT, null);
            pack.markEmptySlots();
            below.setItem(0, new ItemStack(Material.IRON_HELMET));
            putInDoubt(pack);
            InventoryClickEvent third = shiftClick.get();
            RuntimeException inDoubt = thrownBy(() -> click(screens, third));
            String afterDoubt = helmets(above, below);
            boolean pass = threw && first.isCancelled() && afterThrow.equals("worn 0, below 1") && again == null
                    && second.isCancelled() && afterWorking.equals("worn 1, below 0") && inDoubt == null
                    && !third.isCancelled() && afterDoubt.equals("worn 0, below 1");
            return verdict(pass, Checks.fmt("a slot that throws: the error went out %b, cancelled %b, helmets %s; one"
                    + " that works: thrown %s, cancelled %b, helmets %s; with items in doubt the plugin's"
                    + " part: thrown %s, cancelled %b, helmets %s", threw, first.isCancelled(),
                    afterThrow, again, second.isCancelled(), afterWorking, inDoubt, third.isCancelled(), afterDoubt));
        }

        private static String helmets(Inventory above, Inventory below) {
            return Checks.fmt("worn %d, below %d", amountAt(above, HELMET_SLOT, Material.IRON_HELMET),
                    amountOf(below, CompanionPack.STORAGE_SLOTS, Material.IRON_HELMET));
        }
    }

    private static final class HungerGiveInDoubt extends OnceWithACompanion {
        @Override
        public String id() {
            return "hunger_give_with_items_in_doubt_gives_nothing_and_says_so";
        }

        @Override
        public String claim() {
            return "/companion hunger give bread 2: the bread is in the pack and the line says so; with items in doubt"
                    + " the same command adds none, and the answer is the owner's line on that";
        }

        @Override
        Outcome run(Arena arena) {
            HungerCommand command = new HungerCommand();
            List<String> words = List.of("give", "bread", "2");
            int before = bread();
            command.answer(companion, words);
            int given = bread() - before;
            putInDoubt(companion.pack());
            String answer = command.answer(companion, words);
            int givenInDoubt = bread() - before - given;
            return verdict(given == 2 && givenInDoubt == 0 && IN_DOUBT_LINE.equals(answer), Checks.fmt("bread given %d"
                    + " (wanted 2), with items in doubt %d (wanted 0); the answer then: %s", given, givenInDoubt,
                    answer));
        }

        private int bread() {
            return amountOf(companion.pack().getInventory(), CompanionPack.STORAGE_SLOTS, Material.BREAD);
        }
    }

    private static final class MarkerClickInDoubt extends OnceCheck {
        private static final int HELMET_SLOT = 36;

        @Override
        public String id() {
            return "pack_screen_marker_click_with_items_in_doubt_wears_nothing";
        }

        @Override
        public String claim() {
            return "An iron helmet on the cursor clicked onto the empty helmet slot's marker with items in doubt: the"
                    + " click is cancelled, the slot still holds its marker, and no slot of the pack has a helmet";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            Inventory above = pack.getInventory();
            putInDoubt(pack);
            InventoryView view = ShiftClickWhoseSlotThrows.view(
                    new StandInPlayer(arena.at(-6.0, 0, Arena.FACING_PLUS_X)), above,
                    Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS), new boolean[1],
                    new ItemStack(Material.IRON_HELMET));
            PackScreens screens = new PackScreens(JavaPlugin.getPlugin(SpikePlugin.class),
                    ShiftClickWhoseSlotThrows.nobody(), null);
            InventoryClickEvent click = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, HELMET_SLOT,
                    ClickType.LEFT, InventoryAction.SWAP_WITH_CURSOR);
            RuntimeException thrown = thrownBy(() -> click(screens, click));
            boolean marker = CompanionPack.isMarker(above.getItem(HELMET_SLOT));
            int helmets = amountOf(above, CompanionPack.STORAGE_SLOTS, Material.IRON_HELMET);
            return verdict(thrown == null && click.isCancelled() && marker && helmets == 0, Checks.fmt("thrown %s,"
                    + " cancelled %b, the helmet slot holds its marker %b, helmets in the carried slots %d", thrown,
                    click.isCancelled(), marker, helmets));
        }
    }

    /** A meal takes the game 32 ticks: long enough after the doubt, one that went on would have been eaten. */
    private static final class MealInHandAsTheDoubtComes extends ScriptedCompanionCheck {
        private static final int HUNGRY = 6;
        private static final int LOOK_AFTER = 40;
        private int doubtAt = -1;
        private final MealWatch meal = new MealWatch();

        @Override
        public String id() {
            return "meal_in_hand_as_items_get_in_doubt_is_kept_beside_the_pack_and_not_eaten";
        }

        @Override
        public String claim() {
            return "A hungry companion with 8 bread, one of them in its hand, as items get in doubt: 40 ticks later it"
                    + " is not eating, 7 are in the pack and the one is kept beside it, none lies on the ground, and"
                    + " its food level has not gone up";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == WORK_AT) {
                companion.pack().getInventory().remove(Material.BREAD);
                companion.pack().getInventory().addItem(new ItemStack(Material.BREAD, 8));
                companion.hunger().set(HUNGRY, 0.0F);
            }
            if (doubtAt < 0) {
                if (tick > WORK_AT && meal.seenToBegin(companion)) {
                    putInDoubt(companion.pack());
                    doubtAt = tick;
                }
                return null;
            }
            if (tick < doubtAt + LOOK_AFTER) {
                return null;
            }
            int inPack = amountOf(companion.pack().getInventory(), CompanionPack.STORAGE_SLOTS, Material.BREAD);
            int kept = amountIn(companion.keptForThePack(), Material.BREAD);
            int lying = onTheGround(body(), Material.BREAD);
            int food = companion.hunger().foodLevel();
            boolean pass = !companion.isEating() && !body().hasActiveItem() && inPack == 7 && kept == 1 && lying == 0
                    && food <= HUNGRY;
            return verdict(pass, Checks.fmt("eating %b, an item in use %b; bread in the pack %d (wanted 7), kept beside"
                    + " it %d (wanted 1), on the ground %d (wanted 0); food %d (wanted at most 6); %s",
                    companion.isEating(), body().hasActiveItem(), inPack, kept, lying, food,
                    meal.detail(companion)));
        }
    }

    private static final class ResumeBeforeTheNextTick extends OnceWithACompanion {
        @Override
        public String id() {
            return "resume_with_items_in_doubt_before_the_next_tick_takes_nothing_up";
        }

        @Override
        public String claim() {
            return "A job set aside by a hold, items in doubt, and resume before the companion's next tick: the outcome"
                    + " is nothing_waiting, which is then true: no job in hand and none waiting; the owner hears the"
                    + " line on the doubt again and nothing else";
        }

        @Override
        Outcome run(Arena arena) {
            companion.start(new LoopChecks.Chores("chores"));
            companion.order(Stance.Order.HOLD);
            boolean staged = !companion.workload().hasErrand() && companion.workload().waitingJobs() == 1;
            putInDoubt(companion.pack());
            int before = owner.told().size();
            String outcome = CompanionOrders.apply(companion, OrderWord.RESUME, Map.of(),
                    CompanionOrders.WhenRefused.TYPED).outcome().name();
            List<String> told = List.copyOf(owner.told().subList(before, owner.told().size()));
            boolean none = !companion.workload().hasErrand() && companion.workload().waitingJobs() == 0;
            return verdict(staged && outcome.equals("NOTHING_WAITING") && none && told.equals(List.of(IN_DOUBT_LINE)),
                    Checks.fmt("one job set aside %b; the outcome %s; no job in hand or waiting %b; the owner heard %s",
                            staged, outcome, none, told));
        }
    }

    private static final class GiveToOwnerInDoubt extends OnceWithACompanion {
        @Override
        public String id() {
            return "giving_to_the_owner_with_items_in_doubt_drops_nothing_and_gives_it_back";
        }

        @Override
        public String claim() {
            return "3 logs to give to an owner with room for them, items in doubt: none goes into the owner's"
                    + " inventory, none lies on the ground, nothing is thrown, and the 3 come back to the caller to"
                    + " keep";
        }

        @Override
        Outcome run(Arena arena) {
            putInDoubt(companion.pack());
            Inventory carried = Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS);
            owner.carries(carried);
            GiveToOwner.Given given = GiveToOwner.give(owner, new ItemStack(Material.OAK_LOG, 3),
                    companion.pack().moves(), said::add);
            int withOwner = amountOf(carried, CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            int lying = amountIn(arena.world.getNearbyEntitiesByType(Item.class, owner.location(), 6.0).stream()
                    .map(Item::getItemStack).toList(), Material.OAK_LOG);
            int back = amountIn(given.refused(), Material.OAK_LOG);
            return verdict(withOwner == 0 && lying == 0 && back == 3 && given.inInventory() == 0
                    && given.place() == PutAwayLines.Place.KEPT, Checks.fmt("with the owner %d, on the ground %d, given"
                    + " back %d (wanted 3), said to be in the inventory %d, the place %s", withOwner, lying, back,
                    given.inInventory(), given.place()));
        }
    }

    /** Issue 434, a review's finding: the notice's Error went out in place of the undo's failure, as if undone. */
    private static final class GiveToOwnerWhoseUndoAndNoticeThrow extends OnceWithACompanion {
        @Override
        public String id() {
            return "giving_to_the_owner_whose_undo_and_notice_throw_says_the_undo_failed_and_drops_nothing";
        }

        @Override
        public String claim() {
            return "5 snowballs to give to an owner with room for 2, whose inventory takes them, throws, and throws as"
                    + " it is put back, and an Error from whoever is told of it: the undo's failure goes out with that"
                    + " Error beside it, items are in doubt, 2 are with the owner and none lies on the ground";
        }

        @Override
        Outcome run(Arena arena) {
            Inventory carried = withRoomForSnowballs(2);
            boolean[] armed = {true};
            owner.carries(thatCannotBePutBack(carried, armed));
            AssertionError unheard = new AssertionError(STAGED);
            ItemMoves moves = new ItemMoves();
            moves.whenInDoubt(line -> {
                throw unheard;
            });
            Throwable thrown = null;
            try {
                GiveToOwner.give(owner, new ItemStack(Material.SNOWBALL, 5), moves, said::add);
            } catch (RuntimeException | AssertionError out) {
                thrown = out;
            }
            armed[0] = false;
            int withOwner = amountOf(carried, CompanionPack.STORAGE_SLOTS, Material.SNOWBALL) - 14;
            int lying = amountIn(arena.world.getNearbyEntitiesByType(Item.class, owner.location(), 6.0).stream()
                    .map(Item::getItemStack).toList(), Material.SNOWBALL);
            boolean undoFailed = thrown instanceof GiveBack.UndoFailed
                    && List.of(thrown.getSuppressed()).contains(unheard);
            return verdict(undoFailed && moves.inDoubt() && withOwner == 2 && lying == 0, Checks.fmt("the undo's"
                    + " failure went out with the Error beside it: %b (thrown %s); in doubt %b; with the owner %d"
                    + " (wanted 2), on the ground %d (wanted 0)", undoFailed, thrown, moves.inDoubt(), withOwner,
                    lying));
        }
    }

    /** The tidying as it leaves is the pack's own and cannot be made to throw here: the move that fails is staged. */
    private static final class DoubtAsItLeaves extends OnceWithACompanion {
        @Override
        public String id() {
            return "items_in_doubt_as_it_leaves_by_itself_are_told_without_the_pack_to_take_from";
        }

        @Override
        public String claim() {
            return "A move that can be neither done nor undone once the companion has begun to leave by itself: the"
                    + " owner hears that they are leaving, not that they follow and fight or that the pack can be taken"
                    + " from; back again, still in doubt, a job is refused with the line that says so";
        }

        @Override
        Outcome run(Arena arena) {
            int before = owner.told().size();
            companion.startsToLeave();
            putInDoubt(companion.pack());
            List<String> leaving = List.copyOf(owner.told().subList(before, owner.told().size()));
            companion.comesBack();
            boolean refused = !companion.start(new LoopChecks.Chores("chores"));
            String back = owner.told().getLast();
            boolean pass = leaving.equals(List.of(IN_DOUBT_AS_THEY_LEAVE_LINE)) && refused
                    && IN_DOUBT_LINE.equals(back);
            return verdict(pass, Checks.fmt("as it leaves the owner heard %s; back, a job refused %b with: %s", leaving,
                    refused, back));
        }
    }

    private static final class DoubtOfADeadOne extends OnceWithACompanion {
        @Override
        public String id() {
            return "items_in_doubt_of_a_dead_companion_are_told_without_following_and_fighting";
        }

        @Override
        public String claim() {
            return "Items in doubt and the companion killed: /companion hunger give is answered, and a job refused,"
                    + " with the line that says that they are dead and move no more items when they are back, and not"
                    + " that they follow and fight; no bread is added";
        }

        @Override
        Outcome run(Arena arena) {
            putInDoubt(companion.pack());
            body().setHealth(0.0);
            Inventory pack = companion.pack().getInventory();
            int before = amountOf(pack, CompanionPack.STORAGE_SLOTS, Material.BREAD);
            String answer = new HungerCommand().answer(companion, List.of("give", "bread", "2"));
            int added = amountOf(pack, CompanionPack.STORAGE_SLOTS, Material.BREAD) - before;
            boolean refused = !companion.start(new LoopChecks.Chores("chores"));
            String told = owner.told().getLast();
            boolean pass = IN_DOUBT_WHILE_DEAD_LINE.equals(answer) && added == 0 && refused
                    && IN_DOUBT_WHILE_DEAD_LINE.equals(told);
            return verdict(pass, Checks.fmt("food by command answered: %s; bread added %d; a job refused %b with: %s",
                    answer, added, refused, told));
        }
    }

    private static ItemStack named(Material type, int amount) {
        ItemStack item = new ItemStack(type, amount);
        item.editMeta(meta -> meta.customName(Component.text(NAME)));
        return item;
    }

    private static final class PlantingTakesANamedOne extends OnceWithACompanion {
        private static final int ROOF_DY = 5;
        private static final int LIGHT_FOR_WHEAT = 9;
        private static final int LIT_BY = 40;

        @Override
        public int timeoutTicks() {
            return LIT_BY + 10;
        }

        /** Wheat needs light to be planted, so there is a gap in the roof, and damp farmland does not turn to dirt. */
        @Override
        public void start(Arena arena) {
            super.start(arena);
            arena.block(2, 0, 2, Material.DIRT);
            arena.blockWithoutUpdates(2, 0, -2, Material.FARMLAND.createBlockData("[moisture=7]"));
            arena.block(2, ROOF_DY, -2, Material.AIR);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            boolean dark = spot(arena, 2, -2).getLightFromSky() < LIGHT_FOR_WHEAT;
            return dark && tick < LIT_BY ? null : super.observe(arena, tick, fresh);
        }

        @Override
        public String id() {
            return "planting_takes_a_named_sapling_or_seed_out_of_the_pack";
        }

        @Override
        public String claim() {
            return "8 named oak saplings and 8 named wheat seeds, no plain ones: a sapling planted on dirt and wheat on"
                    + " farmland take one each, and 7 of each, named as they were, are left";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            pack.getInventory().setItem(0, named(Material.OAK_SAPLING, 8));
            pack.getInventory().setItem(1, named(Material.WHEAT_SEEDS, 8));
            Worker worker = workerOf(body(), pack, owner, new ArrayList<>());
            Block foot = spot(arena, 2, 2);
            Block plot = spot(arena, 2, -2);
            Planting.Result sapling = Planting.plant(worker, foot, Material.OAK_SAPLING,
                    Material.OAK_SAPLING.createBlockData(), new Pauses());
            Planting.Result wheat = Planting.plant(worker, plot, Material.WHEAT_SEEDS,
                    Material.WHEAT.createBlockData(), new Pauses());
            boolean left = named(Material.OAK_SAPLING, 7).equals(pack.getInventory().getItem(0))
                    && named(Material.WHEAT_SEEDS, 7).equals(pack.getInventory().getItem(1));
            return verdict(sapling == Planting.Result.PLANTED && wheat == Planting.Result.PLANTED && left
                    && foot.getType() == Material.OAK_SAPLING && plot.getType() == Material.WHEAT,
                    Checks.fmt("sapling %s, the block %s; wheat %s, the block %s; 7 named of each left: %b (%s, %s)",
                            sapling, foot.getType(), wheat, plot.getType(), left, pack.getInventory().getItem(0),
                            pack.getInventory().getItem(1)));
        }
    }

    /** The block an entity stands in, at these offsets. */
    private static Block spot(Arena arena, int dx, int dz) {
        return arena.at(dx, dz, 0.0F).getBlock();
    }

    private static final class PlantingWhoseBlockThrows extends OnceWithACompanion {
        @Override
        public String id() {
            return "planting_whose_block_throws_leaves_the_sapling_in_the_pack_only";
        }

        @Override
        public String claim() {
            return "8 saplings and a spot that throws just after the sapling stands there: the error goes out, the 8"
                    + " are in the pack and the spot is air again; planted again, 7 are left and the sapling stands";
        }

        @Override
        Outcome run(Arena arena) {
            arena.block(2, 0, 2, Material.DIRT);
            Block real = spot(arena, 2, 2);
            boolean[] armed = {true};
            Block throwing = standIn(Block.class, real, Map.of("setBlockData", args -> {
                real.setBlockData((BlockData) args[0]);
                if (armed[0]) {
                    armed[0] = false;
                    throw new IllegalStateException(STAGED);
                }
                return null;
            }));
            CompanionPack pack = new CompanionPack("Ranger");
            pack.getInventory().setItem(0, new ItemStack(Material.OAK_SAPLING, 8));
            Worker worker = workerOf(body(), pack, owner, new ArrayList<>());
            Runnable plant = () -> Planting.plant(worker, throwing, Material.OAK_SAPLING,
                    Material.OAK_SAPLING.createBlockData(), new Pauses());
            boolean threw = threw(plant);
            int kept = amountAt(pack.getInventory(), 0, Material.OAK_SAPLING);
            Material spot = real.getType();
            RuntimeException again = thrownBy(plant);
            int left = amountAt(pack.getInventory(), 0, Material.OAK_SAPLING);
            return verdict(threw && kept == 8 && spot.isAir() && again == null && left == 7
                    && real.getType() == Material.OAK_SAPLING, Checks.fmt("the error went out: %b; saplings in the pack"
                    + " %d (wanted 8), the spot %s (wanted air); planted again: %d (wanted 7), the spot %s, thrown %s",
                    threw, kept, spot, left, real.getType(), again));
        }
    }

    private static final class MealWhosePackThrowsAtTheStart extends OnceCheck {
        @Override
        public String id() {
            return "meal_whose_pack_throws_as_the_food_is_taken_keeps_every_piece";
        }

        @Override
        public String claim() {
            return "A hungry companion, 3 bread, and a pack that throws just after one was taken out for the meal: the"
                    + " error goes out, the 3 are in the pack and none in hand; on the next try one is eaten and 2 are"
                    + " in the pack";
        }

        @Override
        Outcome run(Arena arena) {
            boolean[] armed = {false};
            CompanionPack pack = new CompanionPack("Ranger", real -> standIn(Inventory.class, real, Map.of("removeItem",
                    args -> {
                        Object notThere = real.removeItem((ItemStack[]) args[0]);
                        if (armed[0]) {
                            armed[0] = false;
                            throw new IllegalStateException(STAGED);
                        }
                        return notThere;
                    })));
            pack.getInventory().setItem(0, new ItemStack(Material.BREAD, 3));
            Hunger hunger = new Hunger();
            hunger.set(5, 0.0F);
            Meal meal = new Meal(pack, hunger, line -> { }, "Ranger", line -> { });
            Mannequin body = arena.mannequin(0, 0);
            armed[0] = true;
            boolean threw = threw(() -> meal.tick(body));
            int kept = amountAt(pack.getInventory(), 0, Material.BREAD);
            boolean inHand = meal.isEating();
            RuntimeException again = thrownBy(() -> meal.tick(body));
            int left = amountAt(pack.getInventory(), 0, Material.BREAD);
            return verdict(threw && kept == 3 && !inHand && again == null && meal.isEating() && left == 2,
                    Checks.fmt("the error went out: %b; bread in the pack %d (wanted 3), in hand %b; on the next try"
                            + " eating %b, in the pack %d (wanted 2), thrown %s", threw, kept, inHand, meal.isEating(),
                            left, again));
        }
    }

    private static final class PickupWhoseGroundRefuses extends OnceWithACompanion {
        @Override
        public String id() {
            return "pickup_whose_ground_write_is_refused_leaves_every_log_on_the_ground";
        }

        @Override
        public String claim() {
            return "5 logs on the ground, room for all, and an item that throws as it is to be removed and stays: the"
                    + " error goes out, the 5 are on the ground and none in the pack";
        }

        @Override
        Outcome run(Arena arena) {
            Item real = dropLogs(arena, body(), 5);
            Item refusing = standIn(Item.class, real, Map.of("remove", args -> {
                throw new IllegalStateException(STAGED);
            }));
            World world = standIn(World.class, body().getWorld(), Map.of("getNearbyEntities",
                    args -> List.of(refusing)));
            Mannequin beside = standIn(Mannequin.class, body(), Map.of("getWorld", args -> world,
                    "playPickupItemAnimation", args -> null));
            CompanionPack pack = new CompanionPack("Ranger");
            Pickup pickup = new Pickup();
            boolean threw = threw(() -> pickup.tick(workerOf(beside, pack, owner, new ArrayList<>())));
            int inPack = amountOf(pack.getInventory(), CompanionPack.STORAGE_SLOTS, Material.OAK_LOG);
            int onGround = real.isValid() ? real.getItemStack().getAmount() : 0;
            int counted = pickup.taken(Material.OAK_LOG::equals);
            return verdict(threw && inPack == 0 && onGround == 5 && counted == 0, Checks.fmt("the error went out: %b;"
                    + " logs in the pack %d (wanted 0), on the ground %d (wanted 5), counted %d (wanted 0)", threw,
                    inPack, onGround, counted));
        }
    }

    private static final class DropThatThrowsOnceItLies extends OnceWithACompanion {
        @Override
        public String id() {
            return "drop_that_throws_once_the_item_lies_there_counts_as_dropped";
        }

        @Override
        public String claim() {
            return "5 snowballs dropped into a world that throws just after they lie there: nothing is thrown on, so"
                    + " nobody keeps them as well, and 5 lie on the ground";
        }

        @Override
        @SuppressWarnings("unchecked")
        Outcome run(Arena arena) {
            Location beside = body().getLocation();
            World throwing = standIn(World.class, beside.getWorld(), Map.of("dropItem", args -> {
                arena.track(arena.world.dropItem(beside, (ItemStack) args[1], (Consumer<? super Item>) args[2]));
                throw new IllegalStateException(STAGED);
            }));
            RuntimeException thrown = thrownBy(() -> PackHandOver.drop(new Location(throwing, beside.getX(),
                    beside.getY(), beside.getZ()), new ItemStack(Material.SNOWBALL, 5)));
            int lying = onTheGround(body(), Material.SNOWBALL);
            return verdict(thrown == null && lying == 5, Checks.fmt("thrown on %s; snowballs on the ground %d (wanted"
                    + " 5)", thrown, lying));
        }
    }

    /** Where the record's door (#446) and items in doubt (#452) meet: the doubt is asked first. */
    private static final class DoorWithItemsInDoubt extends OnceCheck {
        private static final int HELMET_SLOT = 36;

        @Override
        public String id() {
            return "pack_door_is_not_asked_and_says_nothing_with_items_in_doubt";
        }

        @Override
        public String claim() {
            return "A door that refuses everything, items in doubt: for an iron helmet shift-clicked in the player's"
                    + " own slots, one on the cursor clicked onto the helmet slot's marker, a hand-over and a job the"
                    + " door is asked 0 times and the owner hears nothing; the shift-click is not cancelled, the"
                    + " marker's click is, nothing is worn and nothing recorded; before the doubt the shift-click is"
                    + " refused with the door's line";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            int[] asked = {0};
            pack.attach((incoming, displaced, move) -> {
                asked[0]++;
                return "too heavy";
            });
            Inventory above = pack.getInventory();
            Inventory below = Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS);
            ItemStack helmet = new ItemStack(Material.IRON_HELMET);
            below.setItem(0, helmet);
            StandInPlayer player = new StandInPlayer(arena.at(-6.0, 0, Arena.FACING_PLUS_X));
            InventoryView view = ShiftClickWhoseSlotThrows.view(player, above, below, new boolean[1], helmet);
            int[] recorded = {0};
            PackScreens screens = new PackScreens(JavaPlugin.getPlugin(SpikePlugin.class),
                    ShiftClickWhoseSlotThrows.nobody(() -> recorded[0]++), null);
            Supplier<InventoryClickEvent> shiftClick = () -> new InventoryClickEvent(view,
                    InventoryType.SlotType.CONTAINER, above.getSize(), ClickType.SHIFT_LEFT,
                    InventoryAction.MOVE_TO_OTHER_INVENTORY);
            InventoryClickEvent before = shiftClick.get();
            click(screens, before);
            int askedBefore = asked[0];
            boolean refused = before.isCancelled() && askedBefore > 0 && player.heard().equals(List.of("too heavy"));
            putInDoubt(pack);
            InventoryClickEvent shift = shiftClick.get();
            InventoryClickEvent marker = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, HELMET_SLOT,
                    ClickType.LEFT, InventoryAction.SWAP_WITH_CURSOR);
            RuntimeException thrown = thrownBy(() -> {
                click(screens, shift);
                click(screens, marker);
            });
            String handOver = pack.refusalForHandOver(List.of(helmet));
            String job = pack.refusalForAJob(helmet);
            int askedInDoubt = asked[0] - askedBefore;
            boolean clicks = !shift.isCancelled() && marker.isCancelled();
            boolean nothingWorn = CompanionPack.isMarker(above.getItem(HELMET_SLOT));
            boolean pass = refused && thrown == null && askedInDoubt == 0 && handOver == null && job == null && clicks
                    && nothingWorn && recorded[0] == 0 && player.heard().size() == 1;
            return verdict(pass, Checks.fmt("before the doubt refused with the line: %b; in doubt: thrown %s, the door"
                    + " asked %d times (wanted 0), a hand-over told %s, a job %s, the shift-click cancelled %b, the"
                    + " marker's %b, the marker still there %b, recorded %d (wanted 0); the owner heard %s", refused,
                    thrown, askedInDoubt, handOver, job, shift.isCancelled(), marker.isCancelled(), nothingWorn,
                    recorded[0], player.heard()));
        }
    }

    /** The order of a move of ours in the pack's window: the door, the move with its undo, the record. */
    private static final class DoorThenMoveThenRecord extends OnceCheck {
        @Override
        public String id() {
            return "pack_door_is_asked_before_a_move_that_throws_and_the_record_is_written_once_it_is_undone";
        }

        @Override
        public String claim() {
            return "An iron helmet shift-clicked in the player's own slots, which throw as it is taken out, seen by"
                    + " the last handler alone: while the door refuses, its line is told, the click is cancelled, no"
                    + " slot is written and nothing is recorded; once the door takes it, the error goes out, the click"
                    + " is cancelled, and the record is written once, with the helmet back in the player's slot only";
        }

        @Override
        Outcome run(Arena arena) {
            CompanionPack pack = new CompanionPack("Ranger");
            boolean[] refuses = {true};
            pack.attach((incoming, displaced, move) -> refuses[0] ? "too heavy" : null);
            Inventory above = pack.getInventory();
            Inventory below = Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS);
            below.setItem(0, new ItemStack(Material.IRON_HELMET));
            boolean[] armed = {true};
            StandInPlayer player = new StandInPlayer(arena.at(-6.0, 0, Arena.FACING_PLUS_X));
            InventoryView view = ShiftClickWhoseSlotThrows.view(player, above, below, armed);
            List<String> recorded = new ArrayList<>();
            PackScreens screens = new PackScreens(JavaPlugin.getPlugin(SpikePlugin.class),
                    ShiftClickWhoseSlotThrows.nobody(
                            // The counts are the same before the attempt and after the undo; the switch differs.
                            () -> recorded.add((armed[0] ? "before the move: " : "after it: ")
                                    + ShiftClickWhoseSlotThrows.helmets(above, below))), null);
            Supplier<InventoryClickEvent> shiftClick = () -> new InventoryClickEvent(view,
                    InventoryType.SlotType.CONTAINER, above.getSize(), ClickType.SHIFT_LEFT,
                    InventoryAction.MOVE_TO_OTHER_INVENTORY);
            InventoryClickEvent refused = shiftClick.get();
            RuntimeException atTheDoor = thrownBy(() -> screens.onPackClickLast(refused));
            boolean stopped = atTheDoor == null && refused.isCancelled() && armed[0] && recorded.isEmpty()
                    && player.heard().equals(List.of("too heavy"));
            refuses[0] = false;
            InventoryClickEvent taken = shiftClick.get();
            boolean threw = threw(() -> screens.onPackClickLast(taken));
            boolean pass = stopped && threw && taken.isCancelled() && !pack.moves().inDoubt()
                    && recorded.equals(List.of("after it: worn 0, below 1"));
            return verdict(pass, Checks.fmt("the door refused before any write: %b (thrown %s, the owner heard %s);"
                    + " once it takes the helmet: the error went out %b, cancelled %b, in doubt %b, recorded %s (wanted"
                    + " once, after it: worn 0, below 1)", stopped, atTheDoor, player.heard(), threw,
                    taken.isCancelled(), pack.moves().inDoubt(), recorded));
        }
    }

    /** The off-hand key over a slot of the pack, the exchange the record's listener makes itself. */
    private static final class OffHandKeyThatThrows extends OnceCheck {
        @Override
        public String id() {
            return "pack_off_hand_key_that_throws_is_undone_and_recorded_or_leaves_items_in_doubt";
        }

        @Override
        public String claim() {
            return "The off-hand key over 3 bread in the pack with 2 torches in the off hand. First, the off hand cannot"
                    + " be written (the write throws before it takes): the click is cancelled, both are where they"
                    + " were, and that is recorded once. Then the off hand is emptied and the write throws, and every"
                    + " later write is refused: the pack's slot is given back and items are in doubt, and nothing more"
                    + " is recorded. In both no error goes out of the handler (SlotExchange answers UNDONE or"
                    + " UNKNOWN). Both keys pressed again, over a record that is a shadow, are left to the game, by"
                    + " both of our handlers: not cancelled, nothing moved by us";
        }

        /**
         * The player with this off hand, which is also hotbar slot 0; the two are run before and after each write to
         * it.
         */
        private static Player withOffHand(StandInPlayer player, ItemStack[] offHand, Runnable beforeWrite,
                                          Runnable afterWrite) {
            PlayerInventory carried = standIn(PlayerInventory.class, player.asPlayer().getInventory(), Map.of(
                    "getItemInOffHand", args -> offHand[0],
                    "setItemInOffHand", args -> {
                        beforeWrite.run();
                        offHand[0] = (ItemStack) args[0];
                        afterWrite.run();
                        return null;
                    },
                    "getItem", args -> offHand[0],
                    "setItem", args -> {
                        beforeWrite.run();
                        offHand[0] = (ItemStack) args[1];
                        afterWrite.run();
                        return null;
                    }));
            return standIn(Player.class, player.asPlayer(), Map.of("getInventory", args -> carried));
        }

        @Override
        Outcome run(Arena arena) {
            List<String> told = new ArrayList<>();
            boolean offHandKey = oneKey(arena, ClickType.SWAP_OFFHAND, told);
            boolean numberKey = oneKey(arena, ClickType.NUMBER_KEY, told);
            return verdict(offHandKey && numberKey, Checks.fmt("off-hand key ok %b, number key ok %b: %s", offHandKey,
                    numberKey, told));
        }

        /** One key, on a pack of its own: a write that throws before it takes, then one that empties the hand. */
        private boolean oneKey(Arena arena, ClickType key, List<String> told) {
            CompanionPack pack = new CompanionPack("Ranger");
            Inventory above = pack.getInventory();
            above.setItem(0, new ItemStack(Material.BREAD, 3));
            ItemStack[] offHand = {new ItemStack(Material.TORCH, 2)};
            boolean[] throwsOnce = {true};
            boolean[] staysDown = {false};
            int[] writes = {0};
            StandInPlayer standIn = new StandInPlayer(arena.at(-6.0, 0, Arena.FACING_PLUS_X));
            Player player = withOffHand(standIn, offHand, () -> {
                // Before the write takes: the first press's write throws and nothing is written. In the second, every
                // write after the first is refused too.
                if (staysDown[0] && ++writes[0] > 1) {
                    throw SAME;
                }
                if (!staysDown[0] && throwsOnce[0]) {
                    throwsOnce[0] = false;
                    throw new IllegalStateException(STAGED);
                }
            }, () -> {
                if (staysDown[0]) {
                    // After the first write of the second press: the hand is emptied, then the write throws.
                    offHand[0] = null;
                    throw SAME;
                }
            });
            InventoryView view = standIn(InventoryView.class, ShiftClickWhoseSlotThrows.view(standIn, above,
                    Bukkit.createInventory(null, CompanionPack.STORAGE_SLOTS), new boolean[1]),
                    Map.of("getPlayer", args -> player));
            List<String> recorded = new ArrayList<>();
            PackRecordEvents events = new PackRecordEvents(ShiftClickWhoseSlotThrows.nobody(
                    () -> recorded.add(places(above, offHand))), new BoundedLog(line -> { }, 10));
            Supplier<InventoryClickEvent> press = () -> new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER,
                    0, key, InventoryAction.HOTBAR_SWAP, 0);
            Consumer<InventoryClickEvent> atHighest = event -> {
                if (key == ClickType.SWAP_OFFHAND) {
                    events.onOffHandKey(event);
                } else {
                    events.onNumberKey(event);
                }
            };
            String asItWas = places(above, offHand);
            // The exchange catches what the places throw: it answers UNDONE or UNKNOWN, and no error goes out.
            InventoryClickEvent undone = press.get();
            RuntimeException outAtFirst = thrownBy(() -> atHighest.accept(undone));
            boolean back = outAtFirst == null && undone.isCancelled() && !pack.moves().inDoubt()
                    && recorded.equals(List.of(asItWas)) && places(above, offHand).equals(asItWas);
            staysDown[0] = true;
            InventoryClickEvent unknown = press.get();
            RuntimeException outAtSecond = thrownBy(() -> atHighest.accept(unknown));
            boolean doubt = outAtSecond == null && pack.moves().inDoubt() && recorded.size() == 1
                    && unknown.isCancelled();
            staysDown[0] = false;
            String inDoubt = places(above, offHand);
            // A handler after ours lifts the cancel of that very press: MONITOR cancels it again, so the game does not
            // exchange the two places a second time.
            unknown.setCancelled(false);
            events.onKeyLeftToTheGame(unknown);
            boolean once = unknown.isCancelled() && places(above, offHand).equals(inDoubt);
            // The next press, with the doubt already there, is left to the game by both of our handlers.
            InventoryClickEvent again = press.get();
            RuntimeException thrown = thrownBy(() -> {
                atHighest.accept(again);
                events.onKeyLeftToTheGame(again);
            });
            boolean left = thrown == null && !again.isCancelled() && places(above, offHand).equals(inDoubt)
                    && recorded.size() == 1;
            // A lift over a marker, and over a pack that takes nothing, is cancelled again, also in doubt.
            int markerSlot = -1;
            for (int slot = 0; slot < above.getSize() && markerSlot < 0; slot++) {
                markerSlot = CompanionPack.isMarker(above.getItem(slot)) ? slot : -1;
            }
            InventoryClickEvent overMarker = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER,
                    Math.max(markerSlot, 0), key, InventoryAction.HOTBAR_SWAP, 0);
            atHighest.accept(overMarker);
            overMarker.setCancelled(false);
            events.onKeyLeftToTheGame(overMarker);
            pack.startsToLeave();
            InventoryClickEvent overShut = press.get();
            atHighest.accept(overShut);
            overShut.setCancelled(false);
            events.onKeyLeftToTheGame(overShut);
            boolean cancelled = markerSlot >= 0 && overMarker.isCancelled() && overShut.isCancelled();
            told.add(Checks.fmt("%s: undone and recorded as it was %b (thrown %s); the hand emptied, undo refused,"
                    + " in doubt and not recorded %b (thrown %s); lifted again, cancelled once %b; next press left to"
                    + " the game %b (thrown %s); lifted over a marker (slot %d) and a shut pack, cancelled %b;"
                    + " recorded %s", key, back, outAtFirst, doubt, outAtSecond, once, left, thrown, markerSlot,
                    cancelled, recorded));
            return back && doubt && once && left && cancelled;
        }

        private static String places(Inventory above, ItemStack[] offHand) {
            return "slot 0 " + above.getItem(0) + ", off hand " + offHand[0];
        }
    }
}
