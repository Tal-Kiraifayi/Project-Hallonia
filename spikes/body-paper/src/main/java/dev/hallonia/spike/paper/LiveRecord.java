package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.core.FreezeTries;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.LeftOutAtTheQuit;
import dev.hallonia.spike.core.MarkLook;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OmissionNotice;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordAtJoin;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.core.Restored;
import dev.hallonia.spike.core.SavedMark;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.core.loop.StandstillNotice;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.player.PlayerOwner;
import dev.hallonia.spike.paper.work.Toolbelt;
import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.UnaryOperator;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * The companion's record for one login of its owner, in the way called live ({@link RecordUse#LIVE}): read at the join,
 * written through that login's one {@link RecordKeeper}, and over with that login. What is read, in which order and
 * what a throw leaves is the core's ({@link RecordAtJoin}); this is Paper's side of it, the player's container, the
 * game's items and the pack.
 *
 * <p>A write that throws freezes it: at each tick {@link FreezeTries} is asked to go on with the tries to lift that,
 * and until then the companion stands still ({@link #standstill}) and nothing goes into the pack or out of it. The mark
 * in the file proves the record that is in it, not that the inventory beside it is of the same moment, so nothing may
 * go either way before the freeze is lifted. Its owner is told once for each uninterrupted
 * standstill: a record lifted and frozen again within one tick is one.
 *
 * @platform.paper live-record: The record under hallonia:companion in the owner's PersistentDataContainer
 *     (PlayerRecord), read in the PlayerJoinEvent handler before the companion is made, and written at the same moments
 *     as the shadow. A demo has it when its {@link RecordUse} is LIVE: the plugin's own demo, and the checks'
 *     demos. Tested in a local full run at ff9f3a9c (2026-12-27): the join_
 *     checks, the 11 second_login_ checks and the write_that_ and freeze_ checks (6) pass.
 * @platform.neoforge live-record: A player attachment with a serializer and copyOnDeath, read as the player logs in.
 *     Not built.
 */
final class LiveRecord implements OwnerRecord {
    /**
     * At most this many lines for one login, but for those of the last write's hand-over: those go to the log's sink
     * and not through the bounded log ({@code handOverWhatIsInNoRecord}), since they are the only word of a piece that
     * nobody took, at most three for a login (what was kept back, what is not surely given, and what is lost with
     * items in doubt), and a login that has used its ten lines must still say them.
     */
    static final int LOG_LINES = 10;

    /**
     * What only a check changes.
     *
     * @param through wraps the container of each login: one that throws
     * @param decoding wraps how bytes become an item: one that throws, or cannot read what the server can
     * @param bound the bound for the sum
     * @param lines where the lines of the log are copied to
     * @param tries what it changes in the tries to lift a freeze
     */
    record Seams(UnaryOperator<RecordKeeper.Container> through,
                 UnaryOperator<Function<byte[], Optional<ItemStack>>> decoding, long bound, Consumer<String> lines,
                 TrySeams tries) {
        /** The plugin's own: nothing changed. */
        static final Seams NONE = new Seams(UnaryOperator.identity(), UnaryOperator.identity(), RecordBound.BYTES,
                line -> { }, TrySeams.NONE);
    }

    /**
     * What only a check changes in the tries to lift a freeze.
     *
     * @param saving wraps the saving of the player: one that does nothing, or throws
     * @param opening wraps how the player's file is opened: one that hangs
     * @param nanos the clock of the waits and of a look's time; the looks' threads ask it too
     * @param nobodyIsSaved true while a check has it that the server saves no player, whatever its settings say
     */
    record TrySeams(UnaryOperator<Runnable> saving, UnaryOperator<MarkLook.Opener> opening, LongSupplier nanos,
                    BooleanSupplier nobodyIsSaved) {
        /** The plugin's own: nothing changed. */
        static final TrySeams NONE = new TrySeams(UnaryOperator.identity(), UnaryOperator.identity(),
                System::nanoTime, () -> false);
    }

    private final Player login;
    private final Optional<CompanionRecord> imageBefore;
    private final PlayerRecord stored = new PlayerRecord(PlayerRecord.KEY);
    private final PackDraft pack = new PackDraft();
    private final PackDoor door;
    private final Consumer<String> sink;
    private final BoundedLog log;
    private final RecordKeeper.Container container;
    private final Function<byte[], Optional<ItemStack>> decode;
    private final RecordKeeper<ItemStack> keeper;
    private final RecordAtJoin<ItemStack, DemoCompanion> join;
    /** In this login's marks and no other's: each keeper counts its tries from 1. */
    private final byte[] randomOfItsMarks = drawn();
    private final FreezeTries<ItemStack> tries;
    private final StandstillNotice notice = new StandstillNotice();
    private final OmissionNotice omissions = new OmissionNotice();
    /** True if the server saves no player: then only a new login ends a standstill. */
    private final BooleanSupplier nobodyIsSaved;

    /**
     * @param imageBefore what the quit of the login before this one left; empty if there is none
     * @param looks runs what reads the player's file, beside the server's thread
     * @param saving whether the server saves its players, as read at the plugin's start
     */
    LiveRecord(Player login, Optional<CompanionRecord> imageBefore, Executor looks, Seams seams, SavingSetting saving,
               Consumer<String> sink) {
        this.login = login;
        this.imageBefore = imageBefore;
        this.sink = sink;
        this.log = new BoundedLog(sink, LOG_LINES);
        this.door = new PackDoor(pack, seams.bound(), this::kept);
        this.container = seams.through().apply(containerOf(login));
        this.decode = seams.decoding().apply(ItemBytes::read);
        this.keeper = new RecordKeeper<>(container, log, ItemStack::equals);
        PlayerRecord shadow = new PlayerRecord(PlayerRecord.TRIAL);
        this.join = new RecordAtJoin<>(keeper, decode,
                () -> shadow.remove(login.getPersistentDataContainer()), log, "owner " + login.getUniqueId());
        this.tries = triesOf(login, looks, seams.tries());
        this.nobodyIsSaved = () -> saving.isDisabled() || seams.tries().nobodyIsSaved().getAsBoolean();
    }

    private static byte[] drawn() {
        byte[] random = new byte[SavedMark.RANDOM_LENGTH];
        new SecureRandom().nextBytes(random);
        return random;
    }

    private FreezeTries<ItemStack> triesOf(Player player, Executor looks, TrySeams seams) {
        MarkLook look = new MarkLook(randomOfItsMarks,
                seams.opening().apply(SavedPlayer.openerOf(player.getUniqueId())), looks, seams.nanos());
        return new FreezeTries<>(keeper, look, seams.saving().apply(player::saveData), seams.nanos(), log);
    }

    private RecordKeeper.Container containerOf(Player player) {
        return new RecordKeeper.Container() {
            @Override
            public Reading read() {
                return stored.read(player.getPersistentDataContainer());
            }

            @Override
            public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                return stored.build(player.getPersistentDataContainer(), record, door.bound(), markOf(ofTry));
            }

            @Override
            public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                return stored.buildOverWhatCannotBeRead(player.getPersistentDataContainer(), first, door.bound());
            }
        };
    }

    private Optional<SavedMark> markOf(OptionalInt ofTry) {
        return ofTry.isPresent() ? Optional.of(new SavedMark(randomOfItsMarks, ofTry.getAsInt())) : Optional.empty();
    }

    boolean isOf(Player player) {
        return login == player;
    }

    /** The companion of this login, all or nothing: {@link RecordAtJoin#make}. */
    DemoCompanion makes(StoredPackMaker maker, OwnerSeat<PlayerOwner> seat) {
        return join.make(maker.name(), new RecordAtJoin.Maker<>() {
            @Override
            public DemoCompanion withItsKit() {
                return maker.make(seat);
            }

            @Override
            public DemoCompanion asItWent(Restored<ItemStack> items, CompanionRecord record) {
                return maker.makeAsItWent(seat, items, record);
            }

            @Override
            public RecordKeeper.Pack<ItemStack> packOf(DemoCompanion made) {
                return settledPackOf(made);
            }
        });
    }

    /** The companion in memory at a second login, as this login's container has it: {@link RecordAtJoin#goesOn}. */
    MemberMaker.GoneOn goesOnWith(DemoCompanion inMemory, StoredPackMaker maker) {
        boolean asItWas = join.goesOn(maker.name(), imageBefore, new RecordAtJoin.InMemory<>() {
            @Override
            public void becomes(Restored<ItemStack> items, CompanionRecord record) {
                maker.becomes(inMemory, items, record);
            }

            @Override
            public void startsAnew() {
                maker.startsAnew(inMemory);
            }

            @Override
            public RecordKeeper.Pack<ItemStack> packNow() {
                return settledPackOf(inMemory);
            }
        });
        return asItWas ? MemberMaker.GoneOn.asItWas() : new MemberMaker.GoneOn(Optional.of(
                join.takeTheOwnerLine().orElseGet(() -> JoinLines.asAtTheLastSave(maker.name()))), inMemory::dress);
    }

    /** What this login's quit leaves for the next one: {@link RecordKeeper#imageOfTheQuit}. */
    Optional<CompanionRecord> imageOfTheQuit() {
        return keeper.imageOfTheQuit();
    }

    void nobodyCame() {
        join.nobodyCame();
    }

    private RecordKeeper.Pack<ItemStack> settledPackOf(DemoCompanion companion) {
        return pack.forAWrite(companion, login).asPack(true);
    }

    @Override
    public WriteOutcome write(Player player, DemoCompanion companion) {
        return outcomeOf(keeper.compareAndWrite(pack.forAWrite(companion, player).asPack(false)));
    }

    /**
     * Between its two steps a freeze can end or begin, so the answer comes first and the try last: a record that opens
     * is written in the same tick, and one that freezes is tried again in it.
     *
     * @platform.paper freeze-tries: From the demo's own task, once a tick, whatever the companion does; a try saves the
     *     player with Player#saveData, which writes the inventory and the container in one file. Tested in a local
     *     full run at ff9f3a9c (2026-12-27): write_that_throws_freezes and freeze_try_after_each_change pass.
     * @platform.neoforge freeze-tries: PlayerList's saving of one player, from the server's tick event. Not built.
     */
    @Override
    public WriteOutcome writeSettled(Player player, DemoCompanion companion) {
        if (!isOf(player)) {
            // The seat holds another login: this one's record writes nothing, lifts nothing and tries nothing.
            return WriteOutcome.SKIPPED;
        }
        try {
            tries.takeTheAnswer();
            WriteOutcome outcome = outcomeOf(keeper.compareAndWrite(settledPackOf(companion)));
            tellsOfWhatIsInNoRecord(outcome, companion);
            tellsOfThePackThatCouldNotBeRead(companion);
            tries.beginIfDue(() -> settledPackOf(companion));
            return outcome;
        } finally {
            // Also when an Error leaves here: that write began the standstill, and its owner hears so at once.
            tellsThatItStandsStill(companion);
        }
    }

    /**
     * Here, since this runs at each tick whatever the companion does: one that is dead or put away tells it too. A
     * freeze is lifted at the next tick at the earliest, so none ends untold. One that is lifted and begins again
     * within one tick is one uninterrupted standstill, told once.
     */
    private void tellsThatItStandsStill(DemoCompanion companion) {
        try {
            notice.toTell(standstill()).ifPresent(companion::tellOwner);
        } catch (RuntimeException untold) {
            log.once("untold standstill", "the owner could not be told that their companion stands still: " + untold);
        }
    }

    /**
     * At the first tick of a login that came with an empty pack because its record could not be read, or with items of
     * it that could not be read: after the join has surely come, once. Items that could not be read are told here at a
     * second login too; the line of an empty pack at a second login is told after its welcome instead, and has nothing
     * left here. The telling is tried on a tick and again at the next if it throws, so an owner who quits at once may
     * not see it; the log's line stands in any case.
     */
    private void tellsOfThePackThatCouldNotBeRead(DemoCompanion companion) {
        try {
            join.ownerLine().ifPresent(line -> {
                companion.tellOwner(line);
                join.ownerLineTold(); // only after the send succeeded: one that threw is tried at the next tick
            });
        } catch (RuntimeException untold) {
            log.once("untold unreadable",
                    "the owner could not be told what of their saved pack cannot be read: " + untold);
        }
    }

    /** Not while its owner can take nothing out of the pack: they are told of it once they can. */
    private void tellsOfWhatIsInNoRecord(WriteOutcome written, DemoCompanion companion) {
        if (written != WriteOutcome.HELD || companion.pack().movesNothing()) {
            return;
        }
        try {
            omissions.toTell(keeper.leftOut().stream().map(Toolbelt::name).toList(),
                    companion.pack().moves().inDoubt(), companion::tellOwner);
        } catch (RuntimeException untold) {
            log.once("untold omission", "the owner could not be told of what no record can hold: " + untold);
        }
    }

    /** This login is over or its demo is: nobody waits for a look any more. */
    void stopsLooking() {
        tries.stop();
    }

    /** Whether the pack's word is the record; asked through {@link OwnerRecords#isOpen}. */
    boolean isOpen() {
        return keeper.takesIn();
    }

    /** A try has begun, and its answer is not taken yet. */
    boolean aTryIsUnderWay() {
        return keeper.state() == RecordKeeper.State.FROZEN && !keeper.mayBeginATry();
    }

    /**
     * Why the companion stands still: the record is frozen. Not when it is closed: the quit's own hand-over comes after
     * that. Asked through {@link OwnerRecords#standstill}.
     */
    Optional<Standstill> standstill() {
        if (keeper.state() != RecordKeeper.State.FROZEN) {
            return Optional.empty();
        }
        return Optional.of(nobodyIsSaved.getAsBoolean() ? Standstill.playersNotSaved() : Standstill.packNotSaved());
    }

    /**
     * The quit's write, or the stop's; what is surely in no record then goes to the owner before this returns, once,
     * also after a write that threw an Error ({@link LeftOutAtTheQuit}). It leaves the pack, so a second login that
     * goes on with that pack has it no more. What nobody took is named in the log and not tried again here.
     *
     * <p>A limit: if the pack cannot be drawn up for this write, there is nothing to compare with the container.
     * Nothing is written, read back or handed over then, the record stays as the write before left it, and the log says
     * so. Another, LIM-20: with items in doubt nothing is handed over, and the log names what is lost by that.
     *
     * @platform.paper quit-hand-over: In the PlayerQuitEvent handler or at the plugin's stop, before the game saves
     *     the player: a piece goes into the player's inventory (Inventory#addItem) or to their feet. After a write
     *     that threw, the player's PersistentDataContainer is read back once before that. Tested in a local full run at
     *     ff9f3a9c (2026-12-27): the left_out_ checks and second_login_after_a_quit_that_threw_hands_over_once pass.
     *     With items in doubt nothing goes, and the log says what is lost: Tested in GitHub run 116 at 161f8364.
     * @platform.neoforge quit-hand-over: Not built.
     */
    @Override
    public WriteOutcome writeLast(Player player, DemoCompanion companion) {
        RecordKeeper.Pack<ItemStack> last = LeftOutAtTheQuit.drawnUp(() -> settledPackOf(companion),
                why -> log.once("no last pack", why));
        return outcomeOf(LeftOutAtTheQuit.quit(keeper, last, () -> handOverWhatIsInNoRecord(last, companion)));
    }

    /** Its lines go past the bounded log: they are the only word of a piece nobody took, and at most three. */
    private void handOverWhatIsInNoRecord(RecordKeeper.Pack<ItemStack> last, DemoCompanion companion) {
        try {
            LeftOutAtTheQuit.handOver(
                    LeftOutAtTheQuit.after(keeper, last, container::read, decode, ItemStack::equals),
                    companion.pack().moves()::inDoubt, companion::givesUp,
                    (what, pieces) -> sink.accept("at the last write, " + what + ": " + pieces.stream()
                            .map(piece -> piece.getAmount() + " " + Toolbelt.name(piece)).toList()));
        } catch (RuntimeException threw) {
            log.once("hand-over", "handing over what is in no record threw: " + threw);
        }
    }

    private static WriteOutcome outcomeOf(RecordKeeper.Result result) {
        return switch (result) {
            case UNCHANGED, WRITTEN -> WriteOutcome.HELD;
            case NOTHING -> WriteOutcome.SKIPPED;
            case FAILED -> WriteOutcome.FAILED;
        };
    }

    @Override
    public void beginClick() {
        pack.beginClick();
    }

    @Override
    public void beginDrag(DragImage<ItemStack> image) {
        pack.beginDrag(image);
    }

    @Override
    public boolean endClick() {
        return pack.endClick();
    }

    @Override
    public boolean endMove() {
        return pack.endMove();
    }

    /**
     * Nothing comes in unless the record is open. A frozen one refuses with the line of the standstill, and a job's
     * refusal is then not told by itself: the owner hears that line at the tick's end.
     *
     * <p>Then the door's rule 2 (section 10.4 of the page): the whole record is asked, with the bytes nobody here can
     * read and what a newer version keeps in the container. A door that throws takes nothing in: the pack's word is the
     * record.
     */
    @Override
    public String refusal(DemoCompanion companion, List<ItemStack> incoming, List<ItemStack> displaced,
                          CompanionPack.Door.Move move) {
        String why;
        try {
            why = isOpen() ? door.refusal(companion, incoming, displaced, move)
                    : PackDoor.whileNothingIsWritten(companion.name(), incoming);
        } catch (RuntimeException threw) {
            log.once("door", "the pack's door threw; the item is not taken in: " + threw);
            why = "Something went wrong, so that is not taken in.";
        }
        Optional<Standstill> still = standstill();
        if (why != null && still.isPresent()) {
            return still.get().line();
        }
        if (why != null && move == CompanionPack.Door.Move.JOB) {
            door.tellOnce(login, why, untold -> log.once("untold",
                    "the owner could not be told why an item was not taken in: " + untold));
        }
        return why;
    }

    private RecordBound.Kept kept() {
        return RecordBound.Kept.of(keeper.stillUnread(), () -> stored.bytesOutside(login.getPersistentDataContainer()));
    }

    @Override
    public long counted(DemoCompanion companion) {
        return door.counted(companion);
    }

    @Override
    public void boundTo(long bound) {
        door.boundTo(bound);
    }

    @Override
    public int toldByJobs() {
        return door.toldByJobs();
    }
}
