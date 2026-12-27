package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.LeftOutAtTheQuit;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordAtJoin;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.core.Restored;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * The companion's record for one login of its owner, in the way called live ({@link RecordUse#LIVE}): read at the join,
 * written through that login's one {@link RecordKeeper}, and over with that login. What is read, in which order and
 * what a throw leaves is the core's ({@link RecordAtJoin}); this is Paper's side of it, the player's container, the
 * game's items and the pack.
 *
 * <p>Not built yet: a frozen keeper writes nothing more in its login and lets nothing into the pack, but all else goes
 * on beside it.
 *
 * @platform.paper live-record: The record under hallonia:companion in the owner's PersistentDataContainer
 *     (PlayerRecord), read in the PlayerJoinEvent handler before the companion is made, and written at the same moments
 *     as the shadow. Only the checks' demos have it. Tested in local full runs on 2026-12-27: the join_ checks.
 *     Hypothesis: the second_login_ checks have not run on a server yet.
 * @platform.neoforge live-record: A player attachment with a serializer and copyOnDeath, read as the player logs in.
 *     Not built.
 */
final class LiveRecord implements OwnerRecord {
    /** At most this many lines for one login. */
    static final int LOG_LINES = 10;

    /**
     * What only a check changes.
     *
     * @param through wraps the container of each login: one that throws
     * @param decoding wraps how bytes become an item: one that throws, or cannot read what the server can
     * @param bound the bound for the sum
     * @param lines where the lines of the log are copied to
     */
    record Seams(UnaryOperator<RecordKeeper.Container> through,
                 UnaryOperator<Function<byte[], Optional<ItemStack>>> decoding, long bound, Consumer<String> lines) {
        /** The plugin's own: nothing changed. */
        static final Seams NONE = new Seams(UnaryOperator.identity(), UnaryOperator.identity(), RecordBound.BYTES,
                line -> { });
    }

    private final Player login;
    private final Optional<CompanionRecord> imageBefore;
    private final PlayerRecord stored = new PlayerRecord(PlayerRecord.KEY);
    private final PackDraft pack = new PackDraft();
    private final PackDoor door;
    private final BoundedLog log;
    private final RecordKeeper.Container container;
    private final Function<byte[], Optional<ItemStack>> decode;
    private final RecordKeeper<ItemStack> keeper;
    private final RecordAtJoin<ItemStack, DemoCompanion> join;

    /** @param imageBefore what the quit of the login before this one left; empty if there is none */
    LiveRecord(Player login, Optional<CompanionRecord> imageBefore, Seams seams, Consumer<String> sink) {
        this.login = login;
        this.imageBefore = imageBefore;
        this.log = new BoundedLog(sink, LOG_LINES);
        this.door = new PackDoor(pack, seams.bound(), this::kept);
        this.container = seams.through().apply(containerOf(login));
        this.decode = seams.decoding().apply(ItemBytes::read);
        this.keeper = new RecordKeeper<>(container, log, ItemStack::equals);
        PlayerRecord shadow = new PlayerRecord(PlayerRecord.TRIAL);
        this.join = new RecordAtJoin<>(keeper, decode,
                () -> shadow.remove(login.getPersistentDataContainer()), log);
    }

    private RecordKeeper.Container containerOf(Player player) {
        return new RecordKeeper.Container() {
            @Override
            public Reading read() {
                return stored.read(player.getPersistentDataContainer());
            }

            /** The mark of a try goes into the container with the lifting of a freeze, which is not built yet. */
            @Override
            public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                return stored.build(player.getPersistentDataContainer(), record, door.bound());
            }
        };
    }

    boolean isOf(Player player) {
        return login == player;
    }

    /** The companion of this login, all or nothing: {@link RecordAtJoin#make}. */
    DemoCompanion makes(CompanionMaker maker, OwnerSeat<PlayerOwner> seat) {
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
    MemberMaker.GoneOn goesOnWith(DemoCompanion inMemory, CompanionMaker maker) {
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
        return asItWas ? MemberMaker.GoneOn.asItWas()
                : new MemberMaker.GoneOn(Optional.of(JoinLines.asAtTheLastSave(maker.name())), inMemory::dress);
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

    @Override
    public WriteOutcome writeSettled(Player player, DemoCompanion companion) {
        return outcomeOf(keeper.compareAndWrite(settledPackOf(companion)));
    }

    /**
     * The quit's write; after one that threw, an Error too, what is surely in no record goes to the owner before this
     * returns. After a good one a piece with no row in the record stays in the pack: that hand-over is slice 7's.
     *
     * @platform.paper quit-hand-over: In the PlayerQuitEvent handler the player's PersistentDataContainer is read back
     *     once, and a piece goes into the player's inventory (Inventory#addItem) or to their feet, before the game
     *     saves the player. Hypothesis: second_login_after_a_quit_that_threw_hands_over_once has not run on a server
     *     yet.
     * @platform.neoforge quit-hand-over: Not built.
     */
    @Override
    public WriteOutcome writeLast(Player player, DemoCompanion companion) {
        RecordKeeper.Pack<ItemStack> last = settledPackOf(companion);
        boolean writes = keeper.state() == RecordKeeper.State.OPEN || keeper.state() == RecordKeeper.State.FROZEN;
        try {
            return outcomeOf(keeper.quit(last));
        } finally {
            if (writes && keeper.imageOfTheQuit().isEmpty()) {
                handOverWhatIsInNoRecord(last, companion);
            }
        }
    }

    private void handOverWhatIsInNoRecord(RecordKeeper.Pack<ItemStack> last, DemoCompanion companion) {
        try {
            LeftOutAtTheQuit.Answer<ItemStack> leftOut =
                    LeftOutAtTheQuit.of(keeper, last, container::read, decode, ItemStack::equals);
            sayWhatStays(leftOut.keptBack(), leftOut.why());
            List<ItemStack> notGiven = new ArrayList<>();
            for (ItemStack piece : leftOut.goes()) {
                if (!givenUp(companion, piece)) {
                    notGiven.add(piece);
                }
            }
            sayWhatStays(notGiven, "it is not sure that the owner or the ground took them");
        } catch (RuntimeException threw) {
            log.once("hand-over", "handing over what is in no record threw: " + threw);
        }
    }

    /** One that throws keeps none of the others back. */
    private static boolean givenUp(DemoCompanion companion, ItemStack piece) {
        try {
            return companion.givesUp(piece);
        } catch (RuntimeException threw) {
            return false;
        }
    }

    private void sayWhatStays(List<ItemStack> pieces, String why) {
        if (!pieces.isEmpty()) {
            log.once(why, "the quit's last write threw, and these pieces, in no record, were not handed over: "
                    + pieces.stream().map(piece -> piece.getAmount() + " " + Toolbelt.name(piece)).toList() + ": "
                    + why);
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
     * Nothing comes in unless the keeper is open. That refuses a frozen one too, with the line of a closed one: a line
     * of its own, and what else stands still in a freeze, come with its lifting (slice 6).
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
            why = keeper.takesIn() ? door.refusal(companion, incoming, displaced, move)
                    : PackDoor.whileNothingIsWritten(companion.name(), incoming);
        } catch (RuntimeException threw) {
            log.once("door", "the pack's door threw; the item is not taken in: " + threw);
            why = "Something went wrong, so that is not taken in.";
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
