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
    private boolean unreadable;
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
                return unreadable ? Reading.unreadable("newer") : held == null ? Reading.missing() : Reading.of(held);
            }

            @Override
            public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                return new RecordKeeper.Built(new CompanionRecord.Written(List.of(), 0L, true), () -> set(record));
            }
        }, log, String::equals);
        return new RecordAtJoin<>(keeper, raw -> decode.apply(raw), this::deleteShadow, log);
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

    @Test
    void aRecordThatCannotBeReadMakesNobodyAndIsLeftAsItIs() {
        unreadable = true;
        StaysAway away = assertThrows(StaysAway.class, () -> login().make("Wren", maker));
        assertAll(
                () -> assertEquals(JoinLines.cannotReadWhatTheyCarry("Wren"), away.ownerLine()),
                () -> assertNull(maker.asked, "the maker was asked"),
                () -> assertEquals(State.CLOSED, keeper.state()),
                () -> assertEquals(0, sets, "records set"),
                () -> assertEquals(0, deleted, "shadows deleted"));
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

    @Test
    void aSecondLoginOnARecordThatCannotBeReadLeavesTheMemoryUnusedAndTheRecordAsItIs() {
        held = STAGED;
        unreadable = true;
        StaysAway away = assertThrows(StaysAway.class,
                () -> login().goesOn("Wren", Optional.of(STAGED), inMemory));
        assertAll(
                () -> assertEquals(JoinLines.cannotReadWhatTheyCarry("Wren"), away.ownerLine()),
                () -> assertNull(inMemory.asked, "the companion was asked"),
                () -> assertEquals(State.CLOSED, keeper.state()),
                () -> assertEquals(0, sets, "records set"),
                () -> assertEquals(0, deleted, "shadows deleted"));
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
}
