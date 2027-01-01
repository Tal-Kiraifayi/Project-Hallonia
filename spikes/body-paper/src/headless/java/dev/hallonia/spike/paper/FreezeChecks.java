package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.MarkLook;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.paper.JoinChecks.Throwing;
import dev.hallonia.spike.paper.errand.Pickup;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.player.PlayerOwner;
import dev.hallonia.spike.paper.work.Worker;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

/**
 * Step 4 of the fix for #434, a write of the companion's record that throws: the record is frozen, tried again, and
 * open again only once the player's own file holds it. The game's own player ({@link RealPlayer}) and its real saves,
 * over a demo whose records are live ({@link RecordUse#LIVE}), as the plugin's own is. What each check demands is
 * the stored-record page's rule for it (sections 3, 6, 10.5 and 10.6), not what a run gave.
 *
 * <p>The clock of the waits is the check's own and stands still until the check moves it. Nothing here has run on a
 * server yet (Hypothesis). What makes each check fail is named in the README.
 */
final class FreezeChecks {
    private static final int LOGS_SLOT = 17;
    private static final int LOGS = 37;
    private static final int PICK_SLOT = 4;

    private FreezeChecks() {
    }

    static List<Check> all() {
        return List.of(new Freezes(), new JoinAfterIt(), new LiftedByTheMark(), new TriedAfterEachChange(),
                new SavedBesideAnOpenLook(), new FrozenAtTheQuit(), new TwoOwners(),
                new WrongLoginIsSkipped());
    }

    private static Map<Integer, ItemStack> with(Map<Integer, ItemStack> pack, int slot, ItemStack item) {
        Map<Integer, ItemStack> changed = new TreeMap<>(pack);
        changed.put(slot, item);
        return changed;
    }

    private static Map<Integer, ItemStack> without(Map<Integer, ItemStack> pack, int slot) {
        Map<Integer, ItemStack> changed = new TreeMap<>(pack);
        changed.remove(slot);
        return changed;
    }

    /** A companion whose record can be made to freeze, with every try, save and look counted. */
    abstract static class FreezeCheck extends SecondLoginChecks.SecondLoginCheck {
        private static final long NANOS_IN_A_SECOND = 1_000_000_000L;
        private static final NamespacedKey MARK = new NamespacedKey("hallonia", "mark");
        private static final NamespacedKey MARK_TRY = new NamespacedKey("hallonia", "mark_try");

        /** The number of each try that began, in their order, over all logins. */
        final List<Integer> tried = new ArrayList<>();
        /** The writes that began without a try's number: the ordinary ones, and a frozen record's last. */
        int writesOfNoTry;
        /** At which second of the check's clock each try asked for its save. */
        final List<Long> savedAt = new ArrayList<>();
        /** The looks that opened the file, those that closed it again, and the reads from it. */
        final AtomicInteger opened = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        final AtomicInteger reads = new AtomicInteger();
        private final AtomicLong clockOfTheWaits = new AtomicLong();
        private Consumer<Runnable> saving = Runnable::run;
        private boolean nobodyIsSaved;
        /** Null while the looks are not held. */
        private volatile CountDownLatch hold;

        FreezeCheck(int number) {
            super(number);
        }

        // ---- the tries ----

        @Override
        RecordKeeper.Container container(RecordKeeper.Container usual) {
            RecordKeeper.Container thrower = super.container(usual);
            return new RecordKeeper.Container() {
                @Override
                public Reading read() {
                    return thrower.read();
                }

                @Override
                public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                    ofTry.ifPresentOrElse(tried::add, () -> writesOfNoTry++);
                    return thrower.build(record, ofTry);
                }

                @Override
                public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                    return thrower.buildOverWhatCannotBeRead(first);
                }
            };
        }

        @Override
        final LiveRecord.TrySeams tries() {
            return new LiveRecord.TrySeams(usual -> () -> {
                savedAt.add(clockOfTheWaits.get() / NANOS_IN_A_SECOND);
                saving.accept(usual);
            }, usual -> () -> watched(usual), clockOfTheWaits::get, () -> nobodyIsSaved);
        }

        /** What each try's save does from now on, given the game's own. */
        final void savingDoes(Consumer<Runnable> withTheGamesOwn) {
            saving = withTheGamesOwn;
        }

        /** From now on, or no longer, the plugin takes it that the server saves no player. */
        final void nobodyIsSaved(boolean now) {
            nobodyIsSaved = now;
        }

        final void passes(long seconds) {
            clockOfTheWaits.addAndGet(seconds * NANOS_IN_A_SECOND);
        }

        /** On the look's own thread: the file opened, and with the looks held not read until they are let go. */
        private InputStream watched(MarkLook.Opener usual) throws IOException {
            InputStream file = new FilterInputStream(usual.open()) {
                @Override
                public int read() throws IOException {
                    reads.incrementAndGet();
                    return super.read();
                }

                @Override
                public int read(byte[] target, int offset, int length) throws IOException {
                    reads.incrementAndGet();
                    return super.read(target, offset, length);
                }

                @Override
                public void close() throws IOException {
                    super.close();
                    closed.incrementAndGet();
                }
            };
            opened.incrementAndGet();
            CountDownLatch held = hold;
            if (held != null) {
                try {
                    held.await();
                } catch (InterruptedException interrupted) {
                    file.close();
                    throw new InterruptedIOException("a held look was interrupted");
                }
            }
            return file;
        }

        /** From now on a look that has opened the file hangs, at the latest until the check's end. */
        final void holdsTheLooks() {
            CountDownLatch held = new CountDownLatch(1);
            ending.onEnd(held::countDown);
            hold = held;
        }

        final void letsTheLooksGo() {
            hold.countDown();
            hold = null;
        }

        final boolean aLookIsOpen() {
            return opened.get() > closed.get();
        }

        /** The answer of the last save's try was taken on the server's thread; its look had opened the file. */
        final List<Step> theLastLookIsOver() {
            return List.of(until(() -> !demo.aTryIsUnderWay(login.id())),
                    doIt(() -> expect(opened.get() == looksToCome(), "not staged: " + opened
                            + " looks have opened the file, of " + looksToCome())));
        }

        /** How many saves were followed by a look; one that threw was not. */
        int looksToCome() {
            return savedAt.size();
        }

        // ---- the freeze ----

        final boolean isFrozen() {
            return !demo.recordIsOpen(login.id());
        }

        /** This change of the pack is written at once and the write throws, once: the next one works. */
        final void freezesOnce(String when, Runnable change) {
            freezes(when, Throwing.THE_FIRST_SET_BEFORE_IT_TOOK, change);
            expectItThrew(when);
        }

        /** The same, but every write throws at this step until {@link #expectItThrew}. */
        final void freezes(String when, Throwing step, Runnable change) {
            nowThrowsAt(step, false);
            change.run();
            demo.recordNow(login.id());
            expect(isFrozen(), when + ": not frozen");
        }

        final long linesWith(String words) {
            return lines.stream().filter(line -> line.contains(words)).count();
        }

        // ---- the mark and the file ----

        /** The number in the mark beside this player's record; null if there is none. */
        final Integer markTryOf(Player player) {
            return recordIn(player.getPersistentDataContainer()).get(MARK_TRY, PersistentDataType.INTEGER);
        }

        final byte[] markRandomOf(Player player) {
            return recordIn(player.getPersistentDataContainer()).get(MARK, PersistentDataType.BYTE_ARRAY);
        }

        final void expectNoMark(String when) {
            PersistentDataContainer inside = recordIn(self().getPersistentDataContainer());
            expect(!inside.has(MARK) && !inside.has(MARK_TRY), when + ": a mark is still beside the record");
        }

        /** How many of this kind the player's file holds, inventory and record together. */
        final int inTheFile(Material kind) {
            Player file = fromItsFile();
            CompanionRecord record = stored.read(file.getPersistentDataContainer()).record();
            PlayerRecord.Items items = PlayerRecord.Items.of(record);
            List<ItemStack> all = new ArrayList<>(items.slots().values());
            all.addAll(items.beside());
            return inInventory(file).getOrDefault(kind, 0)
                    + ShadowRecordChecks.tally(all).getOrDefault(kind, 0);
        }
    }

    /**
     * While every write throws: the record is the old one, nothing goes into the pack, a try comes at each tick and
     * none of them saves. The first good write that is in the file opens it.
     */
    private static final class Freezes extends FreezeCheck {
        private static final int TICKS = 5;

        Freezes() {
            super(64);
        }

        @Override
        public String id() {
            return "write_that_throws_freezes";
        }

        @Override
        public String claim() {
            return "While the writes of a record throw it stays as it was, the pack takes nothing in, each tick tries"
                    + " again and saves nobody, and the log says so once; the next good write, found in the player's"
                    + " file, opens it";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> more = with(own, 0, new ItemStack(Material.COAL, 5));
            Map<Integer, ItemStack> evenMore = with(more, 1, new ItemStack(Material.STICK, 2));
            return List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        Path itsFile = SavedPlayer.fileOf(login.id()).toAbsolutePath().normalize();
                        expect(itsFile.equals(RealPlayer.ownFilesOf(login).getFirst()), "the looks read " + itsFile
                                .getFileName() + " in another place than the game's");
                        packIs(own);
                    }),
                    until(() -> recordHolds(own)),
                    doIt(() -> {
                        nowThrowsAt(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK, false);
                        setSlot(0, new ItemStack(Material.COAL, 5));
                    }),
                    until(this::isFrozen),
                    ticks(TICKS),
                    doIt(() -> {
                        expectRecord("while it throws", own);
                        expect(pack().refusalFor(new ItemStack(Material.COAL), null) != null,
                                "a frozen pack takes coal in");
                        expect(tried.size() >= TICKS, "tried " + tried + " in more than " + TICKS + " ticks");
                        expect(savedAt.isEmpty(), "saved " + savedAt.size() + " times with no good write");
                        expect(linesWith("could not be written") == 1, "the log: " + lines);
                        expectItThrew("the write");
                    }),
                    until(() -> !isFrozen()),
                    doIt(() -> {
                        expectRecord("open again", more);
                        expect(savedAt.size() == 1, "saved " + savedAt.size() + " times to open it");
                        expect(inTheFile(Material.COAL) == 5, "opened with " + inTheFile(Material.COAL)
                                + " coal in the file (5)");
                        expect(pack().refusalFor(new ItemStack(Material.COAL), null) == null,
                                "an open pack refuses coal");
                        setSlot(1, new ItemStack(Material.STICK, 2));
                    }),
                    until(() -> recordHolds(evenMore)),
                    () -> verdict(tried.size() + " tries, " + savedAt.size() + " save, in the record " + inPack()));
        }
    }

    /**
     * One move, its write thrown, then a join or a second login. Thrown once, after the container took it: all once.
     * Thrown until the quit, before it took: the last good record beside the inventory as the move left it.
     */
    private static final class JoinAfterIt extends FreezeCheck {
        /**
         * @param inTheHotbar what lies in the first hotbar slot before the move; null for nothing
         * @param owners what the owner's inventory holds after it
         * @param pack the pack after it
         */
        private record Move(String name, ItemStack inTheHotbar, Runnable make, Map<Material, Integer> owners,
                            Map<Integer, ItemStack> pack) {
        }

        JoinAfterIt() {
            super(65);
        }

        @Override
        public String id() {
            return "join_after_a_write_that_threw";
        }

        @Override
        public String claim() {
            return "A shift-click out of the pack or into it, a number key, a pick-up or a worn tool whose write threw"
                    + " once: a join or a second login has all once. Thrown until the quit: the last good record beside"
                    + " the new inventory, so what moved out is there twice, what moved in is gone, and all else once";
        }

        private List<Move> moves(Map<Integer, ItemStack> own) {
            ItemStack coal = new ItemStack(Material.COAL, 5);
            ItemStack worn = own.get(PICK_SLOT).clone();
            worn.editMeta(Damageable.class, meta -> meta.setDamage(9));
            Map<Material, Integer> theLogs = Map.of(Material.OAK_LOG, LOGS);
            return List.of(
                    new Move("a shift-click out", null, () -> player.clickNow(LOGS_SLOT, 0, "QUICK_MOVE"), theLogs,
                            without(own, LOGS_SLOT)),
                    new Move("a shift-click in", coal,
                            () -> player.clickNow(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE"), Map.of(),
                            with(own, 0, coal)),
                    new Move("a number key", coal, () -> player.clickNow(LOGS_SLOT, 0, "SWAP"), theLogs,
                            with(own, LOGS_SLOT, coal)),
                    new Move("a pick-up", null, () -> picksUp(coal), Map.of(), with(own, 0, coal)),
                    new Move("a worn tool", null, () -> setSlot(PICK_SLOT, worn.clone()), Map.of(),
                            with(own, PICK_SLOT, worn)));
        }

        /** A job's own pick-up, in one call: the owner, who stands near, gets no tick to take it. */
        private void picksUp(ItemStack item) {
            Location at = companion.body().getLocation();
            at.getWorld().dropItem(at, item.clone(), dropped -> {
                dropped.setVelocity(new Vector());
                dropped.setPickupDelay(0);
            });
            new Pickup().tick(new Worker(DemoMode.COMPANION_NAME, companion.body(), null, pack(), null,
                    new PlayerOwner(self()), line -> { }, null));
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            List<Step> whole = new ArrayList<>();
            List<Move> moves = moves(own);
            for (Move move : moves) {
                for (boolean untilTheQuit : List.of(false, true)) {
                    whole.addAll(thenComesBack(own, move, untilTheQuit, false));
                    whole.addAll(thenComesBack(own, move, untilTheQuit, true));
                }
            }
            whole.add(() -> verdict(moves.size() + " moves, thrown once and until the quit, a join and a second login"
                    + " after each"));
            return whole;
        }

        private List<Step> thenComesBack(Map<Integer, ItemStack> own, Move move, boolean untilTheQuit,
                                         boolean bySecondLogin) {
            String when = move.name() + (untilTheQuit ? ", thrown until the quit, " : ", thrown once, ")
                    + (bySecondLogin ? "a second login" : "a join");
            Throwing step = untilTheQuit ? Throwing.THE_FIRST_SET_BEFORE_IT_TOOK
                    : Throwing.THE_FIRST_SET_AFTER_IT_TOOK;
            Runnable look = () -> {
                if (untilTheQuit) {
                    expectItThrew(when);
                }
                expectPack(when, untilTheQuit ? own : move.pack());
                expect(move.owners().equals(inInventory(self())) && onTheGround().isEmpty(), when + ": the owner has "
                        + inInventory(self()) + ", on the ground is " + onTheGround() + ", and should have "
                        + move.owners());
            };
            return oneAfterTheOther(
                    asANewPlayer(() -> { }, () -> expect(companion != null, when + ": nobody came to begin with")),
                    List.of(() -> companion == null ? verdict("not staged") : null,
                            until(this::hasABody),
                            doIt(() -> {
                                packIs(own);
                                self().getInventory().setItem(0, move.inTheHotbar());
                                self().openInventory(packInventory());
                                demo.recordNow(login.id());
                                expect(recordHolds(own), when + ": not staged, the record is not the pack before");
                            }),
                            doIt(() -> {
                                freezes(when, step, move.make());
                                expect(move.pack().equals(carried()) && move.owners().equals(inInventory(self())),
                                        when + ": not staged, the move left " + carried() + " and "
                                                + inInventory(self()));
                                if (!untilTheQuit) {
                                    expectItThrew(when);
                                }
                            })),
                    untilTheQuit ? List.of() : List.of(until(() -> !isFrozen())),
                    bySecondLogin ? secondLogin(() -> { }, look) : again(look));
        }
    }

    /**
     * A stack taken out of the pack, its write thrown, and a save by somebody else in that moment: the file has it
     * twice. Nothing but the mark of the try under way, of this login, in the player's own file, opens the record.
     */
    private static final class LiftedByTheMark extends FreezeCheck {
        private static final String NOT_SAVED = "could not be saved";
        /** Saves that threw: no look comes after one. */
        private int threwAtTheSave;
        private int readsBefore;
        private int savesBefore;
        private byte[] randomOfTheLoginBefore;

        LiftedByTheMark() {
            super(66);
        }

        @Override
        public String id() {
            return "write_that_threw_is_lifted_by_the_mark";
        }

        @Override
        public String claim() {
            return "A record stays frozen over a save that did nothing, tried again after 1, 2 and 4 seconds, over one"
                    + " that threw, over the mark of an earlier try and over that of the login before; its own mark in"
                    + " the file opens it, the stack is there once, and the next write takes the mark out; a look that"
                    + " a quit left behind reads no more";
        }

        @Override
        int looksToCome() {
            return savedAt.size() - threwAtTheSave;
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> left = without(own, LOGS_SLOT);
            Map<Integer, ItemStack> withSticks = with(left, 1, new ItemStack(Material.STICK, 2));
            Map<Integer, ItemStack> withString = with(withSticks, 2, new ItemStack(Material.STRING, 3));
            return oneAfterTheOther(
                    takesTheLogsOut(own),
                    aSaveThatDidNothing(1, 1), aSaveThatDidNothing(2, 2), aSaveThatDidNothing(3, 4),
                    theLastLookIsOver(),
                    aSaveThatThrew(), theMarkOfAnEarlierTry(), itsOwnMark(left, withSticks),
                    aLookLeftBehind(withString), theMarkOfTheLoginBefore(),
                    List.of(this::whatCame));
        }

        private List<Step> takesTheLogsOut(Map<Integer, ItemStack> own) {
            return List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(own);
                        self().openInventory(packInventory());
                    }),
                    until(() -> recordHolds(own)),
                    doIt(() -> {
                        savingDoes(gamesOwn -> { });
                        freezesOnce("the logs taken out", () -> player.clickNow(LOGS_SLOT, 0, "QUICK_MOVE"));
                        self().saveData();
                        expect(inTheFile(Material.OAK_LOG) == 2 * LOGS, "not staged: the file has "
                                + inTheFile(Material.OAK_LOG) + " logs, and should have them twice");
                    }),
                    until(() -> savedAt.size() == 1));
        }

        /** After the nth save, which did nothing, the next one comes when the wait is over and not a second before. */
        private List<Step> aSaveThatDidNothing(int nth, long wait) {
            return oneAfterTheOther(theLastLookIsOver(), List.of(
                    doIt(() -> {
                        expect(isFrozen(), "opened over the old file after save " + nth);
                        passes(wait - 1);
                    }),
                    ticks(2),
                    doIt(() -> {
                        expect(savedAt.size() == nth, "saved at " + savedAt + ", so before " + wait
                                + " seconds had gone by after save " + nth);
                        passes(1);
                    }),
                    until(() -> savedAt.size() == nth + 1)));
        }

        private List<Step> aSaveThatThrew() {
            return List.of(
                    doIt(() -> {
                        expect(savedAt.equals(List.of(0L, 1L, 3L, 7L)), "saved at " + savedAt);
                        savingDoes(gamesOwn -> {
                            threwAtTheSave++;
                            throw new IllegalStateException("staged by a check: the save");
                        });
                        passes(8);
                    }),
                    until(() -> threwAtTheSave == 1),
                    ticks(2),
                    doIt(() -> expect(isFrozen() && linesWith(NOT_SAVED) == 1, "a save that threw: frozen "
                            + isFrozen() + ", the log " + lines)));
        }

        /** The game saves the player by itself after a try is over; the next try's own save does nothing. */
        private List<Step> theMarkOfAnEarlierTry() {
            return oneAfterTheOther(List.of(
                    doIt(() -> {
                        self().saveData();
                        expect(tried.getLast().equals(markTryOf(fromItsFile())), "not staged: the file has the mark of"
                                + " try " + markTryOf(fromItsFile()) + ", the last was " + tried.getLast());
                        savingDoes(gamesOwn -> { });
                        passes(16);
                    }),
                    until(() -> savedAt.size() == 6)),
                    theLastLookIsOver(),
                    List.of(doIt(() -> expect(isFrozen(), "opened by the mark of an earlier try"))));
        }

        private List<Step> itsOwnMark(Map<Integer, ItemStack> left, Map<Integer, ItemStack> withSticks) {
            return List.of(
                    doIt(() -> {
                        savingDoes(Runnable::run);
                        passes(32);
                    }),
                    until(() -> !isFrozen()),
                    doIt(() -> {
                        expectRecord("open again", left);
                        expect(inTheFile(Material.OAK_LOG) == LOGS, "opened with " + inTheFile(Material.OAK_LOG)
                                + " logs in the file (" + LOGS + ")");
                        expect(tried.getLast().equals(markTryOf(fromItsFile())), "opened with the mark of try "
                                + markTryOf(fromItsFile()) + " in the file, the last was " + tried.getLast());
                        setSlot(1, new ItemStack(Material.STICK, 2));
                    }),
                    until(() -> recordHolds(withSticks)),
                    doIt(() -> expectNoMark("after an ordinary write")));
        }

        /** The quit comes while a look has the file open; the file it opened has its own mark. */
        private List<Step> aLookLeftBehind(Map<Integer, ItemStack> pack) {
            return List.of(
                    doIt(() -> {
                        holdsTheLooks();
                        freezesOnce("the string put in", () -> setSlot(2, new ItemStack(Material.STRING, 3)));
                    }),
                    until(this::aLookIsOpen),
                    doIt(() -> {
                        readsBefore = reads.get();
                        logOut();
                    }),
                    until(() -> !isOn()),
                    doIt(this::letsTheLooksGo),
                    until(() -> !aLookIsOpen()),
                    doIt(() -> {
                        expect(reads.get() == readsBefore, "the file was read on after the quit");
                        logIn();
                        expectPack("the join after a frozen quit", pack);
                        expectNoMark("after the quit's own write");
                    }),
                    () -> companion == null ? verdict("nobody came") : null,
                    until(this::hasABody));
        }

        /** Two logins whose first try has the same number: only the random bytes tell their marks apart. */
        private List<Step> theMarkOfTheLoginBefore() {
            return oneAfterTheOther(
                    List.of(
                            doIt(() -> freezesOnce("the login before",
                                    () -> setSlot(3, new ItemStack(Material.STRING)))),
                            until(() -> !isFrozen()),
                            doIt(this::logOut),
                            until(() -> !isOn()),
                            doIt(() -> {
                                randomOfTheLoginBefore = markRandomOf(fromItsFile());
                                expect(Integer.valueOf(1).equals(markTryOf(fromItsFile())), "not staged: the file has"
                                        + " the mark of try " + markTryOf(fromItsFile()) + " of the login before");
                                savingDoes(gamesOwn -> { });
                                logIn();
                            }),
                            () -> companion == null ? verdict("nobody came") : null,
                            until(this::hasABody),
                            doIt(() -> {
                                savesBefore = savedAt.size();
                                freezesOnce("the login after", () -> setSlot(5, new ItemStack(Material.STRING)));
                            }),
                            until(() -> savedAt.size() == savesBefore + 1)),
                    theLastLookIsOver(),
                    List.of(doIt(() -> {
                        expect(tried.getLast() == 1, "not staged: the try of the login after is number "
                                + tried.getLast());
                        expect(Arrays.equals(randomOfTheLoginBefore, markRandomOf(fromItsFile())), "not staged: the"
                                + " file has not the mark of the login before");
                        expect(isFrozen(), "opened by the mark of the login before");
                        savingDoes(Runnable::run);
                        passes(1);
                    }), until(() -> !isFrozen()),
                            doIt(() -> expect(savedAt.size() == savesBefore + 2
                                    && !Arrays.equals(randomOfTheLoginBefore, markRandomOf(fromItsFile())),
                                    "opened by no save of its own: " + (savedAt.size() - savesBefore) + " saves"))));
        }
    }

    /**
     * With saves that do nothing a freeze has no end, so each minute of the clock must bring one try, whatever became
     * of the companion, and none once the login or the demo is over.
     */
    private static final class TriedAfterEachChange extends FreezeCheck {
        private static final int A_MINUTE = 60;
        /** Towards the main island, past the row of floors nearer to it: void, 8 chunks or more from any floor. */
        private static final int FAR_OFF = 192;
        private int before;
        private int readsBefore;
        private boolean farOffIsHeld;

        TriedAfterEachChange() {
            super(67);
        }

        @Override
        public String id() {
            return "freeze_try_after_each_change";
        }

        @Override
        public String claim() {
            return "A frozen record is tried again while the companion is put away, while their owner is in another"
                    + " world, while they are dead and while their area is unloaded; the demo's stop writes the pack,"
                    + " with no mark, and ends the look under way; its next start begins no try before a join";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> more = with(own, 0, new ItemStack(Material.COAL, 5));
            return oneAfterTheOther(
                    freezesForGood(own),
                    List.of(doIt(() -> expect(demo.leaveFor(login.id()), "the companion did not begin to leave")),
                            until(this::isAway)),
                    isTriedOnce("put away", this::isAway),
                    List.of(doIt(() -> expect(demo.bringBack(login.id()), "the companion did not come back")),
                            until(this::hasABody),
                            doIt(() -> self().teleport(Bukkit.getWorlds().getFirst().getSpawnLocation())),
                            until(() -> isIn(World.Environment.NORMAL))),
                    isTriedOnce("the owner in another world", () -> isIn(World.Environment.NORMAL)),
                    List.of(doIt(() -> self().teleport(floor.middle())),
                            until(() -> isIn(World.Environment.THE_END) && hasABody()),
                            doIt(() -> companion.body().setHealth(0.0)),
                            until(() -> companion.presence() == Presence.DEAD)),
                    isTriedOnce("dead", () -> companion.presence() == Presence.DEAD),
                    asANewPlayer(() -> { }, () -> expect(companion != null, "nobody came to the second scene")),
                    List.of(() -> companion == null ? verdict("not staged") : null),
                    freezesForGood(own),
                    itsAreaIsUnloaded(),
                    isTriedOnce("its area unloaded", () -> companion.presence() == Presence.AWAY),
                    theDemoStops(more),
                    List.of(() -> verdict("saved " + savedAt.size() + " times, tries " + tried)));
        }

        private boolean isAway() {
            return demo.isPutAway(login.id());
        }

        private boolean isIn(World.Environment environment) {
            return self().getWorld().getEnvironment() == environment;
        }

        private List<Step> freezesForGood(Map<Integer, ItemStack> own) {
            return oneAfterTheOther(List.of(
                    until(this::hasABody),
                    doIt(() -> packIs(own)),
                    until(() -> recordHolds(own)),
                    doIt(() -> {
                        // So that there is a file to look into.
                        self().saveData();
                        savingDoes(gamesOwn -> { });
                        before = savedAt.size();
                        freezesOnce("the coal put in", () -> setSlot(0, new ItemStack(Material.COAL, 5)));
                    }),
                    until(() -> savedAt.size() == before + 1)),
                    theLastLookIsOver());
        }

        private List<Step> isTriedOnce(String what, BooleanSupplier still) {
            return oneAfterTheOther(List.of(
                    doIt(() -> {
                        before = savedAt.size();
                        passes(A_MINUTE);
                    }),
                    ticks(3)),
                    theLastLookIsOver(),
                    List.of(doIt(() -> {
                        expect(still.getAsBoolean(), what + ": not staged");
                        expect(savedAt.size() == before + 1, what + ": " + (savedAt.size() - before)
                                + " tries in a minute (1)");
                        expect(isFrozen(), what + ": no longer frozen");
                    })));
        }

        /**
         * Their body in a chunk that only this check's own ticket holds, which is then let go. Not by World#loadChunk
         * first: on Paper that keeps the chunk loaded for 600 ticks more (chunk-system.plugin-loaded-chunk-timeout in
         * its global configuration), and adding the ticket loads the chunk by itself (CraftWorld, read on its main
         * branch).
         */
        private List<Step> itsAreaIsUnloaded() {
            Location far = floor.middle();
            far.setX(far.getX() - Math.signum(far.getX()) * FAR_OFF);
            int chunkX = far.getBlockX() >> 4;
            int chunkZ = far.getBlockZ() >> 4;
            Runnable letGo = () -> {
                if (farOffIsHeld) {
                    farOffIsHeld = false;
                    far.getWorld().removePluginChunkTicket(chunkX, chunkZ, RealPlayerChecks.plugin());
                }
            };
            return List.of(
                    doIt(() -> {
                        farOffIsHeld = far.getWorld().addPluginChunkTicket(chunkX, chunkZ,
                                RealPlayerChecks.plugin());
                        expect(farOffIsHeld, "not staged: the chunk far off was held already");
                        ending.onEnd(letGo);
                        // Over the void: one that falls would be dead before a slow unload.
                        companion.body().setGravity(false);
                        expect(companion.body().teleport(far), "not staged: their body did not go far off");
                    }),
                    ticks(1),
                    doIt(letGo),
                    until(() -> companion.presence() == Presence.AWAY));
        }

        private List<Step> theDemoStops(Map<Integer, ItemStack> pack) {
            return List.of(
                    doIt(() -> {
                        holdsTheLooks();
                        passes(A_MINUTE);
                    }),
                    until(this::aLookIsOpen),
                    doIt(() -> {
                        before = tried.size();
                        readsBefore = reads.get();
                        stopTheDemo.run();
                        expectRecord("the stop", pack);
                        expectNoMark("the stop");
                        letsTheLooksGo();
                    }),
                    until(() -> !aLookIsOpen()),
                    doIt(() -> {
                        expect(reads.get() == readsBefore, "the file was read on after the stop");
                        putAtWork();
                        passes(A_MINUTE);
                    }),
                    ticks(3),
                    doIt(() -> expect(tried.size() == before, "a try after the next start, with no join")));
        }
    }

    /**
     * The game's own save, three times, while a look has the player's file open: each leaves the new file and the one
     * before it as the backup, and the look reads the file it opened to its end.
     */
    private static final class SavedBesideAnOpenLook extends FreezeCheck {
        private static final int SAVES = 3;

        SavedBesideAnOpenLook() {
            super(68);
        }

        @Override
        public String id() {
            return "save_replaces_the_file_while_a_look_has_it_open";
        }

        @Override
        public String claim() {
            return "Three saves of a player while a look has their file open: after each one the file has what was just"
                    + " saved and the backup is the file of before; the look then finds its mark in the file it opened";
        }

        private static byte[] bytesOf(Path file) {
            try {
                return Files.exists(file) ? Files.readAllBytes(file) : new byte[0];
            } catch (IOException unread) {
                throw new UncheckedIOException(unread);
            }
        }

        /** Saved with this many diamonds, then the file and its backup read back. */
        private void savesOnce(int diamonds) {
            List<Path> files = RealPlayer.ownFilesOf(login);
            byte[] before = bytesOf(files.get(0));
            self().getInventory().setItem(0, new ItemStack(Material.DIAMOND, diamonds));
            self().saveData();
            int saved = inInventory(fromItsFile()).getOrDefault(Material.DIAMOND, 0);
            expect(saved == diamonds, "save " + diamonds + ": the file has " + saved + " diamonds");
            expect(before.length > 0 && Arrays.equals(before, bytesOf(files.get(1))), "save " + diamonds
                    + ": the backup is not the file of before");
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return List.of(
                    until(this::hasABody),
                    doIt(() -> packIs(own)),
                    until(() -> recordHolds(own)),
                    doIt(() -> {
                        holdsTheLooks();
                        freezesOnce("the coal put in", () -> setSlot(0, new ItemStack(Material.COAL, 5)));
                    }),
                    until(this::aLookIsOpen),
                    doIt(() -> {
                        for (int save = 1; save <= SAVES; save++) {
                            savesOnce(save);
                        }
                        expect(aLookIsOpen(), "not staged: the look closed the file before the saves were done");
                        letsTheLooksGo();
                    }),
                    until(() -> !isFrozen()),
                    () -> verdict(SAVES + " saves beside an open look, " + opened.get() + " look"));
        }
    }

    /**
     * The last good record has the one bread, in the companion's hand as they eat; since then every write throws, and
     * the pack is full. The meal that ends at the quit finds no room, and the file keeps the old record: the bread is
     * given to nobody.
     */
    private static final class FrozenAtTheQuit extends FreezeCheck {
        private static final Map<Material, Integer> ONE_BREAD = Map.of(Material.BREAD, 1);
        private int writtenBefore;

        FrozenAtTheQuit() {
            super(69);
        }

        @Override
        public String id() {
            return "quit_while_frozen_hands_nothing_over";
        }

        @Override
        public String claim() {
            return "A quit during a meal, the pack full and its record frozen since, each write throwing to the end: the"
                    + " file has the bread in the record and nowhere else, and so has the companion at the next join";
        }

        @Override
        List<Step> script() {
            return List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        packIs(Map.of(0, new ItemStack(Material.BREAD)));
                        companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                    }),
                    whenAMealIsUnderWay(() -> {
                        demo.recordNow(login.id());
                        expect(inTheRecordOf(self()).equals(ONE_BREAD), "not staged: the record holds "
                                + inTheRecordOf(self()));
                        freezes("the stone put in", Throwing.THE_FIRST_SET_BEFORE_IT_TOOK, () -> {
                            for (int slot = 0; slot < JoinChecks.HELMET; slot++) {
                                setSlot(slot, new ItemStack(Material.STONE, 64));
                            }
                        });
                        expect(companion.mealInHand() != null && companion.body() != null
                                && companion.body().hasActiveItem(), "not staged: the meal is over before the quit ("
                                + aboutTheMeal() + ")");
                        writtenBefore = writesOfNoTry;
                        logOut();
                    }),
                    until(() -> !isOn()),
                    doIt(() -> {
                        expectItThrew("the freeze");
                        expect(writesOfNoTry == writtenBefore + 1, "not staged: " + (writesOfNoTry - writtenBefore)
                                + " writes at the quit (1)");
                        Player file = fromItsFile();
                        expect(inTheRecordOf(file).equals(ONE_BREAD) && inInventory(file).isEmpty()
                                && onTheGround().isEmpty(), "the file's record holds " + inTheRecordOf(file)
                                + ", the owner has " + inInventory(file) + ", on the ground is " + onTheGround());
                        logIn();
                        expect(companion != null && everything().equals(ONE_BREAD), "at the next join there is "
                                + (companion == null ? "nobody" : everything()));
                    }),
                    this::whatCame);
        }
    }

    /**
     * Two owners in one demo. An Error out of the write of the one keeps the other's record from nothing: neither in
     * the same tick nor at the stop. Each of the two throws once, so that in one of the scenes the one who throws is
     * asked first, whatever the order.
     */
    private static final class TwoOwners extends FreezeCheck {
        private static final String STAGED = "staged by a check: one owner's write";
        private static final int COAL_SLOT = 20;
        private static final int STICK_SLOT = 21;
        private final RealPlayer.Login other = RealPlayer.Login.of("HalloniaCheck70b");
        private RealPlayer othersPlayer;
        private DemoCompanion othersCompanion;
        /** Whose container is being made. */
        private UUID joining = login.id();
        /** Whose writes throw; null for nobody's. */
        private UUID throwsFor;

        TwoOwners() {
            super(70);
        }

        @Override
        public String id() {
            return "error_of_one_owners_write_spares_the_other";
        }

        @Override
        public String claim() {
            return "Two owners, and the write of one throws an Error, at a tick and, frozen since, at the demo's stop:"
                    + " the other's record has the pack in the same call, both companions are gone after the stop, and"
                    + " the Error goes on";
        }

        @Override
        RecordKeeper.Container container(RecordKeeper.Container usual) {
            UUID whose = joining;
            RecordKeeper.Container inner = super.container(usual);
            return new RecordKeeper.Container() {
                @Override
                public Reading read() {
                    return inner.read();
                }

                @Override
                public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                    RecordKeeper.Built built = inner.build(record, ofTry);
                    return new RecordKeeper.Built(built.written(), () -> {
                        if (whose.equals(throwsFor)) {
                            throw new AssertionError(STAGED);
                        }
                        built.set().run();
                    });
                }

                @Override
                public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                    return inner.buildOverWhatCannotBeRead(first);
                }
            };
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(doIt(() -> {
                        RealPlayer.refuseIfTaken(other);
                        ending.onEnd(() -> RealPlayer.takeAway(other));
                    })),
                    oneThrows(true), oneThrows(false),
                    List.of(() -> verdict("each of two owners' writes threw at a tick and at the stop")));
        }

        private List<Step> oneThrows(boolean theFirst) {
            String when = theFirst ? "the first owner's throws" : "the second owner's throws";
            return List.of(
                    doIt(this::bothJoinANewDemo),
                    () -> companion == null || othersCompanion == null ? Outcome.fail(when + ": nobody came") : null,
                    until(() -> hasABody() && othersCompanion.body() != null && othersCompanion.body().isValid()),
                    doIt(() -> {
                        throwsFor = theFirst ? login.id() : other.id();
                        bothGet(COAL_SLOT, new ItemStack(Material.COAL, 5));
                        expect(throwsTheStagedError(demo::tick), when + ": the Error did not go on out of the tick");
                        expectOnlyTheSparedHas(when + " at a tick", theFirst, Material.COAL, 5);
                        bothGet(STICK_SLOT, new ItemStack(Material.STICK, 2));
                        expect(throwsTheStagedError(stopTheDemo), when + ": the Error did not go on out of the stop");
                        expectOnlyTheSparedHas(when + " at the stop", theFirst, Material.STICK, 2);
                        expect(demo.all().isEmpty(), when + ": the stop left " + demo.all().size() + " companions");
                        throwsFor = null;
                    }));
        }

        private void bothJoinANewDemo() {
            stopTheDemo.run();
            RealPlayer.takeAway(login);
            RealPlayer.takeAway(other);
            putAtWork();
            hearAs(demo, other.id());
            joining = login.id();
            logIn();
            joining = other.id();
            othersPlayer = RealPlayer.join(other, floor.middle());
            othersCompanion = demo.of(other.id());
        }

        private void bothGet(int slot, ItemStack item) {
            setSlot(slot, item.clone());
            othersCompanion.pack().getInventory().setItem(slot, item.clone());
        }

        private static boolean throwsTheStagedError(Runnable call) {
            try {
                call.run();
                return false;
            } catch (AssertionError threw) {
                return STAGED.equals(threw.getMessage());
            }
        }

        private void expectOnlyTheSparedHas(String when, boolean theFirstThrows, Material kind, int amount) {
            int first = recorded(self(), kind);
            int second = recorded(othersPlayer.asPlayer(), kind);
            expect(first == (theFirstThrows ? 0 : amount) && second == (theFirstThrows ? amount : 0), when
                    + ": of " + amount + " " + kind + " the first owner's record has " + first + ", the second's "
                    + second);
        }

        /** None if there is no record yet: the first write of an owner may be the one that throws. */
        private int recorded(Player owner, Material kind) {
            return recordOf(owner) == null ? 0 : inTheRecordOf(owner).getOrDefault(kind, 0);
        }
    }

    /**
     * The demo's own open record of an owner is asked to write for a login that is not its own: the other owner's
     * player, and a second player of the very same id (a comparison of ids alone would let it through), each with the
     * other owner's companion. It skips: both containers are compared at once, before any tick, and each still has
     * its own pack. Each record's write for its own login is shown to work first. Fails on a record that writes for
     * whoever asks: the foreign pack is then written into the container.
     */
    private static final class WrongLoginIsSkipped extends FreezeCheck {
        private final RealPlayer.Login other = RealPlayer.Login.of("HalloniaChk105b");
        private RealPlayer othersPlayer;
        private DemoCompanion othersCompanion;

        WrongLoginIsSkipped() {
            super(105);
        }

        @Override
        public String id() {
            return "record_of_a_wrong_login_is_skipped";
        }

        @Override
        public String claim() {
            return "An open record asked to write for another owner's player, or for another player of its own id,"
                    + " with the other owner's companion, skips and writes nothing: each of two owners keeps their"
                    + " own pack in their own container, and each one's own write works";
        }

        @Override
        List<Step> script() {
            return List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        RealPlayer.refuseIfTaken(other);
                        ending.onEnd(() -> RealPlayer.takeAway(other));
                        hearAs(demo, other.id());
                        othersPlayer = RealPlayer.join(other, floor.middle());
                        othersCompanion = demo.of(other.id());
                        expect(othersCompanion != null, "not staged: nobody came for the second owner");
                    }),
                    doIt(() -> {
                        if (othersCompanion != null) {
                            asksTheRecords();
                        }
                    }),
                    () -> verdict("each open record skipped a login that is not its own and kept its pack"));
        }

        private void asksTheRecords() {
            packIs(JoinChecks.aPackOfItsOwn());
            for (int slot : CompanionPack.CARRIED_SLOTS) {
                othersCompanion.pack().getInventory().setItem(slot, null);
            }
            othersCompanion.pack().getInventory().setItem(5, new ItemStack(Material.COAL, 7));
            othersCompanion.pack().getInventory().setItem(6,
                    JoinChecks.named(Material.DIAMOND_SWORD, "The other's sword"));
            othersCompanion.pack().tidy();
            Player second = othersPlayer.asPlayer();
            OwnerRecord first = demo.recordForTheChecks(login.id());
            OwnerRecord ofTheOther = demo.recordForTheChecks(other.id());
            expect(first.write(self(), companion) == WriteOutcome.HELD, "not staged: the first owner's own write");
            expect(ofTheOther.write(second, othersCompanion) == WriteOutcome.HELD,
                    "not staged: the second owner's own write");
            Map<Integer, ItemStack> mine = heldBy(self());
            Map<Integer, ItemStack> theirs = heldBy(second);
            expect(mine.equals(carried()) && !theirs.isEmpty() && !mine.equals(theirs),
                    "not staged: the records hold " + mine + " and " + theirs);
            Player samePlayerAgain = sameIdAgain();
            expect(samePlayerAgain != null && samePlayerAgain != self() && samePlayerAgain.getUniqueId()
                    .equals(self().getUniqueId()), "not staged: no other player of the first owner's id");
            expect(first.writeSettled(second, othersCompanion) == WriteOutcome.SKIPPED,
                    "the first record wrote for the second owner's player");
            expect(ofTheOther.writeSettled(self(), companion) == WriteOutcome.SKIPPED,
                    "the second record wrote for the first owner's player");
            if (samePlayerAgain != null) {
                expect(first.writeSettled(samePlayerAgain, othersCompanion) == WriteOutcome.SKIPPED,
                        "the first record wrote for another player of its own id");
            }
            expect(mine.equals(heldBy(self())), "the first container holds " + heldBy(self())
                    + ", and should hold " + mine);
            expect(theirs.equals(heldBy(second)), "the second container holds " + heldBy(second)
                    + ", and should hold " + theirs);
        }

        /** A second player of the first owner's id that is not on the server: what its file gives. */
        private Player sameIdAgain() {
            self().saveData();
            return RealPlayer.readFromFile(login, floor.middle().getWorld()).orElse(null);
        }

        private Map<Integer, ItemStack> heldBy(Player owner) {
            return PlayerRecord.Items.of(recordOf(owner)).slots();
        }
    }
}
