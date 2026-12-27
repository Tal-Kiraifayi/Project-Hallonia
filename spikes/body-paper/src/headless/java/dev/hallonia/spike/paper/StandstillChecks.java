package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.ShadowRecordChecks.Interferer;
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
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.util.Vector;

/**
 * Step 4 of the fix for #434, what a companion whose record is frozen still does and what it refuses: the game's own
 * player ({@link RealPlayer}) over a demo whose records are live ({@link RecordUse#LIVE}). What each check demands is
 * the owner's ruling of 2026-12-26 (it stands still and says so until saving works; what was being moved at that moment
 * can be there twice or be gone) and the stored-record page's sections 3 and 10.4, not what a run gave.
 *
 * <p>A record is held frozen by its writes: each throws until the check lets them go, so no try saves anything. Nothing
 * here has run on a server yet (Hypothesis). What makes each check fail is named in the README.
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
                new ToldOnce(), new RefusesWhatIsAsked(), new DiesAndIsPutAway(), new WhileALookIsOpen());
    }

    /** A companion whose record is held frozen for as long as the check wants. */
    private abstract static class StandstillCheck extends FreezeChecks.FreezeCheck {
        private boolean writesThrow;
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
                            throw new IllegalStateException("staged by a check: a write");
                        }
                        built.set().run();
                    });
                }
            };
        }

        /** From now on each write throws before the player's container took it. */
        final void writesThrow() {
            writesThrow = true;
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
            return "A click or a drag whose write before the move throws (cases b to d, g, h, j to m, p, q, s and t of"
                    + " the stored-record page, section 10.4, and a, a shift-click out and one in with something not"
                    + " yet written) is cancelled: pack and inventory as before it, and each item once in the file or"
                    + " on the cursor";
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
            whole.addAll(withSomethingNotWritten("a. a pick-up", () -> player.clickNow(COAL_SLOT, 0, "PICKUP")));
            whole.addAll(withSomethingNotWritten("a shift-click out",
                    () -> player.clickNow(COAL_SLOT, 0, "QUICK_MOVE")));
            whole.addAll(withSomethingNotWritten("a shift-click in",
                    () -> player.clickNow(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE")));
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
        private List<Step> withSomethingNotWritten(String when, Runnable click) {
            PackScenes.Scene scene = new PackScenes.Scene(when,
                    () -> self().getInventory().setItem(0, new ItemStack(Material.BONE, 2)), null, click, null, null);
            return oneAfterTheOther(stages(scene), List.of(doIt(() -> {
                Map<Material, Integer> all = inPlay();
                writesThrow();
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
    }

    /**
     * The write after the move throws, whether in the packet or at the tidying a tick later. A stack that came from the
     * cursor was in the write before the move, so all is once even then; where our record had no sight of it before
     * (a key's exchange, a piece put on, the cursor's rest put into the hotbar) that one move may be twice or gone, and
     * nothing else is.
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
                "s. the cancel of a shift-click that wears is taken back",
                "j. one put down, then the rest into the hotbar, in one tick");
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
                    + " file or on the cursor, but for what a key's exchange, a worn piece or the cursor's rest put"
                    + " into the hotbar moved; after the lift each once";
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
                String notSo = scene.notSo() == null ? null : scene.notSo().get();
                expect(notSo == null, "the move was not made, " + notSo);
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
                    + " that is after it and does not follow; the job is kept, and after the lift it fights, picks up, ends"
                    + " the job and follows";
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
                    + " while the companion stands still, and after the lift it eats";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(Map.of(0, new ItemStack(Material.BREAD, BREAD)));
                        companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                    }),
                    until(() -> companion.isEating()),
                    doIt(() -> freezesBy("the string put in", () -> setSlot(5, new ItemStack(Material.STRING)))),
                    ticks(2),
                    doIt(() -> expectItIsBesideThePack("at once")),
                    ticks(STANDS),
                    doIt(() -> expectItIsBesideThePack("after " + STANDS + " ticks"))),
                    isLifted(),
                    List.of(until(() -> companion.hunger().foodLevel() > JoinChecks.HUNGRY),
                            doIt(() -> {
                                savedAsItIs();
                                int left = inPack().getOrDefault(Material.BREAD, 0);
                                expect(left < BREAD, "it ate, and has " + left + " bread of " + BREAD);
                                expect(inTheFile(Material.BREAD) == left, "the file has " + inTheFile(Material.BREAD)
                                        + " bread, the companion " + left);
                            }),
                            this::whatCame));
        }

        private void expectItIsBesideThePack(String when) {
            expect(!companion.isEating(), when + ": it eats");
            expect(ShadowRecordChecks.tally(beside()).equals(Map.of(Material.BREAD, 1)), when + ": beside the pack is "
                    + beside());
            expect(inPack().getOrDefault(Material.BREAD, 0) == BREAD && onTheGround().isEmpty()
                    && inInventory(self()).isEmpty(), when + ": the companion has " + inPack() + ", the owner "
                    + inInventory(self()) + ", on the ground is " + onTheGround());
            expect(companion.hunger().foodLevel() <= JoinChecks.HUNGRY, when + ": it is fed, "
                    + companion.hunger().foodLevel());
        }
    }

    /** The line comes by itself, once for each freeze, whatever is clicked; another one if no player is saved. */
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
            return "The owner is told once for each freeze that the companion can't save its pack and stands still, not"
                    + " again at a click; with the server's players.disable-saving on, that a new login ends it";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> self().openInventory(packInventory()))),
                    aFreeze(1), aFreeze(2),
                    List.of(doIt(() -> {
                        toldWithNobodySaved();
                        expect(told(Standstill.playersNotSaved()) == 1 && toldThatThePackIsNotSaved() == 2,
                                "with players.disable-saving on: told so " + told(Standstill.playersNotSaved())
                                        + " times (1), the other line " + toldThatThePackIsNotSaved() + " times (2)");
                    })),
                    isLifted(),
                    List.of(() -> verdict("told " + toldThatThePackIsNotSaved() + " times in 2 freezes, and "
                            + told(Standstill.playersNotSaved()) + " in one with nobody saved")));
        }

        private List<Step> aFreeze(int nth) {
            return oneAfterTheOther(List.of(
                    doIt(() -> freezesBy("freeze " + nth,
                            () -> setSlot(1, new ItemStack(Material.STRING, nth)))),
                    ticks(STANDS),
                    doIt(() -> {
                        player.clickNow(1, 0, "PICKUP");
                        expect(toldThatThePackIsNotSaved() == nth, "in freeze " + nth + " told "
                                + toldThatThePackIsNotSaved() + " times in all");
                    })), isLifted(), List.of(ticks(1)));
        }

        /** The setting is every check's: it is on for this one call only, in memory, and the demo ticked in it. */
        @SuppressWarnings({"deprecation", "removal"})
        private void toldWithNobodySaved() {
            YamlConfiguration settings = Bukkit.getServer().spigot().getSpigotConfig();
            boolean before = settings.getBoolean(DISABLED, false);
            settings.set(DISABLED, true);
            try {
                freezesBy("with nobody saved", () -> setSlot(1, new ItemStack(Material.STRING, 9)));
                demo.tick();
            } finally {
                settings.set(DISABLED, before);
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
                    theRequestScreenOpens(),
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
                    theRequestScreenOpens(),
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

        private List<Step> theRequestScreenOpens() {
            return List.of(doIt(() -> {
                self().getInventory().setItem(0, new ItemStack(Material.COAL));
                self().getInventory().setItem(1, new ItemStack(Material.STICK));
                demo.requests().open(self(), companion);
            }), until(() -> self().getOpenInventory().getTopInventory() instanceof MerchantInventory));
        }

        /** Two coal, one for each of the two slots the owner fills. */
        private void dragsCoalOverTheTrade() {
            self().setItemOnCursor(new ItemStack(Material.COAL, 2));
            player.clickNow(ShadowRecordChecks.OUTSIDE_THE_WINDOW, 0, "QUICK_CRAFT");
            player.clickNow(0, 1, "QUICK_CRAFT");
            player.clickNow(1, 1, "QUICK_CRAFT");
            player.clickNow(ShadowRecordChecks.OUTSIDE_THE_WINDOW, 2, "QUICK_CRAFT");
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
}
