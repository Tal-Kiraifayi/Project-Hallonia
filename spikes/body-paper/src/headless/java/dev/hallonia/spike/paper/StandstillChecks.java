package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.ShadowRecordChecks.Interferer;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.Pickup;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.GiveToOwner;
import dev.hallonia.spike.paper.player.PlayerOwner;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.util.Vector;

/**
 * Step 4 of the fix for #434, what a companion whose record is frozen still does and what it refuses: the game's own
 * player ({@link RealPlayer}) over a demo whose records are live ({@link RecordUse#LIVE}). What each check demands is
 * the owner's ruling of 2026-12-26 (it stands still and says so until saving works; what was being moved at that moment
 * can be there twice or be gone) and the stored-record page's sections 3 and 10.4, not what a run gave.
 *
 * <p>A record is held frozen by its writes: each throws until the check lets them go, so no try saves anything. What
 * has run on a server, and what makes each check fail, is in the README.
 */
final class StandstillChecks {
    private static final int LOGS_SLOT = 17;
    /** A slot of the pack that no scene of {@link PackScenes} uses, and one of the owner's. */
    private static final int COAL_SLOT = 10;
    private static final int STICKS_SLOT = 20;
    /** A number key whose hotbar slot is empty in each scene: such a click only takes out. */
    private static final int EMPTY_HOTBAR_SLOT = 8;
    private static final int OFF_HAND_BUTTON = 40;
    private static final int BOOTS_SLOT = 39;

    private StandstillChecks() {
    }

    static List<Check> all() {
        return List.of(new WriteBeforeAMove(), new WriteAfterAMove(), new JobAndFight(), new MealUnderWay(),
                new ToldOnce(), new RefusesWhatIsAsked(), new DiesAndIsPutAway(), new WhileALookIsOpen(),
                new RequestScreenOfBefore(), new FrozenAsTheScreensClose(), new CraftAndFurnace(),
                new AskedWhileFrozenThenDied());
    }

    /** A companion whose record is held frozen for as long as the check wants; {@link DoubtChecks} never freezes it. */
    abstract static class StandstillCheck extends FreezeChecks.FreezeCheck {
        private boolean writesThrow;
        private boolean asErrors;
        private boolean threw;

        StandstillCheck(int number) {
            super(number);
        }

        @Override
        RecordKeeper.Container container(RecordKeeper.Container usual) {
            RecordKeeper.Container counted = super.container(usual);
            return new RecordKeeper.Container() {
                @Override
                public Reading read() {
                    return counted.read();
                }

                @Override
                public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                    RecordKeeper.Built built = counted.build(record, ofTry);
                    return new RecordKeeper.Built(built.written(), () -> {
                        if (writesThrow) {
                            threw = true;
                            if (asErrors) {
                                throw new AssertionError("staged by a check: a write");
                            }
                            throw new IllegalStateException("staged by a check: a write");
                        }
                        built.set().run();
                    });
                }

                @Override
                public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                    return counted.buildOverWhatCannotBeRead(first);
                }
            };
        }

        /** From now on each write throws before the player's container took it. */
        final void writesThrow() {
            writesThrow = true;
            asErrors = false;
        }

        /** The same with an Error, which the demo's own writes let go on to whoever asked for them. */
        final void writesThrowErrors() {
            writesThrow = true;
            asErrors = true;
        }

        final void writesWork() {
            writesThrow = false;
        }

        final boolean aWriteThrew() {
            return threw;
        }

        final void forgetsTheThrow() {
            threw = false;
        }

        /** This change of the pack can't be written, and nothing after it, until {@link #writesWork}. */
        final void freezesBy(String when, Runnable change) {
            forgetsTheThrow();
            writesThrow();
            change.run();
            demo.recordNow(login.id());
            expect(aWriteThrew() && isFrozen(), when + ": not staged, not frozen");
        }

        /** The writes work again, and the freeze is lifted by its own try. */
        final List<Step> isLifted() {
            return List.of(doIt(this::writesWork), until(() -> !isFrozen()));
        }

        /** How often the owner has been told that the companion stands still, for this reason. */
        final long told(Standstill why) {
            return player.told().stream().filter(why.line()::equals).count();
        }

        final long toldThatThePackIsNotSaved() {
            return told(Standstill.packNotSaved());
        }

        final Map<Material, Integer> onTheCursorButMarkers() {
            return CompanionPack.isMarker(self().getItemOnCursor()) ? Map.of() : onTheCursor();
        }

        /** All there is in play; an empty worn slot's marker is nobody's item, wherever it lies. */
        final Map<Material, Integer> inPlay() {
            return ShadowRecordChecks.plus(ShadowRecordChecks.plus(inPack(), inInventory(self())),
                    ShadowRecordChecks.plus(onTheCursorButMarkers(), onTheGround()));
        }

        /** What a new login would read now: the player's file, its inventory and its record together. */
        final Map<Material, Integer> inItsFile() {
            Player file = fromItsFile();
            return ShadowRecordChecks.plus(inInventory(file), inTheRecordOf(file));
        }

        final Map<Material, Integer> savedNowInItsFile() {
            self().saveData();
            return inItsFile();
        }

        /** The pack by slot, copied: what changes in it later doesn't change this. */
        final Map<Integer, ItemStack> copyOfThePack() {
            Map<Integer, ItemStack> copy = new TreeMap<>();
            carried().forEach((slot, item) -> copy.put(slot, item.clone()));
            return copy;
        }

        /** What is on the cursor spread over these slots of the open screen, in one drag. */
        final void drags(int... rawSlots) {
            player.clickNow(ShadowRecordChecks.OUTSIDE_THE_WINDOW, 0, "QUICK_CRAFT");
            for (int slot : rawSlots) {
                player.clickNow(slot, 1, "QUICK_CRAFT");
            }
            player.clickNow(ShadowRecordChecks.OUTSIDE_THE_WINDOW, 2, "QUICK_CRAFT");
        }

        /** The owner's request screen for the companion, with what their inventory holds by then. */
        final List<Step> theRequestScreenOpens() {
            return List.of(doIt(() -> demo.requests().open(self(), companion)),
                    until(() -> self().getOpenInventory().getTopInventory() instanceof MerchantInventory));
        }

        final boolean showsThePack() {
            return self().getOpenInventory().getTopInventory().getHolder() instanceof CompanionPack;
        }
    }

    // ---- 10.4: the write before a move, and the one after it ----

    /** The page's cases of a move over the open window, one after the other, each with a write that throws. */
    private abstract static class MovesWithAWriteThatThrows extends StandstillCheck {
        /** Moves that our own handler makes and then writes: they have no write before them. */
        static final Set<String> MADE_BY_US = Set.of("f. a number key swap",
                "s. the cancel of a shift-click that wears is taken back");

        final List<String> traces = new ArrayList<>();
        /** The pack and the owner's inventory before the click or drag whose write threw, or the last one so far. */
        private Map<Material, Integer> packBefore = Map.of();
        private Map<Material, Integer> ownersBefore = Map.of();
        /** True from a click's or drag's first handler to the last of ours. */
        private boolean inAnEvent;
        private boolean threwInAnEvent;

        MovesWithAWriteThatThrows(int number) {
            super(number);
        }

        /** Hears each click and drag before our own handlers and after them; once a write threw it notes no more. */
        final void watchesTheEvents() {
            Interferer watch = new Interferer();
            watch.beforeOurs = click -> begins();
            watch.dragBeforeOurs = drag -> begins();
            watch.monitorAfterOurs = click -> ends();
            watch.dragMonitorAfterOurs = drag -> ends();
            ending.onEnd(() -> HandlerList.unregisterAll(watch));
            hear(watch);
        }

        private void begins() {
            if (!aWriteThrew()) {
                packBefore = inPack();
                ownersBefore = inInventory(self());
                inAnEvent = true;
                aMoveBegins();
            }
        }

        private void ends() {
            if (inAnEvent) {
                inAnEvent = false;
                threwInAnEvent = aWriteThrew();
                aMoveIsLetGo();
            }
        }

        /** Before any handler of ours heard of the click or drag. */
        void aMoveBegins() {
        }

        /** After the last handler of ours: what comes now is the game's move and what follows it. */
        void aMoveIsLetGo() {
        }

        final boolean threwInAnEvent() {
            return threwInAnEvent;
        }

        final Map<Material, Integer> packBeforeIt() {
            return packBefore;
        }

        final Map<Material, Integer> ownersBeforeIt() {
            return ownersBefore;
        }

        /** The scene on an empty pack and inventory, but for the coal and the sticks that no scene moves. */
        final List<Step> stages(PackScenes.Scene scene) {
            return List.of(doIt(() -> {
                clearScene();
                setSlot(COAL_SLOT, new ItemStack(Material.COAL, 5));
                self().getInventory().setItem(STICKS_SLOT, new ItemStack(Material.STICK, 4));
                scene.setUp().run();
                self().openInventory(packInventory());
            }), until(() -> recordHolds(carried())), doIt(() -> {
                if (scene.cursor() != null) {
                    self().setItemOnCursor(scene.cursor().clone());
                }
                forgetsTheThrow();
                threwInAnEvent = false;
            }));
        }

        /** Each item once in play, and once in the file or on the cursor only. */
        final void expectAllOnce(String when, Map<Material, Integer> all, Map<Material, Integer> file) {
            for (String line : ShadowRecordChecks.conservation(all, file,
                    ShadowRecordChecks.plus(onTheCursorButMarkers(), onTheGround()))) {
                wrong.add(when + ", in the file: " + line);
            }
            expect(inPlay().equals(all), when + ": in play is " + inPlay() + ", and should be " + all);
        }

        /** A key's click on the coal, which the freeze refuses: it is no part of the move that is in doubt. */
        final void triesToTakeTheCoal(String when) {
            if (!showsThePack()) {
                return;
            }
            player.clickNow(COAL_SLOT, EMPTY_HOTBAR_SLOT, "SWAP");
            ItemStack coal = packInventory().getItem(COAL_SLOT);
            expect(coal != null && coal.getType() == Material.COAL && coal.getAmount() == 5
                    && self().getInventory().getItem(EMPTY_HOTBAR_SLOT) == null, when + ": the coal left the pack");
        }

        final List<PackScenes.Scene> scenesBut(Set<String> leftOut) {
            expectAreCases(leftOut);
            return new PackScenes(this).all().stream().filter(scene -> !leftOut.contains(scene.name())).toList();
        }

        /** So that a case renamed there isn't silently judged by another rule here. */
        final void expectAreCases(Set<String> named) {
            List<String> names = new PackScenes(this).all().stream().map(PackScenes.Scene::name).toList();
            expect(names.containsAll(named), "not all of " + named + " are cases: " + names);
        }
    }

    /**
     * The write before the move throws, in the click's or the drag's own event: it is cancelled, and pack and inventory
     * are as before it. Three moves that only take out, or only put in, have such a write if something was not written
     * yet.
     */
    private static final class WriteBeforeAMove extends MovesWithAWriteThatThrows {
        /** In these another handler of the scene moves the stack itself, after our cancel. */
        private static final Set<String> MOVED_BY_ANOTHER = Set.of("m. cancelled, and the stack put into the off hand",
                "l. cancelled, and the cursor's stack put into the inventory", "p. the window closed in the click");

        WriteBeforeAMove() {
            super(72);
        }

        @Override
        public String id() {
            return "write_that_throws_before_a_move_cancels_it";
        }

        @Override
        public String claim() {
            return "A click or a drag whose write before the move throws (cases b to d, g, h, j to m, p, q, t and s's"
                    + " click on a marker of the stored-record page, section 10.4, and a, a shift-click out and one in"
                    + " with something not yet written; a click's and a drag's with an Error too) is cancelled: pack"
                    + " and inventory as before it, and each item once in the file or on the cursor";
        }

        @Override
        List<Step> script() {
            Set<String> leftOut = new TreeSet<>(MADE_BY_US);
            // Cancelled before our first handler: nothing of the cursor's is written, so there is no write to throw.
            leftOut.add("k. a click cancelled by another handler before ours");
            // Page 10.4, case l: the game puts a cancelled drag's stack back on the cursor, here of a window that
            // another handler closed. Any refused drag is so, frozen or not.
            leftOut.add("p. the window closed in a drag");
            expectAreCases(MOVED_BY_ANOTHER);
            List<Step> whole = new ArrayList<>(List.of(until(this::hasABody), doIt(this::watchesTheEvents)));
            for (PackScenes.Scene scene : scenesBut(leftOut)) {
                whole.addAll(isCancelled(scene));
            }
            whole.addAll(withSomethingNotWritten("a. a pick-up", this::writesThrow,
                    () -> player.clickNow(COAL_SLOT, 0, "PICKUP")));
            whole.addAll(withSomethingNotWritten("a shift-click out", this::writesThrow,
                    () -> player.clickNow(COAL_SLOT, 0, "QUICK_MOVE")));
            whole.addAll(withSomethingNotWritten("a shift-click in", this::writesThrow,
                    () -> player.clickNow(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE")));
            whole.addAll(withSomethingNotWritten("a shift-click out, an Error", this::writesThrowErrors,
                    () -> player.clickNow(COAL_SLOT, 0, "QUICK_MOVE")));
            whole.addAll(aDragWithAnErrorAtItsLastWrite());
            whole.add(() -> verdict("cancelled: " + traces));
            return whole;
        }

        private List<Step> isCancelled(PackScenes.Scene scene) {
            String when = scene.name();
            return oneAfterTheOther(stages(scene), List.of(doIt(() -> {
                Map<Material, Integer> all = inPlay();
                writesThrow();
                scene.action().run();
                expect(threwInAnEvent() && isFrozen(), when + ": not staged, no write threw before the move");
                if (!MOVED_BY_ANOTHER.contains(when)) {
                    expectNothingMoved(when);
                }
                triesToTakeTheCoal(when);
                expectAllOnce(when, all, savedNowInItsFile());
                traces.add(when);
            })), isLifted(), List.of(doIt(() -> expectAllOnce(when + ", lifted", inPlay(), savedNowInItsFile()))));
        }

        private void expectNothingMoved(String when) {
            expect(inPack().equals(packBeforeIt()) && inInventory(self()).equals(ownersBeforeIt()), when
                    + ": moved all the same, the pack has " + inPack() + " of " + packBeforeIt() + ", the owner "
                    + inInventory(self()) + " of " + ownersBeforeIt());
        }

        /** String put into the pack just before the click: MONITOR has it to write, and that throws. */
        private List<Step> withSomethingNotWritten(String when, Runnable nowThrows, Runnable click) {
            PackScenes.Scene scene = new PackScenes.Scene(when,
                    () -> self().getInventory().setItem(0, new ItemStack(Material.BONE, 2)), null, click, null, null);
            return oneAfterTheOther(stages(scene), List.of(doIt(() -> {
                Map<Material, Integer> all = inPlay();
                nowThrows.run();
                setSlot(0, new ItemStack(Material.STRING, 3));
                click.run();
                expect(threwInAnEvent() && isFrozen(), when + ": not staged, no write threw before the move");
                expectNothingMoved(when);
                // The string is what was not written: it is in the pack, and no file has it yet.
                expect(savedNowInItsFile().equals(all), when + ": the file has " + inItsFile() + ", and should have "
                        + all);
                traces.add(when);
            })), isLifted(), List.of(doIt(() -> expectAllOnce(when + ", lifted", inPlay(), savedNowInItsFile()))));
        }

        /**
         * The drag's write at HIGHEST is held; then another handler puts string into the pack, and the write at
         * MONITOR, after which no handler of ours comes, ends in an Error. A limit: until the freeze is mended the
         * record may still have the drag's image, six logs in the pack, while the cancelled drag left them on the
         * cursor. A save in between, once they are in the inventory, has them twice: the failed move's own window.
         */
        private List<Step> aDragWithAnErrorAtItsLastWrite() {
            String when = "a drag, an Error at its last write";
            ItemStack logs = new ItemStack(Material.OAK_LOG, 6);
            ItemStack string = new ItemStack(Material.STRING, 3);
            PackScenes.Scene scene = new PackScenes.Scene(when, () -> { }, logs, () -> drags(1, 2), null, null);
            return oneAfterTheOther(stages(scene), List.of(doIt(() -> {
                Map<Material, Integer> all = inPlay();
                Interferer between = new Interferer();
                between.dragAfterOurs = drag -> {
                    expect(!drag.isCancelled() && !aWriteThrew(), when + ": not staged, the write before it threw");
                    setSlot(0, string.clone());
                    writesThrowErrors();
                };
                hear(between);
                try {
                    scene.action().run();
                } finally {
                    HandlerList.unregisterAll(between);
                }
                expect(threwInAnEvent() && isFrozen(), when + ": not staged, no write threw before the move");
                expect(packInventory().getItem(1) == null && packInventory().getItem(2) == null
                        && logs.equals(self().getItemOnCursor()), when + ": moved all the same, the pack has "
                        + inPack() + ", the cursor " + onTheCursor());
                // No file has the string yet.
                expectAllOnce(when, ShadowRecordChecks.plus(all, Map.of(Material.STRING, 3)),
                        ShadowRecordChecks.plus(savedNowInItsFile(), Map.of(Material.STRING, 3)));
                traces.add(when);
            })), isLifted(), List.of(doIt(() -> expectAllOnce(when + ", lifted", inPlay(), savedNowInItsFile()))));
        }
    }

    /**
     * The write after the move throws, whether in the packet or at the tidying a tick later. A stack that came from the
     * cursor was in the write before the move, so all is once even then; where our record had no sight of it before
     * (a key's exchange, a piece put on) that one move may be twice or gone, and nothing else is. In case j the write
     * after the first click is the one with which the second begins: that second click is refused.
     */
    private static final class WriteAfterAMove extends MovesWithAWriteThatThrows {
        /** What the last write before these moves says is the pack as they leave it, or they moved nothing. */
        private static final Set<String> NOTHING_LEFT_TO_WRITE = Set.of("c. a drag inside the pack only",
                "d. a mixed drag", "k. a click cancelled by another handler before ours",
                "k. a drag cancelled by another handler after ours",
                "l. cancelled, and the cursor's stack put into the inventory",
                "m. cancelled, and the stack put into the off hand", "p. the window closed in the click",
                "p. the window closed in a drag", "q. two drags in one tick, the first cancelled");
        private static final Set<String> IN_DOUBT = Set.of("f. a number key swap",
                "s. the cancel of a shift-click that wears is taken back");
        /** The tidying comes with the next tick, and the tick's own write by then. */
        private static final int UNTIL_WRITTEN = 2;
        private Map<Material, Integer> all = Map.of();
        private boolean madeByUs;

        WriteAfterAMove() {
            super(73);
        }

        @Override
        public String id() {
            return "write_that_throws_after_a_move_leaves_only_it_in_doubt";
        }

        @Override
        public String claim() {
            return "A click or a drag whose write after the move throws (cases b to d, f to h, j to m, p, q, s and t of"
                    + " the stored-record page, section 10.4) is made and freezes the record: each item once in the"
                    + " file or on the cursor, but for what a key's exchange or a worn piece moved; j's second click"
                    + " begins with that write and is refused; after the lift each once";
        }

        /** Not while our handlers write before a move, unless the move is our own. */
        @Override
        void aMoveBegins() {
            if (!madeByUs) {
                writesWork();
            }
        }

        @Override
        void aMoveIsLetGo() {
            writesThrow();
        }

        @Override
        List<Step> script() {
            expectAreCases(MADE_BY_US);
            expectAreCases(NOTHING_LEFT_TO_WRITE);
            expectAreCases(IN_DOUBT);
            List<Step> whole = new ArrayList<>(List.of(until(this::hasABody), doIt(this::watchesTheEvents)));
            for (PackScenes.Scene scene : scenesBut(Set.of())) {
                whole.addAll(isMade(scene));
            }
            whole.add(() -> verdict(String.join(" | ", traces)));
            return whole;
        }

        private List<Step> isMade(PackScenes.Scene scene) {
            String when = scene.name();
            return oneAfterTheOther(stages(scene), List.of(doIt(() -> {
                all = inPlay();
                madeByUs = MADE_BY_US.contains(when);
                writesThrow();
                scene.action().run();
                String notSo = notWhereItGoes(scene);
                expect(notSo == null, "the move is not as it should be, " + notSo);
            }), ticks(UNTIL_WRITTEN), doIt(() -> {
                expect(aWriteThrew() == isFrozen(), when + ": a write threw " + aWriteThrew() + ", frozen "
                        + isFrozen());
                expect(aWriteThrew() || NOTHING_LEFT_TO_WRITE.contains(when), when + ": not staged, no write threw"
                        + " after the move");
                if (isFrozen()) {
                    triesToTakeTheCoal(when);
                }
                Map<Material, Integer> file = savedNowInItsFile();
                if (IN_DOUBT.contains(when)) {
                    expectNoMoreInDoubtThanItMoved(when, file);
                } else {
                    expectAllOnce(when, all, file);
                }
                traces.add(when + ": " + (isFrozen() ? "frozen" : "nothing to write") + ", in the file " + file);
            })), isLifted(), List.of(doIt(() -> expectAllOnce(when + ", lifted", all, savedNowInItsFile()))));
        }

        /** Where the case leaves its stacks: said here if its scene doesn't, and for j, which ends otherwise here. */
        private String notWhereItGoes(PackScenes.Scene scene) {
            boolean so = switch (scene.name()) {
                case "b. pick-up and put-down in one tick" -> packHas(0, null, 0) && packHas(1, Material.BREAD, 3);
                case "c. a drag inside the pack only" -> packHas(1, Material.OAK_LOG, 3)
                        && packHas(2, Material.OAK_LOG, 3) && onTheCursor().isEmpty();
                case "d. a mixed drag" -> packHas(1, Material.OAK_LOG, 3) && ownerHas(Material.OAK_LOG, 3)
                        && onTheCursor().isEmpty();
                case "f. a number key swap" -> packHas(0, Material.OAK_LOG, 5) && ownerHas(Material.BREAD, 3);
                case "j. one put down, then the rest into the hotbar, in one tick" -> packHas(1, Material.OAK_LOG, 1)
                        && ownerHas(null, 0) && onTheCursor().equals(Map.of(Material.OAK_LOG, 5));
                default -> {
                    expect(scene.notSo() != null, scene.name() + ": nothing says where it ends");
                    yield true;
                }
            };
            if (!so) {
                return scene.name() + ": the pack has " + carried() + ", the owner's first slot "
                        + self().getInventory().getItem(0) + ", the cursor " + onTheCursor();
            }
            boolean endsOtherwise = scene.name().startsWith("j. ");
            return scene.notSo() == null || endsOtherwise ? null : scene.notSo().get();
        }

        private boolean packHas(int slot, Material kind, int amount) {
            return is(packInventory().getItem(slot), kind, amount);
        }

        /** In the first slot of the hotbar. */
        private boolean ownerHas(Material kind, int amount) {
            return is(self().getInventory().getItem(0), kind, amount);
        }

        private static boolean is(ItemStack there, Material kind, int amount) {
            return kind == null ? Items.isNothing(there)
                    : there != null && there.getType() == kind && there.getAmount() == amount;
        }

        private void expectNoMoreInDoubtThanItMoved(String when, Map<Material, Integer> file) {
            expect(inPlay().equals(all), when + ": in play is " + inPlay() + ", and should be " + all);
            for (Material kind : new TreeSet<>(ShadowRecordChecks.plus(all, file).keySet())) {
                int moved = Math.max(apart(kind, inPack(), packBeforeIt()),
                        apart(kind, inInventory(self()), ownersBeforeIt()));
                expect(apart(kind, file, all) <= moved, when + ": the file has " + file.getOrDefault(kind, 0) + " "
                        + kind + " of " + all.getOrDefault(kind, 0) + ", and only " + moved + " moved");
            }
        }

        private static int apart(Material kind, Map<Material, Integer> one, Map<Material, Integer> other) {
            return Math.abs(one.getOrDefault(kind, 0) - other.getOrDefault(kind, 0));
        }
    }

    // ---- standing still ----

    /** A job that picks up what lies near until it has some coal, and counts its own ticks. */
    private static final class PicksUpCoal implements Errand {
        private final Pickup pickup = new Pickup();
        private int ticks;

        @Override
        public String name() {
            return "pick up coal";
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public boolean tick(Worker worker) {
            ticks++;
            pickup.tick(worker);
            return pickup.taken(kind -> kind == Material.COAL) == 0;
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }
    }

    /**
     * A job under way, coal beside it to pick up, a zombie after it in reach, and its owner too far to stand by: none
     * of that moves it while it stands still, and all of it does after the lift.
     */
    private static final class JobAndFight extends StandstillCheck {
        /** Longer than the pause between two strikes. */
        private static final int STANDS = 20;
        /** Near enough to strike and too far to push. */
        private static final double BESIDE = 1.3;
        private static final double STOOD_STILL = 0.1;
        private final PicksUpCoal job = new PicksUpCoal();
        private Zombie zombie;
        private double unhurt;
        private int ticksBefore;
        private Location stood;
        private double apart;

        JobAndFight() {
            super(74);
        }

        @Override
        public String id() {
            return "frozen_companion_stands_still_and_then_goes_on";
        }

        @Override
        public String claim() {
            return "A companion whose record is frozen does no step of its job, picks up nothing, strikes no zombie"
                    + " that is after it and does not follow; the job is kept, and after the lift it fights, picks up,"
                    + " ends the job and follows";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(JoinChecks.aPackOfItsOwn());
                        // So that the owner, who stands near, has no room for the coal.
                        fillInventoryWith(Material.STONE);
                        expect(companion.start(job), "not staged: the job was not taken on");
                    }),
                    until(() -> job.ticks >= 2),
                    doIt(() -> {
                        freezesBy("the string put in", () -> setSlot(1, new ItemStack(Material.STRING)));
                        ticksBefore = job.ticks;
                        stood = companion.body().getLocation();
                        self().teleport(theFarthestCorner());
                        apart = fromTheOwner();
                        dropsCoal();
                        aZombieComes();
                    }),
                    ticks(STANDS),
                    doIt(() -> {
                        expect(job.ticks == ticksBefore, "the job went on for " + (job.ticks - ticksBefore) + " ticks");
                        expect(companion.workload().inHand().filter(job::equals).isPresent(), "the job was not kept");
                        expect(onTheGround().equals(Map.of(Material.COAL, 5)), "on the ground is " + onTheGround());
                        expect(zombie.getHealth() == unhurt && companion.opponent() == null,
                                "it fought: the zombie has " + zombie.getHealth() + " of " + unhurt);
                        double moved = FollowSteering.horizontalDistance(stood, companion.body().getLocation());
                        expect(moved < STOOD_STILL, "it moved " + moved + " blocks");
                    })),
                    isLifted(),
                    List.of(until(() -> zombie.getHealth() < unhurt),
                            doIt(() -> zombie.remove()),
                            until(() -> inPack().getOrDefault(Material.COAL, 0) == 5
                                    && !companion.workload().hasErrand()),
                            until(() -> fromTheOwner() < apart - 1.0),
                            () -> verdict("stood " + STANDS + " ticks, then fought, did the job in " + job.ticks
                                    + " ticks and came nearer than " + apart + " blocks")));
        }

        private double fromTheOwner() {
            return FollowSteering.horizontalDistance(companion.body().getLocation(), self().getLocation());
        }

        private Location theFarthestCorner() {
            Location corner = floor.middle();
            corner.add(stood.getX() > corner.getX() ? -3.0 : 3.0, 0.0, stood.getZ() > corner.getZ() ? -3.0 : 3.0);
            return corner;
        }

        private void dropsCoal() {
            stood.getWorld().dropItem(stood, new ItemStack(Material.COAL, 5), dropped -> {
                dropped.setVelocity(new Vector());
                dropped.setPickupDelay(0);
            });
        }

        /** With no AI it stands still, never hits and keeps the target it is given. */
        private void aZombieComes() {
            Location beside = stood.clone();
            beside.add(stood.getX() > floor.middle().getX() ? -BESIDE : BESIDE, 0.0, 0.0);
            zombie = beside.getWorld().spawn(beside, Zombie.class, made -> {
                made.setAI(false);
                made.setCanPickupItems(false);
            });
            ending.onEnd(zombie::remove);
            zombie.setTarget(companion.body());
            unhurt = zombie.getHealth();
        }
    }

    /** Frozen while it eats: the bread is beside the pack, not eaten and not on the ground, and eaten later. */
    private static final class MealUnderWay extends StandstillCheck {
        private static final int BREAD = 3;
        /** Longer than a meal takes. */
        private static final int STANDS = 40;

        MealUnderWay() {
            super(75);
        }

        @Override
        public String id() {
            return "frozen_companion_ends_its_meal_beside_the_pack";
        }

        @Override
        public String claim() {
            return "A freeze during a meal ends it: the bread is kept beside the pack, none is eaten, given or dropped"
                    + " while the companion stands still, and after the lift it eats just that one";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(Map.of(0, new ItemStack(Material.BREAD, BREAD)));
                        companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                    }),
                    whenAMealIsUnderWay(() -> freezesBy("the string put in",
                            () -> setSlot(5, new ItemStack(Material.STRING)))),
                    ticks(2),
                    doIt(() -> expectItIsBesideThePack("at once")),
                    ticks(STANDS),
                    doIt(() -> expectItIsBesideThePack("after " + STANDS + " ticks"))),
                    isLifted(),
                    List.of(this::hasEatenOne, this::whatCame));
        }

        /** Judged in the very tick in which it is fed: the next meal can't have ended by then. */
        private Outcome hasEatenOne() {
            if (companion.hunger().foodLevel() <= JoinChecks.HUNGRY) {
                return WAIT;
            }
            savedAsItIs();
            int left = inPack().getOrDefault(Material.BREAD, 0);
            expect(left == BREAD - 1, "it ate one, and has " + left + " bread of " + BREAD);
            expect(inTheFile(Material.BREAD) == left, "the file has " + inTheFile(Material.BREAD)
                    + " bread, the companion " + left);
            return null;
        }

        private void expectItIsBesideThePack(String when) {
            expect(!companion.isEating(), when + ": it eats (" + aboutTheMeal() + ")");
            expect(ShadowRecordChecks.tally(beside()).equals(Map.of(Material.BREAD, 1)), when + ": beside the pack is "
                    + beside());
            expect(inPack().getOrDefault(Material.BREAD, 0) == BREAD && onTheGround().isEmpty()
                    && inInventory(self()).isEmpty(), when + ": the companion has " + inPack() + ", the owner "
                    + inInventory(self()) + ", on the ground is " + onTheGround());
            expect(companion.hunger().foodLevel() <= JoinChecks.HUNGRY, when + ": it is fed, "
                    + companion.hunger().foodLevel());
        }
    }

    /**
     * The line comes by itself, once for each uninterrupted standstill, whatever is clicked and whatever threw; another
     * one if no player is saved.
     */
    private static final class ToldOnce extends StandstillCheck {
        private static final String DISABLED = "players.disable-saving";
        private static final int STANDS = 5;

        ToldOnce() {
            super(76);
        }

        @Override
        public String id() {
            return "frozen_companion_tells_its_owner_once";
        }

        @Override
        public String claim() {
            return "The owner is told once for each uninterrupted standstill that the companion can't save its pack"
                    + " and stands still: not again at a click, nor as it is lifted and begins again in one tick; in"
                    + " the same tick if its write ends in an Error; with the server's players.disable-saving on, that"
                    + " a new login ends it";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> self().openInventory(packInventory()))),
                    aFreeze(1), aFreeze(2), anErrorInATick(3), liftedAndFrozenInOneTick(4),
                    List.of(doIt(() -> {
                        toldWithNobodySaved();
                        expect(told(Standstill.playersNotSaved()) == 1 && toldThatThePackIsNotSaved() == 4,
                                "with players.disable-saving on: told so " + told(Standstill.playersNotSaved())
                                        + " times (1), the other line " + toldThatThePackIsNotSaved() + " times (4)");
                    })),
                    isLifted(),
                    List.of(() -> verdict("told " + toldThatThePackIsNotSaved() + " times in 4 standstills, and "
                            + told(Standstill.playersNotSaved()) + " in one with nobody saved")));
        }

        private void expectToldInAll(String when, int times) {
            expect(toldThatThePackIsNotSaved() == times, when + ": told " + toldThatThePackIsNotSaved()
                    + " times in all (" + times + ")");
        }

        /** The demo's own tick makes the write, each write is an Error, and that tick already tells it. */
        private List<Step> anErrorInATick(int nth) {
            return oneAfterTheOther(List.of(
                    doIt(() -> {
                        forgetsTheThrow();
                        writesThrowErrors();
                        setSlot(1, new ItemStack(Material.STRING, nth));
                        boolean passedOn = false;
                        try {
                            demo.tick();
                        } catch (AssertionError staged) {
                            passedOn = true;
                        }
                        expect(passedOn && aWriteThrew() && isFrozen(), "not staged: no Error out of the tick");
                        expectToldInAll("in the tick of the Error", nth);
                    }),
                    ticks(STANDS),
                    doIt(() -> expectToldInAll("while each write is an Error", nth))),
                    isLifted(), List.of(ticks(1)));
        }

        /** The tick that takes the look's answer opens the record, and its next write of a changed pack throws. */
        private List<Step> liftedAndFrozenInOneTick(int nth) {
            int[] ordinaryBefore = new int[1];
            return oneAfterTheOther(List.of(
                    doIt(() -> {
                        holdsTheLooks();
                        freezesBy("before the lift", () -> setSlot(1, new ItemStack(Material.STRING, nth)));
                        writesWork();
                    }),
                    until(this::aLookIsOpen),
                    doIt(() -> {
                        expectToldInAll("before the lift", nth);
                        ordinaryBefore[0] = writesOfNoTry;
                        setSlot(1, new ItemStack(Material.STRING, nth + 1));
                        writesThrow();
                        letsTheLooksGo();
                    }),
                    // Only an open record is written without a try's number.
                    until(() -> writesOfNoTry > ordinaryBefore[0]),
                    ticks(STANDS),
                    doIt(() -> {
                        expect(isFrozen(), "not staged: not frozen again");
                        expectToldInAll("lifted and frozen again in one tick", nth);
                    })), isLifted(), List.of(ticks(1)));
        }

        private List<Step> aFreeze(int nth) {
            return oneAfterTheOther(List.of(
                    doIt(() -> freezesBy("freeze " + nth,
                            () -> setSlot(1, new ItemStack(Material.STRING, nth)))),
                    ticks(STANDS),
                    doIt(() -> {
                        player.clickNow(1, 0, "PICKUP");
                        expectToldInAll("in freeze " + nth, nth);
                    })), isLifted(), List.of(ticks(1)));
        }

        /**
         * The setting is every check's: it is on for this one call only, in the test server's settings file (the
         * server itself has read it at its start), and the demo ticked in it. The file gets its own bytes back.
         */
        private void toldWithNobodySaved() {
            try {
                byte[] before = Files.readAllBytes(SavingSetting.SETTINGS_FILE);
                try {
                    YamlConfiguration settings =
                            YamlConfiguration.loadConfiguration(SavingSetting.SETTINGS_FILE.toFile());
                    settings.set(DISABLED, true);
                    settings.save(SavingSetting.SETTINGS_FILE.toFile());
                    freezesBy("with nobody saved", () -> setSlot(1, new ItemStack(Material.STRING, 9)));
                    demo.tick();
                } finally {
                    Files.write(SavingSetting.SETTINGS_FILE, before);
                }
            } catch (IOException notStaged) {
                throw new UncheckedIOException("the scene did not happen: the settings file", notStaged);
            }
        }
    }

    /** Every way the owner or an AI can ask something of a companion that stands still, each by itself. */
    private static final class RefusesWhatIsAsked extends StandstillCheck {
        private static final List<List<String>> WORDS = List.of(List.of("follow"), List.of("hold"), List.of("resume"),
                List.of("gather", "wood"), List.of("craft", "stick"), List.of("smelt", "charcoal"), List.of("drop"),
                List.of("come"), List.of("trade"), List.of("kit"), List.of("fresh"),
                List.of("hunger", "give", "bread"));
        private final PicksUpCoal job = new PicksUpCoal();
        private Map<Integer, ItemStack> pack = Map.of();
        private DemoCompanion before;

        RefusesWhatIsAsked() {
            super(77);
        }

        @Override
        public String id() {
            return "frozen_companion_refuses_what_is_asked";
        }

        @Override
        public String claim() {
            return "A companion that stands still refuses each typed order, come, drop, trade, kit, fresh and hunger"
                    + " give with the reason, and an AI's five words with refused_pack_not_saved and no line to the"
                    + " owner; its pack opens, the request screen takes no drag, nothing is tidied and nothing given";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        // For kit and fresh: else the refusal is that of someone who may not.
                        self().setOp(true);
                        ending.onEnd(() -> Bukkit.getOfflinePlayer(login.id()).setOp(false));
                        packIs(JoinChecks.aPackOfItsOwn());
                        expect(companion.start(job), "not staged: the job was not taken on");
                        before = companion;
                    })),
                    withCoalAndAStickItOpens(),
                    List.of(doIt(() -> {
                        // A sword where boots go: the next tidying after a click or a close would move it.
                        freezesBy("a sword in the boots' slot",
                                () -> setSlot(BOOTS_SLOT, new ItemStack(Material.IRON_SWORD)));
                        pack = copyOfThePack();
                        dragsCoalOverTheTrade();
                        expect(coalOnTheTrade() == 0, "the request screen took a drag");
                        self().setItemOnCursor(null);
                        self().closeInventory();
                        self().getInventory().clear();
                    }), ticks(2), doIt(() -> {
                        WORDS.forEach(this::refuses);
                        refusesTheAi();
                        opensItsPack();
                        givesNothing();
                        self().closeInventory();
                    }), ticks(3), doIt(() -> {
                        expect(pack.equals(carried()), "the pack holds " + carried() + ", and should hold " + pack);
                        expect(demo.of(login.id()) == before, "another companion is there");
                        expect(companion.workload().inHand().filter(job::equals).isPresent()
                                && companion.workload().waitingJobs() == 0, "the job in hand was changed");
                        expect(inInventory(self()).isEmpty() && onTheGround().isEmpty(), "the owner has "
                                + inInventory(self()) + ", on the ground is " + onTheGround());
                    })),
                    isLifted(),
                    withCoalAndAStickItOpens(),
                    List.of(doIt(() -> {
                        dragsCoalOverTheTrade();
                        expect(coalOnTheTrade() == 2, "not staged: a drag over an open companion's request screen put "
                                + coalOnTheTrade() + " coal there (2)");
                        self().closeInventory();
                        self().openInventory(packInventory());
                        self().closeInventory();
                    }), ticks(3), doIt(() -> {
                        ItemStack boots = packInventory().getItem(BOOTS_SLOT);
                        expect(boots == null || boots.getType() != Material.IRON_SWORD, "not staged: the tidying after"
                                + " the lift left the sword in the boots' slot");
                        expect(inPlay().getOrDefault(Material.IRON_SWORD, 0) == 1, "in play are " + inPlay());
                    }), () -> verdict(WORDS.size() + " typed words and " + OrderWord.values().length
                            + " of an AI refused")));
        }

        private List<Step> withCoalAndAStickItOpens() {
            return oneAfterTheOther(List.of(doIt(() -> {
                self().getInventory().setItem(0, new ItemStack(Material.COAL));
                self().getInventory().setItem(1, new ItemStack(Material.STICK));
            })), theRequestScreenOpens());
        }

        /** Two coal, one for each of the two slots the owner fills. */
        private void dragsCoalOverTheTrade() {
            self().setItemOnCursor(new ItemStack(Material.COAL, 2));
            drags(0, 1);
        }

        private int coalOnTheTrade() {
            Inventory trade = self().getOpenInventory().getTopInventory();
            int found = 0;
            for (int slot = 0; slot < 2; slot++) {
                ItemStack there = trade.getItem(slot);
                found += there != null && there.getType() == Material.COAL ? there.getAmount() : 0;
            }
            return found;
        }

        private void refuses(List<String> words) {
            long toldBefore = toldThatThePackIsNotSaved();
            demo.command().onCommand(self(), null, "companion", words.toArray(String[]::new));
            expect(toldThatThePackIsNotSaved() == toldBefore + 1, words + ": the owner was told why "
                    + (toldThatThePackIsNotSaved() - toldBefore) + " times (1)");
            expect(!(self().getOpenInventory().getTopInventory() instanceof MerchantInventory), words
                    + ": the request screen opened");
        }

        private void refusesTheAi() {
            int linesBefore = player.told().size();
            for (OrderWord word : OrderWord.values()) {
                Map<String, String> arguments = word == OrderWord.GATHER ? Map.of("kind", "wood") : Map.of();
                var outcome = CompanionOrders.apply(companion, word, arguments, CompanionOrders.WhenRefused.AI_ORDER)
                        .outcome();
                expect(outcome == dev.hallonia.spike.core.loop.Outcome.REFUSED_PACK_NOT_SAVED, "an AI's " + word
                        + ": " + outcome);
            }
            expect(player.told().size() == linesBefore, "the owner was told of an AI's refused orders");
        }

        private void opensItsPack() {
            long toldBefore = toldThatThePackIsNotSaved();
            demo.command().onCommand(self(), null, "companion", new String[] {"pack"});
            expect(showsThePack() && toldThatThePackIsNotSaved() == toldBefore + 1, "the pack opened " + showsThePack()
                    + ", told why " + (toldThatThePackIsNotSaved() - toldBefore) + " times (1)");
        }

        private void givesNothing() {
            ItemStack bones = new ItemStack(Material.BONE, 2);
            GiveToOwner.Given given = pack().giveToOwner(new PlayerOwner(self()), bones, line -> { });
            expect(given.refused().equals(List.of(bones)) && inInventory(self()).isEmpty() && onTheGround().isEmpty(),
                    "given: " + given);
        }
    }

    /** Killed, back by itself, put away and brought back, all in one freeze: the same pack, and still frozen. */
    private static final class DiesAndIsPutAway extends StandstillCheck {
        private Map<Integer, ItemStack> pack = Map.of();

        DiesAndIsPutAway() {
            super(78);
        }

        @Override
        public String id() {
            return "frozen_companion_dies_returns_and_is_put_away";
        }

        @Override
        public String claim() {
            return "A companion whose record is frozen dies and returns, is put away and comes back, with its pack"
                    + " whole, nothing dropped or given, still frozen and its owner told once; after the lift the file"
                    + " has each item once";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(JoinChecks.aPackOfItsOwn());
                        // Where boots go: a tidying as it leaves would move it.
                        freezesBy("a sword in the boots' slot",
                                () -> setSlot(BOOTS_SLOT, new ItemStack(Material.IRON_SWORD)));
                        pack = copyOfThePack();
                        companion.body().setHealth(0.0);
                    }),
                    until(() -> companion.presence() == Presence.DEAD),
                    doIt(() -> expectWholeAndFrozen("dead")),
                    until(() -> companion.presence() == Presence.HERE && hasABody()),
                    ticks(2),
                    doIt(() -> {
                        expectWholeAndFrozen("returned");
                        expect(demo.leaveFor(login.id()), "the companion did not begin to leave");
                    }),
                    until(() -> demo.isPutAway(login.id())),
                    ticks(2),
                    doIt(() -> {
                        expectWholeAndFrozen("put away");
                        expect(demo.bringBack(login.id()), "the companion did not come back");
                    }),
                    until(this::hasABody),
                    ticks(2),
                    doIt(() -> expectWholeAndFrozen("brought back"))),
                    isLifted(),
                    List.of(doIt(() -> {
                        expectRecord("lifted", pack);
                        expect(inItsFile().equals(inPlay()), "the file has " + inItsFile() + ", in play is "
                                + inPlay());
                    }), this::whatCame));
        }

        private void expectWholeAndFrozen(String when) {
            expect(isFrozen(), when + ": no longer frozen");
            expectPack(when, pack);
            expect(inInventory(self()).isEmpty() && onTheGround().isEmpty(), when + ": the owner has "
                    + inInventory(self()) + ", on the ground is " + onTheGround());
            // The first tick after the freeze tells it; in the scene each of these comes later.
            expect(toldThatThePackIsNotSaved() == 1, when + ": told " + toldThatThePackIsNotSaved() + " times");
        }
    }

    /**
     * Its replacement was asked for while its record was frozen, and held back; then it died and came back. A death
     * ends the trouble that made it ask, so after the lift the companion that came back is not replaced and keeps
     * the job
     * it was given. Fails on an ask that outlives the death: a healthy companion replaced.
     */
    private static final class AskedWhileFrozenThenDied extends StandstillCheck {
        private static final int WATCHED_TICKS = 10;
        private final PicksUpCoal job = new PicksUpCoal();
        private DemoCompanion before;
        private int watched;

        AskedWhileFrozenThenDied() {
            super(104);
        }

        @Override
        public String id() {
            return "frozen_companion_that_asked_to_be_replaced_and_died_is_not_replaced";
        }

        @Override
        public String claim() {
            return "A companion whose replacement was asked for and held back by a freeze, and that then died and"
                    + " returned, is not replaced after the lift: the same companion goes on with its new job";
        }

        @Override
        List<Step> script() {
            return List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(JoinChecks.aPackOfItsOwn());
                        before = companion;
                        freezesBy("a sword in the boots' slot",
                                () -> setSlot(BOOTS_SLOT, new ItemStack(Material.IRON_SWORD)));
                        companion.goesOnAskingToBeReplaced();
                        expect(!companion.asksToBeReplaced(), "not staged: it answers a replacement while frozen");
                        companion.body().setHealth(0.0);
                    }),
                    whenThen(() -> companion.presence() == Presence.DEAD,
                            () -> expect(isFrozen(), "not staged: no longer frozen when it died")),
                    whenThen(() -> companion.presence() == Presence.HERE && hasABody(), () -> {
                        expect(isFrozen(), "not staged: no longer frozen when it returned");
                        expect(demo.of(login.id()) == before, "replaced before the lift");
                        writesWork();
                    }),
                    whenThen(() -> !isFrozen(), () -> {
                        expect(demo.of(login.id()) == before, "replaced in the call that lifted the freeze");
                        if (demo.of(login.id()) == before) {
                            expect(companion.start(job), "not staged: the job was not taken on");
                        }
                    }),
                    () -> {
                        if (demo.of(login.id()) != before) {
                            wrong.add("after the lift another companion took its place");
                            return verdict("replaced");
                        }
                        return ++watched < WATCHED_TICKS ? WAIT : null;
                    },
                    () -> {
                        expect(before.workload().inHand().filter(job::equals).isPresent(), "the job was not kept");
                        return verdict("not replaced in " + WATCHED_TICKS + " ticks after the lift");
                    });
        }
    }

    /**
     * The mark proves the record that is in the file, not that the inventory beside it is of the same moment. So: a try
     * has saved and its look has the file open; each way out of the pack and into it is tried; somebody else saves the
     * player; the look finds its mark. A stack that had moved by then would be there twice, or be gone.
     */
    private static final class WhileALookIsOpen extends StandstillCheck {
        private static final int BONES_SLOT = 3;
        private Map<Integer, ItemStack> pack = Map.of();
        private Map<Material, Integer> owners = Map.of();

        WhileALookIsOpen() {
            super(79);
        }

        @Override
        public String id() {
            return "nothing_changes_hands_while_a_look_is_open";
        }

        @Override
        public String claim() {
            return "While a try's look has the file open no click, key, throw or hunger give moves an item out of the"
                    + " pack or into it; the player saved again meanwhile and the look let go, the file it is opened on"
                    + " has each item once, and then a shift-click takes the logs out";
        }

        @Override
        List<Step> script() {
            return List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(JoinChecks.aPackOfItsOwn());
                        self().getInventory().setItem(BONES_SLOT, new ItemStack(Material.BONE, 4));
                        self().openInventory(packInventory());
                        holdsTheLooks();
                        freezesBy("the string put in", () -> setSlot(1, new ItemStack(Material.STRING)));
                        writesWork();
                    }),
                    until(this::aLookIsOpen),
                    doIt(() -> {
                        pack = copyOfThePack();
                        owners = inInventory(self());
                        isRefused("a shift-click out", () -> player.clickNow(LOGS_SLOT, 0, "QUICK_MOVE"));
                        isRefused("a number key out",
                                () -> player.clickNow(LOGS_SLOT, EMPTY_HOTBAR_SLOT, "SWAP"));
                        isRefused("the off-hand key out",
                                () -> player.clickNow(LOGS_SLOT, OFF_HAND_BUTTON, "SWAP"));
                        isRefused("a pick-up", () -> player.clickNow(LOGS_SLOT, 0, "PICKUP"));
                        isRefused("a throw", () -> player.clickNow(LOGS_SLOT, 1, "THROW"));
                        isRefused("a shift-click in",
                                () -> player.clickNow(ShadowRecordChecks.HOTBAR_RAW + BONES_SLOT, 0, "QUICK_MOVE"));
                        isRefused("a number key in", () -> player.clickNow(COAL_SLOT, BONES_SLOT, "SWAP"));
                        isRefused("hunger give", () -> demo.command().onCommand(self(), null, "companion",
                                new String[] {"hunger", "give", "bread"}));
                        expect(isFrozen() && aLookIsOpen(), "not staged: the look was over before the clicks");
                        self().saveData();
                        letsTheLooksGo();
                    }),
                    until(() -> !isFrozen()),
                    doIt(() -> {
                        expect(inItsFile().equals(inPlay()), "opened on a file with " + inItsFile()
                                + ", in play is " + inPlay());
                        int logs = inPack().getOrDefault(Material.OAK_LOG, 0);
                        player.clickNow(LOGS_SLOT, 0, "QUICK_MOVE");
                        expect(logs > 0 && inInventory(self()).getOrDefault(Material.OAK_LOG, 0) == logs, "not staged:"
                                + " an open pack let out " + inInventory(self()) + " of " + logs + " logs");
                    }),
                    () -> verdict("8 ways refused, then the logs went out"));
        }

        private void isRefused(String what, Runnable move) {
            move.run();
            expect(pack.equals(carried()) && owners.equals(inInventory(self())) && onTheCursor().isEmpty()
                    && onTheGround().isEmpty(), what + ": the pack holds " + carried() + ", the owner "
                    + inInventory(self()) + ", the cursor " + onTheCursor() + ", the ground " + onTheGround());
        }
    }

    /** Another plugin's handler, between ours at NORMAL and at HIGHEST: it lifts each cancel on a request screen. */
    public static final class LiftsEachCancel implements Listener {
        private int lifted;

        @EventHandler(priority = EventPriority.HIGH)
        public void onLine(TradeSelectEvent event) {
            lifts(event);
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void onClick(InventoryClickEvent event) {
            lifts(event);
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void onDrag(InventoryDragEvent event) {
            lifts(event);
        }

        private void lifts(Cancellable event) {
            if (event.isCancelled()) {
                event.setCancelled(false);
                lifted++;
            }
        }
    }

    /**
     * A request screen that was open before the freeze, a price in its two slots and the result shown, and a handler
     * that lifts our first refusal: without the second one the game itself would trade the owner's items away. Then an
     * order to smelt after which the companion stands still before the screen is closed.
     */
    private static final class RequestScreenOfBefore extends StandstillCheck {
        private static final int RESULT_SLOT = 2;
        /** The first slot of the owner's inventory as the trade screen numbers it. */
        private static final int OWNERS_FIRST_RAW = 3;
        private static final int IRON_SLOT = 5;
        private final PicksUpCoal job = new PicksUpCoal();
        private final LiftsEachCancel lifter = new LiftsEachCancel();
        private Map<Integer, ItemStack> pack = Map.of();

        RequestScreenOfBefore() {
            super(80);
        }

        @Override
        public String id() {
            return "frozen_companion_trades_nothing_when_a_cancel_is_lifted";
        }

        @Override
        public String claim() {
            return "On a request screen opened before the freeze no line, click, shift-click or drag moves a price, the"
                    + " result or the cursor, though another handler at HIGH lifts the refusal; pack and job stay. An"
                    + " order to smelt just before the freeze opens no furnace";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(JoinChecks.aPackOfItsOwn());
                        expect(companion.start(job), "not staged: the job was not taken on");
                        self().getInventory().setItem(0, new ItemStack(Material.COAL));
                        self().getInventory().setItem(1, new ItemStack(Material.STICK));
                    })),
                    theRequestScreenOpens(),
                    List.of(doIt(this::nothingIsTraded)),
                    isLifted(),
                    anOrderToSmelt(false),
                    List.of(until(() -> self().getOpenInventory().getTopInventory() instanceof FurnaceInventory)),
                    anOrderToSmelt(true),
                    List.of(until(() -> !(self().getOpenInventory().getTopInventory() instanceof MerchantInventory)),
                            ticks(2),
                            doIt(() -> expect(isFrozen() && !(self().getOpenInventory().getTopInventory()
                                    instanceof FurnaceInventory), "the furnace opened while it stands still"))),
                    isLifted(),
                    List.of(() -> verdict(lifter.lifted + " refusals lifted, nothing traded; no furnace opened")));
        }

        private void nothingIsTraded() {
            Inventory trade = self().getOpenInventory().getTopInventory();
            self().getInventory().clear();
            trade.setItem(0, new ItemStack(Material.COAL));
            trade.setItem(1, new ItemStack(Material.STICK));
            expect(!Items.isNothing(trade.getItem(RESULT_SLOT)), "not staged: no result for a coal and a stick");
            freezesBy("the string put in", () -> setSlot(1, new ItemStack(Material.STRING)));
            pack = copyOfThePack();
            hear(lifter);
            try {
                int planks = lineThatMakes(Material.OAK_PLANKS);
                isRefused("a line", null, () -> player.chooseNow(planks));
                isRefused("a click on the result", null, () -> player.clickNow(RESULT_SLOT, 0, "PICKUP"));
                isRefused("a shift-click on the result", null, () -> player.clickNow(RESULT_SLOT, 0, "QUICK_MOVE"));
                isRefused("a click on a price", null, () -> player.clickNow(0, 0, "PICKUP"));
                isRefused("a shift-click on a price", null, () -> player.clickNow(1, 0, "QUICK_MOVE"));
                isRefused("a drag", new ItemStack(Material.COAL, 2), () -> drags(0, OWNERS_FIRST_RAW));
            } finally {
                HandlerList.unregisterAll(lifter);
            }
            self().setItemOnCursor(null);
        }

        private void isRefused(String what, ItemStack onTheCursor, Runnable action) {
            self().setItemOnCursor(onTheCursor);
            List<ItemStack> screen = screen();
            Map<Material, Integer> cursor = onTheCursor();
            int liftedBefore = lifter.lifted;
            action.run();
            expect(lifter.lifted > liftedBefore, what + ": not staged, no refusal was lifted");
            expect(screen.equals(screen()) && cursor.equals(onTheCursor()) && inInventory(self()).isEmpty()
                    && onTheGround().isEmpty(), what + ": the screen has " + screen() + " of " + screen
                    + ", the cursor " + onTheCursor() + ", the owner " + inInventory(self()) + ", the ground "
                    + onTheGround());
            expect(pack.equals(carried()) && companion.workload().inHand().filter(job::equals).isPresent()
                    && companion.workload().waitingJobs() == 0, what + ": the pack holds " + carried()
                    + ", in hand is " + companion.workload().inHand().map(Errand::name));
        }

        /** The two slots of the price and the result, copied; an empty one as air. */
        private List<ItemStack> screen() {
            List<ItemStack> copy = new ArrayList<>();
            for (int slot = 0; slot <= RESULT_SLOT; slot++) {
                ItemStack there = self().getOpenInventory().getTopInventory().getItem(slot);
                copy.add(Items.isNothing(there) ? new ItemStack(Material.AIR) : there.clone());
            }
            return copy;
        }

        /** The lines are in the order of the trades the screen was given. */
        private int lineThatMakes(Material kind) {
            List<MerchantRecipe> lines = ((MerchantInventory) self().getOpenInventory().getTopInventory())
                    .getMerchant().getRecipes();
            for (int line = 0; line < lines.size(); line++) {
                if (lines.get(line).getResult().getType() == kind) {
                    return line;
                }
            }
            throw new IllegalStateException("cannot stage: none of " + lines.size() + " lines makes " + kind);
        }

        /** The order is taken in the click's own call; the screen closes, and a furnace opens, in the next tick. */
        private List<Step> anOrderToSmelt(boolean thenItFreezes) {
            return oneAfterTheOther(List.of(doIt(() -> {
                self().closeInventory();
                self().getInventory().clear();
                companion.workload().drop();
                inTheFarCorner(Material.FURNACE);
                setSlot(IRON_SLOT, new ItemStack(Material.RAW_IRON, 2));
            })), theRequestScreenOpens(), List.of(doIt(() -> {
                player.chooseNow(lineThatMakes(Material.IRON_INGOT));
                expect(companion.workload().inHand().filter(SmeltErrand.class::isInstance).isPresent(),
                        "not staged: the order to smelt was not taken on");
                if (thenItFreezes) {
                    freezesBy("after the order", () -> setSlot(1, new ItemStack(Material.STRING, 2)));
                }
            })));
        }
    }

    /**
     * The pack's window is open and the pack has changed since the last write: the write as the window is closed is the
     * one that throws. Whoever closed it to put another companion in the place of this one asks again.
     */
    private static final class FrozenAsTheScreensClose extends StandstillCheck {
        private final PicksUpCoal job = new PicksUpCoal();
        private Map<Integer, ItemStack> pack = Map.of();
        private DemoCompanion before;
        private boolean wasOpenBeforeTheClose;
        private boolean frozenByTheClose;

        FrozenAsTheScreensClose() {
            super(81);
        }

        @Override
        public String id() {
            return "freeze_as_the_screens_close_keeps_the_companion";
        }

        @Override
        public String claim() {
            return "If the write as its screens are closed is the one that throws, /companion fresh is refused with"
                    + " that reason and an automatic replacement waits: the same companion, its body, pack and job,"
                    + " nothing given or dropped; after the lift the replacement comes, and each item is once in the"
                    + " file";
        }

        /** Registered before the demo's own handler of this priority, which writes. */
        @EventHandler(priority = EventPriority.LOWEST)
        public void beforeTheClosesWrite(InventoryCloseEvent event) {
            if (isMine((Player) event.getPlayer())) {
                wasOpenBeforeTheClose = !isFrozen();
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void afterTheClosesWrite(InventoryCloseEvent event) {
            if (isMine((Player) event.getPlayer())) {
                frozenByTheClose = wasOpenBeforeTheClose && isFrozen();
            }
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        self().setOp(true);
                        ending.onEnd(() -> Bukkit.getOfflinePlayer(login.id()).setOp(false));
                        packIs(JoinChecks.aPackOfItsOwn());
                        expect(companion.start(job), "not staged: the job was not taken on");
                        before = companion;
                    })),
                    withADirtyOpenPack(new ItemStack(Material.STRING, 2), "fresh", () -> {
                        long toldBefore = toldThatThePackIsNotSaved();
                        demo.command().onCommand(self(), null, "companion", new String[] {"fresh"});
                        expect(toldThatThePackIsNotSaved() == toldBefore + 1, "fresh: told why "
                                + (toldThatThePackIsNotSaved() - toldBefore) + " times (1)");
                        expect(!player.told().contains(CompanionCommand.freshStopped(DemoMode.COMPANION_NAME)),
                                "fresh: told that it was stopped, and not why");
                    }),
                    isLifted(),
                    List.of(ticks(2), doIt(() -> {
                        expect(demo.of(login.id()) == before, "after the lift another companion is there");
                        expect(savedNowInItsFile().equals(inPlay()), "after the lift the file has " + inItsFile()
                                + ", in play is " + inPlay());
                    })),
                    withADirtyOpenPack(new ItemStack(Material.STRING, 3), "a replacement", () -> {
                        companion.goesOnAskingToBeReplaced();
                        demo.tick();
                    }),
                    isLifted(),
                    List.of(until(() -> demo.of(login.id()) != null && demo.of(login.id()) != before),
                            doIt(() -> {
                                companion = demo.of(login.id());
                                expect(pack.equals(carried()), "the replacement's pack holds " + carried()
                                        + ", and should hold " + pack);
                                expectNothingGivenOut("replaced");
                                expect(savedNowInItsFile().equals(inPlay()), "replaced: the file has " + inItsFile()
                                        + ", in play is " + inPlay());
                            }),
                            () -> verdict("refused, then replaced once it was lifted")));
        }

        private List<Step> withADirtyOpenPack(ItemStack notWritten, String what, Runnable asks) {
            return List.of(
                    doIt(() -> self().openInventory(packInventory())),
                    until(() -> showsThePack() && recordHolds(carried())),
                    doIt(() -> {
                        frozenByTheClose = false;
                        setSlot(1, notWritten.clone());
                        pack = copyOfThePack();
                        writesThrow();
                        asks.run();
                        expect(frozenByTheClose, what + ": not staged, the write as the pack closed did not throw");
                        expectItIsKept(what);
                    }),
                    ticks(3),
                    doIt(() -> expectItIsKept(what + ", some ticks later")));
        }

        private void expectItIsKept(String when) {
            expect(demo.of(login.id()) == before && hasABody(), when + ": another companion is there, or no body");
            expect(isFrozen(), when + ": no longer frozen");
            expect(pack.equals(carried()), when + ": the pack holds " + carried() + ", and should hold " + pack);
            expect(before.workload().inHand().filter(job::equals).isPresent(), when + ": the job was not kept");
            expectNothingGivenOut(when);
        }
    }

    /** On its way to a crafting table, then beside a furnace with a finished piece in it. */
    private static final class CraftAndFurnace extends StandstillCheck {
        /** Longer than the way to the table. */
        private static final int STANDS = 30;
        /** A walker stopped by the freeze is braked by friction alone: 0.22 blocks in the run of 2026-12-27, 10:10. */
        private static final int COMES_TO_REST = 10;
        private static final double STOOD_STILL = 0.1;
        private Map<Integer, ItemStack> pack = Map.of();
        private Errand job;
        private Location stood;
        private Block furnace;

        CraftAndFurnace() {
            super(82);
        }

        @Override
        public String id() {
            return "frozen_companion_leaves_its_craft_and_its_furnace";
        }

        @Override
        public String claim() {
            return "A freeze on the way to a crafting table and one beside a furnace: it doesn't go on, crafts nothing"
                    + " and takes nothing out of the furnace; both jobs are kept and done after the lift, each item"
                    + " once in the file. A sleep isn't tried";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        Map<Integer, ItemStack> with = JoinChecks.aPackOfItsOwn();
                        with.put(20, new ItemStack(Material.OAK_PLANKS, 3));
                        with.put(21, new ItemStack(Material.STICK, 2));
                        packIs(with);
                        inTheFarCorner(Material.CRAFTING_TABLE);
                        begins(new CraftErrand("wooden_pickaxe", 1, RecipeBook.ofServer()));
                    }),
                    ticks(2)),
                    itStandsStill("on its way to the table", () -> setSlot(1, new ItemStack(Material.STRING))),
                    isLifted(),
                    List.of(until(() -> inPack().getOrDefault(Material.WOODEN_PICKAXE, 0) == 1 && isIdle()),
                            doIt(() -> {
                                setSlot(22, new ItemStack(Material.RAW_IRON));
                                furnace = inTheFarCorner(Material.FURNACE);
                                begins(new SmeltErrand("iron_ingot", 1, RecipeBook.ofServer(),
                                        FuelRule.withPlanksBeforeLogs()));
                            }),
                            until(() -> !Items.isNothing(inTheFurnace().getSmelting()))),
                    itStandsStill("beside the furnace", () -> {
                        // As if it were cooked: that takes 200 ticks.
                        inTheFurnace().setSmelting(null);
                        inTheFurnace().setResult(new ItemStack(Material.IRON_INGOT));
                        setSlot(1, new ItemStack(Material.STRING, 2));
                    }),
                    List.of(doIt(() -> expect(new ItemStack(Material.IRON_INGOT).equals(inTheFurnace().getResult()),
                            "in the furnace is " + inTheFurnace().getResult()))),
                    isLifted(),
                    List.of(until(() -> inPack().getOrDefault(Material.IRON_INGOT, 0) == 1 && isIdle()),
                            doIt(() -> {
                                expect(Items.isNothing(inTheFurnace().getResult()), "the ingot is in the furnace too");
                                expect(savedNowInItsFile().equals(inPlay()), "the file has " + inItsFile()
                                        + ", in play is " + inPlay());
                            }),
                            this::whatCame));
        }

        private void begins(Errand errand) {
            job = errand;
            expect(companion.start(errand), "not staged: " + errand.name() + " was not taken on");
        }

        private boolean isIdle() {
            return !companion.workload().hasErrand();
        }

        private FurnaceInventory inTheFurnace() {
            return ((Furnace) furnace.getState(false)).getInventory();
        }

        /** @param change puts something into the pack that can't be written, in the call that freezes the record */
        private List<Step> itStandsStill(String when, Runnable change) {
            return List.of(
                    doIt(() -> {
                        expect(companion.workload().inHand().filter(job::equals).isPresent(), when
                                + ": not staged, the job is over");
                        freezesBy(when, change);
                        pack = copyOfThePack();
                    }),
                    ticks(COMES_TO_REST),
                    doIt(() -> stood = companion.body().getLocation()),
                    ticks(STANDS),
                    doIt(() -> {
                        expect(pack.equals(carried()), when + ": the pack holds " + carried() + ", and should hold "
                                + pack);
                        expect(companion.workload().inHand().filter(job::equals).isPresent(), when
                                + ": the job was not kept");
                        double moved = FollowSteering.horizontalDistance(stood, companion.body().getLocation());
                        expect(moved < STOOD_STILL, when + ": it moved " + moved + " blocks");
                    }));
        }
    }
}
