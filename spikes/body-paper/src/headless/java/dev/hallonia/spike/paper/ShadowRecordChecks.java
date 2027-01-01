package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.core.RecordShadow;
import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.kyori.adventure.text.Component;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/**
 * Step 3 of the fix for #434: the record's shadow, written in the background while play stays as it is, shown with the
 * game's own player ({@link RealPlayer}) and the demo's own join, quit and window handlers. What each check demands is
 * the stored-record page's rule for it and is worked out from the rule, not from a run: an item is never twice in
 * what a
 * save writes, inventory and shadow together, and it is there once unless it is on the cursor or on the ground.
 *
 * <p>Each rule that holds for both stores is shown over both, by one script: {@link #all} runs it over the shadow and
 * {@link #live} over the live record, which a join reads. Where a comment below says shadow, it holds for either.
 *
 * <p>Nothing here has run on a server yet (Hypothesis): the kinds of click other than a plain pick-up are sent by
 * {@link RealPlayer#click(int, int, String)} for the first time, and the order of events within a packet is the page's
 * fact P13, which these checks are the go or no-go of. Each check has a one-line fault edit that makes it fail, listed
 * in the pull request that brought it.
 */
final class ShadowRecordChecks {
    /** The raw number of the first hotbar slot in the pack's window: its 45 slots, then 27 above the hotbar. */
    static final int HOTBAR_RAW = 72;
    static final int OUTSIDE_THE_WINDOW = -999;

    private ShadowRecordChecks() {
    }

    /**
     * Over the shadow, with two that have no live twin: a write that throws, which freezes a live record
     * ({@link FreezeChecks}, {@link StandstillChecks}), and the one of the checks' own listeners, which is of no store.
     *
     * <p>When the shadow goes, this list goes from {@link Checks#all}, and {@link HearsOnlyItsOwnLogin} moves to
     * {@link #live}: the live checks run side by side too and rest on it. A check's arena is by its place in the whole
     * list, so each later check then stands in another arena.
     */
    static List<Check> all() {
        List<Check> checks = new ArrayList<>(over(RecordUse.SHADOW));
        checks.addAll(List.of(new WriteThatThrows(), new HearsOnlyItsOwnLogin()));
        return checks;
    }

    /** The same scripts over the live record, each under a name, a floor and a login of its own. */
    static List<Check> live() {
        return over(RecordUse.LIVE).stream().<Check>map(LiveTwin::new).toList();
    }

    /** Every check whose rule holds for both stores. */
    private static List<Check> over(RecordUse on) {
        return List.of(new ClickThenQuit(on), new OutlivesAChangeOfWorld(on), new ShiftClick(12, false, on),
                new ShiftClick(13, true, on), new AfterEachClick(on), new FollowsWorkAndMeals(on),
                new AtAQuit(17, false, on), new AtAQuit(18, true, on), new WhileLeavingAndPutAway(on),
                new TooHeavyIsNotTaken(on), new OverTheBoundIsWhole(on), new WriteTime(on),
                new OffHandKeyVetoedLater(on), new CancelledClickWearsNothing(on), new OffHandMadeHeavyLater(on),
                new PackMoveGap(on), new PackMoveTrace(on), new WornPieceAtTheExactBound(on),
                new HandOverIsRecorded(on), new KitIsRecorded(on), new HungerGiveIsRecorded(on),
                new FreshWithAQueuedScreenTask(on), new DoorAsksWhereTheItemGoes(on),
                new NotTheOwnersPackMovesNothing(on), new NumberKeyIsInTheFile(35, true, on),
                new NumberKeyIsInTheFile(36, false, on), new ShutPackStaysShut(38, true, on),
                new ShutPackStaysShut(39, false, on), new KeyExchangeIsExact(40, false, on),
                new KeyExchangeIsExact(41, true, on), new NumberKeyOutsideTheHotbarMovesNothing(42, on));
    }

    /** A check over the live record under the name of its twin over the shadow, so that a result says which it was. */
    private record LiveTwin(Check check) implements Check {
        @Override
        public String id() {
            return "live_" + check.id();
        }

        @Override
        public String claim() {
            return "Over the live record: " + check.claim();
        }

        @Override
        public int timeoutTicks() {
            return check.timeoutTicks();
        }

        @Override
        public void start(Arena arena) {
            check.start(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return check.tick(arena, tick);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return check.onTimeout(arena);
        }

        @Override
        public void onThrow(Arena arena) {
            check.onThrow(arena);
        }
    }

    /** A demo as the plugin's start makes it, from an empty settings file and with its owners' records live. */
    static DemoMode liveDemo(HeldBodies held, BedMarks beds, Path recordFolder) {
        return DemoMode.withSettingsFile(RealPlayerChecks.plugin(), held, beds, LoopCompanions.NONE,
                new YamlConfiguration(), line -> { }, InstantSource.system(), recordFolder, RecordUse.LIVE,
                StartMode.DEMO);
    }

    /**
     * The writes a container took: how many, the sum of their bytes as the record counts them, the sum of their time
     * and the longest.
     */
    private record Writes(long count, long bytes, long nanos, long slowest) {
        static final Writes NONE = new Writes(0, 0, 0, 0);

        static Writes of(RecordShadow.Cost cost) {
            return new Writes(cost.writes(), cost.bytes(), cost.nanos(), cost.slowest());
        }

        Writes and(long itsBytes, long itsNanos) {
            return new Writes(count + 1, bytes + itsBytes, nanos + itsNanos, Math.max(slowest, itsNanos));
        }
    }

    /** Counts the writes of a live record at its container, from the building of one to its set: it has no meter. */
    private static final class WriteMeter {
        private Writes writes = Writes.NONE;

        RecordKeeper.Container around(RecordKeeper.Container usual) {
            return new RecordKeeper.Container() {
                @Override
                public Reading read() {
                    return usual.read();
                }

                @Override
                public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                    long begun = System.nanoTime();
                    RecordKeeper.Built built = usual.build(record, ofTry);
                    return new RecordKeeper.Built(built.written(), () -> {
                        built.set().run();
                        writes = writes.and(record.counted(0L), System.nanoTime() - begun);
                    });
                }

                @Override
                public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                    return usual.buildOverWhatCannotBeRead(first);
                }
            };
        }
    }

    static Map<Material, Integer> tally(Collection<ItemStack> items) {
        Map<Material, Integer> found = new TreeMap<>();
        for (ItemStack item : items) {
            if (!Items.isNothing(item)) {
                found.merge(item.getType(), item.getAmount(), Integer::sum);
            }
        }
        return found;
    }

    /** Every slot that holds something, copied; of a player's own inventory the off hand (40) and what is worn too. */
    static Map<Integer, ItemStack> filledSlots(Inventory inventory) {
        Map<Integer, ItemStack> found = new TreeMap<>();
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (!Items.isNothing(contents[slot])) {
                found.put(slot, contents[slot].clone());
            }
        }
        return found;
    }

    static Map<Material, Integer> plus(Map<Material, Integer> one, Map<Material, Integer> other) {
        Map<Material, Integer> sum = new TreeMap<>(one);
        other.forEach((kind, amount) -> sum.merge(kind, amount, Integer::sum));
        return sum;
    }

    private static int of(Map<Material, Integer> tally, Material kind) {
        return tally.getOrDefault(kind, 0);
    }

    /** A line for each kind that is twice, or missing beyond what may be on the cursor or the ground. */
    static List<String> conservation(Map<Material, Integer> total, Map<Material, Integer> inFile,
                                             Map<Material, Integer> mayBeOutOfIt) {
        List<String> wrong = new ArrayList<>();
        for (Material kind : new TreeSet<>(plus(total, inFile).keySet())) {
            int want = of(total, kind);
            int have = of(inFile, kind);
            if (have > want) {
                wrong.add(kind + " twice (" + have + " of " + want + ")");
            } else if (have < want - of(mayBeOutOfIt, kind)) {
                wrong.add(kind + " missing (" + have + " of " + want + ", " + of(mayBeOutOfIt, kind) + " may be out)");
            }
        }
        return wrong;
    }

    /**
     * The two sides of a file, or of play: the owner's own slots, and the pack's with what is beside it.
     *
     * @param owners the owner's inventory by slot, empty slots left out
     * @param pack the pack's slots, empty ones and markers left out
     * @param beside what the companion has in no slot
     */
    private record Sides(Map<Integer, ItemStack> owners, Map<Integer, ItemStack> pack, List<ItemStack> beside) {
    }

    /**
     * One player on its floor with the demo's own handlers listening, a companion made at the join, and a script of
     * steps, one run for each tick: a step that returns {@link #WAIT} is asked again at the next tick, null goes on to
     * the next step, and an outcome ends the check.
     *
     * <p>Which store the demo writes is chosen here alone: its demo, the key a check reads it by and the count of its
     * writes. Where a name here says shadow, it is the record of the store the check runs over; a check of a join
     * ({@link JoinChecks}) makes its own demo and reads the live record by its own names, and the shadow by these.
     */
    abstract static class ShadowCheck extends RealPlayerChecks.RealPlayerCheck {
        static final Outcome WAIT = new Outcome(false, "waiting");

        interface Step {
            Outcome run();
        }

        /** From a check's floor to its live twin's: the shadow's are 10 to 42, so the live ones are 109 to 141. */
        private static final int TO_THE_LIVE_FLOORS = 99;

        final PlayerRecord trial = new PlayerRecord(PlayerRecord.TRIAL);
        /** The store this check runs over. */
        final RecordUse on;
        private final PlayerRecord judged;
        private final WriteMeter liveWrites = new WriteMeter();
        /** What the record said in the log, copied. */
        final List<String> lines = new ArrayList<>();
        final List<String> wrong = new ArrayList<>();
        DemoMode demo;
        /** What the plugin's stop does to the demo at work, once. */
        Runnable stopTheDemo;
        DemoCompanion companion;
        private final MealWatch meal = new MealWatch();
        private List<Step> steps;
        private int at;

        ShadowCheck(int number) {
            this(number, RecordUse.SHADOW);
        }

        ShadowCheck(int number, RecordUse on) {
            super(on == RecordUse.LIVE ? number + TO_THE_LIVE_FLOORS : number);
            this.on = on;
            judged = on == RecordUse.LIVE ? new PlayerRecord(PlayerRecord.KEY) : trial;
        }

        /** What wraps the shadow's container, for the check over the shadow that makes a write throw. */
        UnaryOperator<RecordShadow.Target> through() {
            return target -> target;
        }

        /** The bound for the sum; a check that crosses it makes it small. */
        long bound() {
            return RecordBound.BYTES;
        }

        abstract List<Step> script();

        /** The one way a listener of a check is registered: it hears this check's own login only. */
        final void hear(Listener listener) {
            hearAs(listener, login.id());
        }

        /** As {@link #hear}, for the login given: the harness check registers its probes by this too. */
        final void hearAs(Listener listener, java.util.UUID owner) {
            OwnLoginListener.register(listener, owner);
        }

        /** The demo of this check: as the plugin makes its own, over this check's store. */
        DemoMode demoOf(SpikePlugin plugin) {
            if (on == RecordUse.LIVE) {
                DemoMode live = liveDemo(plugin.heldBodies(), plugin.bedMarks(), CheckRecordFolders.fresh());
                live.liveSeams(new LiveRecord.Seams(liveWrites::around, UnaryOperator.identity(), bound(), lines::add,
                        LiveRecord.TrySeams.NONE), () -> { });
                return live;
            }
            DemoMode made = new DemoMode(plugin, plugin.heldBodies(), plugin.bedMarks(), CheckRecordFolders.fresh(),
                    RecordUse.SHADOW);
            made.shadowSeams(through(), bound(), lines::add);
            return made;
        }

        @Override
        final void beforeJoin() {
            putAtWork();
        }

        /**
         * A new demo, which hears this check's login and is ticked from now on, as the plugin's start does it, until
         * {@link #stopTheDemo}, or the check's end.
         */
        final void putAtWork() {
            SpikePlugin plugin = RealPlayerChecks.plugin();
            DemoMode made = demoOf(plugin);
            demo = made;
            // The pack's listeners are the plugin's own, from the same call its start registers them by.
            List<Listener> listeners = new ArrayList<>(List.of(made, made.requests()));
            listeners.addAll(made.packListeners());
            // Each of these hears the events of this check's own login only: the checks run side by side.
            listeners.forEach(this::hear);
            BukkitTask ticking = Bukkit.getScheduler().runTaskTimer(plugin, made::tick, 1L, 1L);
            stopTheDemo = () -> {
                if (!ticking.isCancelled()) {
                    ticking.cancel();
                    listeners.forEach(listener -> HandlerList.unregisterAll(listener));
                    made.removeAll();
                }
            };
            ending.onEnd(stopTheDemo);
        }

        @Override
        final Outcome play() {
            if (steps == null) {
                companion = demo.of(login.id());
                if (companion == null) {
                    return Outcome.fail("the join made no companion");
                }
                steps = script();
            }
            Outcome result = steps.get(at).run();
            if (result == WAIT) {
                return null;
            }
            at++;
            if (result != null) {
                return result;
            }
            return at >= steps.size() ? Outcome.fail("the script ended with no verdict") : null;
        }

        @Override
        String standing() {
            return "step " + at + " of " + (steps == null ? 0 : steps.size()) + "; the meal: "
                    + aboutTheMeal() + "; wrong so far " + wrong
                    + "; the record's lines " + lines;
        }

        // ---- steps ----

        static Step doIt(Runnable action) {
            return () -> {
                action.run();
                return null;
            };
        }

        static Step until(BooleanSupplier holds) {
            return () -> holds.getAsBoolean() ? null : WAIT;
        }

        /** Waits until {@code holds}; {@code then} runs in the very call that sees it, not a tick later. */
        static Step whenThen(BooleanSupplier holds, Runnable then) {
            return () -> {
                if (!holds.getAsBoolean()) {
                    return WAIT;
                }
                then.run();
                return null;
            };
        }

        /**
         * Waits until a meal is under way by the game's count (the piece in hand and the body using it), then does
         * the action in that same call: a meal the clock ends in between can't be missed by the action.
         */
        final Step whenAMealIsUnderWay(Runnable action) {
            return () -> {
                if (!meal.seenToBegin(companion)) {
                    return WAIT;
                }
                action.run();
                return null;
            };
        }

        /**
         * True from the look that sees a meal begin (the piece in hand and the body using the item); that look also
         * switches the wall-clock rule off for that meal ({@link MealWatch#seenToBegin}).
         */
        final boolean aMealHasBegun() {
            return meal.seenToBegin(companion);
        }

        /** True while a meal is under way by the game's count, as {@link #whenAMealIsUnderWay} asks it. */
        final boolean aMealIsUnderWay() {
            return meal.underWay(companion);
        }

        /** What the game said of the meal, for the detail of a check that still fails. */
        final String aboutTheMeal() {
            return companion == null ? "no companion yet" : meal.detail(companion);
        }

        static Step ticks(int count) {
            int[] left = {count};
            return () -> left[0]-- > 0 ? WAIT : null;
        }

        /** A verdict from what was found wrong: the check passes if nothing was. */
        Outcome verdict(String saw) {
            return wrong.isEmpty() ? Outcome.pass(saw)
                    : Outcome.fail(String.join("; ", wrong) + "; saw " + saw + "; the meal: " + aboutTheMeal());
        }

        void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        /** The plugin's tasks that wait to run, by their ids. */
        static Set<Integer> queuedTasks() {
            Set<Integer> ids = new TreeSet<>();
            for (BukkitTask task : Bukkit.getScheduler().getPendingTasks()) {
                if (task.getOwner() instanceof SpikePlugin) {
                    ids.add(task.getTaskId());
                }
            }
            return ids;
        }

        /** The tasks this click queued: at least one, its tidying, or the scene is not what the check says. */
        final Set<Integer> queuedByAClick(int slot, int button, String input) {
            Set<Integer> before = queuedTasks();
            player.clickNow(slot, button, input);
            Set<Integer> queued = queuedTasks();
            queued.removeAll(before);
            expect(!queued.isEmpty(), "not staged: the click queued no task");
            return queued;
        }

        /** Whether the server has taken each of these from its queue: a task that did nothing is gone too. */
        final void expectNoneWaits(Set<Integer> tasks) {
            Set<Integer> waiting = queuedTasks();
            waiting.retainAll(tasks);
            expect(waiting.isEmpty(), "not staged: the click's task has not had its turn");
        }

        // ---- what the pack, the shadow, the inventory and the file hold ----

        final CompanionPack pack() {
            return companion.pack();
        }

        final Inventory packInventory() {
            return companion.pack().getInventory();
        }

        final void setSlot(int slot, ItemStack item) {
            packInventory().setItem(slot, item);
        }

        /** What the pack carries: its slots 0 to 41 but the markers. */
        final Map<Integer, ItemStack> carried() {
            Map<Integer, ItemStack> found = new TreeMap<>();
            for (int slot : CompanionPack.CARRIED_SLOTS) {
                ItemStack item = packInventory().getItem(slot);
                if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
                    found.put(slot, item);
                }
            }
            return found;
        }

        /** What the companion has beside its pack: what a meal left, and the piece in its hand. */
        final List<ItemStack> beside() {
            List<ItemStack> found = new ArrayList<>(companion.keptForThePack());
            ItemStack inHand = companion.mealInHand();
            if (inHand != null) {
                found.add(inHand);
            }
            return found;
        }

        final Map<Material, Integer> inPack() {
            List<ItemStack> all = new ArrayList<>(carried().values());
            all.addAll(beside());
            return tally(all);
        }

        final Map<Material, Integer> inInventory(Player owner) {
            return tally(java.util.Arrays.asList(owner.getInventory().getContents()));
        }

        final Map<Material, Integer> onTheGround() {
            return tally(floor.itemsLying().stream().map(Item::getItemStack).toList());
        }

        /** What lies about and what is on the cursor, with place and age: a neighbour's drop or one of our own. */
        final String whatIsLoose() {
            return "on the cursor " + onTheCursor() + ", on the ground " + floor.itemsLying().stream()
                    .map(item -> item.getItemStack() + " at " + item.getLocation().toVector() + ", "
                            + item.getTicksLived() + " ticks old").toList()
                    + ", the owner at " + self().getLocation().toVector();
        }

        final Map<Material, Integer> onTheCursor() {
            return tally(List.of(self().getItemOnCursor()));
        }

        /** What this owner's record has taken so far, in this check's store. */
        final Writes writesSoFar() {
            return on == RecordUse.LIVE ? liveWrites.writes : Writes.of(demo.shadowCost(login.id()));
        }

        final PlayerRecord.Items shadowItems(Player owner) {
            Reading read = judged.read(owner.getPersistentDataContainer());
            return read.record() == null ? null : PlayerRecord.Items.of(read.record());
        }

        final Map<Material, Integer> inShadow(Player owner) {
            PlayerRecord.Items items = shadowItems(owner);
            if (items == null) {
                return Map.of();
            }
            List<ItemStack> all = new ArrayList<>(items.slots().values());
            all.addAll(items.beside());
            return tally(all);
        }

        /** True if the shadow in the live container is the pack, slot by slot, and holds what is beside it. */
        final boolean shadowIsPack() {
            PlayerRecord.Items items = shadowItems(self());
            if (items == null || !items.slots().equals(carried())) {
                return false;
            }
            return items.beside().size() == beside().size();
        }

        /** Everything the game would save for the owner at once: what a second player reads from the file. */
        final Map<Material, Integer> savedInFile() {
            Player second = fromItsFile();
            return plus(inInventory(second), inShadow(second));
        }

        /** The owner saved right now, and what the file then holds of inventory and shadow together. */
        final Map<Material, Integer> savedNow() {
            self().saveData();
            return savedInFile();
        }

        /** The owner saved right now, and each side of the file on its own, slot by slot. */
        final Sides savedSides() {
            self().saveData();
            Player file = fromItsFile();
            PlayerRecord.Items items = shadowItems(file);
            return new Sides(filledSlots(file.getInventory()), items == null ? Map.of() : items.slots(),
                    items == null ? List.of() : items.beside());
        }

        /** The same two sides as they are in play, copied. */
        final Sides sidesInPlay() {
            Map<Integer, ItemStack> pack = new TreeMap<>();
            carried().forEach((slot, item) -> pack.put(slot, item.clone()));
            return new Sides(filledSlots(self().getInventory()), pack, beside());
        }

        /** Each side against what it should be; a sum over both would not see a stack on the wrong side. */
        final void expectSides(String when, Sides is, Sides should) {
            expect(is.owners().equals(should.owners()), when + ": the owner's slots hold " + is.owners()
                    + ", and should hold " + should.owners());
            expect(is.pack().equals(should.pack()), when + ": the pack holds " + is.pack() + ", and should hold "
                    + should.pack());
            expect(is.beside().equals(should.beside()), when + ": beside the pack is " + is.beside()
                    + ", and should be " + should.beside());
        }

        /** What the pack, the inventory, the cursor and the ground hold together: the total that must stay. */
        final Map<Material, Integer> everything() {
            return plus(plus(inPack(), inInventory(self())), plus(onTheCursor(), onTheGround()));
        }

        final void fillInventoryWith(Material kind) {
            self().getInventory().clear();
            for (int slot = 0; slot < 36; slot++) {
                self().getInventory().setItem(slot, new ItemStack(kind, kind.getMaxStackSize()));
            }
        }

        /** The worn slots at these indexes emptied, and their markers back, as the pack does after a click. */
        final void bare(int... indexes) {
            for (int index : indexes) {
                packInventory().setItem(index, null);
            }
            pack().tidy();
        }

        final void clearScene() {
            self().closeInventory();
            self().setItemOnCursor(null);
            self().getInventory().clear();
            for (int slot = 0; slot < packInventory().getSize(); slot++) {
                if (slot <= 35) {
                    packInventory().setItem(slot, null);
                }
            }
            floor.itemsLying().forEach(Item::remove);
        }

        /** Incompressible text for an item's lore, so that its bytes are as long as the text. */
        static ItemStack heavy(Material kind, int characters, long seed) {
            Random random = new Random(seed);
            StringBuilder text = new StringBuilder();
            while (text.length() < characters) {
                text.append((char) ('a' + random.nextInt(26)));
            }
            ItemStack item = new ItemStack(kind);
            List<Component> lore = new ArrayList<>();
            for (int from = 0; from < characters; from += 200) {
                lore.add(Component.text(text.substring(from, Math.min(characters, from + 200))));
            }
            item.editMeta(meta -> meta.lore(lore));
            return item;
        }
    }

    // ---- 1 ----

    /**
     * A click that moves an item into the pack, and the quit in the same round, before the tidying the click queued
     * (the LOWEST handler queues the quit ahead of the demo's own queued task). A sword lies in the helmet's slot, so
     * that a tidying has something to do. Fails on a tidying that runs after the quit, on an item in neither place
     * or in
     * both.
     */
    private static final class ClickThenQuit extends ShadowCheck {
        ClickThenQuit(RecordUse on) {
            super(10, on);
        }

        @Override
        public String id() {
            return "record_click_then_quit_in_the_same_tick";
        }

        @Override
        public String claim() {
            return "A click that moves an item into a companion's pack, and a quit before the tidying the click queued"
                    + " has run: the file holds each item once, inventory and record together, the record is the pack"
                    + " as"
                    + " the quit left it, a sword in the helmet slot tidied away before the save, and the tidying does"
                    + " nothing after";
        }

        @Override
        List<Step> script() {
            AtomicReference<Map<Material, Integer>> total = new AtomicReference<>();
            AtomicReference<Set<Integer>> tidying = new AtomicReference<>(Set.of());
            return List.of(
                    doIt(() -> {
                        setSlot(36, new ItemStack(Material.IRON_SWORD));
                        self().getInventory().setItem(0, new ItemStack(Material.IRON_HELMET));
                        total.set(everything());
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        // The packet is handled and the quit seen in one call: the tidying it queued has not run.
                        int free = packInventory().firstEmpty();
                        tidying.set(queuedByAClick(HOTBAR_RAW, 0, "QUICK_MOVE"));
                        ItemStack moved = free < 0 ? null : packInventory().getItem(free);
                        expect(moved != null && moved.getType() == Material.IRON_HELMET,
                                "not staged: the helmet is not in the pack's first free slot, " + free);
                        expect(Items.isNothing(self().getInventory().getItem(0)),
                                "not staged: the helmet did not leave the hotbar");
                        ItemStack untidied = packInventory().getItem(36);
                        expect(untidied != null && untidied.getType() == Material.IRON_SWORD,
                                "not staged: the sword was tidied away before the quit");
                        player.hangUpAfterItsTick();
                    }),
                    until(() -> !isOn()),
                    ticks(3),
                    () -> {
                        expectNoneWaits(tidying.get());
                        Player file = fromItsFile();
                        PlayerRecord.Items shadow = shadowItems(file);
                        expect(shadow != null, "the file holds no record");
                        expect(shadow == null || shadow.slots().equals(carried()),
                                "the record is not the pack in memory: "
                                        + (shadow == null ? "" : shadow.slots()) + " and "
                                        + carried());
                        // The queued tidying finds no companion any more, so only the quit's own can have moved it.
                        ItemStack inHelmetSlot = shadow == null ? null : shadow.slots().get(36);
                        expect(inHelmetSlot == null || inHelmetSlot.getType() != Material.IRON_SWORD,
                                "the quit did not tidy: the sword is still in the helmet slot");
                        wrong.addAll(conservation(total.get(), plus(inInventory(file), inShadow(file)), Map.of()));
                        return verdict("inventory " + inInventory(file) + ", record " + inShadow(file));
                    });
        }
    }

    // ---- 2 ----

    /** From the End to the first world and back: the container goes along, and a change after it is written. */
    private static final class OutlivesAChangeOfWorld extends ShadowCheck {
        OutlivesAChangeOfWorld(RecordUse on) {
            super(11, on);
        }

        @Override
        public String id() {
            return "record_outlives_a_change_of_world";
        }

        @Override
        public String claim() {
            return "The record is in the player's container after the player has gone from the End to the first world"
                    + " and back, and what changes in the pack in each world is written";
        }

        private Player now() {
            Player found = Bukkit.getPlayer(login.id());
            return found == null ? self() : found;
        }

        private boolean shadowOf(Player owner, Map<Integer, ItemStack> pack) {
            PlayerRecord.Items items = shadowItems(owner);
            return items != null && items.slots().equals(pack);
        }

        @Override
        List<Step> script() {
            World first = Bukkit.getWorlds().getFirst();
            return List.of(
                    doIt(() -> {
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        self().setRespawnLocation(first.getSpawnLocation(), true);
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        player.leaveTheEnd();
                        player.askToRespawn();
                    }),
                    until(() -> now().getWorld().getEnvironment() == World.Environment.NORMAL),
                    doIt(() -> {
                        expect(shadowOf(now(), carried()), "the record is not the pack after the way out of the End");
                        setSlot(1, new ItemStack(Material.OAK_LOG, 7));
                    }),
                    until(() -> shadowOf(now(), carried())),
                    doIt(() -> {
                        now().teleport(floor.middle());
                        setSlot(2, new ItemStack(Material.APPLE, 2));
                    }),
                    until(() -> now().getWorld().getEnvironment() == World.Environment.THE_END
                            && shadowOf(now(), carried())),
                    () -> verdict("the pack " + carried().keySet() + " in the record in both worlds"));
        }
    }

    // ---- 3 and 4 ----

    /**
     * 64 cobblestones in the pack's first slot, the owner's inventory full of stone: the click shifts them towards the
     * inventory. With no room nothing moves and no slot changes: the shadow keeps all 64. With room for one, a stack of
     * 63 cobblestones in the inventory takes one: the shadow has 63 and the inventory 64. The owner is saved at once,
     * before the tidying, and then again by the game's own save of every tick.
     */
    private static final class ShiftClick extends ShadowCheck {
        private final boolean roomForOne;
        private int clicksLeftToTheGame;

        ShiftClick(int number, boolean roomForOne, RecordUse on) {
            super(number, on);
            this.roomForOne = roomForOne;
        }

        @Override
        public String id() {
            return roomForOne ? "record_shift_click_with_room_for_one" : "record_shift_click_with_no_room";
        }

        @Override
        public String claim() {
            return roomForOne
                    ? "A shift-click of 64 from the pack into an inventory with room for one: a save right after the"
                            + " move"
                            + " and the game's own save hold 63 in the record and 64 of that kind in the inventory (63"
                            + " before, one more)"
                    : "A shift-click of 64 from the pack into a full inventory moves nothing and writes nothing: a save"
                            + " right after it and the game's own save hold 64 in the record and none in the inventory";
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void countClick(InventoryClickEvent event) {
            clicksLeftToTheGame += isMine((Player) event.getWhoClicked()) && event.isShiftClick() ? 1 : 0;
        }

        /** With no room, only this tells a click that moved nothing from one that never came. */
        private void expectClicks(int due) {
            expect(clicksLeftToTheGame == due, "not staged: " + clicksLeftToTheGame + " shift-clicks were left to the"
                    + " game, not " + due);
        }

        private Step prepare() {
            return doIt(() -> {
                clearScene();
                fillInventoryWith(Material.STONE);
                if (roomForOne) {
                    self().getInventory().setItem(35, new ItemStack(Material.COBBLESTONE, 63));
                }
                setSlot(0, new ItemStack(Material.COBBLESTONE, 64));
                self().openInventory(packInventory());
            });
        }

        /** What the file holds of the cobblestones, shadow and inventory each on its own. */
        private String judged(String when) {
            Player file = fromItsFile();
            int inInventory = of(inInventory(file), Material.COBBLESTONE);
            int inShadow = of(inShadow(file), Material.COBBLESTONE);
            int wantShadow = roomForOne ? 63 : 64;
            int wantInventory = roomForOne ? 64 : 0;
            expect(inShadow == wantShadow && inInventory == wantInventory, when + ": the record holds " + inShadow
                    + " (" + wantShadow + ") and the inventory " + inInventory + " (" + wantInventory + ")");
            return when + " " + inShadow + " and " + inInventory;
        }

        @Override
        List<Step> script() {
            List<String> saw = new ArrayList<>();
            return List.of(
                    prepare(),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        // Handled at once: the save is of the moment the packet was done, before any tick or tidying.
                        long writesBefore = writesSoFar().count();
                        player.clickNow(0, 0, "QUICK_MOVE");
                        expectClicks(1);
                        long written = writesSoFar().count() - writesBefore;
                        expect(roomForOne || written == 0, "a click that moved nothing took " + written + " writes");
                        self().saveData();
                        saw.add(judged("a save at once"));
                    }),
                    doIt(this::isAutosavedEachTick),
                    prepare(),
                    until(this::shadowIsPack),
                    doIt(() -> player.click(0, 0, "QUICK_MOVE")),
                    ticks(3),
                    () -> {
                        expectClicks(2);
                        expect(autosavesMissed() == 0, "not staged: no autosave at " + autosavesMissed() + " ticks");
                        saw.add(judged("the game's save"));
                        return verdict(String.join("; ", saw));
                    });
        }
    }

    // ---- 5 ----

    private record Immediate(Runnable call) implements Runnable {
        @Override
        public void run() {
            call.run();
        }
    }

    /**
     * What one scenario does: its setup, what is done once the window is open (a cursor is set only then: opening a
     * window leaves the cursor of the screen before it behind), its actions, one to a step, and for each action what
     * must be so when it has
     * been handled, in tokens of {@code AfterEachClick#snapshot} (empty: only that nothing is twice or missing).
     */
    private record Scenario(String name, Runnable setUp, Runnable afterOpen, List<Runnable> actions,
                            List<String> expected) {
    }

    /**
     * Each kind of click on the pack's window, handled on the main thread by a call of the check's own
     * ({@link RealPlayer#clickNow}), so that the record is read at the end of the packet, before any tick, task or
     * tidying can repair a write that was missed. Each action then must have done exactly what it should (the
     * slots, the cursor, the ground and the drag the server announced), and the file, inventory and shadow together,
     * hold no item twice, one on the ground counted with them, and none missing but what is on the cursor. Then two
     * ticks and the game's own save.
     */
    private static final class AfterEachClick extends ShadowCheck {
        private boolean cancelDrops;
        private int drags;
        private Map<Material, Integer> total = Map.of();
        private String name = "";

        AfterEachClick(RecordUse on) {
            super(14, on);
        }

        @Override
        public String id() {
            return "record_after_each_click";
        }

        @Override
        public String claim() {
            return "After a number key swap, the off-hand key, a pick-up, a double-click, a throw"
                    + " from the slot and from the cursor, the same with the drop cancelled by another handler, a"
                    + " marker, a shift-click that puts on, and the window closed with a stack in hand, each handled"
                    + " at once: the slots, cursor and ground are as the click must leave them, and a save at the"
                    + " packet's end and the game's own hold no item twice, none that is on the ground, and none"
                    + " missing that was not on the cursor";
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void onDrop(PlayerDropItemEvent event) {
            if (cancelDrops && isMine(event.getPlayer())) {
                event.setCancelled(true);
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDrag(InventoryDragEvent event) {
            if (isMine((Player) event.getWhoClicked())) {
                drags++;
            }
        }

        private static String describe(ItemStack item) {
            if (Items.isNothing(item) || CompanionPack.isMarker(item)) {
                return "-";
            }
            return item.getType() + "x" + item.getAmount();
        }

        private static String describe(Map<Material, Integer> tally) {
            return tally.isEmpty() ? "-" : tally.entrySet().stream()
                    .map(entry -> entry.getKey() + "x" + entry.getValue())
                    .collect(java.util.stream.Collectors.joining(","));
        }

        private String snapshot() {
            return "p0=" + describe(packInventory().getItem(0)) + " p1=" + describe(packInventory().getItem(1))
                    + " p2=" + describe(packInventory().getItem(2))
                    + " h0=" + describe(self().getInventory().getItem(0))
                    + " off=" + describe(self().getInventory().getItemInOffHand())
                    + " w36=" + describe(packInventory().getItem(36)) + " w37=" + describe(packInventory().getItem(37))
                    + " cur=" + describe(self().getItemOnCursor()) + " ground=" + describe(onTheGround())
                    + " drag=" + drags;
        }

        private void saveAtTheEnd(String expected) {
            String now = snapshot();
            Map<Material, Integer> inFile = savedNow();
            for (String token : expected.split(" ")) {
                if (!token.isEmpty() && !java.util.Arrays.asList(now.split(" ")).contains(token)) {
                    wrong.add(name + ": " + token + " is not so; " + now);
                }
            }
            judge("saved at the packet's end", inFile);
        }

        /** What lies on the ground is counted with the file: a stack that is in both is twice. */
        private void judge(String when, Map<Material, Integer> inFile) {
            for (String problem : conservation(total, plus(inFile, onTheGround()), onTheCursor())) {
                wrong.add(name + ", " + when + ": " + problem);
            }
        }

        private List<Step> stepsFor(Scenario scenario) {
            List<Step> steps = new ArrayList<>();
            steps.add(doIt(() -> {
                name = scenario.name();
                clearScene();
                cancelDrops = false;
                drags = 0;
                scenario.setUp().run();
                self().openInventory(packInventory());
            }));
            steps.add(until(this::shadowIsPack));
            steps.add(doIt(() -> {
                scenario.afterOpen().run();
                total = everything();
            }));
            for (int at = 0; at < scenario.actions().size(); at++) {
                Runnable action = scenario.actions().get(at);
                String expected = scenario.expected().get(at);
                // The action and the read are one call: no tick, task or tidying between the packet and the file.
                steps.add(doIt(() -> {
                    action.run();
                    saveAtTheEnd(expected);
                }));
                steps.add(ticks(2));
                steps.add(doIt(() -> judge("saved by the game", savedInFile())));
            }
            return steps;
        }

        @Override
        List<Step> script() {
            ItemStack bread = new ItemStack(Material.BREAD, 3);
            ItemStack logs = new ItemStack(Material.OAK_LOG, 5);
            Runnable nothing = () -> {
            };
            List<Scenario> scenarios = List.of(
                    new Scenario("number key swap with both slots full", () -> {
                        setSlot(0, bread.clone());
                        self().getInventory().setItem(0, logs.clone());
                    }, nothing, List.of(() -> player.clickNow(0, 0, "SWAP")), List.of("p0=OAK_LOGx5 h0=BREADx3 cur=-")),
                    new Scenario("off-hand key", () -> {
                        setSlot(0, bread.clone());
                        self().getInventory().setItemInOffHand(logs.clone());
                    }, nothing, List.of(() -> player.clickNow(0, 40, "SWAP")), List.of("p0=OAK_LOGx5 off=BREADx3")),
                    new Scenario("a pick-up", () -> setSlot(0, bread.clone()), nothing,
                            List.of(() -> player.clickNow(0, 0, "PICKUP")), List.of("p0=- cur=BREADx3")),
                    new Scenario("a double-click", () -> {
                        setSlot(0, bread.clone());
                        setSlot(1, new ItemStack(Material.BREAD, 2));
                    }, () -> self().setItemOnCursor(new ItemStack(Material.BREAD, 1)),
                    List.of(() -> player.clickNow(5, 0, "PICKUP_ALL")), List.of("p0=- p1=- cur=BREADx6")),
                    new Scenario("a throw from the slot", () -> setSlot(0, bread.clone()), nothing,
                            List.of(() -> player.clickNow(0, 1, "THROW")), List.of("p0=- ground=BREADx3")),
                    new Scenario("a throw from the cursor", () -> {
                    }, () -> self().setItemOnCursor(bread.clone()),
                            List.of(() -> player.clickNow(OUTSIDE_THE_WINDOW, 0, "PICKUP")),
                            List.of("cur=- ground=BREADx3")),
                    // Where the game puts a stack back whose drop was cancelled is not known: the totals only.
                    // Where the game puts a stack back whose drop was cancelled is not known; that it is back is:
                    // nothing
                    // is on the ground, and the three are all in the file or on the cursor (the totals have no ground).
                    new Scenario("a throw from the slot, the drop cancelled", () -> {
                        setSlot(0, bread.clone());
                        cancelDrops = true;
                    }, nothing, List.of(() -> player.clickNow(0, 1, "THROW")), List.of("ground=-")),
                    new Scenario("a throw from the cursor, the drop cancelled", () -> cancelDrops = true,
                            () -> self().setItemOnCursor(bread.clone()),
                            List.of(() -> player.clickNow(OUTSIDE_THE_WINDOW, 0, "PICKUP")), List.of("ground=-")),
                    new Scenario("a marker with a piece in hand", () -> bare(37),
                            () -> self().setItemOnCursor(new ItemStack(Material.IRON_CHESTPLATE)),
                            List.of(() -> player.clickNow(37, 0, "PICKUP")),
                            List.of("cur=- w37=IRON_CHESTPLATEx1")),
                    new Scenario("a shift-click that puts on", () -> {
                        bare(36);
                        self().getInventory().setItem(0, new ItemStack(Material.IRON_HELMET));
                    }, nothing,
                            List.of(() -> player.clickNow(HOTBAR_RAW, 0, "QUICK_MOVE")),
                            List.of("h0=- w36=IRON_HELMETx1")),
                    new Scenario("the window closed with a stack in hand", () -> setSlot(0, bread.clone()), nothing,
                            List.of(() -> player.clickNow(0, 0, "PICKUP"),
                                    new Immediate(() -> self().closeInventory())),
                            List.of("p0=- cur=BREADx3", "cur=-")));
            List<Step> steps = new ArrayList<>();
            steps.add(doIt(this::isAutosavedEachTick));
            scenarios.forEach(scenario -> steps.addAll(stepsFor(scenario)));
            steps.add(doIt(() -> expect(autosavesMissed() == 0, "not staged: no autosave at " + autosavesMissed()
                    + " ticks")));
            steps.add(() -> verdict(scenarios.size() + " scenarios, each read at the packet's end and by the game"));
            return steps;
        }
    }

    // ---- 6 ----

    /**
     * Every write throws for a while. The owner's click goes through (the stack is on the cursor), a meal that needs
     * the
     * pack goes on, and the shadow says it once in the log; when writes work again the next one holds the whole pack.
     */
    private static final class WriteThatThrows extends ShadowCheck {
        private volatile boolean throwing;

        WriteThatThrows() {
            super(15);
        }

        @Override
        public String id() {
            return "record_write_that_throws_is_only_logged";
        }

        @Override
        public String claim() {
            return "A shadow write that throws is logged once and tried again: the owner's click and the"
                    + " companion's meal"
                    + " go on, and the next good write holds the whole pack";
        }

        @Override
        UnaryOperator<RecordShadow.Target> through() {
            return target -> new RecordShadow.Target() {
                @Override
                public Reading read() {
                    return target.read();
                }

                @Override
                public CompanionRecord.Written write(CompanionRecord record) {
                    if (throwing) {
                        throw new IllegalStateException("made to throw by the check");
                    }
                    return target.write(record);
                }
            };
        }

        private long lineCount() {
            return lines.stream().filter(line -> line.contains("could not be written")).count();
        }

        @Override
        List<Step> script() {
            Material[] onTheCursor = new Material[1];
            boolean[] ate = new boolean[1];
            return List.of(
                    doIt(() -> {
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        setSlot(2, new ItemStack(Material.BREAD, 8));
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        throwing = true;
                        setSlot(1, new ItemStack(Material.OAK_LOG, 7));
                        companion.hunger().set(8, 0.0F);
                        player.click(0, 0, "PICKUP");
                    }),
                    until(() -> aMealHasBegun() || companion.hunger().foodLevel() > 8),
                    doIt(() -> {
                        ate[0] = true;
                        onTheCursor[0] = self().getItemOnCursor().getType();
                    }),
                    // The pack changes no more once the meal is over: the next write, when writes work again, can
                    // only come from the last one that threw being tried again, not from a new change.
                    until(() -> companion.mealInHand() == null && companion.hunger().foodLevel() > 8),
                    ticks(5),
                    doIt(() -> {
                        expect(lineCount() == 1, "the log has " + lineCount() + " lines of a write that threw (1)");
                        throwing = false;
                    }),
                    // Not waited for: any later change of the record (hunger, health) would write the whole pack and
                    // hide a retry that never came. The tick after the throw must write what it left unwritten.
                    ticks(2),
                    () -> {
                        expect(shadowIsPack(), "the pack was not written in the two ticks after writes worked again");
                        expect(ate[0], "the meal did not go on");
                        expect(onTheCursor[0] == Material.BREAD, "the click did not go through: " + onTheCursor[0]);
                        expect(of(inShadow(self()), Material.OAK_LOG) == 7, "the next good write lacks the log added"
                                + " it threw");
                        return verdict(lineCount() + " line logged, the click and the meal went on, the pack whole");
                    });
        }
    }

    // ---- 7 ----

    /**
     * What the work does to the pack, by its effect on the pack (the jobs themselves are other checks'): a pick-up, a
     * craft, a furnace loaded, a piece kept for the pack, and a meal under way, with its piece out of the pack and
     * in the
     * hand. Each is in the shadow once, the piece in the hand beside the pack.
     */
    private static final class FollowsWorkAndMeals extends ShadowCheck {
        FollowsWorkAndMeals(RecordUse on) {
            super(16, on);
        }

        @Override
        public String id() {
            return "record_follows_work_and_meals";
        }

        @Override
        public String claim() {
            return "A pick-up, a craft, a furnace loaded, a piece kept for the pack and a meal under way are each"
                    + " in the"
                    + " record once, the piece in the hand beside the pack";
        }

        private boolean shadowHolds(Material kind, int amount) {
            return shadowIsPack() && of(inShadow(self()), kind) == amount;
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> setSlot(0, new ItemStack(Material.BREAD, 3))),
                    until(this::shadowIsPack),
                    doIt(() -> pack().takeIn(new ItemStack(Material.OAK_LOG, 4))),
                    until(() -> shadowHolds(Material.OAK_LOG, 4)),
                    doIt(() -> {
                        // The four logs are in slot 1: one is used up, four planks are made into slot 2.
                        setSlot(2, new ItemStack(Material.OAK_PLANKS, 4));
                        packInventory().removeItem(new ItemStack(Material.OAK_LOG, 1));
                    }),
                    until(() -> shadowHolds(Material.OAK_LOG, 3) && of(inShadow(self()), Material.OAK_PLANKS) == 4),
                    doIt(() -> packInventory().removeItem(new ItemStack(Material.OAK_LOG, 2))),
                    until(() -> shadowHolds(Material.OAK_LOG, 1)),
                    doIt(() -> companion.keepsBesideThePack(new ItemStack(Material.APPLE, 2))),
                    until(() -> shadowHolds(Material.APPLE, 2)),
                    doIt(() -> companion.hunger().set(8, 0.0F)),
                    () -> {
                        if (!aMealHasBegun() || !shadowIsPack()) {
                            return WAIT;
                        }
                        expect(inShadow(self()).equals(inPack()), "the record " + inShadow(self()) + " is not the pack "
                                + inPack() + " with a meal under way");
                        expect(shadowItems(self()).beside().size() == beside().size(),
                                "the record's beside holds " + shadowItems(self()).beside().size() + " and the pack's "
                                        + beside().size());
                        return verdict("in the record " + inShadow(self()) + ", " + beside().size() + " beside");
                    });
        }
    }

    // ---- 8 ----

    /**
     * The owner's quit with a full pack, a piece in the wrong slot, a meal under way and a stack in hand: each kind is
     * once in what the file holds, inventory and shadow together (the cursor's stack falls to the ground when the
     * quit is
     * seen after the player's tick), and the shadow is the pack as the quit left it: a tidying queued before does
     * nothing
     * after. The second check has the quit seen first by the server's look at its connections.
     */
    private static final class AtAQuit extends ShadowCheck {
        private final boolean afterItsTick;

        AtAQuit(int number, boolean afterItsTick, RecordUse on) {
            super(number, on);
            this.afterItsTick = afterItsTick;
        }

        @Override
        public String id() {
            return afterItsTick ? "record_at_a_quit_seen_by_the_connections" : "record_at_a_quit";
        }

        @Override
        public String claim() {
            return "A quit with a full pack, a piece in the wrong slot, a meal under way and a stack in hand"
                    + (afterItsTick ? ", seen first by the server's look at its connections" : "")
                    + ": each kind once in the file, the record the pack as the quit left it, and a queued tidying does"
                    + " nothing after";
        }

        @Override
        List<Step> script() {
            AtomicReference<Map<Material, Integer>> total = new AtomicReference<>();
            AtomicReference<Boolean> overAtTheBaseline = new AtomicReference<>(false);
            AtomicReference<Integer> foodAtTheBaseline = new AtomicReference<>(0);
            Runnable baseline = () -> {
                total.set(everything());
                // The meal's state is taken at the baseline's moment. One over by then is already out of the
                // baseline, and the claim of a meal under way was not staged: the check says so, and credits
                // nothing. Only a meal that ends after it can be credited, below.
                overAtTheBaseline.set(companion.body() == null || !companion.body().hasActiveItem());
                foodAtTheBaseline.set(companion.hunger().foodLevel());
                if (afterItsTick) {
                    player.hangUpAfterItsTick();
                } else {
                    player.hangUp();
                }
            };
            return List.of(
                    doIt(() -> {
                        clearScene();
                        for (int slot = 0; slot < 36; slot++) {
                            setSlot(slot, new ItemStack(Material.COBBLESTONE, 64));
                        }
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        setSlot(36, new ItemStack(Material.IRON_SWORD));
                        companion.hunger().set(8, 0.0F);
                        self().openInventory(packInventory());
                    }),
                    // The sight of the meal, the click (handled at once, so the stack is on the cursor when it
                    // returns), the baseline and the hang-up are one call: a meal the clock ends in between is not
                    // missed.
                    whenAMealIsUnderWay(() -> {
                        player.clickNow(1, 0, "PICKUP");
                        expect(!Items.isNothing(self().getItemOnCursor()), "not staged: no stack on the cursor");
                        baseline.run();
                    }),
                    until(() -> !isOn()),
                    ticks(3),
                    () -> {
                        Player file = fromItsFile();
                        PlayerRecord.Items shadow = shadowItems(file);
                        expect(shadow != null && shadow.slots().equals(carried()),
                                "the record is not the pack in memory after the quit");
                        // A meal the game ended after the baseline, before the quit was handled, is eaten, not lost:
                        // Meal#interrupt counts a piece as eaten only when the body no longer uses it and the hand is
                        // empty (Meal#wasEaten), which only the game's own end of a meal does. It shows in the food
                        // level against the one at the baseline. One bread may be out then, and only then.
                        boolean ate = !overAtTheBaseline.get()
                                && companion.hunger().foodLevel() > foodAtTheBaseline.get();
                        expect(!overAtTheBaseline.get(), "the meal was over before the baseline: the scene was not"
                                + " staged as the claim has it, and nothing is credited (" + aboutTheMeal() + ")");
                        Map<Material, Integer> eaten = ate ? Map.of(Material.BREAD, 1) : Map.of();
                        wrong.addAll(conservation(total.get(), plus(inInventory(file), inShadow(file)),
                                plus(onTheGround(), eaten)));
                        return verdict("inventory " + inInventory(file) + ", record " + inShadow(file) + ", ground "
                                + onTheGround() + (ate ? ", the game ended the meal after the baseline" : ""));
                    });
        }
    }

    // ---- 9 ----

    /**
     * The companion begins to leave by itself with a full pack, a piece in the wrong slot and a meal under way: the
     * piece the tidying finds no room for stays in its slot, and a save in the same call holds each kind once. Not
     * shown: a body that will not go at first, which the check cannot make.
     */
    private static final class WhileLeavingAndPutAway extends ShadowCheck {
        WhileLeavingAndPutAway(RecordUse on) {
            super(19, on);
        }

        @Override
        public String id() {
            return "record_while_leaving_and_put_away";
        }

        @Override
        public String claim() {
            return "As a companion with a full pack, a piece in the wrong slot and a meal under way leaves by itself, a"
                    + " save in the same call and one after it are of one moment: each kind once";
        }

        @Override
        List<Step> script() {
            AtomicReference<Map<Material, Integer>> total = new AtomicReference<>();
            return List.of(
                    doIt(() -> {
                        clearScene();
                        for (int slot = 0; slot < 36; slot++) {
                            setSlot(slot, new ItemStack(Material.COBBLESTONE, 64));
                        }
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        setSlot(36, new ItemStack(Material.IRON_SWORD));
                        companion.hunger().set(8, 0.0F);
                    }),
                    whenAMealIsUnderWay(() -> {
                        total.set(everything());
                        boolean began = demo.leaveFor(login.id());
                        expect(began, "the companion did not begin to leave");
                        wrong.addAll(conservation(total.get(), savedNow(), onTheGround()));
                        expect(shadowIsPack(), "the record is not the pack as it starts to leave");
                    }),
                    until(() -> demo.isPutAway(login.id())),
                    ticks(2),
                    () -> {
                        wrong.addAll(conservation(total.get(), savedNow(), onTheGround()));
                        expect(shadowIsPack(), "the record is not the pack once it is put away");
                        return verdict("put away; in the file " + savedInFile() + "; " + aboutTheMeal());
                    });
        }
    }

    // ---- 10 ----

    /**
     * The bound is made small (3,000) and an item with 12,000 characters of lore is heavy. A number key that would
     * put it
     * into the pack is refused and it stays in the hotbar; a job's refusal is told once, however often it is asked; a
     * light item is taken. The owner is told by the door of the click (a line the check cannot read from a real
     * client).
     */
    private static final class TooHeavyIsNotTaken extends ShadowCheck {
        private static final int HELMET_SLOT = 36;
        private boolean clearsTheMarker;

        TooHeavyIsNotTaken(RecordUse on) {
            super(20, on);
        }

        /** Another plugin that empties the clicked slot between the pack's two looks at the click. */
        @EventHandler(priority = EventPriority.HIGH)
        public void clearTheMarker(InventoryClickEvent event) {
            if (clearsTheMarker && isMine((Player) event.getWhoClicked())
                    && CompanionPack.isMarker(event.getCurrentItem())) {
                clearsTheMarker = false;
                event.setCurrentItem(null);
            }
        }

        @Override
        public String id() {
            return "record_too_heavy_is_not_taken";
        }

        @Override
        public String claim() {
            return "A stack too heavy for the record is not taken in by the pack's window, a pick-up, a hand-over or a"
                    + " furnace (the last three through the door a job asks): it stays where it was, and a job's"
                    + " refusal"
                    + " is"
                    + " told once; one that cannot be saved is not taken in, and what takes its place is; a number key"
                    + " over a worn marker that another plugin takes away meanwhile is refused too";
        }

        @Override
        long bound() {
            return 3_000;
        }

        @Override
        List<Step> script() {
            ItemStack heavy = heavy(Material.PAPER, 12_000, 7);
            return List.of(
                    doIt(() -> {
                        clearScene();
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        self().getInventory().setItem(0, heavy.clone());
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> player.click(5, 0, "SWAP")),
                    ticks(3),
                    () -> {
                        expect(Items.isNothing(packInventory().getItem(5)), "the heavy item went into the pack");
                        expect(heavy.equals(self().getInventory().getItem(0)), "the heavy item left the hotbar");
                        expect(shadowIsPack(), "the record is not the pack");
                        expect(pack().refusalFor(heavy.clone(), null) != null, "the door of a hand-over took it");
                        expect(pack().refusalForAJob(heavy.clone()) != null, "the door of a job took it");
                        expect(pack().refusalForAJob(heavy.clone()) != null, "a job's door took it the second time");
                        expect(demo.recordToldByJobs(login.id()) == 1, "a job's refusal was told "
                                + demo.recordToldByJobs(login.id()) + " times, not once");
                        expect(pack().refusalForAJob(new ItemStack(Material.STICK)) == null, "a light item refused");
                        // More than the 99 a stack can be saved with: a stand-in for one whose bytes cannot be made.
                        ItemStack unsavable = new ItemStack(Material.BREAD, 127);
                        expect(pack().refusalFor(unsavable, null) != null, "an item that cannot be saved was taken");
                        expect(pack().refusalFor(new ItemStack(Material.STICK), unsavable) == null,
                                "a light item was refused the place of one that cannot be saved");
                        return null;
                    },
                    doIt(() -> {
                        bare(HELMET_SLOT);
                        clearsTheMarker = true;
                        player.clickNow(HELMET_SLOT, 0, "SWAP");
                        expect(!clearsTheMarker, "the marker was not taken away, so the case did not run");
                        expect(heavy.equals(self().getInventory().getItem(0)),
                                "the heavy item left the hotbar as the marker went");
                        ItemStack there = packInventory().getItem(HELMET_SLOT);
                        expect(there == null || there.getType() != Material.PAPER,
                                "the heavy item went where the marker was");
                    }),
                    ticks(3),
                    () -> {
                        expect(shadowIsPack(), "the record is not the pack at the end");
                        return verdict("the heavy item stayed in the hotbar; refused at the window, the hand-over and"
                                + " twice for a job, told once");
                    });
        }
    }

    // ---- 11 ----

    /**
     * Over the bound (made small, 3,000) by a text grown in place: every item is in the shadow, one warning, one write,
     * nothing handed back. Nothing more goes in; a swap for something smaller or as large goes; what leaves makes
     * room at
     * once. Not shown here: a newer version's key in the container, which the core's unit tests hold.
     */
    private static final class OverTheBoundIsWhole extends ShadowCheck {
        OverTheBoundIsWhole(RecordUse on) {
            super(21, on);
        }

        @Override
        public String id() {
            return "record_over_the_bound_is_whole";
        }

        @Override
        public String claim() {
            return "A pack grown in place over the bound is written whole, with one warning and one write and nothing"
                    + " handed back; nothing more goes in, a swap for something smaller or as large does, and what"
                    + " leaves"
                    + " makes room at once";
        }

        @Override
        long bound() {
            return 3_000;
        }

        @Override
        List<Step> script() {
            ItemStack grown = heavy(Material.PAPER, 6_000, 3);
            long[] writes = new long[1];
            return List.of(
                    // The check before leaves a refused item that may still land (a job's give-back): cleared twice,
                    // with ticks between, so that only what this check's own pack hands back is found below.
                    doIt(this::clearScene),
                    ticks(3),
                    doIt(() -> {
                        clearScene();
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        setSlot(1, heavy(Material.PAPER, 2_000, 3));
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        writes[0] = writesSoFar().count();
                        setSlot(1, grown.clone());
                    }),
                    until(this::shadowIsPack),
                    ticks(5),
                    doIt(() -> {
                        long written = writesSoFar().count() - writes[0];
                        expect(written == 1, "the grown pack took " + written
                                + " writes, not one");
                        long warnings = lines.stream().filter(line -> line.contains("over the bound")).count();
                        expect(warnings == 1, warnings + " warnings, not one");
                        expect(of(inShadow(self()), Material.PAPER) == 1 && of(inShadow(self()), Material.BREAD) == 3,
                                "an item is missing from the record: " + inShadow(self()));
                        expect(inInventory(self()).isEmpty() && onTheGround().isEmpty(),
                                "something was handed back: in the inventory "
                                + inInventory(self()) + ", on the ground " + onTheGround());
                        expect(pack().refusalFor(new ItemStack(Material.STICK), null) != null,
                                "a stick went in over the bound");
                        expect(pack().refusalFor(new ItemStack(Material.STICK), grown.clone()) == null,
                                "a swap for something smaller was refused");
                        expect(pack().refusalFor(grown.clone(), grown.clone()) == null,
                                "a swap for something as large was refused");
                        setSlot(1, null);
                    }),
                    until(this::shadowIsPack),
                    () -> {
                        expect(pack().refusalFor(new ItemStack(Material.STICK), null) == null,
                                "the room made by what left did not count at once");
                        return verdict("whole over the bound with " + lines.size() + " lines");
                    });
        }
    }

    // ---- 12 ----

    /**
     * A full pack, 36 slots and the worn row, and one slot changed: the time of the write, and how often it writes:
     * with
     * nothing changing, not at all. It only reports the time; a limit is set from what it shows.
     */
    private static final class WriteTime extends ShadowCheck {
        private static final Material[] KINDS = {Material.COBBLESTONE, Material.OAK_LOG, Material.BREAD, Material.STICK,
            Material.COAL, Material.IRON_INGOT, Material.GOLD_INGOT, Material.DIAMOND, Material.APPLE};

        WriteTime(RecordUse on) {
            super(22, on);
        }

        @Override
        public String id() {
            return "record_write_time";
        }

        @Override
        public String claim() {
            return "A full pack with one slot changed is written once, in a time this reports; with nothing changed no"
                    + " write is made in 20 ticks, and a change after them is written";
        }

        @Override
        List<Step> script() {
            Writes[] at = new Writes[3];
            long[] looksBefore = new long[1];
            String[] idle = new String[1];
            return List.of(
                    doIt(() -> {
                        clearScene();
                        for (int slot = 0; slot < 36; slot++) {
                            setSlot(slot, new ItemStack(KINDS[slot % KINDS.length], 1 + slot));
                        }
                        setSlot(36, new ItemStack(Material.IRON_HELMET));
                        setSlot(37, new ItemStack(Material.IRON_CHESTPLATE));
                        setSlot(38, new ItemStack(Material.IRON_LEGGINGS));
                        setSlot(39, new ItemStack(Material.IRON_BOOTS));
                        setSlot(40, new ItemStack(Material.IRON_SWORD));
                        setSlot(41, new ItemStack(Material.SHIELD));
                    }),
                    until(this::shadowIsPack),
                    ticks(2),
                    doIt(() -> {
                        at[0] = writesSoFar();
                        setSlot(3, new ItemStack(Material.BREAD, 9));
                    }),
                    until(() -> writesSoFar().count() > at[0].count() && shadowIsPack()),
                    doIt(() -> {
                        at[1] = writesSoFar();
                        looksBefore[0] = looks();
                        expect(at[1].count() == at[0].count() + 1, "one slot changed took "
                                + (at[1].count() - at[0].count()) + " writes, not one");
                    }),
                    ticks(20),
                    doIt(() -> {
                        at[2] = writesSoFar();
                        long idleWrites = at[2].count() - at[1].count();
                        long idleLooks = looks() - looksBefore[0];
                        expect(idleWrites == 0, idleWrites + " writes in 20 ticks with nothing changed");
                        expect(on == RecordUse.LIVE || idleLooks >= 15, "the shadow was looked at " + idleLooks
                                + " times in 20 ticks");
                        expect(at[2].slowest() > 0, "no time was measured");
                        idle[0] = idleWrites + " writes and " + (on == RecordUse.LIVE ? "looks not counted"
                                : idleLooks + " looks");
                        // The control, for a store whose looks are not counted: one more change is still written.
                        setSlot(3, new ItemStack(Material.BREAD, 10));
                    }),
                    until(() -> writesSoFar().count() > at[2].count() && shadowIsPack()),
                    () -> verdict(Checks.fmt("42 slots, %d bytes; %d writes, the slowest %d us, %d in all; in 20 idle"
                                    + " ticks %s", at[2].bytes() / Math.max(1, at[2].count()), at[2].count(),
                            at[2].slowest() / 1_000, at[2].nanos() / 1_000, idle[0])));
        }

        /** How often the shadow was looked at; a live record keeps no count of it. */
        private long looks() {
            return on == RecordUse.LIVE ? 0 : demo.shadowCost(login.id()).checks();
        }
    }

    // ---- 13 ----

    /**
     * The off-hand key over the pack, another handler (NORMAL, after ours at LOWEST) vetoes it: nothing is moved, the
     * pack, the off hand and the record are as they were. Handled at once, the record read before any tick.
     */
    private static final class OffHandKeyVetoedLater extends ShadowCheck {
        private int vetoed;

        OffHandKeyVetoedLater(RecordUse on) {
            super(23, on);
        }

        @Override
        public String id() {
            return "record_offhand_key_vetoed_later_moves_nothing";
        }

        @Override
        public String claim() {
            return "The off-hand key over the pack, vetoed by a handler after ours: the pack's slot, the off hand and"
                    + " the record are as they were";
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void veto(InventoryClickEvent event) {
            if (event.getClick() == ClickType.SWAP_OFFHAND && isMine((Player) event.getWhoClicked())) {
                vetoed++;
                event.setCancelled(true);
            }
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        self().getInventory().setItemInOffHand(new ItemStack(Material.OAK_LOG, 5));
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        player.clickNow(0, 40, "SWAP");
                        expect(vetoed == 1, "not staged: the key was vetoed " + vetoed + " times, not once");
                        expect(packInventory().getItem(0) != null
                                && packInventory().getItem(0).getType() == Material.BREAD, "the pack's slot changed");
                        expect(self().getInventory().getItemInOffHand().getType() == Material.OAK_LOG,
                                "the off hand changed");
                        expect(shadowIsPack(), "the record is not the pack");
                    }),
                    () -> verdict("nothing moved"));
        }
    }

    // ---- 14 ----

    /**
     * A shift-click that would put a helmet on, and a click on a marker with a piece in hand, are cancelled by an
     * earlier handler (HIGH, before ours at HIGHEST): nothing is worn, the helmet stays where it is, the record is
     * as it
     * was. Both worn slots are bare, so that each click would put its piece on.
     */
    private static final class CancelledClickWearsNothing extends ShadowCheck {
        private int cancelled;

        CancelledClickWearsNothing(RecordUse on) {
            super(24, on);
        }

        @Override
        public String id() {
            return "record_cancelled_click_wears_nothing";
        }

        @Override
        public String claim() {
            return "A shift-click that would put a piece on, cancelled by an earlier handler: the piece stays in the"
                    + " inventory, nothing is worn and the record is as it was";
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void cancelEverything(InventoryClickEvent event) {
            if (isMine((Player) event.getWhoClicked()) && event.getInventory().getHolder() instanceof CompanionPack) {
                cancelled++;
                event.setCancelled(true);
            }
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack>[] before = new Map[1];
            return List.of(
                    doIt(() -> {
                        clearScene();
                        bare(36, 37);
                        self().getInventory().setItem(0, new ItemStack(Material.IRON_HELMET));
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        before[0] = carried();
                        expect(CompanionPack.isMarker(packInventory().getItem(36))
                                && CompanionPack.isMarker(packInventory().getItem(37)),
                                "not staged: the helmet's or the chestplate's slot is not bare");
                        player.clickNow(HOTBAR_RAW, 0, "QUICK_MOVE");
                        expect(cancelled == 1, "not staged: the shift-click was cancelled " + cancelled + " times");
                        expect(self().getInventory().getItem(0) != null
                                && self().getInventory().getItem(0).getType() == Material.IRON_HELMET,
                                "the helmet left the inventory");
                        expect(carried().equals(before[0]), "something is worn: " + carried());
                        expect(shadowIsPack(), "the record is not the pack");
                        // The same for a marker with a piece in hand.
                        self().setItemOnCursor(new ItemStack(Material.IRON_CHESTPLATE));
                        player.clickNow(37, 0, "PICKUP");
                        expect(cancelled == 2, "not staged: the two clicks were cancelled " + cancelled + " times");
                        expect(self().getItemOnCursor().getType() == Material.IRON_CHESTPLATE,
                                "the piece in hand was worn");
                        expect(carried().equals(before[0]), "something is worn at the marker: " + carried());
                    }),
                    () -> verdict("nothing worn"));
        }
    }

    // ---- 15 ----

    /**
     * The off-hand key over the pack with a small stack in the hand, which the first judgment takes; a handler at
     * NORMAL then puts an over-bound stack in the hand without cancelling. The door is asked again as the exchange is
     * made, with the values as they are then: nothing is moved.
     */
    private static final class OffHandMadeHeavyLater extends ShadowCheck {
        private final ItemStack heavy = heavy(Material.PAPER, 12_000, 11);

        OffHandMadeHeavyLater(RecordUse on) {
            super(25, on);
        }

        @Override
        public String id() {
            return "record_offhand_key_made_heavy_by_a_later_handler_moves_nothing";
        }

        @Override
        public String claim() {
            return "The off-hand key over the pack, the hand changed to an over-bound stack by a handler after the"
                    + " first"
                    + " judgment: the door is asked again as the exchange is made, and nothing moves";
        }

        @Override
        long bound() {
            return 3_000;
        }

        @EventHandler(priority = EventPriority.NORMAL)
        public void swap(InventoryClickEvent event) {
            if (event.getClick() == ClickType.SWAP_OFFHAND && isMine((Player) event.getWhoClicked())) {
                self().getInventory().setItemInOffHand(heavy.clone());
            }
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        self().getInventory().setItemInOffHand(new ItemStack(Material.OAK_LOG, 5));
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        player.clickNow(0, 40, "SWAP");
                        expect(packInventory().getItem(0) != null
                                && packInventory().getItem(0).getType() == Material.BREAD, "the pack's slot changed");
                        expect(heavy.equals(self().getInventory().getItemInOffHand()), "the off hand was exchanged");
                        expect(shadowIsPack(), "the record is not the pack");
                    }),
                    () -> verdict("nothing moved"));
        }
    }

    // ---- 16 and 17 ----

    /** Another plugin's handlers for a click or a drag: one before ours at HIGHEST, and ones after it. */
    public static final class Interferer implements Listener {
        Consumer<InventoryClickEvent> beforeOurs = click -> {
        };
        Consumer<InventoryClickEvent> afterOurs = click -> {
        };
        Consumer<InventoryDragEvent> dragBeforeOurs = drag -> {
        };
        Consumer<InventoryDragEvent> dragAfterOurs = drag -> {
        };
        Consumer<InventoryClickEvent> monitorAfterOurs = click -> {
        };
        Consumer<InventoryDragEvent> dragMonitorAfterOurs = drag -> {
        };

        int heardBeforeOurs;
        /** The cancels that the handler after ours really lifted (saw one, left none), and the lifts asked of it. */
        int lifted;
        int liftsExpected;
        /** The same for a drag: its cancel seen and lifted at HIGHEST after ours. */
        int dragsLifted;
        /** The visits of MONITOR after ours, and how many of them found the click cancelled. */
        int monitorVisits;
        int monitorSawCancelled;

        @EventHandler(priority = EventPriority.HIGH)
        public void clickBeforeOurs(InventoryClickEvent event) {
            heardBeforeOurs++;
            beforeOurs.accept(event);
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void clickAfterOurs(InventoryClickEvent event) {
            boolean wasCancelled = event.isCancelled();
            afterOurs.accept(event);
            if (wasCancelled && !event.isCancelled()) {
                lifted++;
            }
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void dragEventBeforeOurs(InventoryDragEvent event) {
            dragBeforeOurs.accept(event);
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void dragEventAfterOurs(InventoryDragEvent event) {
            boolean wasCancelled = event.isCancelled();
            dragAfterOurs.accept(event);
            if (wasCancelled && !event.isCancelled()) {
                dragsLifted++;
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void clickMonitorAfterOurs(InventoryClickEvent event) {
            monitorVisits++;
            if (event.isCancelled()) {
                monitorSawCancelled++;
            }
            monitorAfterOurs.accept(event);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void dragMonitorEventAfterOurs(InventoryDragEvent event) {
            dragMonitorAfterOurs.accept(event);
        }
    }

    /**
     * Another plugin that lifts every cancel of a click or a drag it finds (#473). What is counted: at HIGH the lift
     * opens the event, before our handlers at HIGHEST; at HIGHEST, after ours, it counts a fresh cancel it lifted,
     * once for each action. The HIGH lift left the event open, so a cancel seen at HIGHEST was set again after it; a
     * handler that ran before ours would see an open event, count nothing, and the check says so. For the keys
     * {@code PackRecordEvents} guards too, so the count names no single handler of ours. The refusal at MONITOR is
     * what is left, and no lift there is made.
     */
    private static final class Lifter {
        private final ShadowCheck check;
        private Interferer probe;
        private int clicks;
        private int drags;
        private int lastLifted;
        private int lastDragsLifted;

        Lifter(ShadowCheck check) {
            this.check = check;
        }

        /** The moves with this plugin listening, in the caller's own call. */
        void during(Runnable moves) {
            probe = new Interferer();
            probe.afterOurs = click -> click.setCancelled(false);
            probe.dragAfterOurs = drag -> drag.setCancelled(false);
            probe.beforeOurs = click -> {
                clicks += click.isCancelled() ? 1 : 0;
                click.setCancelled(false);
            };
            probe.dragBeforeOurs = drag -> {
                drags += drag.isCancelled() ? 1 : 0;
                drag.setCancelled(false);
            };
            lastLifted = 0;
            lastDragsLifted = 0;
            check.hear(probe);
            try {
                moves.run();
            } finally {
                HandlerList.unregisterAll(probe);
            }
        }

        /** One click whose cancel is lifted at HIGH, and a fresh one at HIGHEST: else the case is not staged. */
        void click(String what, int slot, int button, String input) {
            int before = clicks;
            check.player.clickNow(slot, button, input);
            check.expect(clicks == before + 1, what + ": its cancel was lifted " + (clicks - before) + " times");
            check.expect(probe.lifted == lastLifted + 1, what + ": its cancel was lifted at HIGHEST after ours "
                    + (probe.lifted - lastLifted) + " times");
            lastLifted = probe.lifted;
        }

        /** The cursor's stack dragged over the pack's slots 1 and 2, its cancel lifted at HIGH and at HIGHEST. */
        void drag(String what) {
            int before = drags;
            check.player.clickNow(OUTSIDE_THE_WINDOW, 0, "QUICK_CRAFT");
            check.player.clickNow(1, 1, "QUICK_CRAFT");
            check.player.clickNow(2, 1, "QUICK_CRAFT");
            check.player.clickNow(OUTSIDE_THE_WINDOW, 2, "QUICK_CRAFT");
            check.expect(drags == before + 1, what + ": its cancel was lifted " + (drags - before) + " times");
            check.expect(probe.dragsLifted == lastDragsLifted + 1, what + ": its cancel was lifted at HIGHEST after"
                    + " ours " + (probe.dragsLifted - lastDragsLifted) + " times");
            lastDragsLifted = probe.dragsLifted;
        }
    }

    /**
     * What one case of a move inside the pack showed: its trace, and whether the record was behind.
     *
     * @param writesFirst of the writes, those made by the click's or the drag's MONITOR: before the game moves anything
     */
    private record PackMove(String name, int callbacks, long writes, long writesFirst, boolean behind, String trace) {
    }

    /**
     * The moves that put what is on the cursor into the pack, or take it from it, handled at once with the record read
     * when the packet is done and before any tick or tidying, for each case: the trace is the tick, the packet, the
     * callbacks of the owner's own slots (counted apart from the writes), the cursor, the owner's inventory and the
     * shadow, and whether an item is twice or missing in the file's inventory and shadow together (the cursor and the
     * ground counted as out). The two checks below run the same cases.
     */
    private abstract static class PackMoveCases extends ShadowCheck {
        final List<PackMove> found = new ArrayList<>();
        private int callbacks;
        private Map<Material, Integer> total = Map.of();
        private long writesBefore;
        private long writesFirst;
        private int tickBefore;

        PackMoveCases(int number, RecordUse on) {
            super(number, on);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void slotChanged(PlayerInventorySlotChangeEvent event) {
            if (isMine(event.getPlayer())) {
                callbacks++;
            }
        }

        /** The game moves the items once the event is over, so what is written by now was written before the move. */
        @EventHandler(priority = EventPriority.MONITOR)
        public void aboutToClick(InventoryClickEvent event) {
            countTheWritesFirst((Player) event.getWhoClicked());
        }

        /** As {@link #aboutToClick}, for a drag. */
        @EventHandler(priority = EventPriority.MONITOR)
        public void aboutToDrag(InventoryDragEvent event) {
            countTheWritesFirst((Player) event.getWhoClicked());
        }

        private void countTheWritesFirst(Player who) {
            if (isMine(who)) {
                writesFirst = writesSoFar().count() - writesBefore;
            }
        }

        private Step begin(Runnable setUp) {
            return doIt(() -> {
                clearScene();
                setUp.run();
                self().openInventory(packInventory());
            });
        }

        /** What the case says is not so in the slots, the cursor and the hands once it is done; set per case. */
        private Supplier<String> afterIt = () -> null;

        /** The action, then at once the save and the reading: nothing runs between the packet and the file. */
        private Step act(String name, Runnable action) {
            return act(name, action, null);
        }

        /** As above; with {@code adds}, the file holds exactly what it held before the case plus these. */
        private Step act(String name, Runnable action, Map<Material, Integer> adds) {
            return doIt(() -> {
                // What the file holds before the case is read, not typed in: the case adds its own items to it.
                Map<Material, Integer> exact = adds == null ? null : plus(savedNow(), adds);
                total = everything();
                callbacks = 0;
                writesBefore = writesSoFar().count();
                writesFirst = 0;
                action.run();
                String cursor = describeOf(onTheCursor());
                Map<Material, Integer> inFile = savedNow();
                List<String> problems = new ArrayList<>(conservation(total, inFile,
                        plus(onTheCursor(), onTheGround())));
                if (exact != null && !exact.equals(inFile)) {
                    problems.add("the file holds " + inFile + ", and should hold " + exact);
                }
                // What the game really did, apart from the sums: a click that moved nothing can pass them.
                String notSo = afterIt.get();
                afterIt = () -> null;
                if (notSo != null) {
                    problems.add(notSo);
                }
                long written = writesSoFar().count() - writesBefore;
                found.add(new PackMove(name, callbacks, written, writesFirst, !problems.isEmpty(),
                        name + ": callbacks of the owner's slots " + callbacks + ", writes " + written
                                + " (" + writesFirst + " before the last move)"
                                + ", cursor " + cursor + ", file's inventory " + describeOf(inInventory(fromItsFile()))
                                + ", file's record " + describeOf(inShadow(fromItsFile())) + ", "
                                + (problems.isEmpty() ? "the record is up to date" : "BEHIND: " + problems)));
            });
        }

        private static String describeOf(Map<Material, Integer> tally) {
            return tally.isEmpty() ? "-" : tally.toString();
        }

        @Override
        final List<Step> script() {
            ItemStack bread = new ItemStack(Material.BREAD, 3);
            List<Step> steps = new ArrayList<>();
            // a. the pick-up and the put-down ticks apart: the shadow, written between, no longer holds the bread
            steps.add(begin(() -> setSlot(0, bread.clone())));
            steps.add(until(this::shadowIsPack));
            steps.add(act("a. pick-up", () -> player.clickNow(0, 0, "PICKUP")));
            steps.add(ticks(3));
            steps.add(act("a. put-down, ticks apart", () -> player.clickNow(1, 0, "PICKUP")));
            for (PackScenes.Scene scene : new PackScenes(this).all()) {
                steps.add(begin(scene.setUp()));
                steps.add(until(this::shadowIsPack));
                if (scene.cursor() != null) {
                    // Set once the window is open: opening one leaves the cursor of the screen before it behind.
                    steps.add(doIt(() -> self().setItemOnCursor(scene.cursor().clone())));
                }
                if (scene.notSo() != null) {
                    steps.add(doIt(() -> afterIt = scene.notSo()));
                }
                steps.add(act(scene.name(), scene.action(), scene.adds()));
                if (scene.name().startsWith("d.")) {
                    // e. an immediate save before any tick: the window opened and the pick-up in one call
                    steps.add(doIt(() -> {
                        clearScene();
                        setSlot(0, bread.clone());
                        self().openInventory(packInventory());
                    }));
                    steps.add(act("e. a pick-up and a save before any tick", () -> player.clickNow(0, 0, "PICKUP")));
                }
            }
            steps.add(() -> judged());
            return steps;
        }

        abstract Outcome judged();

        final PackMove case_(String prefix) {
            return found.stream().filter(move -> move.name().startsWith(prefix)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no case " + prefix));
        }

        final String traces() {
            return String.join(" | ", found.stream().map(PackMove::trace).toList());
        }
    }

    /**
     * Step 3's known gap, named: the record must be up to date when the packet of each of these moves is done. It is
     * not for those that change no slot of the owner's, and the file listing this check as a known failure is what
     * keeps step 4 from starting without closing it.
     */
    private static final class PackMoveGap extends PackMoveCases {
        PackMoveGap(RecordUse on) {
            super(26, on);
        }

        @Override
        public String id() {
            return "record_pack_internal_move_is_in_the_record_when_the_packet_is_done";
        }

        @Override
        public String claim() {
            return "A move of a stack between the cursor and the pack (cases a to h, j, k, l, m, p, q, s and t of the"
                    + " stored-record page, section"
                    + " 10.4: put down and picked up, in one tick or ticks apart, a drag inside the pack or mixed, a"
                    + " swap, a right click, another handler that cancels, moves or closes): when the packet is done"
                    + " and before any tick or tidying, no item is twice or missing in the file's inventory and record"
                    + " together";
        }

        @Override
        Outcome judged() {
            List<PackMove> behind = found.stream().filter(PackMove::behind).toList();
            if (behind.isEmpty()) {
                return Outcome.pass(traces());
            }
            return Outcome.fail("behind in " + behind.stream().map(PackMove::name).toList() + ": " + traces());
        }
    }

    /**
     * What step 4 expects, as a check that passes only if it is so (Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes): a move that changes
     * no slot of the owner's raises no callback (a. and c.), and is written by our own handlers before the move; one
     * that does change one is written at once (d.), and so is the number key's exchange, which is ours (f.). A
     * different count of callbacks in a., c. and d. is a different game than the stored-record page's fact P13 says. It
     * replaces step 3's trace, which expected the gap.
     */
    private static final class PackMoveTrace extends PackMoveCases {
        PackMoveTrace(RecordUse on) {
            super(27, on);
        }

        @Override
        public String id() {
            return "record_pack_internal_move_trace_has_a_write_before_the_move";
        }

        @Override
        public String claim() {
            return "The moves of a stack between the cursor and the pack: one that changes no slot of the owner's"
                    + " raises no callback of theirs (page, fact P13) and is written by our own handlers before the"
                    + " game moves it, so the record is not behind when the packet is done; one that does, and a number"
                    + " key's exchange, are written by the packet's end";
        }

        @Override
        Outcome judged() {
            PackMove putDown = case_("a. put-down");
            PackMove pack = case_("c.");
            PackMove mixed = case_("d.");
            PackMove numberKey = case_("f.");
            expect(putDown.callbacks() == 0 && putDown.writesFirst() > 0 && !putDown.behind(),
                    "a. should raise no callback, and be written before the move: " + putDown.trace());
            expect(pack.callbacks() == 0 && pack.writesFirst() > 0 && !pack.behind(),
                    "c. should raise no callback, and be written before the move: " + pack.trace());
            expect(mixed.callbacks() > 0 && mixed.writes() > 0 && !mixed.behind(),
                    "d. should raise a callback and be written at once: " + mixed.trace());
            expect(numberKey.writes() > 0 && !numberKey.behind(),
                    "f. should be written at once by our own exchange: " + numberKey.trace());
            return verdict(traces());
        }
    }

    // ---- 28 ----

    /**
     * A worn piece against the bound, counted by the record itself: the pack's storage is full (36 stacks), the
     * helmet slot is bare, and the bound is set to what the pack takes of the record now plus the row of the helmet
     * ({@link RecordBound#rowCost} of its bytes, the rule of the page's section 5): the helmet that just fits goes
     * on, and with the bound one byte lower it is refused and stays where it was. Both by a shift-click in the owner's
     * inventory and by a click on the marker with the helmet on the cursor, a number key among them: what is heavy in
     * the hotbar slot it names goes nowhere, so it refuses nothing. The bound is set once the window is open
     * and the cursor is set after that, as the packet is handled: window, then cursor, then bound, then the packet.
     */
    private static final class WornPieceAtTheExactBound extends ShadowCheck {
        private static final int HELMET_SLOT = 36;

        WornPieceAtTheExactBound(RecordUse on) {
            super(28, on);
        }

        @Override
        public String id() {
            return "record_worn_piece_at_the_exact_bound_goes_on_and_one_byte_more_does_not";
        }

        @Override
        public String claim() {
            return "With the storage full and the helmet slot bare, a helmet that makes the record exactly as large as"
                    + " the bound goes on by a shift-click and by a click on the marker; with the bound one byte"
                    + " lower it is refused by both and stays where it was, and the record is the pack either way;"
                    + " a number key over the marker wears the cursor's helmet too, whatever its hotbar slot holds";
        }

        /** How the helmet gets on. */
        private enum Way {
            SHIFT_CLICK, MARKER_CLICK, NUMBER_KEY_ON_THE_MARKER
        }

        private Step stageWith(boolean onTheCursor) {
            return doIt(() -> {
                clearScene();
                for (int slot = 0; slot < 36; slot++) {
                    setSlot(slot, new ItemStack(Material.COBBLESTONE, 64));
                }
                bare(HELMET_SLOT);
                if (!onTheCursor) {
                    self().getInventory().setItem(0, new ItemStack(Material.IRON_HELMET));
                }
                self().openInventory(packInventory());
            });
        }

        /** The click, after the cursor is set (if it is) and the bound is what is asked: one case, one step. */
        private Step clickCase(String name, Way way, long lessThanItTakes, boolean goesOn) {
            boolean onTheCursor = way != Way.SHIFT_CLICK;
            return doIt(() -> {
                if (way == Way.NUMBER_KEY_ON_THE_MARKER) {
                    self().getInventory().setItem(1, heavy(Material.PAPER, 12_000, 7));
                }
                if (onTheCursor) {
                    self().setItemOnCursor(new ItemStack(Material.IRON_HELMET));
                }
                long row = RecordBound.rowCost(ItemBytes.write(new ItemStack(Material.IRON_HELMET)).length);
                long before = demo.recordCounted(login.id());
                long bound = before + row - lessThanItTakes;
                demo.recordBoundTo(login.id(), bound);
                boolean markerThere = CompanionPack.isMarker(packInventory().getItem(HELMET_SLOT));
                long writesBefore = writesSoFar().count();
                Map<Material, Integer> total = everything();
                switch (way) {
                    case SHIFT_CLICK -> player.clickNow(HOTBAR_RAW, 0, "QUICK_MOVE");
                    case MARKER_CLICK -> player.clickNow(HELMET_SLOT, 0, "PICKUP");
                    case NUMBER_KEY_ON_THE_MARKER -> player.clickNow(HELMET_SLOT, 1, "SWAP");
                }
                Map<Material, Integer> inFile = savedNow();
                wrong.addAll(conservation(total, inFile, plus(onTheCursor(), onTheGround())).stream()
                        .map(problem -> name + ": " + problem).toList());
                boolean worn = packInventory().getItem(HELMET_SLOT) != null
                        && packInventory().getItem(HELMET_SLOT).getType() == Material.IRON_HELMET;
                ItemStack left = onTheCursor ? self().getItemOnCursor() : self().getInventory().getItem(0);
                boolean stays = left != null && left.getType() == Material.IRON_HELMET;
                expect(worn == goesOn, name + ": the helmet is " + (worn ? "" : "not ") + "on, and should be "
                        + (goesOn ? "" : "not "));
                expect(stays != goesOn, name + ": the helmet is " + (stays ? "" : "not ") + "where it was, and should"
                        + " be " + (goesOn ? "not " : ""));
                expect(!goesOn || Items.isNothing(left), name + ": the place it came from is not empty");
                int inTheShadow = of(inShadow(fromItsFile()), Material.IRON_HELMET);
                expect(inTheShadow == (goesOn ? 1 : 0), name + ": the file's record holds the helmet " + inTheShadow
                        + " times at the packet's end");
                // What decides a failure: the marker, the writes of the packet itself, and the counts of the rule.
                String facts = "marker before " + markerThere + ", writes in the packet "
                        + (writesSoFar().count() - writesBefore) + ", counted " + before + " + row "
                        + row + " = bound " + bound + " (+1 over), counted now " + demo.recordCounted(login.id());
                if (worn && goesOn && inTheShadow == 0) {
                    wrong.add(name + ": worn but not written at the packet's end (" + facts + ")");
                }
                saw.add(name + ": on " + worn + ", left behind " + stays + " (" + facts + ")");
            });
        }

        private final List<String> saw = new ArrayList<>();

        @Override
        List<Step> script() {
            return List.of(
                    stageWith(false), until(this::shadowIsPack),
                    clickCase("shift-click at the bound", Way.SHIFT_CLICK, 0, true),
                    ticks(2),
                    stageWith(false), until(this::shadowIsPack),
                    clickCase("shift-click one byte over", Way.SHIFT_CLICK, 1, false),
                    ticks(2),
                    stageWith(true), until(this::shadowIsPack),
                    clickCase("marker click at the bound", Way.MARKER_CLICK, 0, true),
                    ticks(2),
                    stageWith(true), until(this::shadowIsPack),
                    clickCase("marker click one byte over", Way.MARKER_CLICK, 1, false),
                    ticks(2),
                    stageWith(true), until(this::shadowIsPack),
                    clickCase("number key on the marker", Way.NUMBER_KEY_ON_THE_MARKER, 0, true),
                    ticks(2),
                    () -> {
                        expect(shadowIsPack(), "the record is not the pack at the end");
                        return verdict(String.join("; ", saw));
                    });
        }
    }

    // ---- 29 ----

    /** Counts the clicks it hears, whoever it was told to hear. */
    public static final class ClickProbe implements Listener {
        int heard;

        @EventHandler
        public void onClick(InventoryClickEvent event) {
            heard++;
        }
    }

    /**
     * The harness itself: the checks of the record run side by side, each with a demo of its own, and a demo must
     * hear its own login only. One click of this check's login is heard once by a listener registered for it and not
     * at all by one registered for another login (a demo of an earlier check still up is the second one). Without the
     * filter the second one hears it, and the first demo to hear a click wears the piece and cancels it.
     */
    private static final class HearsOnlyItsOwnLogin extends ShadowCheck {
        private final ClickProbe own = new ClickProbe();
        private final ClickProbe another = new ClickProbe();

        HearsOnlyItsOwnLogin() {
            super(29);
        }

        @Override
        public String id() {
            return "record_checks_hear_only_the_clicks_of_their_own_login";
        }

        @Override
        public String claim() {
            return "A listener registered for one login hears that login's click once, and a listener registered for"
                    + " another login does not hear it, so that two checks side by side cannot answer each other's"
                    + " clicks";
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        hear(own);
                        hearAs(another, java.util.UUID.nameUUIDFromBytes(new byte[] {29}));
                        ending.onEnd(() -> {
                            HandlerList.unregisterAll(own);
                            HandlerList.unregisterAll(another);
                        });
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> player.clickNow(0, 0, "PICKUP")),
                    () -> {
                        expect(own.heard == 1, "the listener of this login heard " + own.heard + " clicks, not 1");
                        expect(another.heard == 0, "a listener of another login heard " + another.heard
                                + " clicks of this one");
                        return verdict("own " + own.heard + ", another " + another.heard);
                    });
        }
    }

    // ---- 30 to 34 ----

    /**
     * The hand-over on the request screen: the owner's coal and stick leave the price slots for the pack at the click,
     * the screen closes a tick later. A save in between must find them in the record (section 10.4, the rule's list).
     */
    private static final class HandOverIsRecorded extends ShadowCheck {
        HandOverIsRecorded(RecordUse on) {
            super(30, on);
        }

        @Override
        public String id() {
            return "hand_over_is_in_the_record_when_the_click_is_done";
        }

        @Override
        public String claim() {
            return "A hand-over on the request screen moves the items from the price slots into the pack at the click:"
                    + " a save right after it, before the tick that closes the screen, finds each of them once in the"
                    + " file's inventory and record together";
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        self().getInventory().setItem(0, new ItemStack(Material.COAL));
                        self().getInventory().setItem(1, new ItemStack(Material.STICK));
                        demo.requests().open(self(), companion);
                    }),
                    until(() -> self().getOpenInventory().getTopInventory() instanceof MerchantInventory),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        Inventory trade = self().getOpenInventory().getTopInventory();
                        trade.setItem(0, new ItemStack(Material.COAL));
                        trade.setItem(1, new ItemStack(Material.STICK));
                        self().getInventory().clear();
                        Map<Material, Integer> total = plus(everything(), Map.of(Material.COAL, 1, Material.STICK, 1));
                        player.clickNow(2, 0, "PICKUP");
                        expect(of(inPack(), Material.COAL) == 1 && of(inPack(), Material.STICK) == 1,
                                "staging: the hand-over did not move the coal and the stick into the pack, it holds "
                                        + inPack());
                        Map<Material, Integer> inFile = savedNow();
                        wrong.addAll(conservation(total, inFile, onTheGround()));
                    }),
                    () -> verdict("coal and stick once each in the file"));
        }
    }

    /**
     * The kit: a worn piece that has no room in the pack goes to the owner, outside the tick. A save right after the
     * command must not find it twice, in the owner's inventory and as worn in the shadow. The five other slots of the
     * kit are bare before it, so that each of its six pieces is seen to come from the command.
     */
    private static final class KitIsRecorded extends ShadowCheck {
        private static final Map<Integer, Material> KIT = Map.of(36, Material.IRON_HELMET,
                37, Material.IRON_CHESTPLATE, 38, Material.IRON_LEGGINGS, 39, Material.IRON_BOOTS,
                40, Material.IRON_SWORD, 41, Material.SHIELD);

        KitIsRecorded(RecordUse on) {
            super(31, on);
        }

        @Override
        public String id() {
            return "kit_is_in_the_record_when_the_command_is_done";
        }

        @Override
        public String claim() {
            return "/companion kit with a full storage and a wooden sword in the sword slot: the sword goes to the owner"
                    + " and each of the kit's six slots, five of them bare before, has its piece; a save right after"
                    + " the command finds each side of the file as it is in play, slot by slot";
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        self().setOp(true);
                        for (int slot = 0; slot < 36; slot++) {
                            setSlot(slot, new ItemStack(Material.COBBLESTONE, 64));
                        }
                        bare(36, 37, 38, 39, 41);
                        setSlot(40, new ItemStack(Material.WOODEN_SWORD));
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        for (int slot : new int[] {36, 37, 38, 39, 41}) {
                            expect(CompanionPack.isMarker(packInventory().getItem(slot)),
                                    "not staged: slot " + slot + " is not bare before the kit");
                        }
                        demo.command().onCommand(self(), null, "companion", new String[] {"kit"});
                        KIT.forEach((slot, piece) -> expect(new ItemStack(piece).equals(packInventory().getItem(slot)),
                                "slot " + slot + " holds " + packInventory().getItem(slot) + ", not one " + piece));
                        expect(inInventory(self()).equals(Map.of(Material.WOODEN_SWORD, 1)),
                                "the owner should hold the one wooden sword, and holds " + inInventory(self()));
                        expect(of(everything(), Material.WOODEN_SWORD) == 1, "the wooden sword is not there once: "
                                + everything());
                        expectSides("the file", savedSides(), sidesInPlay());
                        self().setOp(false);
                    }),
                    () -> verdict("each piece once in the file"));
        }
    }

    /** {@code /companion hunger give}: food into the pack outside the tick, asked of the door as a job asks. */
    private static final class HungerGiveIsRecorded extends ShadowCheck {
        HungerGiveIsRecorded(RecordUse on) {
            super(32, on);
        }

        @Override
        public String id() {
            return "hunger_give_is_in_the_record_when_the_command_is_done";
        }

        @Override
        public String claim() {
            return "/companion hunger give bread 3 puts the bread into the pack, and a save right after the command"
                    + " finds it once in the file's inventory and record together; with no room under the bound it"
                    + " puts nothing in";
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> clearScene()),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        // No room: the bound is what the pack takes now, so any new row is over it.
                        demo.recordBoundTo(login.id(), demo.recordCounted(login.id()));
                        give();
                        expect(of(inPack(), Material.BREAD) == 0, "bread went in over the bound");
                        demo.recordBoundTo(login.id(), RecordBound.BYTES);
                    }),
                    doIt(() -> {
                        give();
                        expect(of(inPack(), Material.BREAD) == 3, "staging: the pack holds " + inPack());
                        Map<Material, Integer> inFile = savedNow();
                        wrong.addAll(conservation(everything(), inFile, onTheGround()));
                    }),
                    () -> verdict("the bread once in the file"));
        }

        private void give() {
            demo.command().onCommand(self(), null, "companion", new String[] {"hunger", "give", "bread", "3"});
        }
    }

    /**
     * {@code /companion fresh} while the click that queued a tidying of the old pack is not yet tidied: the queued task
     * sees another pack number and does nothing, and what is moved is written at the end of the command.
     */
    private static final class FreshWithAQueuedScreenTask extends ShadowCheck {
        private CompanionPack old;
        private int numberBefore;
        private Map<Material, Integer> total = Map.of();
        private Set<Integer> tidying = Set.of();

        FreshWithAQueuedScreenTask(RecordUse on) {
            super(33, on);
        }

        @Override
        public String id() {
            return "fresh_with_a_queued_screen_task";
        }

        @Override
        public String claim() {
            return "/companion fresh in the tick of a click on the pack that queued its tidying: the old pack's number"
                    + " is raised, and a save right after the command and again after the queued task has run finds"
                    + " each item once in the file's inventory and record together";
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        old = pack();
                        numberBefore = old.number();
                        total = everything();
                        tidying = queuedByAClick(0, 0, "PICKUP");
                        expect(Items.isNothing(packInventory().getItem(0))
                                && new ItemStack(Material.BREAD, 3).equals(self().getItemOnCursor()),
                                "not staged: the click did not take the three bread onto the cursor");
                        DemoCompanion before = companion;
                        demo.command().onCommand(self(), null, "companion", new String[] {"fresh"});
                        expect(old.number() != numberBefore, "the old pack's number was not raised");
                        companion = demo.of(login.id());
                        expect(companion != before && pack() != old, "the companion or their pack is still the old");
                        wrong.addAll(conservation(total, savedNow(), onTheGround()));
                    }),
                    ticks(2),
                    () -> {
                        expectNoneWaits(tidying);
                        wrong.addAll(conservation(total, savedNow(), onTheGround()));
                        expect(shadowIsPack(), "the record is not the new pack");
                        return verdict("the bread once, in the new pack or with the owner");
                    });
        }
    }

    /**
     * Door rule 1: the door judges where the item goes with the stack and the click as another plugin's handler at HIGH
     * left them. Each case is run twice, at the exact bound and one byte under it, and what the source holds is
     * asserted as well as the sums. How often the door is asked is not counted: two answers that agree would pass.
     * <ul>
     * <li>a stick made a heavy paper by a handler (refused one byte under: the paper stays in the owner's slot);
     * <li>a heavy paper made a stick, with the bound the paper's (admitted both times: the stick has left its source);
     * <li>a cheap cursor stack made heavy, and put down;
     * <li>a heavy paper shift-clicked with the 36 storage slots full and a worn slot bare (the window's 45 count);
     * <li>an empty cursor over a stick that a handler fills with a heavy paper (the click was a pick-up when the event
     *     was made, and is a swap when the game does it);
     * <li>a number key over a stick with the hotbar slot empty that a handler fills, and over an empty slot, with both
     *     empty at the start (the click was NOTHING).
     * </ul>
     */
    private static final class DoorAsksWhereTheItemGoes extends ShadowCheck {
        private final ItemStack heavy = heavy(Material.PAPER, 12_000, 34);
        private final List<String> saw = new ArrayList<>();

        DoorAsksWhereTheItemGoes(RecordUse on) {
            super(34, on);
        }

        @Override
        public String id() {
            return "door_asks_where_the_item_goes";
        }

        @Override
        public String claim() {
            return "The door judges the stack and click as a handler at HIGH left them, not as the event was made:"
                    + " a stick made a heavy paper, a heavy paper made a stick (admitted both times), a cursor stack"
                    + " made heavy, a heavy paper into a bare worn slot with the storage full, an empty cursor and"
                    + " a number key over a stick or an empty slot that a handler fills with the paper,"
                    + " and a stick onto a"
                    + " partly filled bundle (no credit for the bundle's row); at the exact"
                    + " bound each paper goes in, one byte under it is refused and stays where it was";
        }

        /** One case: how it is staged and clicked, what the bound is measured against, and what the source holds. */
        private record Door(String name, boolean storageFull, Runnable stage, long credit, boolean paper,
                            boolean goesInUnder, Consumer<Interferer> how, Runnable action, Runnable lastMoment,
                            boolean writtenAtTheEnd, java.util.function.Function<Boolean, String> source,
                            ItemStack costly) {
            /** A case whose costly stack is the heavy paper. */
            Door(String name, boolean storageFull, Runnable stage, long credit, boolean paper, boolean goesInUnder,
                 Consumer<Interferer> how, Runnable action, Runnable lastMoment, boolean writtenAtTheEnd,
                 java.util.function.Function<Boolean, String> source) {
                this(name, storageFull, stage, credit, paper, goesInUnder, how, action, lastMoment, writtenAtTheEnd,
                        source, null);
            }
        }

        private Step stage(Door door) {
            return doIt(() -> {
                clearScene();
                for (int slot = 0; slot < (door.storageFull() ? 36 : 35); slot++) {
                    setSlot(slot, new ItemStack(Material.COBBLESTONE, 64));
                }
                // clearScene leaves the worn row: a paper an earlier case put into slot 36 would count in the bound.
                setSlot(36, null);
                door.stage().run();
                self().openInventory(packInventory());
            });
        }

        private Step click(Door door, String when, long lessThanItTakes, boolean goesIn) {
            return doIt(() -> {
                String name = door.name() + " " + when;
                ItemStack costly = door.costly() == null ? heavy : door.costly();
                long row = RecordBound.rowCost(ItemBytes.write(costly).length);
                // The last moment comes first: what it changes in the pack is part of what the bound is measured from.
                door.lastMoment().run();
                demo.recordBoundTo(login.id(),
                        demo.recordCounted(login.id()) + row - door.credit() - lessThanItTakes);
                Interferer probe = new Interferer();
                door.how().accept(probe);
                hear(probe);
                try {
                    door.action().run();
                } finally {
                    HandlerList.unregisterAll(probe);
                }
                expect(probe.heardBeforeOurs > 0, name + ": the other plugin's handler did not run");
                int inThePack = of(inPack(), Material.PAPER);
                int elsewhere = of(inInventory(self()), Material.PAPER) + of(onTheCursor(), Material.PAPER);
                boolean plain = door.costly() == null;
                expect(!plain || !door.paper() || inThePack == (goesIn ? 1 : 0), name + ": the paper is in the pack "
                        + inThePack + " times");
                expect(!plain || !door.paper() || elsewhere == (goesIn ? 0 : 1), name + ": the paper is with the owner"
                        + " or on the cursor " + elsewhere + " times");
                expect(!plain || door.paper() || of(inPack(), Material.STICK) == (goesIn ? 1 : 0), name + ": the stick"
                        + " is in the pack " + of(inPack(), Material.STICK) + " times");
                String source = door.source().apply(goesIn);
                expect(source == null, name + ": " + source);
                if (door.writtenAtTheEnd()) {
                    // Written by the packet's own events: the file may be read now, and an earlier loss is seen.
                    wrong.addAll(conservation(everything(), savedNow(), plus(onTheCursor(), onTheGround())).stream()
                            .map(problem -> name + " at the packet's end: " + problem).toList());
                }
                saw.add(name + ": in the pack " + inThePack);
            });
        }

        /** The file once the tick has written what the click did: nothing twice, nothing missing but the cursor. */
        private Step theFileAfterTheTick(String name) {
            return doIt(() -> wrong.addAll(conservation(everything(), savedNow(),
                    plus(onTheCursor(), onTheGround())).stream().map(problem -> name + ": " + problem).toList()));
        }

        private List<Step> pair(Door door) {
            List<Step> steps = new ArrayList<>();
            for (boolean exact : new boolean[] {true, false}) {
                String when = exact ? "at the exact bound" : "one byte under";
                steps.add(stage(door));
                steps.add(until(this::shadowIsPack));
                steps.add(click(door, when, exact ? 0 : 1, exact || door.goesInUnder()));
                steps.add(ticks(2));
                steps.add(theFileAfterTheTick(door.name() + " " + when));
                if (door.costly() != null) {
                    steps.add(doIt(() -> {
                        String saved = bundleSaved(exact || door.goesInUnder());
                        expect(saved == null, door.name() + " " + when + ": the saved slot: " + saved);
                    }));
                }
            }
            return steps;
        }

        private String slotIs(int index, Material kind) {
            ItemStack there = packInventory().getItem(index);
            boolean so = kind == null ? Items.isNothing(there) || CompanionPack.isMarker(there)
                    : there != null && there.getType() == kind;
            return so ? null : "pack slot " + index + " holds " + (there == null ? "nothing" : there.getType())
                    + ", not " + kind;
        }

        private String ownersSlotIs(int index, Material kind) {
            ItemStack there = self().getInventory().getItem(index);
            boolean so = kind == null ? Items.isNothing(there) : there != null && there.getType() == kind;
            return so ? null : "the owner's slot " + index + " holds " + (there == null ? "nothing" : there.getType())
                    + ", not " + kind;
        }

        private String cursorIs(Material kind) {
            ItemStack held = self().getItemOnCursor();
            boolean so = kind == null ? Items.isNothing(held) : held.getType() == kind;
            return so ? null : "the cursor holds " + (held.getType()) + ", not " + kind;
        }

        private static String first(String... problems) {
            for (String problem : problems) {
                if (problem != null) {
                    return problem;
                }
            }
            return null;
        }

        @Override
        List<Step> script() {
            Runnable nothing = () -> {
            };
            Runnable shiftFromTheHotbar = () -> player.clickNow(HOTBAR_RAW, 0, "QUICK_MOVE");
            long stickRow = RecordBound.rowCost(ItemBytes.write(new ItemStack(Material.STICK)).length);
            Runnable heavyInHotbarOne = () -> self().getInventory().setItem(1, heavy.clone());
            List<Step> steps = new ArrayList<>();
            steps.addAll(pair(new Door("a stick made a heavy paper", false,
                    () -> self().getInventory().setItem(0, new ItemStack(Material.STICK)), 0, true, false,
                    probe -> probe.beforeOurs = click -> click.setCurrentItem(heavy.clone()), shiftFromTheHotbar,
                    nothing, true, in -> ownersSlotIs(0, in ? null : Material.PAPER))));
            // The bound is the paper's row: the stick fits at the byte under it too, and a click must not be refused
            // for the paper it no longer is. The stick has left its source both times.
            steps.addAll(pair(new Door("a heavy paper made a stick", false,
                    () -> self().getInventory().setItem(0, heavy.clone()), 0, false, true,
                    probe -> probe.beforeOurs = click -> click.setCurrentItem(new ItemStack(Material.STICK)),
                    shiftFromTheHotbar, nothing, true, in -> ownersSlotIs(0, null))));
            // The put-down is written at the packet's end by slice 1 B only, so the file is read after the tick.
            steps.addAll(pair(new Door("a cursor stack made heavy", false, nothing, 0, true, false,
                    probe -> probe.beforeOurs = click -> ((Player) click.getWhoClicked()).setItemOnCursor(heavy.clone()),
                    () -> player.clickNow(35, 0, "PICKUP"), () -> self().setItemOnCursor(new ItemStack(Material.STICK)),
                    false, in -> first(slotIs(35, in ? Material.PAPER : null), cursorIs(in ? null : Material.PAPER)))));
            // All 36 storage slots are full and slot 36, a worn slot, has not even its marker: only a count of the
            // window's 45 slots finds the room the game will use.
            steps.addAll(pair(new Door("a heavy paper into a bare worn slot", true,
                    () -> self().getInventory().setItem(0, heavy.clone()), 0, true, false, probe -> {
                    }, shiftFromTheHotbar, () -> setSlot(36, null), true,
                    in -> ownersSlotIs(0, in ? null : Material.PAPER))));
            // The click was a pick-up of the stick when the event was made, with an empty cursor; a handler puts the
            // paper on the cursor, and the game swaps.
            steps.addAll(pair(new Door("an empty cursor made a heavy paper", false,
                    () -> setSlot(34, new ItemStack(Material.STICK)), stickRow, true, false,
                    probe -> probe.beforeOurs = click -> ((Player) click.getWhoClicked()).setItemOnCursor(heavy.clone()),
                    () -> player.clickNow(34, 0, "PICKUP"), nothing, false,
                    in -> first(slotIs(34, in ? Material.PAPER : Material.STICK),
                            cursorIs(in ? Material.STICK : Material.PAPER)))));
            // A number key over the stick, the hotbar slot empty when the event was made; a handler fills it.
            steps.addAll(pair(new Door("a number key whose hotbar slot a handler filled", false,
                    () -> setSlot(34, new ItemStack(Material.STICK)), stickRow, true, false,
                    probe -> probe.beforeOurs = click -> heavyInHotbarOne.run(),
                    () -> player.clickNow(34, 1, "SWAP"), nothing, true,
                    in -> first(slotIs(34, in ? Material.PAPER : Material.STICK),
                            ownersSlotIs(1, in ? Material.STICK : Material.PAPER)))));
            // Both empty at the start: the click was NOTHING. The hotbar slot is empty before and after, so the game
            // may announce no slot (Hypothesis); our own exchange writes all the same.
            steps.addAll(pair(new Door("a number key over an empty slot, both empty", false, nothing, 0, true, false,
                    probe -> probe.beforeOurs = click -> heavyInHotbarOne.run(),
                    () -> player.clickNow(35, 1, "SWAP"), nothing, true,
                    in -> first(slotIs(35, in ? Material.PAPER : null),
                            ownersSlotIs(1, in ? null : Material.PAPER)))));
            // A stick put onto a partly filled bundle in the slot (design rule 3): the bundle's row is not credited, so
            // the bound at the stick's own row admits it, one byte under refuses it (a credit for the bundle's row
            // would admit it: it costs more than the stick), and then the stick really is in the bundle.
            ItemStack stick = new ItemStack(Material.STICK);
            steps.addAll(pair(new Door("a stick onto a partly filled bundle", false, () -> setSlot(34, partlyFilled()),
                    0, false, false, probe -> {
                    }, () -> player.clickNow(34, 0, "PICKUP"), () -> self().setItemOnCursor(stick.clone()), false,
                    in -> first(slotIs(34, Material.BUNDLE),
                            sticksInTheBundle() == (in ? 1 : 0) ? null
                                    : "the bundle holds " + sticksInTheBundle() + " sticks",
                            cursorIs(in ? null : Material.STICK)), stick)));
            steps.add(() -> verdict(String.join("; ", saw)));
            return steps;
        }

        /** A bundle with logs in it: its row costs more than a stick's. */
        private static ItemStack partlyFilled() {
            ItemStack bundle = new ItemStack(Material.BUNDLE);
            org.bukkit.inventory.meta.BundleMeta meta = (org.bukkit.inventory.meta.BundleMeta) bundle.getItemMeta();
            meta.setItems(List.of(new ItemStack(Material.OAK_LOG, 16), new ItemStack(Material.BREAD, 8)));
            bundle.setItemMeta(meta);
            return bundle;
        }

        /** The saved slot holds the pack's own bundle: the logs, the bread and the stick if it went in. */
        private String bundleSaved(boolean stickIn) {
            PlayerRecord.Items items = shadowItems(self());
            ItemStack saved = items == null ? null : items.slots().get(34);
            if (saved == null || !(saved.getItemMeta() instanceof org.bukkit.inventory.meta.BundleMeta meta)) {
                return "slot 34 of the file holds " + (saved == null ? "nothing" : saved.getType());
            }
            Map<Material, Integer> inside = tally(meta.getItems());
            int sticks = of(inside, Material.STICK);
            if (of(inside, Material.OAK_LOG) != 16 || of(inside, Material.BREAD) != 8 || sticks != (stickIn ? 1 : 0)) {
                return "the bundle in the file holds " + inside;
            }
            return null;
        }

        private int sticksInTheBundle() {
            ItemStack there = packInventory().getItem(34);
            if (there == null || !(there.getItemMeta() instanceof org.bukkit.inventory.meta.BundleMeta meta)) {
                return 0;
            }
            return meta.getItems().stream().filter(item -> item.getType() == Material.STICK)
                    .mapToInt(ItemStack::getAmount).sum();
        }
    }

    /**
     * A pack that is not the clicker's own companion's, seen through a window another plugin opened: nothing of it
     * moves for a click, a number key, a shift-click from the owner's inventory or a drag, and nothing is written for
     * the clicker; so it is for each kind of click with another plugin lifting the cancel at HIGH and again at
     * HIGHEST after ours (#473).
     * (A second real login is not needed: a pack that no companion of this login holds is someone else's.)
     */
    private static final class NotTheOwnersPackMovesNothing extends ShadowCheck {
        private CompanionPack other;

        NotTheOwnersPackMovesNothing(RecordUse on) {
            super(37, on);
        }

        @Override
        public String id() {
            return "not_the_owners_pack_moves_nothing";
        }

        @Override
        public String claim() {
            return "A click, a number key, a shift-click and a drag on a pack that is not this login's companion's,"
                    + " opened by another plugin, are cancelled: the bread stays in its slot, the logs stay with the"
                    + " player, and the cursor stays empty; so it is for each kind of click and a drag with another"
                    + " plugin lifting the cancel at HIGH and again at HIGHEST after ours, and the clicker's own record"
                    + " is not written";
        }

        /** One click with this on the cursor, its cancel lifted: nothing of anybody's has moved when it is done. */
        private void lifted(Lifter lifter, String what, ItemStack onTheCursor, Runnable move) {
            Map<Integer, ItemStack> others = filledSlots(other.getInventory());
            Sides mine = sidesInPlay();
            self().setItemOnCursor(onTheCursor == null ? null : onTheCursor.clone());
            lifter.during(move);
            Map<Integer, ItemStack> othersNow = filledSlots(other.getInventory());
            expect(othersNow.equals(others), what + ": the other pack holds " + othersNow + ", and should hold "
                    + others);
            expectSides(what, sidesInPlay(), mine);
            ItemStack held = self().getItemOnCursor();
            expect(onTheCursor == null ? Items.isNothing(held) : onTheCursor.equals(held), what + ": on the cursor is "
                    + held + ", and should be " + onTheCursor);
            expect(onTheGround().isEmpty(), what + ": on the ground is " + onTheGround());
        }

        /** Each kind of click that could move something, and a drag; the pack's slot 0 has bread, the hotbar's logs. */
        private void eachMoveLifted() {
            Sides fileBefore = savedSides();
            long writesBefore = writesSoFar().count();
            ItemStack logs = new ItemStack(Material.OAK_LOG, 4);
            ItemStack aLoaf = new ItemStack(Material.BREAD);
            Lifter lifter = new Lifter(this);
            record Move(String name, ItemStack cursor, int slot, int button, String input) {
            }
            for (Move move : List.of(new Move("a pick-up", null, 0, 0, "PICKUP"),
                    new Move("half a pick-up", null, 0, 1, "PICKUP"),
                    new Move("a shift-click out", null, 0, 0, "QUICK_MOVE"),
                    new Move("a shift-click in", null, HOTBAR_RAW, 0, "QUICK_MOVE"),
                    new Move("a number key, both full", null, 0, 0, "SWAP"),
                    new Move("a number key out", null, 0, 1, "SWAP"),
                    new Move("a number key in", null, 1, 0, "SWAP"),
                    new Move("the off-hand key", null, 0, 40, "SWAP"),
                    new Move("the drop key", null, 0, 0, "THROW"),
                    new Move("the drop key for all", null, 0, 1, "THROW"),
                    new Move("a put-down", logs, 1, 0, "PICKUP"),
                    new Move("one put down", logs, 1, 1, "PICKUP"),
                    new Move("a swap with the cursor", logs, 0, 0, "PICKUP"),
                    new Move("a double-click", aLoaf, 5, 0, "PICKUP_ALL"))) {
                lifted(lifter, move.name(), move.cursor(),
                        () -> lifter.click(move.name(), move.slot(), move.button(), move.input()));
                expectSides(move.name() + ", the file", savedSides(), fileBefore);
            }
            lifted(lifter, "a drag", logs, () -> lifter.drag("a drag"));
            self().setItemOnCursor(null);
            expect(writesSoFar().count() == writesBefore, "the clicker's own record was written "
                    + (writesSoFar().count() - writesBefore) + " times");
            expectSides("the file after the lifted moves", savedSides(), fileBefore);
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        other = new CompanionPack("Stranger");
                        other.getInventory().setItem(0, new ItemStack(Material.BREAD, 3));
                        self().getInventory().setItem(0, new ItemStack(Material.OAK_LOG, 6));
                        self().openInventory(other.getInventory());
                    }),
                    ticks(2),
                    doIt(this::eachMoveLifted),
                    doIt(() -> {
                        player.clickNow(0, 0, "PICKUP");
                        expect(Items.isNothing(self().getItemOnCursor()), "the bread was taken onto the cursor");
                        player.clickNow(0, 0, "SWAP");
                        expect(other.getInventory().getItem(0) != null
                                && other.getInventory().getItem(0).getType() == Material.BREAD,
                                "the number key took the bread out of the other pack");
                        player.clickNow(HOTBAR_RAW, 0, "QUICK_MOVE");
                        expect(of(tally(java.util.Arrays.asList(other.getInventory().getContents())),
                                Material.OAK_LOG) == 0, "the logs went into the other pack");
                        self().setItemOnCursor(new ItemStack(Material.OAK_LOG, 4));
                        player.clickNow(OUTSIDE_THE_WINDOW, 0, "QUICK_CRAFT");
                        player.clickNow(1, 1, "QUICK_CRAFT");
                        player.clickNow(2, 1, "QUICK_CRAFT");
                        player.clickNow(OUTSIDE_THE_WINDOW, 2, "QUICK_CRAFT");
                        expect(other.getInventory().getItem(1) == null && other.getInventory().getItem(2) == null,
                                "the dragged logs went into the other pack");
                        expect(other.getInventory().getItem(0) != null
                                && other.getInventory().getItem(0).getAmount() == 3, "the bread left its slot");
                        // Another plugin lifts our cancel of a drag over the stranger's pack: still nothing goes in.
                        self().setItemOnCursor(new ItemStack(Material.OAK_LOG, 4));
                        Interferer dragLifter = new Interferer();
                        dragLifter.dragBeforeOurs = drag -> drag.setCancelled(false);
                        hear(dragLifter);
                        try {
                            player.clickNow(OUTSIDE_THE_WINDOW, 0, "QUICK_CRAFT");
                            player.clickNow(1, 1, "QUICK_CRAFT");
                            player.clickNow(2, 1, "QUICK_CRAFT");
                            player.clickNow(OUTSIDE_THE_WINDOW, 2, "QUICK_CRAFT");
                        } finally {
                            HandlerList.unregisterAll(dragLifter);
                        }
                        expect(Items.isNothing(other.getInventory().getItem(1))
                                && Items.isNothing(other.getInventory().getItem(2)),
                                "a drag whose cancel was lifted filled the other pack");
                        expect(self().getItemOnCursor().getType() == Material.OAK_LOG
                                && self().getItemOnCursor().getAmount() == 4,
                                "the four logs are not all on the cursor after the lifted drag");
                        self().setItemOnCursor(null);
                        ItemStack kept = self().getInventory().getItem(0);
                        expect(kept != null && kept.getType() == Material.OAK_LOG && kept.getAmount() == 6,
                                "the owner's six logs are not all in slot 0");
                        // Another plugin lifts our cancel of a click on a marker with a piece in hand: still nothing is
                        // worn, since the owner is asked again at HIGHEST.
                        expect(CompanionPack.isMarker(other.getInventory().getItem(37)),
                                "the other pack's slot 37 does not start as a marker");
                        self().setItemOnCursor(new ItemStack(Material.IRON_CHESTPLATE));
                        Interferer lifter = new Interferer();
                        lifter.beforeOurs = click -> click.setCancelled(false);
                        hear(lifter);
                        try {
                            player.clickNow(37, 0, "PICKUP");
                        } finally {
                            HandlerList.unregisterAll(lifter);
                        }
                        expect(CompanionPack.isMarker(other.getInventory().getItem(37)),
                                "the chestplate was put on the other pack's marker");
                        expect(self().getItemOnCursor().getType() == Material.IRON_CHESTPLATE,
                                "the chestplate is not on the cursor after the refused click");
                        self().setItemOnCursor(null);
                        // A piece in the wrong worn slot of the other pack, and the window closed: no tidying.
                        other.getInventory().setItem(36, new ItemStack(Material.IRON_SWORD));
                        self().closeInventory();
                    }),
                    ticks(3),
                    () -> {
                        expect(other.getInventory().getItem(36) != null
                                && other.getInventory().getItem(36).getType() == Material.IRON_SWORD,
                                "closing the other pack tidied it");
                        return verdict("nothing of the other pack moved, and closing it tidied nothing");
                    });
        }
    }

    /**
     * A number key over a pack slot, with another plugin changing the hotbar stack inside the click's own event: what
     * the file holds when the packet is done. With the game's own exchange both were known gaps: the hotbar slot is the
     * same before and after, so nothing (or not enough) was written until the tick. The plugin makes the exchange now
     * and writes the slots as they are: with the hotbar empty before and after, and with pack X, hotbar X, which a HIGH
     * handler makes Y, the file holds Y in the pack and X in the hotbar, each side in its own slots.
     */
    private static final class NumberKeyIsInTheFile extends ShadowCheck {
        private final boolean emptyHotbar;

        NumberKeyIsInTheFile(int number, boolean emptyHotbar, RecordUse on) {
            super(number, on);
            this.emptyHotbar = emptyHotbar;
        }

        @Override
        public String id() {
            return emptyHotbar ? "number_key_stack_made_in_an_empty_hotbar_is_in_the_file_when_the_packet_is_done"
                    : "number_key_hotbar_stack_changed_by_a_handler_is_in_the_file_when_the_packet_is_done";
        }

        @Override
        public String claim() {
            return emptyHotbar
                    ? "A number key over an empty pack slot, the hotbar slot empty until another plugin fills it in the"
                    + " click's own event: the stack is in the pack slot and in the file when the packet is done"
                    : "A number key over a pack slot holding X, the hotbar slot holding X until another plugin makes it"
                    + " Y in the click's own event: Y is in the pack slot, X in the hotbar, and the file holds both when"
                    + " the packet is done";
        }

        @Override
        List<Step> script() {
            ItemStack made = new ItemStack(Material.OAK_LOG, 5);
            ItemStack stack = new ItemStack(Material.BREAD, 3);
            return List.of(
                    doIt(() -> {
                        clearScene();
                        if (!emptyHotbar) {
                            setSlot(34, stack.clone());
                            self().getInventory().setItem(1, stack.clone());
                        }
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        Interferer probe = new Interferer();
                        probe.beforeOurs = click -> self().getInventory().setItem(1, made.clone());
                        hear(probe);
                        try {
                            player.clickNow(emptyHotbar ? 35 : 34, 1, "SWAP");
                        } finally {
                            HandlerList.unregisterAll(probe);
                        }
                        int slot = emptyHotbar ? 35 : 34;
                        ItemStack there = packInventory().getItem(slot);
                        expect(there != null && there.getType() == Material.OAK_LOG && there.getAmount() == 5,
                                "the pack slot " + slot + " does not hold the five logs");
                        ItemStack hotbar = self().getInventory().getItem(1);
                        boolean xBack = hotbar != null && hotbar.getType() == Material.BREAD && hotbar.getAmount() == 3;
                        expect(emptyHotbar ? Items.isNothing(hotbar) : xBack,
                                "the hotbar slot holds " + (hotbar == null ? "nothing" : hotbar.getType()));
                        // At the packet's end: nothing has run since the click.
                        wrong.addAll(conservation(everything(), savedNow(), plus(onTheCursor(), onTheGround())).stream()
                                .map(problem -> "at the packet's end: " + problem).toList());
                        expectSides("the file at the packet's end", savedSides(), sidesInPlay());
                    }),
                    ticks(3),
                    doIt(() -> expectSides("the file after the tick", savedSides(), sidesInPlay())),
                    () -> verdict("the file holds the click's result when the packet is done"));
        }
    }

    /**
     * A pack that takes nothing (its companion is leaving, or it was handed over to a new one) on the owner's kept
     * window, with another plugin lifting the cancel of a click, a shift-click, a drag, the off-hand key and a number
     * key at HIGH and again at HIGHEST after ours: nothing moves, and each side of the file is as it was, slot by
     * slot. Each lift is counted: a cancel that was not there to be lifted would make the check say nothing. The game
     * would otherwise move the item with no door asked and no record written.
     */
    private static final class ShutPackStaysShut extends ShadowCheck {
        private final boolean leaving;

        ShutPackStaysShut(int number, boolean leaving, RecordUse on) {
            super(number, on);
            this.leaving = leaving;
        }

        @Override
        public String id() {
            return leaving ? "shut_pack_stays_shut_when_a_cancel_is_lifted"
                    : "handed_over_pack_stays_shut_when_a_cancel_is_lifted";
        }

        @Override
        public String claim() {
            return "On the owner's kept window of a pack that " + (leaving ? "is leaving" : "was handed over")
                    + ", with free space and another plugin lifting the cancel at HIGH and again at HIGHEST after ours:"
                    + " a shift-click, a pick-up, a drag, the off-hand key and a number key move nothing, each cancel"
                    + " lifted once per priority, and"
                    + " the owner's slots and the pack's in the file are each as they were";
        }

        @Override
        List<Step> script() {
            return List.of(
                    doIt(() -> {
                        clearScene();
                        setSlot(0, new ItemStack(Material.BREAD, 3));
                        self().getInventory().setItem(0, new ItemStack(Material.OAK_LOG, 6));
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        Sides before = savedSides();
                        expectSides("the file before", before, sidesInPlay());
                        if (leaving) {
                            pack().startsToLeave();
                        } else {
                            pack().handedOver();
                        }
                        Lifter lifter = new Lifter(this);
                        lifter.during(() -> {
                            lifter.click("the shift-click", HOTBAR_RAW, 0, "QUICK_MOVE");
                            expect(of(inPack(), Material.OAK_LOG) == 0, "the shift-click put logs into the pack");
                            lifter.click("the pick-up", 0, 0, "PICKUP");
                            expect(Items.isNothing(self().getItemOnCursor()), "the bread was taken onto the cursor");
                            self().setItemOnCursor(new ItemStack(Material.OAK_LOG, 4));
                            lifter.drag("the drag");
                            expect(of(inPack(), Material.OAK_LOG) == 0, "the drag put logs into the pack");
                            expect(self().getItemOnCursor().getType() == Material.OAK_LOG
                                    && self().getItemOnCursor().getAmount() == 4,
                                    "the four logs are not all on the cursor after the drag");
                            self().setItemOnCursor(null);
                            lifter.click("the off-hand key", 0, 40, "SWAP");
                            expect(Items.isNothing(self().getInventory().getItemInOffHand()),
                                    "the off-hand key took the bread");
                            lifter.click("the number key", 0, 0, "SWAP");
                        });
                        expect(of(inPack(), Material.BREAD) == 3, "the bread left the pack: " + inPack());
                        expectSides("in play after", sidesInPlay(), before);
                        expectSides("the file after", savedSides(), before);
                    }),
                    () -> verdict("nothing moved and the file is as it was"));
        }
    }

    /**
     * A number key whose hotbar button is not 0 to 8 is no exchange: -1 (Paper documents it even for the off-hand key)
     * and 9 (from a constructed event) cancel the click and read and write no slot, and 8 is exchanged as usual. The
     * pack, the hotbar and the file are compared before and after each. The oversized refusal's line is asked of the
     * rule that makes it, since a stand-in player's chat is not read.
     */
    private static final class NumberKeyOutsideTheHotbarMovesNothing extends ShadowCheck {
        NumberKeyOutsideTheHotbarMovesNothing(int number, RecordUse on) {
            super(number, on);
        }

        @Override
        public String id() {
            return "number_key_button_outside_the_hotbar_cancels_and_moves_nothing";
        }

        @Override
        public String claim() {
            return "A number key over the pack with the button -1 or 9 is cancelled and moves nothing, in play or in"
                    + " the file; with 8 it is an exchange; and a stack larger than a slot holds is refused"
                    + " with the owner's line";
        }

        /** PackScreens handles a click over a marker with a wearable piece on the cursor: -1 and 9 must not wear it. */
        private void overAMarker() {
            bare(36);
            expect(CompanionPack.isMarker(packInventory().getItem(36)), "cannot stage: no marker at slot 36");
            self().setItemOnCursor(new ItemStack(Material.IRON_HELMET));
            Sides before = sidesInPlay();
            for (int button : new int[] {-1, 9}) {
                InventoryClickEvent click = new InventoryClickEvent(self().getOpenInventory(),
                        org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER, 36, ClickType.NUMBER_KEY,
                        org.bukkit.event.inventory.InventoryAction.HOTBAR_SWAP, button);
                Bukkit.getPluginManager().callEvent(click);
                String when = "over the marker, button " + button;
                expect(click.isCancelled(), when + ": the click was left to the game");
                expect(CompanionPack.isMarker(packInventory().getItem(36)), when + ": the marker was replaced");
                expect(Material.IRON_HELMET == self().getItemOnCursor().getType(), when + ": the cursor changed");
                expectSides(when + ", in play", sidesInPlay(), before);
                expectSides(when + ", the file", savedSides(), before);
            }
            self().setItemOnCursor(null);
        }

        private void outside(int button) {
            Sides before = sidesInPlay();
            InventoryClickEvent click = new InventoryClickEvent(self().getOpenInventory(),
                    org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER, 0, ClickType.NUMBER_KEY,
                    org.bukkit.event.inventory.InventoryAction.HOTBAR_SWAP, button);
            Bukkit.getPluginManager().callEvent(click);
            expect(click.isCancelled(), "button " + button + ": the click was left to the game");
            expectSides("button " + button + ", in play", sidesInPlay(), before);
            expectSides("button " + button + ", the file", savedSides(), before);
        }

        @Override
        List<Step> script() {
            ItemStack bread = new ItemStack(Material.BREAD, 3);
            ItemStack logs = new ItemStack(Material.OAK_LOG, 5);
            return List.of(
                    doIt(() -> {
                        clearScene();
                        setSlot(0, bread.clone());
                        self().getInventory().setItem(1, logs.clone());
                        self().getInventory().setItem(8, logs.clone());
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        outside(-1);
                        outside(9);
                        overAMarker();
                        player.clickNow(0, 8, "SWAP");
                        expect(logs.equals(packInventory().getItem(0))
                                && bread.equals(self().getInventory().getItem(8)), "button 8 was not exchanged");
                        expectSides("button 8, the file", savedSides(), sidesInPlay());
                        String line = PackRecordEvents.refusalOfAKey(pack(), new ItemStack(Material.ENDER_PEARL, 17),
                                null, (incoming, displaced) -> null);
                        expect("ender_pearl is a larger stack than one slot holds, so it is not taken in."
                                .equals(line), "the oversized refusal said: " + line);
                        expect(PackRecordEvents.isAHotbarButton(0) && PackRecordEvents.isAHotbarButton(8)
                                && !PackRecordEvents.isAHotbarButton(-1) && !PackRecordEvents.isAHotbarButton(9),
                                "the range of a hotbar button");
                    }),
                    () -> verdict("-1 and 9 cancelled, 8 exchanged"));
        }
    }

    /**
     * The two keys that exchange a slot of the pack with a place of the owner's, whose exchange the plugin makes
     * itself: a number key (hotbar slots 1 and 2 here) and the off-hand key (the owner's slot 40). Each case says which
     * slots of each side differ after it, worked out from the rule that a key exchanges the two stacks whole; every
     * other slot must be as it was. Both sides are compared slot by slot, in play and in the file: before, when the
     * packet is done, and after the tick's own repair.
     *
     * <p>The cases with a cancel given or lifted are a check of their own: an exchange made by the plugin and then by
     * the game as well would put both stacks back, with the record saying the opposite.
     */
    private static final class KeyExchangeIsExact extends ShadowCheck {
        private static final int OFF_HAND = 40;
        private static final int MARKER_SLOT = 36;
        private static final ItemStack NOTHING = ItemStack.empty();
        private static final ItemStack BREAD = new ItemStack(Material.BREAD, 3);
        private static final ItemStack LOGS = new ItemStack(Material.OAK_LOG, 5);
        private static final ItemStack APPLES = new ItemStack(Material.APPLE, 2);

        private final boolean cancels;
        private final List<String> saw = new ArrayList<>();

        /**
         * @param how what the other plugin does in the click's own event
         * @param packAfter the pack's slots that differ when the packet is done; {@link #NOTHING} for an emptied one
         * @param ownersAfter the owner's slots that differ, the same way
         * @param packLater the pack's slots that differ once the tidying of the next tick has run
         */
        private record Case(String name, Runnable stage, Consumer<Interferer> how, Runnable keys,
                            Map<Integer, ItemStack> packAfter, Map<Integer, ItemStack> ownersAfter,
                            Map<Integer, ItemStack> packLater) {
            Case(String name, Runnable stage, Consumer<Interferer> how, Runnable keys,
                 Map<Integer, ItemStack> packAfter, Map<Integer, ItemStack> ownersAfter) {
                this(name, stage, how, keys, packAfter, ownersAfter, packAfter);
            }
        }

        KeyExchangeIsExact(int number, boolean cancels, RecordUse on) {
            super(number, on);
            this.cancels = cancels;
        }

        @Override
        public String id() {
            return cancels ? "pack_key_exchange_is_made_once_or_not_at_all_when_a_cancel_is_given_or_lifted"
                    : "pack_key_exchange_is_exact_on_both_sides_of_the_file";
        }

        @Override
        public String claim() {
            return cancels
                    ? "A number key and the off-hand key over the pack, with another plugin that cancels the click"
                    + " before ours, lifts our cancel after it, or does both: the two stacks change places once or not"
                    + " at all, and each side of the file holds what it holds in play, slot by slot"
                    : "A number key and the off-hand key over the pack, with full, empty, equal and worn slots, with"
                    + " either stack changed or cleared by another plugin in the click's own event, refused, and two"
                    + " keys in one tick: each side of the file, slot by slot, is what the key must leave, when the"
                    + " packet is done and after the tick";
        }

        /** Pack slot 0 and hotbar slot 1 filled so. */
        private Runnable stage(ItemStack inPack, ItemStack inHotbar) {
            return () -> {
                setSlot(0, inPack.clone());
                self().getInventory().setItem(1, inHotbar.clone());
            };
        }

        private Runnable offHandStage() {
            return () -> {
                setSlot(0, BREAD.clone());
                self().getInventory().setItemInOffHand(LOGS.clone());
            };
        }

        /** The other plugin makes hotbar slot 1 hold this. */
        private Consumer<Interferer> hotbarMade(ItemStack item) {
            return probe -> probe.beforeOurs = click -> self().getInventory().setItem(1, item.clone());
        }

        /** A bundle holding a full set of what it takes; its weight is as the game counts it, not as asked here. */
        private static ItemStack fullBundle() {
            ItemStack bundle = new ItemStack(Material.BUNDLE);
            bundle.editMeta(org.bukkit.inventory.meta.BundleMeta.class, meta -> {
                meta.addItem(new ItemStack(Material.COBBLESTONE, 64));
            });
            return bundle;
        }

        private static ItemStack named(ItemStack item, String name) {
            ItemStack named = item.clone();
            named.editMeta(meta -> meta.displayName(Component.text(name)));
            return named;
        }

        private List<Case> exactCases() {
            Consumer<Interferer> nobody = probe -> {
            };
            Runnable numberKey = () -> player.clickNow(0, 1, "SWAP");
            Runnable offHandKey = () -> player.clickNow(0, OFF_HAND, "SWAP");
            ItemStack moreBread = new ItemStack(Material.BREAD, 5);
            ItemStack namedBread = named(BREAD, "Another loaf");
            ItemStack cobble = new ItemStack(Material.COBBLESTONE, 64);
            ItemStack iron = new ItemStack(Material.IRON_HELMET);
            ItemStack gold = new ItemStack(Material.GOLDEN_HELMET);
            ItemStack sword = new ItemStack(Material.IRON_SWORD);
            return List.of(
                    new Case("both full", stage(BREAD, LOGS), nobody, numberKey, Map.of(0, LOGS), Map.of(1, BREAD)),
                    new Case("both empty", stage(NOTHING, NOTHING), nobody, numberKey, Map.of(), Map.of()),
                    new Case("into an empty pack slot", stage(NOTHING, LOGS), nobody, numberKey,
                            Map.of(0, LOGS), Map.of(1, NOTHING)),
                    new Case("out to an empty hotbar slot", stage(BREAD, NOTHING), nobody, numberKey,
                            Map.of(0, NOTHING), Map.of(1, BREAD)),
                    new Case("equal stacks", stage(BREAD, BREAD), nobody, numberKey, Map.of(), Map.of()),
                    new Case("one kind, two amounts: a swap, no merge", stage(BREAD, moreBread), nobody, numberKey,
                            Map.of(0, moreBread), Map.of(1, BREAD)),
                    new Case("the pack's storage full", () -> {
                        for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                            setSlot(slot, cobble.clone());
                        }
                        self().getInventory().setItem(1, LOGS.clone());
                    }, nobody, numberKey, Map.of(0, LOGS), Map.of(1, cobble)),
                    new Case("the hotbar cleared by another plugin", stage(BREAD, LOGS), hotbarMade(NOTHING),
                            numberKey, Map.of(0, NOTHING), Map.of(1, BREAD)),
                    new Case("the hotbar's amount changed", stage(BREAD, BREAD), hotbarMade(moreBread), numberKey,
                            Map.of(0, moreBread), Map.of(1, BREAD)),
                    new Case("the hotbar's name changed", stage(BREAD, BREAD), hotbarMade(namedBread), numberKey,
                            Map.of(0, namedBread), Map.of(1, BREAD)),
                    new Case("the pack's stack changed", stage(BREAD, LOGS),
                            probe -> probe.beforeOurs = click -> click.setCurrentItem(APPLES.clone()), numberKey,
                            Map.of(0, LOGS), Map.of(1, APPLES)),
                    new Case("two keys in one tick", () -> {
                        stage(BREAD, LOGS).run();
                        self().getInventory().setItem(2, APPLES.clone());
                    }, nobody, () -> {
                        numberKey.run();
                        player.clickNow(0, 2, "SWAP");
                    }, Map.of(0, APPLES), Map.of(1, BREAD, 2, LOGS)),
                    new Case("one key twice in one tick", stage(BREAD, LOGS), nobody, () -> {
                        numberKey.run();
                        numberKey.run();
                    }, Map.of(), Map.of()),
                    new Case("refused by the door", stage(NOTHING, LOGS), nobody, () -> {
                        demo.recordBoundTo(login.id(), demo.recordCounted(login.id()));
                        numberKey.run();
                        demo.recordBoundTo(login.id(), RecordBound.BYTES);
                    }, Map.of(), Map.of()),
                    // The one difference from the game: it would put 16 in and leave one.
                    new Case("a stack larger than a slot holds is refused",
                            stage(NOTHING, new ItemStack(Material.ENDER_PEARL, 17)), nobody, numberKey,
                            Map.of(), Map.of()),
                    // The refusal is one rule for both keys (PackRecordEvents.refusalOfAKey).
                    new Case("the off-hand key, a stack larger than a slot holds is refused", () -> {
                        setSlot(0, NOTHING.clone());
                        self().getInventory().setItemInOffHand(new ItemStack(Material.ENDER_PEARL, 17));
                    }, nobody, offHandKey, Map.of(), Map.of()),
                    // Hypothesis: a whole swap does not unpack a bundle, on either side, with or without contents.
                    new Case("a full bundle in the pack, a number key", stage(fullBundle(), LOGS), nobody, numberKey,
                            Map.of(0, LOGS), Map.of(1, fullBundle())),
                    new Case("a full bundle in the hotbar, a number key", stage(BREAD, fullBundle()), nobody,
                            numberKey, Map.of(0, fullBundle()), Map.of(1, BREAD)),
                    new Case("a full bundle in the off hand, the off-hand key", () -> {
                        setSlot(0, BREAD.clone());
                        self().getInventory().setItemInOffHand(fullBundle());
                    }, nobody, offHandKey, Map.of(0, fullBundle()), Map.of(OFF_HAND, BREAD)),
                    new Case("a marker stays put", () -> {
                        bare(36);
                        self().getInventory().setItem(1, LOGS.clone());
                    }, nobody, () -> player.clickNow(36, 1, "SWAP"), Map.of(), Map.of()),
                    new Case("a worn piece for another", () -> {
                        setSlot(36, iron.clone());
                        self().getInventory().setItem(1, gold.clone());
                    }, nobody, () -> player.clickNow(36, 1, "SWAP"), Map.of(36, gold), Map.of(1, iron)),
                    // As before: the slot takes it, and the tidying a tick later puts it into the storage.
                    new Case("a worn piece for one that is not worn there", () -> {
                        setSlot(36, iron.clone());
                        self().getInventory().setItem(1, sword.clone());
                    }, nobody, () -> player.clickNow(36, 1, "SWAP"), Map.of(36, sword), Map.of(1, iron),
                            Map.of(36, NOTHING, 0, sword)),
                    new Case("the off-hand key", offHandStage(), nobody, offHandKey,
                            Map.of(0, LOGS), Map.of(OFF_HAND, BREAD)),
                    new Case("the off-hand key, the hand cleared by another plugin", offHandStage(),
                            probe -> probe.beforeOurs = click -> self().getInventory().setItemInOffHand(null),
                            offHandKey, Map.of(0, NOTHING), Map.of(OFF_HAND, BREAD)));
        }

        private List<Case> cancelCases() {
            Runnable numberKey = () -> player.clickNow(0, 1, "SWAP");
            Runnable offHandKey = () -> player.clickNow(0, OFF_HAND, "SWAP");
            Consumer<Interferer> cancelled = probe -> probe.beforeOurs = click -> click.setCancelled(true);
            Consumer<Interferer> lifted = probe -> {
                probe.liftsExpected = 1;
                probe.afterOurs = click -> {
                    expect(click.isCancelled(), "cannot stage: a lift after ours found no cancel to lift");
                    click.setCancelled(false);
                };
            };
            Consumer<Interferer> both = cancelled.andThen(lifted);
            Consumer<Interferer> liftedTwice = lifted.andThen(probe -> probe.liftsExpected = 2);
            return List.of(
                    new Case("a number key and the off-hand key, our cancel lifted at each", () -> {
                        stage(BREAD, LOGS).run();
                        self().getInventory().setItemInOffHand(APPLES.clone());
                    }, liftedTwice, () -> {
                        numberKey.run();
                        offHandKey.run();
                    }, Map.of(0, APPLES), Map.of(1, BREAD, OFF_HAND, LOGS)),
                    new Case("a number key, cancelled", stage(BREAD, LOGS), cancelled, numberKey, Map.of(), Map.of()),
                    new Case("a number key, our cancel lifted", stage(BREAD, LOGS), lifted, numberKey,
                            Map.of(0, LOGS), Map.of(1, BREAD)),
                    new Case("a number key, cancelled before ours and lifted after", stage(BREAD, LOGS), both,
                            numberKey, Map.of(), Map.of()),
                    new Case("a number key on a marker, the cancel lifted", () -> {
                        bare(36);
                        self().getInventory().setItem(1, LOGS.clone());
                    }, lifted, () -> player.clickNow(36, 1, "SWAP"), Map.of(), Map.of()),
                    new Case("the off-hand key, cancelled", offHandStage(), cancelled, offHandKey, Map.of(), Map.of()),
                    new Case("the off-hand key, our cancel lifted", offHandStage(), lifted, offHandKey,
                            Map.of(0, LOGS), Map.of(OFF_HAND, BREAD)),
                    new Case("the off-hand key, cancelled before ours and lifted after", offHandStage(), both,
                            offHandKey, Map.of(), Map.of()));
        }

        private static Map<Integer, ItemStack> changed(Map<Integer, ItemStack> before, Map<Integer, ItemStack> by) {
            Map<Integer, ItemStack> after = new TreeMap<>(before);
            by.forEach((slot, item) -> {
                if (Items.isNothing(item)) {
                    after.remove(slot);
                } else {
                    after.put(slot, item);
                }
            });
            return after;
        }

        private List<Step> stepsFor(Case one) {
            AtomicReference<Sides> later = new AtomicReference<>();
            AtomicReference<Boolean> markerBefore = new AtomicReference<>(false);
            return List.of(
                    doIt(() -> {
                        clearScene();
                        one.stage().run();
                        self().openInventory(packInventory());
                    }),
                    until(this::shadowIsPack),
                    doIt(() -> {
                        Sides before = sidesInPlay();
                        markerBefore.set(CompanionPack.isMarker(packInventory().getItem(MARKER_SLOT)));
                        expectSides(one.name() + ", the file before", savedSides(), before);
                        Map<Integer, ItemStack> owners = changed(before.owners(), one.ownersAfter());
                        Sides after = new Sides(owners, changed(before.pack(), one.packAfter()), before.beside());
                        later.set(new Sides(owners, changed(before.pack(), one.packLater()), before.beside()));
                        press(one);
                        expectSides(one.name() + ", in play", sidesInPlay(), after);
                        expectSides(one.name() + ", the file at the packet's end", savedSides(), after);
                        expect(onTheGround().isEmpty() && onTheCursor().isEmpty(), one.name() + ": " + whatIsLoose());
                        // carried() leaves the markers out, so the slot of the worn marker is read by itself.
                        expect(!markerBefore.get() || CompanionPack.isMarker(packInventory().getItem(MARKER_SLOT)),
                                one.name() + ": the marker at slot " + MARKER_SLOT + " was lost");
                    }),
                    ticks(3),
                    doIt(() -> {
                        expectSides(one.name() + ", in play after the tick", sidesInPlay(), later.get());
                        expect(!markerBefore.get() || CompanionPack.isMarker(packInventory().getItem(MARKER_SLOT)),
                                one.name() + ": the marker at slot " + MARKER_SLOT + " was lost by the tick");
                        expectSides(one.name() + ", the file after the tick", savedSides(), later.get());
                        saw.add(one.name());
                    }));
        }

        /** The keys, with the other plugin listening; the last word at MONITOR must be that the game does nothing. */
        private void press(Case one) {
            Interferer probe = new Interferer();
            one.how().accept(probe);
            probe.monitorAfterOurs = click -> expect(click.isCancelled(), one.name()
                    + ": the click was left to the game");
            hear(probe);
            try {
                one.keys().run();
            } finally {
                HandlerList.unregisterAll(probe);
            }
            expect(probe.heardBeforeOurs > 0, one.name() + ": the other plugin's handler did not run");
            // Per packet: the lift at HIGHEST after ours really lifted a cancel, and MONITOR was reached and found the
            // click cancelled. A case whose lift did not happen is not staged, and proves nothing about the re-cancel.
            expect(probe.lifted == probe.liftsExpected, one.name() + ": cannot stage: " + probe.lifted + " lifts of "
                    + probe.liftsExpected + " asked");
            expect(probe.monitorVisits == probe.heardBeforeOurs, one.name() + ": MONITOR was reached "
                    + probe.monitorVisits + " times in " + probe.heardBeforeOurs + " packets");
            expect(probe.monitorSawCancelled == probe.monitorVisits, one.name() + ": MONITOR found the click left to"
                    + " the game " + (probe.monitorVisits - probe.monitorSawCancelled) + " times");
        }

        @Override
        List<Step> script() {
            List<Step> steps = new ArrayList<>();
            (cancels ? cancelCases() : exactCases()).forEach(one -> steps.addAll(stepsFor(one)));
            steps.add(() -> verdict(saw.size() + " cases: " + String.join("; ", saw)));
            return steps;
        }
    }
}
