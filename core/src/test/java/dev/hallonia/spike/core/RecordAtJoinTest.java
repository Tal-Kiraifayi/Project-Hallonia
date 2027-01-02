package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RecordKeeper.State;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 10.2: "what the reading gives" and "all or nothing at a join", steps 1
 * to 5. The companion here is only a text, which names how it was made and what it has.
 */
class RecordAtJoinTest {
    private static final CompanionRecord KIT = holding(Map.of(0, bytes("sword")));
    private static final CompanionRecord NOTHING = holding(Map.of());
    private static final CompanionRecord STAGED = holding(Map.of(3, bytes("ruby"), 7, bytes("bread")));

    /** The container of one owner, which outlives a login: what it holds, null for no record. */
    private CompanionRecord held;
    /** What the container holds that cannot be read; null: nothing of the kind. */
    private Reading cannotBeRead;
    /** What was set aside when the first record went over one that cannot be read; null: nothing. */
    private Reading setAside;
    private boolean readThrows;
    private boolean setThrowsBefore;
    private boolean setThrowsAfter;
    private int sets;

    private boolean deletingThrows;
    private int deleted;
    private final List<String> said = new ArrayList<>();
    private Function<byte[], Optional<String>> decode = raw -> Optional.of(text(raw));

    private RecordKeeper<String> keeper;

    /** The maker of the platform; what it throws, and the state the keeper is in as it is asked. */
    private final class Maker implements RecordAtJoin.Maker<String, String> {
        private boolean throwing;
        private State asked;

        @Override
        public String withItsKit() {
            return made("kit");
        }

        @Override
        public String asItWent(Restored<String> items, CompanionRecord record) {
            return made("as it went " + items.slots() + " food " + record.food());
        }

        private String made(String what) {
            asked = keeper.state();
            if (throwing) {
                throw new IllegalStateException("maker");
            }
            return what;
        }

        @Override
        public RecordKeeper.Pack<String> packOf(String made) {
            return pack(KIT);
        }
    }

    private final Maker maker = new Maker();

    /** A login, with a keeper of its own. */
    private RecordAtJoin<String, String> login() {
        BoundedLog log = new BoundedLog(said::add, 10);
        keeper = new RecordKeeper<>(new RecordKeeper.Container() {
            @Override
            public Reading read() {
                if (readThrows) {
                    throw new IllegalStateException("read");
                }
                return cannotBeRead != null ? cannotBeRead
                        : held == null ? Reading.missing() : Reading.of(held);
            }

            @Override
            public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                return new RecordKeeper.Built(new CompanionRecord.Written(List.of(), 0L, true), () -> set(record));
            }

            @Override
            public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                Reading old = cannotBeRead;
                CompanionRecord.Written written = new CompanionRecord.Written(List.of(), 0L, true);
                return new RecordKeeper.SetAside(new RecordKeeper.Built(written, () -> {
                    set(first);
                    setAside = old;
                    cannotBeRead = null;
                }), () -> "set aside under a key of its own");
            }
        }, log, String::equals);
        return new RecordAtJoin<>(keeper, raw -> decode.apply(raw), this::deleteShadow, log, "owner 42");
    }

    private void set(CompanionRecord record) {
        if (setThrowsBefore) {
            throw new IllegalStateException("not taken");
        }
        held = record;
        sets++;
        if (setThrowsAfter) {
            throw new IllegalStateException("taken, then thrown");
        }
    }

    private void deleteShadow() {
        if (deletingThrows) {
            throw new IllegalStateException("delete");
        }
        deleted++;
    }

    private static byte[] bytes(String item) {
        return item.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(byte[] raw) {
        return new String(raw, StandardCharsets.UTF_8);
    }

    private static CompanionRecord holding(Map<Integer, byte[]> slots) {
        return new CompanionRecord(slots, List.of(), List.of(), 7, 0.0, OptionalDouble.empty());
    }

    private static RecordKeeper.Pack<String> pack(CompanionRecord asRecord) {
        return new RecordKeeper.Pack<>(asRecord, List.of(), place -> "heavy", true);
    }

    @Test
    void anOwnerWithNoRecordGetsTheKitAndTheFirstRecordInTheSameCall() {
        assertEquals("kit", login().make("Wren", maker));
        assertAll(
                () -> assertEquals(KIT, held),
                () -> assertEquals(State.NEW, maker.asked, "the keeper as the kit is made"),
                () -> assertEquals(State.OPEN, keeper.state()));
    }

    @Test
    void theNextLoginBringsTheKitOfTheFirstAndGivesNone() {
        login().make("Wren", maker);
        assertEquals("as it went {0=sword} food 7", login().make("Wren", maker));
        assertEquals(1, sets, "records set");
    }

    @Test
    void anEmptyRecordGivesNoKit() {
        held = NOTHING;
        assertEquals("as it went {} food 7", login().make("Wren", maker));
        assertAll(() -> assertEquals(0, sets, "records set"), () -> assertEquals(State.OPEN, keeper.state()));
    }

    @Test
    void theKeeperOpensOnlyOnceThePackIsWhole() {
        held = STAGED;
        assertEquals("as it went {3=ruby, 7=bread} food 7", login().make("Wren", maker));
        assertAll(
                () -> assertEquals(State.NEW, maker.asked, "the keeper as the pack is made"),
                () -> assertEquals(State.OPEN, keeper.state()),
                () -> assertEquals(0, sets, "records set"));
    }

    private static final Reading NEWER = Reading.newer("format 99, this version reads up to 1", 99);
    private static final Reading NOT_OURS = Reading.unreadable("no format number");

    /** The ruling of 2026-12-27: a pack error never keeps the companion away. No kit: a record is there. */
    @Test
    void aRecordThatCannotBeReadComesWithAnEmptyPackAndNoKitAndTheFirstRecordSetOverIt() {
        cannotBeRead = NEWER;
        assertEquals("as it went {} food 20", login().make("Wren", maker));
        assertAll(
                () -> assertEquals(State.NEW, maker.asked, "the keeper as the pack is made"),
                () -> assertEquals(State.OPEN, keeper.state()),
                () -> assertEquals(KIT, held, "the record of the pack the maker reports is set"),
                () -> assertSame(NEWER, setAside, "the old bytes were set aside by the same set"),
                () -> assertEquals(1, sets, "records set"),
                () -> assertEquals(1, deleted, "shadows deleted"));
    }

    @Test
    void theOwnerAndTheLogAreToldOfANewerFormatOnceInTheWordsOfItsCause() {
        cannotBeRead = NEWER;
        RecordAtJoin<String, String> join = login();
        join.make("Wren", maker);
        assertAll(
                () -> assertEquals(Optional.of("Wren's saved pack can't be read: it was saved by a newer version of"
                        + " the server. That isn't supported, so they came with an empty pack."),
                        join.takeTheOwnerLine()),
                () -> assertEquals(Optional.empty(), join.takeTheOwnerLine(), "once"),
                () -> assertEquals(Optional.of(KnownError.NEWER_FORMAT), join.takeTheError()),
                () -> assertEquals(Optional.empty(), join.takeTheError(), "once"),
                () -> assertEquals(List.of("the saved pack of owner 42 cannot be read, and the companion came with an"
                        + " empty pack and no kit: reason newer-format, format found 99, format known 1; the old bytes"
                        + " are set aside under a key of its own", KnownError.NEWER_FORMAT.line()), said));
    }

    @Test
    void aRecordNotOfOurShapeIsToldInItsOwnWordsWithNoFormatFound() {
        cannotBeRead = NOT_OURS;
        RecordAtJoin<String, String> join = login();
        join.make("Wren", maker);
        assertAll(
                () -> assertEquals(Optional.of("Wren's saved pack can't be read: it is not in a form this version of"
                        + " the server knows. That isn't supported, so they came with an empty pack."),
                        join.takeTheOwnerLine()),
                () -> assertEquals(2, said.size()),
                () -> assertEquals(KnownError.NOT_OUR_SHAPE.line(), said.getLast()),
                () -> assertTrue(said.getFirst().contains("reason not-our-shape, format found none, format known 1;"),
                        said.getFirst()));
    }

    @Test
    void noOneIsToldOfAPackThatWasReadOrMissing() {
        held = STAGED;
        RecordAtJoin<String, String> join = login();
        join.make("Wren", maker);
        assertAll(() -> assertEquals(Optional.empty(), join.takeTheOwnerLine()), () -> assertEquals(List.of(), said));
    }

    @Test
    void theNextLoginAfterARecordThatCannotBeReadReadsTheNewPackAndIsToldNothing() {
        cannotBeRead = NEWER;
        login().make("Wren", maker);
        keeper.quit(pack(STAGED));
        RecordAtJoin<String, String> next = login();
        assertEquals("as it went {3=ruby, 7=bread} food 7", next.make("Wren", maker));
        assertAll(() -> assertEquals(Optional.empty(), next.takeTheOwnerLine()),
                () -> assertEquals(2, said.size(), "the first login's two lines: " + said));
    }

    /** All or nothing: nothing is set over it before the maker has made the companion, and a throw leaves it so. */
    @Test
    void aMakerThatThrowsOverARecordThatCannotBeReadLeavesItAsItIsAndTellsNobody() {
        cannotBeRead = NEWER;
        maker.throwing = true;
        RecordAtJoin<String, String> join = login();
        assertThrows(IllegalStateException.class, () -> join.make("Wren", maker));
        join.nobodyCame();
        assertAll(
                () -> assertEquals(State.CLOSED, keeper.state()),
                () -> assertSame(NEWER, cannotBeRead),
                () -> assertNull(setAside),
                () -> assertEquals(0, sets, "records set"),
                () -> assertEquals(Optional.empty(), join.takeTheOwnerLine()),
                () -> assertEquals(List.of(), said));
    }

    @Test
    void aFirstRecordOverARecordThatCannotBeReadThatThrowsLeavesItAsItIsAndTheNextLoginReadsAgain() {
        cannotBeRead = NEWER;
        setThrowsBefore = true;
        assertThrows(IllegalStateException.class, () -> login().make("Wren", maker));
        assertAll(() -> assertSame(NEWER, cannotBeRead), () -> assertNull(setAside), () -> assertEquals(State.CLOSED,
                keeper.state()));
        setThrowsBefore = false;
        assertEquals("as it went {} food 20", login().make("Wren", maker));
        assertSame(NEWER, setAside);
    }

    /** Never taken for a record that is missing: no kit, nothing written, and the next login reads again. */
    @Test
    void aReadingThatThrowsMakesNobodyAndTheNextLoginReadsAgain() {
        held = STAGED;
        readThrows = true;
        assertThrows(IllegalStateException.class, () -> login().make("Wren", maker));
        assertAll(() -> assertNull(maker.asked, "the maker was asked"), () -> assertSame(STAGED, held));
        readThrows = false;
        assertEquals("as it went {3=ruby, 7=bread} food 7", login().make("Wren", maker));
    }

    @Test
    void aDecodingOrAPlacingThatThrowsLeavesTheKeeperUnopenedAndTheRecordAsItWas() {
        held = STAGED;
        decode = raw -> {
            throw new IllegalStateException("decode");
        };
        assertThrows(IllegalStateException.class, () -> login().make("Wren", maker));
        assertEquals(State.NEW, keeper.state(), "after the decoding threw");
        decode = raw -> Optional.of(text(raw));
        maker.throwing = true;
        RecordAtJoin<String, String> join = login();
        assertThrows(IllegalStateException.class, () -> join.make("Wren", maker));
        assertEquals(State.NEW, keeper.state(), "after the placing threw");
        join.nobodyCame();
        keeper.quit(pack(NOTHING));
        assertAll(() -> assertEquals(State.CLOSED, keeper.state()), () -> assertSame(STAGED, held));
    }

    @Test
    void aFirstRecordThatThrowsGivesTheKitOnceWhetherItTookOrNot() {
        setThrowsBefore = true;
        assertThrows(IllegalStateException.class, () -> login().make("Wren", maker));
        assertNull(held);
        setThrowsBefore = false;
        setThrowsAfter = true;
        assertThrows(IllegalStateException.class, () -> login().make("Wren", maker));
        assertEquals(KIT, held);
        setThrowsAfter = false;
        assertEquals("as it went {0=sword} food 7", login().make("Wren", maker));
    }

    /** Step 6: the seat, the body or the welcome threw after the keeper had opened. */
    @Test
    void aJoinThatMadeNobodyAfterTheOpeningWritesNothingAnyMore() {
        held = STAGED;
        RecordAtJoin<String, String> join = login();
        join.make("Wren", maker);
        join.nobodyCame();
        keeper.quit(pack(NOTHING));
        assertAll(() -> assertEquals(State.CLOSED, keeper.state()), () -> assertSame(STAGED, held));
    }

    @Test
    void theShadowIsDeletedOnceTheKeeperIsOpenAndAThrowOfThatChangesNothing() {
        login().make("Wren", maker);
        assertEquals(1, deleted);
        deletingThrows = true;
        assertEquals("as it went {0=sword} food 7", login().make("Wren", maker));
        assertAll(
                () -> assertEquals(State.OPEN, keeper.state()),
                () -> assertEquals(List.of("the record's shadow could not be deleted; the next join tries again: "
                        + "java.lang.IllegalStateException: delete"), said));
    }

    // A second login: section 10.2, the second table. The companion in memory is what its pack came to.

    /** The companion in memory; what it is made into, and the keeper's state as it is asked. */
    private final class InMemory implements RecordAtJoin.InMemory<String> {
        private String has = "memory";
        private boolean throwing;
        private State asked;

        @Override
        public void becomes(Restored<String> items, CompanionRecord record) {
            is("as it went " + items.slots() + " food " + record.food());
        }

        @Override
        public void startsAnew() {
            is("kit");
        }

        private void is(String now) {
            asked = keeper.state();
            has = now;
            if (throwing) {
                throw new IllegalStateException("half done");
            }
        }

        @Override
        public RecordKeeper.Pack<String> packNow() {
            return pack(KIT);
        }
    }

    private final InMemory inMemory = new InMemory();

    @Test
    void aSecondLoginOnTheContainerTheQuitLeftGoesOnWithTheMemoryAndWritesNothing() {
        held = STAGED;
        assertTrue(login().goesOn("Wren", Optional.of(STAGED.copy()), inMemory));
        assertAll(
                () -> assertEquals("memory", inMemory.has),
                () -> assertEquals(State.OPEN, keeper.state()),
                () -> assertEquals(0, sets, "records set"),
                () -> assertEquals(1, deleted, "shadows deleted"));
    }

    /** The ruling: what this server could read now, and could not before, is not in the memory and stays unread. */
    @Test
    void aSecondLoginOnTheSameContainerKeepsTheRecordsOwnUnreadPieces() {
        CompanionRecord.Unread ruby = new CompanionRecord.Unread(4, bytes("ruby"));
        held = STAGED.withUnread(List.of(ruby));
        assertTrue(login().goesOn("Wren", Optional.of(held.copy()), inMemory));
        assertEquals(List.of(ruby), keeper.stillUnread());
    }

    @Test
    void aSecondLoginOnAnotherContainerOrWithNoImageIsMadeAsTheRecordSays() {
        for (Optional<CompanionRecord> image : List.of(Optional.of(KIT), Optional.<CompanionRecord>empty())) {
            held = STAGED;
            inMemory.has = "memory";
            assertFalse(login().goesOn("Wren", image, inMemory));
            assertAll(
                    () -> assertEquals("as it went {3=ruby, 7=bread} food 7", inMemory.has),
                    () -> assertEquals(State.NEW, inMemory.asked, "the keeper as the pack is made"),
                    () -> assertEquals(State.OPEN, keeper.state()),
                    () -> assertEquals(0, sets, "records set"));
        }
    }

    @Test
    void aSecondLoginOnAContainerWithNoRecordGetsOneKitAndTheFirstRecord() {
        assertFalse(login().goesOn("Wren", Optional.of(STAGED), inMemory));
        assertAll(
                () -> assertEquals("kit", inMemory.has),
                () -> assertEquals(KIT, held),
                () -> assertEquals(1, sets, "records set"),
                () -> assertEquals(State.OPEN, keeper.state()));
    }

    /** The memory takes the place of what it had with an empty pack, as for a record that says so; no kit. */
    @Test
    void aSecondLoginOnARecordThatCannotBeReadHasAnEmptyPackAndTheFirstRecordSetOverIt() {
        held = STAGED;
        cannotBeRead = NEWER;
        RecordAtJoin<String, String> join = login();
        assertFalse(join.goesOn("Wren", Optional.of(STAGED), inMemory));
        assertAll(
                () -> assertEquals("as it went {} food 20", inMemory.has),
                () -> assertEquals(State.NEW, inMemory.asked, "the keeper as the pack is made"),
                () -> assertEquals(State.OPEN, keeper.state()),
                () -> assertEquals(KIT, held),
                () -> assertSame(NEWER, setAside),
                () -> assertEquals(Optional.of("Wren's saved pack can't be read: it was saved by a newer version of"
                        + " the server. That isn't supported, so they came with an empty pack."),
                        join.takeTheOwnerLine()),
                () -> assertEquals(2, said.size()),
                () -> assertEquals(KnownError.NEWER_FORMAT.line(), said.getLast()));
    }

    @Test
    void aSecondLoginThatThrowsBeforeTheOpeningWritesNothingAndTheNextOneReadsAgain() {
        held = STAGED;
        inMemory.throwing = true;
        RecordAtJoin<String, String> join = login();
        assertThrows(IllegalStateException.class, () -> join.goesOn("Wren", Optional.empty(), inMemory));
        assertEquals(State.NEW, keeper.state(), "half done, and not opened");
        join.nobodyCame();
        keeper.quit(pack(NOTHING));
        assertAll(() -> assertEquals(State.CLOSED, keeper.state()), () -> assertSame(STAGED, held));
        assertEquals("as it went {3=ruby, 7=bread} food 7", login().make("Wren", maker), "the third login");
    }

    @Test
    void aSecondLoginWhoseFirstRecordThrewClosesTheKeeper() {
        setThrowsAfter = true;
        assertThrows(IllegalStateException.class, () -> login().goesOn("Wren", Optional.empty(), inMemory));
        assertAll(() -> assertEquals(State.CLOSED, keeper.state()), () -> assertEquals(KIT, held));
    }

    // Items of the record that this server cannot read: they are kept, and the owner and the log are told, once.

    private static final String UNREAD_ONE = JoinLines.cannotReadSomeOfWhatTheyCarry(1);

    private void oneOfTheTwoCannotBeRead() {
        held = STAGED;
        decode = raw -> text(raw).equals("ruby") ? Optional.empty() : Optional.of(text(raw));
    }

    @Test
    void anItemThatCannotBeReadIsToldToTheOwnerOnceAndToTheLogOnce() {
        oneOfTheTwoCannotBeRead();
        RecordAtJoin<String, String> join = login();
        assertEquals("as it went {7=bread} food 7", join.make("Wren", maker));
        assertAll(
                () -> assertEquals(Optional.of(UNREAD_ONE), join.ownerLine()),
                () -> assertEquals(Optional.of(UNREAD_ONE), join.ownerLine(), "kept until the send succeeded"),
                () -> assertEquals(List.of(JoinLines.unreadItemsForTheLog(1, "owner 42")), said));
        join.ownerLineTold();
        assertAll(() -> assertEquals(Optional.empty(), join.ownerLine()),
                () -> assertEquals(Optional.empty(), join.takeTheOwnerLine()));
    }

    @Test
    void everyItemReadBringsNoLineAndNoLogLine() {
        held = STAGED;
        RecordAtJoin<String, String> join = login();
        join.make("Wren", maker);
        assertAll(() -> assertEquals(Optional.empty(), join.ownerLine()), () -> assertEquals(List.of(), said));
    }

    @Test
    void theNextLoginOfTheSameRecordIsToldOnceAgain() {
        oneOfTheTwoCannotBeRead();
        RecordAtJoin<String, String> first = login();
        first.make("Wren", maker);
        keeper.quit(pack(holding(Map.of(7, bytes("bread")))));
        RecordAtJoin<String, String> next = login();
        next.make("Wren", maker);
        assertAll(() -> assertEquals(Optional.of(UNREAD_ONE), next.ownerLine()), () -> assertEquals(2, said.size()));
    }

    @Test
    void aSecondLoginOnTheContainerTheQuitLeftIsToldOfTheRecordsUnreadItems() {
        CompanionRecord.Unread ruby = new CompanionRecord.Unread(4, bytes("ruby"));
        held = STAGED.withUnread(List.of(ruby));
        RecordAtJoin<String, String> join = login();
        assertTrue(join.goesOn("Wren", Optional.of(held.copy()), inMemory));
        assertAll(() -> assertEquals(Optional.of(UNREAD_ONE), join.ownerLine()),
                () -> assertEquals(List.of(JoinLines.unreadItemsForTheLog(1, "owner 42")), said));
    }

    @Test
    void aSecondLoginMadeAsTheRecordSaysIsToldOfTheItemsItCannotReadNow() {
        oneOfTheTwoCannotBeRead();
        RecordAtJoin<String, String> join = login();
        assertFalse(join.goesOn("Wren", Optional.empty(), inMemory));
        assertAll(() -> assertEquals(Optional.of(UNREAD_ONE), join.ownerLine()),
                () -> assertEquals(Optional.empty(), join.takeTheOwnerLine(), "the join's own line is another"),
                () -> assertEquals(1, said.size()));
    }
}
