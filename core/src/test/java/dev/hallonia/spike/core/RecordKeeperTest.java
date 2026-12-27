package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RecordKeeper.Result;
import dev.hallonia.spike.core.RecordKeeper.State;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Expectations: the stored-record page. The states and what moves them are the table of section 10.6; what is read and
 * written is that of sections 10.2 (what the reading gives, all or nothing at a join) and 10.3; the base and the freeze
 * are section 3's. Each expected value is worked out from there. A pair the page has no answer for is REFUSED.
 */
class RecordKeeperTest {
    private static final CompanionRecord KIT = pack(Map.of(0, "sword"));
    private static final CompanionRecord CHANGED = pack(Map.of(0, "sword", 1, "bread"));
    private static final int NEWER_FORMAT = 99;

    /** A piece whose bytes cannot be made; its form with bytes is "X" too. */
    private static final String X = "X";
    private static final String HEAVY = "heavy";

    /** When a write throws: in the building, or in the set, before the container took the record or after. */
    private enum Throwing { NEVER, IN_THE_BUILDING, BEFORE_IT_TOOK, AFTER_IT_TOOK, AN_ERROR }

    /** One player's container, which outlives a login. */
    private static final class PlayersContainer implements RecordKeeper.Container {
        private static final Runnable NOTHING = () -> { };

        final MapRecordStore store = new MapRecordStore();
        boolean there;
        boolean readThrows;
        Throwing writes = Throwing.NEVER;
        /** Writes asked for, those that threw too, and records the container took. */
        int asked;
        int taken;
        /** What calls back from inside a step, once each. */
        Runnable inRead = NOTHING;
        Runnable inBuild = NOTHING;
        Runnable inSet = NOTHING;
        /** The number each write asked for came with, in their order. */
        final List<OptionalInt> numbers = new ArrayList<>();
        /** The number in the container, and the one the last save that worked put into the player's file. */
        OptionalInt mark = OptionalInt.empty();
        OptionalInt markInTheFile = OptionalInt.empty();

        @Override
        public Reading read() {
            Runnable callback = inRead;
            inRead = NOTHING;
            callback.run();
            if (readThrows) {
                throw new IllegalStateException("cannot read");
            }
            return there ? CompanionRecord.read(store) : Reading.missing();
        }

        @Override
        public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
            asked++;
            numbers.add(ofTry);
            Throwing now = writes;
            Runnable callback = inBuild;
            inBuild = NOTHING;
            callback.run();
            if (now == Throwing.IN_THE_BUILDING) {
                throw new IllegalStateException("not built");
            }
            CompanionRecord.Written written = record.write(new MapRecordStore());
            return new RecordKeeper.Built(written, () -> set(record, ofTry));
        }

        private void set(CompanionRecord record, OptionalInt ofTry) {
            Throwing now = writes;
            Runnable callback = inSet;
            inSet = NOTHING;
            callback.run();
            if (now == Throwing.AN_ERROR) {
                throw new OutOfMemoryError("as section 3 names it");
            }
            if (now == Throwing.BEFORE_IT_TOOK) {
                throw new IllegalStateException("not taken");
            }
            holds(record);
            taken++;
            mark = ofTry;
            if (now == Throwing.AFTER_IT_TOOK) {
                throw new IllegalStateException("taken, then thrown");
            }
        }

        /** The game saves the player, by itself or for a try. */
        void save() {
            markInTheFile = mark;
        }

        void holds(CompanionRecord record) {
            record.write(store);
            there = true;
        }

        void holdsANewerRecord() {
            store.putInteger("format", NEWER_FORMAT);
            there = true;
        }

        CompanionRecord held() {
            return CompanionRecord.read(store).record();
        }
    }

    /** The events of the table, each as the calls that bring it about. */
    private enum Event {
        UNREADABLE {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                container.holdsANewerRecord();
                keeper.read();
            }
        },
        MISSING_AND_THE_FIRST_SET {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                keeper.read();
                keeper.openWithFirst(now(KIT));
            }
        },
        FOUND_AND_THE_PACK_WHOLE {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                container.holds(KIT);
                keeper.open(restored(keeper.read().record()));
            }
        },
        FOUND_AS_THE_QUIT_LEFT_IT {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                container.holds(KIT);
                keeper.read();
                keeper.openOnThePackInMemory();
            }
        },
        THE_JOIN_THROWS {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                keeper.joinThrew();
            }
        },
        A_GOOD_WRITE {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                keeper.compareAndWrite(now(CHANGED));
            }
        },
        A_WRITE_THROWS {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                container.writes = Throwing.BEFORE_IT_TOOK;
                keeper.compareAndWrite(now(CHANGED));
            }
        },
        A_GOOD_MENDED_WRITE {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                keeper.mend(now(CHANGED));
            }
        },
        A_MENDED_WRITE_THROWS {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                container.writes = Throwing.BEFORE_IT_TOOK;
                keeper.mend(now(CHANGED));
            }
        },
        THE_MARK_FOUND {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                keeper.markFound(aTryOf(keeper));
            }
        },
        THE_MARK_NOT_FOUND {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                keeper.markNotFound(aTryOf(keeper));
            }
        },
        QUIT_OR_STOP {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                keeper.quit(now(CHANGED));
            }
        };

        abstract void happen(RecordKeeper<String> keeper, PlayersContainer container);

        /** A try begun now if the keeper is frozen; elsewhere there is none, and an answer names the first. */
        private static int aTryOf(RecordKeeper<String> keeper) {
            return keeper.state() == State.FROZEN ? keeper.mend(now(CHANGED)).orElseThrow() : 1;
        }
    }

    private final List<String> said = new ArrayList<>();
    private final PlayersContainer container = new PlayersContainer();

    /** What calls back from inside the log, once. */
    private Runnable whenSaid = () -> { };

    private RecordKeeper<String> login() {
        return new RecordKeeper<>(container, new BoundedLog(this::say, 10), String::equals);
    }

    private void say(String line) {
        said.add(line);
        Runnable callback = whenSaid;
        whenSaid = () -> { };
        callback.run();
    }

    /** The pack as this record, with these pieces whose bytes cannot be made; what is too big for an array is HEAVY. */
    private static RecordKeeper.Pack<String> now(CompanionRecord asRecord, String... withoutBytes) {
        return new RecordKeeper.Pack<>(asRecord, List.of(withoutBytes), place -> HEAVY);
    }

    /** A keeper brought to this state from an owner with no record. */
    private RecordKeeper<String> keeperIn(State state) {
        RecordKeeper<String> keeper = login();
        if (state != State.NEW) {
            keeper.read();
            keeper.openWithFirst(now(KIT));
        }
        if (state == State.FROZEN) {
            container.writes = Throwing.BEFORE_IT_TOOK;
            keeper.compareAndWrite(now(CHANGED));
            container.writes = Throwing.NEVER;
        }
        if (state == State.CLOSED) {
            keeper.quit(now(KIT));
        }
        assertEquals(state, keeper.state(), "the state the case starts from");
        container.asked = 0;
        container.taken = 0;
        return keeper;
    }

    private static byte[] bytes(String item) {
        return item.getBytes(StandardCharsets.UTF_8);
    }

    private static CompanionRecord pack(Map<Integer, String> slots, String... beside) {
        Map<Integer, byte[]> encoded = new TreeMap<>();
        slots.forEach((slot, item) -> encoded.put(slot, bytes(item)));
        return new CompanionRecord(encoded, List.of(beside).stream().map(RecordKeeperTest::bytes).toList(), List.of(),
                20, 5.0, OptionalDouble.empty());
    }

    /** What the record comes to on a server that can read everything. */
    private static Restored<String> restored(CompanionRecord record) {
        return Restored.of(record, raw -> Optional.of(new String(raw, StandardCharsets.UTF_8)));
    }

    // The table: every state with every event, 48 pairs. "asked" is how often the container is asked to write.

    @ParameterizedTest(name = "{0} and {1}: {2}, asked to write {3} times")
    @CsvSource(textBlock = """
            NEW,    UNREADABLE,                CLOSED,  0
            NEW,    MISSING_AND_THE_FIRST_SET, OPEN,    1
            NEW,    FOUND_AND_THE_PACK_WHOLE,  OPEN,    0
            NEW,    FOUND_AS_THE_QUIT_LEFT_IT, OPEN,    0
            NEW,    THE_JOIN_THROWS,           CLOSED,  0
            NEW,    A_GOOD_WRITE,              REFUSED, 0
            NEW,    A_WRITE_THROWS,            REFUSED, 0
            NEW,    A_GOOD_MENDED_WRITE,       REFUSED, 0
            NEW,    A_MENDED_WRITE_THROWS,     REFUSED, 0
            NEW,    THE_MARK_FOUND,            NEW,     0
            NEW,    THE_MARK_NOT_FOUND,        NEW,     0
            NEW,    QUIT_OR_STOP,              CLOSED,  0
            OPEN,   UNREADABLE,                REFUSED, 0
            OPEN,   MISSING_AND_THE_FIRST_SET, REFUSED, 0
            OPEN,   FOUND_AND_THE_PACK_WHOLE,  REFUSED, 0
            OPEN,   FOUND_AS_THE_QUIT_LEFT_IT, REFUSED, 0
            OPEN,   THE_JOIN_THROWS,           CLOSED,  0
            OPEN,   A_GOOD_WRITE,              OPEN,    1
            OPEN,   A_WRITE_THROWS,            FROZEN,  1
            OPEN,   A_GOOD_MENDED_WRITE,       REFUSED, 0
            OPEN,   A_MENDED_WRITE_THROWS,     REFUSED, 0
            OPEN,   THE_MARK_FOUND,            OPEN,    0
            OPEN,   THE_MARK_NOT_FOUND,        OPEN,    0
            OPEN,   QUIT_OR_STOP,              CLOSED,  1
            FROZEN, UNREADABLE,                REFUSED, 0
            FROZEN, MISSING_AND_THE_FIRST_SET, REFUSED, 0
            FROZEN, FOUND_AND_THE_PACK_WHOLE,  REFUSED, 0
            FROZEN, FOUND_AS_THE_QUIT_LEFT_IT, REFUSED, 0
            FROZEN, THE_JOIN_THROWS,           REFUSED, 0
            FROZEN, A_GOOD_WRITE,              FROZEN,  0
            FROZEN, A_WRITE_THROWS,            FROZEN,  0
            FROZEN, A_GOOD_MENDED_WRITE,       FROZEN,  1
            FROZEN, A_MENDED_WRITE_THROWS,     FROZEN,  1
            FROZEN, THE_MARK_FOUND,            OPEN,    1
            FROZEN, THE_MARK_NOT_FOUND,        FROZEN,  1
            FROZEN, QUIT_OR_STOP,              CLOSED,  1
            CLOSED, UNREADABLE,                REFUSED, 0
            CLOSED, MISSING_AND_THE_FIRST_SET, REFUSED, 0
            CLOSED, FOUND_AND_THE_PACK_WHOLE,  REFUSED, 0
            CLOSED, FOUND_AS_THE_QUIT_LEFT_IT, REFUSED, 0
            CLOSED, THE_JOIN_THROWS,           CLOSED,  0
            CLOSED, A_GOOD_WRITE,              CLOSED,  0
            CLOSED, A_WRITE_THROWS,            CLOSED,  0
            CLOSED, A_GOOD_MENDED_WRITE,       CLOSED,  0
            CLOSED, A_MENDED_WRITE_THROWS,     CLOSED,  0
            CLOSED, THE_MARK_FOUND,            CLOSED,  0
            CLOSED, THE_MARK_NOT_FOUND,        CLOSED,  0
            CLOSED, QUIT_OR_STOP,              CLOSED,  0
            """)
    void eachStateWithEachEvent(State from, Event event, String expected, int asked) {
        RecordKeeper<String> keeper = keeperIn(from);
        if (expected.equals("REFUSED")) {
            assertThrows(IllegalStateException.class, () -> event.happen(keeper, container));
            assertEquals(from, keeper.state(), "a refused call leaves the state");
        } else {
            assertDoesNotThrow(() -> event.happen(keeper, container));
            assertEquals(State.valueOf(expected), keeper.state());
        }
        assertEquals(asked, container.asked);
    }

    @ParameterizedTest
    @EnumSource(State.class)
    void nothingGoesIntoThePackButInOpen(State state) {
        assertEquals(state == State.OPEN, keeperIn(state).takesIn());
    }

    @ParameterizedTest
    @EnumSource(State.class)
    void openingIsRefusedInEveryStateWithoutAReadingOfThisLogin(State state) {
        RecordKeeper<String> keeper = keeperIn(state);
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(now(KIT)));
        assertThrows(IllegalStateException.class, () -> keeper.open(restored(KIT)));
        assertThrows(IllegalStateException.class, keeper::openOnThePackInMemory);
        assertEquals(state, keeper.state());
        assertEquals(0, container.asked);
    }

    // The reading at a join (10.2).

    @Test
    void anOwnerWithNoRecordGetsTheFirstOneAndTheNextLoginFindsIt() {
        RecordKeeper<String> first = login();
        assertEquals(Reading.Kind.MISSING, first.read().kind());
        first.openWithFirst(now(KIT));
        assertEquals(KIT, container.held());
        assertEquals(Result.UNCHANGED, first.compareAndWrite(now(KIT)), "the first record is the base");
        first.quit(now(KIT));
        assertEquals(Reading.Kind.FOUND, login().read().kind());
    }

    @Test
    void aRecordEmptiedByItsOwnerOpensWithNoKitAndNoWrite() {
        container.holds(pack(Map.of()));
        RecordKeeper<String> keeper = login();
        assertEquals(Reading.Kind.EMPTY, keeper.read().kind());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(now(KIT)));
        keeper.open(restored(pack(Map.of())));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(pack(Map.of()))));
        assertEquals(State.OPEN, keeper.state());
        assertEquals(0, container.asked);
    }

    @Test
    void aRecordThatIsFoundGetsNoKitAndIsWrittenOnlyIfThePackDiffers() {
        container.holds(KIT);
        RecordKeeper<String> keeper = login();
        assertEquals(Reading.Kind.FOUND, keeper.read().kind());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(now(KIT)));
        keeper.open(restored(KIT));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(KIT)));
        assertEquals(0, container.asked);
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(CHANGED, container.held());
    }

    @Test
    void anOwnerWithNoRecordIsNotOpenedAsIfOneWereFound() {
        RecordKeeper<String> keeper = login();
        keeper.read();
        assertThrows(IllegalStateException.class, () -> keeper.open(restored(KIT)));
        assertThrows(IllegalStateException.class, keeper::openOnThePackInMemory);
        assertEquals(State.NEW, keeper.state());
    }

    @Test
    void aRecordThatCannotBeReadIsNeverWrittenOverInThisLogin() {
        container.holdsANewerRecord();
        RecordKeeper<String> keeper = login();
        assertEquals(Reading.Kind.UNREADABLE, keeper.read().kind());
        assertEquals(State.CLOSED, keeper.state());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(now(KIT)));
        assertEquals(Result.NOTHING, keeper.compareAndWrite(now(KIT)));
        assertEquals(Result.NOTHING, keeper.quit(now(KIT)));
        assertEquals(0, container.asked);
        assertEquals(NEWER_FORMAT, container.store.integer("format"));
    }

    @Test
    void aReadingThatThrowsIsNotTakenForAMissingRecord() {
        container.holds(KIT);
        container.readThrows = true;
        RecordKeeper<String> keeper = login();
        assertThrows(IllegalStateException.class, keeper::read);
        assertEquals(State.CLOSED, keeper.state());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(now(KIT)));
        assertEquals(Result.NOTHING, keeper.quit(now(CHANGED)));
        assertEquals(KIT, container.held());
        container.readThrows = false;
        assertEquals(Reading.Kind.FOUND, login().read().kind(), "the next login reads again");
    }

    @Test
    void theRecordIsReadOnceForEachLogin() {
        container.holds(KIT);
        RecordKeeper<String> keeper = login();
        keeper.read();
        assertThrows(IllegalStateException.class, keeper::read);
        assertEquals(State.NEW, keeper.state());
    }

    @Test
    void aFirstWriteThatThrowsClosesAndDoesNotFreezeAndTheKitIsGivenOnce() {
        container.writes = Throwing.BEFORE_IT_TOOK;
        RecordKeeper<String> before = login();
        before.read();
        assertThrows(IllegalStateException.class, () -> before.openWithFirst(now(KIT)));
        assertEquals(State.CLOSED, before.state());

        container.writes = Throwing.AFTER_IT_TOOK;
        RecordKeeper<String> after = login();
        assertEquals(Reading.Kind.MISSING, after.read().kind(), "nothing was taken, so the kit is still due");
        assertThrows(IllegalStateException.class, () -> after.openWithFirst(now(KIT)));
        assertEquals(State.CLOSED, after.state());

        container.writes = Throwing.NEVER;
        assertEquals(Reading.Kind.FOUND, login().read().kind(), "it was taken: no second kit");
        assertEquals(KIT, container.held());
    }

    @Test
    void aJoinThatThrowsAfterTheOpeningWritesNothing() {
        container.holds(KIT);
        RecordKeeper<String> keeper = login();
        keeper.open(restored(keeper.read().record()));
        keeper.joinThrew();
        assertEquals(Result.NOTHING, keeper.quit(now(CHANGED)));
        assertEquals(0, container.asked);
        assertEquals(KIT, container.held());
    }

    // What could not be read (5 and 10.2).

    /** The pack a restore gives, as a record; the keeper adds what is still unread. */
    private static CompanionRecord packOf(Restored<String> restored) {
        return pack(restored.slots(), restored.beside().toArray(String[]::new));
    }

    private Restored<String> restore(RecordKeeper<String> keeper, boolean theDataPackIsThere) {
        Restored<String> restored = Restored.of(keeper.read().record(),
                raw -> Optional.of(new String(raw, StandardCharsets.UTF_8))
                        .filter(item -> theDataPackIsThere || !item.equals("ruby")));
        keeper.open(restored);
        return restored;
    }

    @Test
    void anUnreadAndAKnownItemForOneSlotAreEachThereOnceThroughTheLogins() {
        CompanionRecord.Unread ruby = new CompanionRecord.Unread(3, bytes("ruby"));
        container.holds(pack(Map.of(3, "sword")).withUnread(List.of(ruby)));

        RecordKeeper<String> without = login();
        CompanionRecord known = packOf(restore(without, false));
        assertEquals(pack(Map.of(3, "sword")), known);
        assertEquals(Result.UNCHANGED, without.quit(now(known)));
        assertEquals(known.withUnread(List.of(ruby)), container.held(), "carried as it was");

        RecordKeeper<String> with = login();
        CompanionRecord both = packOf(restore(with, true));
        assertEquals(pack(Map.of(3, "sword"), "ruby"), both);
        assertEquals(Result.WRITTEN, with.compareAndWrite(now(both)), "an item was read that could not be before");
        assertEquals(both, container.held(), "it left unread, or it would be there twice");
        with.quit(now(both));

        RecordKeeper<String> again = login();
        assertEquals(both, packOf(restore(again, true)));
        assertEquals(Result.UNCHANGED, again.quit(now(both)));
    }

    @Test
    void anItemThatCannotBeReadAnyMoreKeepsItsBytesInTheRecord() {
        container.holds(pack(Map.of(0, "sword", 3, "ruby")));
        RecordKeeper<String> keeper = login();
        CompanionRecord known = packOf(restore(keeper, false));
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(known)));
        assertEquals(pack(Map.of(0, "sword"))
                .withUnread(List.of(new CompanionRecord.Unread(3, bytes("ruby")))), container.held());
    }

    /** Fails if {@code openOnThePackInMemory} takes the unread pieces of a new restore: the ruby is then in neither. */
    @Test
    void atAnUnchangedSecondLoginAPieceThatCouldBeReadNowStaysUnread() {
        CompanionRecord.Unread ruby = new CompanionRecord.Unread(3, bytes("ruby"));
        container.holds(KIT.withUnread(List.of(ruby)));
        CompanionRecord inMemory = packOf(restore(login(), false));

        RecordKeeper<String> second = login();
        assertEquals("ruby", restored(second.read().record()).slots().get(3), "this server could read it now");
        second.openOnThePackInMemory();
        assertEquals(Result.UNCHANGED, second.compareAndWrite(now(inMemory)));
        assertEquals(Result.WRITTEN, second.compareAndWrite(now(CHANGED)));
        assertEquals(CHANGED.withUnread(List.of(ruby)), container.held());
    }

    /** Fails for the same reason: the ruby is then in its slot and unread too. */
    @Test
    void atAnUnchangedSecondLoginAPieceThatCanNoLongerBeReadIsNotUnreadToo() {
        CompanionRecord both = pack(Map.of(0, "sword", 3, "ruby"));
        container.holds(both);
        CompanionRecord inMemory = packOf(restore(login(), true));

        RecordKeeper<String> second = login();
        second.read();
        second.openOnThePackInMemory();
        assertEquals(Result.UNCHANGED, second.quit(now(inMemory)));
        assertEquals(both, container.held());
    }

    // The base and the write while the companion is there (3, 5 and 10.3).

    @Test
    void theSamePackTwiceIsWrittenOnce() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(1, container.asked);
    }

    @Test
    void aRecordOverTheBoundIsAGoodWriteAndOneWarning() {
        byte[] heavy = new byte[RecordBound.BYTES];
        container.holds(KIT.withUnread(List.of(new CompanionRecord.Unread(2, heavy))));
        RecordKeeper<String> keeper = login();
        keeper.read();
        keeper.openOnThePackInMemory();
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(KIT)));
        assertEquals(State.OPEN, keeper.state());
        assertEquals(1, said.size(), said.toString());
    }

    private static CompanionRecord withOneTooBig(CompanionRecord pack, int slot) {
        Map<Integer, byte[]> slots = new TreeMap<>(pack.slots());
        slots.put(slot, new byte[RecordBound.ARRAY_LIMIT]);
        return new CompanionRecord(slots, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
    }

    @Test
    void aNewPieceTooBigForOneArrayIsLeftOutWithNoWriteAndMayLeave() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.UNCHANGED, keeper.compareAndWriteSettled(now(withOneTooBig(KIT, 5))));
        assertEquals(List.of(HEAVY), keeper.leftOut());
        assertEquals(Result.UNCHANGED, keeper.compareAndWriteSettled(now(withOneTooBig(KIT, 7))));
        assertEquals(List.of(HEAVY), keeper.leftOut(), "once, wherever it lies");
        assertEquals(1, said.size(), said.toString());
        assertEquals(Result.UNCHANGED, keeper.compareAndWriteSettled(now(KIT)));
        assertEquals(List.of(), keeper.leftOut(), "it is out of the pack");
        assertEquals(0, container.asked);
        assertEquals(State.OPEN, keeper.state());
    }

    @Test
    void aGoodWriteTellsWhatItLeftOutBothTheTooBigAndTheOnesWithoutBytes() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(withOneTooBig(CHANGED, 5), X)));
        assertEquals(CHANGED, container.held());
        assertEquals(List.of(X, HEAVY), keeper.leftOut());
    }

    /** Fails if the line does not depend on what was left out. */
    @Test
    void theLogDoesNotSayWrittenWholeWhenSomethingWasLeftOut() {
        CompanionRecord.Unread heavy = new CompanionRecord.Unread(2, new byte[RecordBound.BYTES]);
        container.holds(KIT.withUnread(List.of(heavy)));
        RecordKeeper<String> keeper = login();
        keeper.read();
        keeper.openOnThePackInMemory();
        keeper.compareAndWrite(now(withOneTooBig(CHANGED, 5)));
        assertTrue(said.stream().anyMatch(line -> line.contains("over the bound")), said.toString());
        assertTrue(said.stream().noneMatch(line -> line.contains("whole")), said.toString());
    }

    // What may leave the pack with nothing written first (3): a piece that is in no record the container may hold now.

    /** The kit, with so many X that have their bytes, and a bread if it is the changed pack. */
    private static CompanionRecord holding(int stored, boolean changed) {
        Map<Integer, String> slots = new TreeMap<>(Map.of(0, "sword"));
        if (changed) {
            slots.put(1, "bread");
        }
        for (int each = 0; each < stored; each++) {
            slots.put(5 + each, X);
        }
        return pack(slots);
    }

    /** A settled keeper of a pack with two X, of which the record holds all but so many. */
    private RecordKeeper<String> keeperLeavingOut(int leftOut) {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        keeper.compareAndWriteSettled(now(holding(2 - leftOut, false), times(leftOut)));
        assertEquals(List.of(times(leftOut)), keeper.leftOut(), "the case's start");
        return keeper;
    }

    private static String[] times(int count) {
        return Collections.nCopies(count, X).toArray(String[]::new);
    }

    /**
     * Two equal pieces; the container may hold the old record or the new one after the throw, so those left out of both
     * may leave. Fails without {@code cutTo}, or with it after the set; and if a quit that throws counts anew.
     */
    @ParameterizedTest(name = "left out of the old {0}, of the new {1}: may leave {2}")
    @CsvSource(textBlock = """
            0, 0, 0
            0, 1, 0
            0, 2, 0
            1, 0, 0
            1, 1, 1
            1, 2, 1
            2, 0, 0
            2, 1, 1
            2, 2, 2
            """)
    void afterASetThatThrewOnlyWhatIsInNeitherRecordMayLeave(int old, int fresh, int mayLeave) {
        for (Throwing when : List.of(Throwing.BEFORE_IT_TOOK, Throwing.AFTER_IT_TOOK)) {
            for (Throwing atTheQuit : List.of(Throwing.NEVER, when)) {
                container.writes = Throwing.NEVER;
                container.there = false;
                RecordKeeper<String> keeper = keeperLeavingOut(old);
                container.writes = when;
                RecordKeeper.Pack<String> pack = now(holding(2 - fresh, true), times(fresh));
                assertEquals(Result.FAILED, keeper.compareAndWriteSettled(pack));
                assertEquals(List.of(times(mayLeave)), keeper.leftOut(), when.toString());

                container.writes = atTheQuit;
                keeper.quit(pack);
                int handedOver = atTheQuit == Throwing.NEVER ? fresh : mayLeave;
                assertEquals(List.of(times(handedOver)), keeper.leftOut(), when + ", then at the quit " + atTheQuit);
            }
        }
    }

    /** Nothing was set, so the container has the old record. Fails if the cut comes before the building. */
    @Test
    void aBuildingThatThrowsKeepsWhatMayLeaveAlsoAtTheQuit() {
        RecordKeeper<String> keeper = keeperLeavingOut(1);
        container.writes = Throwing.IN_THE_BUILDING;
        assertEquals(Result.FAILED, keeper.compareAndWriteSettled(now(holding(2, true))));
        assertEquals(List.of(X), keeper.leftOut());
        assertEquals(State.FROZEN, keeper.state());
        assertEquals(Result.FAILED, keeper.quit(now(holding(2, true))));
        assertEquals(List.of(X), keeper.leftOut());
    }

    /** The container still holds A, which has the X. Fails if a cut starts from the base again. */
    @Test
    void theCutNeverGivesBackWhatAnEarlierOneTook() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        keeper.compareAndWriteSettled(now(KIT, X));
        assertEquals(List.of(X), keeper.leftOut());
        container.writes = Throwing.AFTER_IT_TOOK;
        keeper.compareAndWriteSettled(now(holding(1, false)));
        assertEquals(List.of(), keeper.leftOut());
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.mend(now(KIT, X));
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(Result.FAILED, keeper.quit(now(KIT, X)));
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(holding(1, false), container.held());
    }

    @Test
    void aStoredPieceWhoseBytesCanNoLongerBeMadeStaysUntilAGoodWriteLeftItOut() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        keeper.compareAndWriteSettled(now(holding(1, false)));
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.compareAndWriteSettled(now(KIT, X));
        assertFalse(keeper.goesOut(X), "the record still has it");
        container.writes = Throwing.NEVER;
        assertTrue(keeper.mend(now(KIT, X)).isPresent());
        assertEquals(KIT, container.held());
        assertTrue(keeper.goesOut(X), "out of the frozen pack: it is in no record");
        assertFalse(keeper.goesOut(X));
    }

    @Test
    void ofTwoEqualPiecesWithOnePermissionOnlyOneLeaves() {
        RecordKeeper<String> keeper = keeperLeavingOut(1);
        assertTrue(keeper.goesOut(X));
        assertFalse(keeper.goesOut(X), "the record still has the other");
    }

    @Test
    void aPermissionThatWasUsedStaysUsedThroughAThrow() {
        RecordKeeper<String> keeper = keeperLeavingOut(2);
        assertTrue(keeper.goesOut(X));
        container.writes = Throwing.AFTER_IT_TOOK;
        keeper.compareAndWriteSettled(now(holding(0, true), X));
        assertTrue(keeper.goesOut(X));
        assertFalse(keeper.goesOut(X));
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.quit(now(holding(0, true)));
        assertEquals(List.of(), keeper.leftOut());
    }

    /**
     * Fails if an unsettled comparison, or a good write while a piece is on its way out, counts anew: the piece still
     * lies in the pack then, and one like it could leave as well.
     */
    @Test
    void aPieceOnItsWayOutIsNotCountedAgainUntilThePackIsSettled() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(KIT, X)));
        assertFalse(keeper.goesOut(X), "inside a click nothing is counted anew");
        keeper.compareAndWriteSettled(now(KIT, X));
        assertTrue(keeper.goesOut(X));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(KIT, X)));
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(CHANGED, X)));
        assertEquals(List.of(), keeper.leftOut());
        keeper.compareAndWriteSettled(now(CHANGED, X));
        assertEquals(List.of(X), keeper.leftOut(), "the click came to nothing: it is still there");
    }

    @Test
    void afterTheQuitTheListIsReadableAndIsNoPermission() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.UNCHANGED, keeper.quit(now(KIT, X)));
        assertEquals(List.of(X), keeper.leftOut(), "for the hand-over");
        assertFalse(keeper.goesOut(X));
        assertFalse(login().goesOut(X), "nor before the opening");
    }

    // A quit that comes from inside another call (10.6: closed, for good).

    private void assertClosedForGood(RecordKeeper<String> keeper) {
        assertEquals(State.CLOSED, keeper.state());
        int before = container.taken;
        assertEquals(Result.NOTHING, keeper.compareAndWrite(now(KIT)));
        assertEquals(OptionalInt.empty(), keeper.mend(now(KIT)));
        keeper.markFound(1);
        assertEquals(Result.NOTHING, keeper.quit(now(KIT)));
        assertEquals(State.CLOSED, keeper.state());
        assertEquals(before, container.taken, "nothing is written later");
    }

    /**
     * The container took the change before it threw, and the pack at the quit is as the base. Fails if the freeze comes
     * after the log: the quit then compares and writes nothing, and the outer call freezes the closed keeper.
     */
    @Test
    void aQuitFromInsideTheLogOfAFailedWriteWritesWholeAndStaysClosed() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.AFTER_IT_TOOK;
        whenSaid = () -> {
            container.writes = Throwing.NEVER;
            assertEquals(Result.WRITTEN, keeper.quit(now(KIT)));
        };
        keeper.compareAndWrite(now(CHANGED));
        assertEquals(KIT, container.held());
        assertClosedForGood(keeper);
    }

    /** Fails if a throw freezes whatever the state, without the {@code if} in {@code moveTo}. */
    @Test
    void aQuitFromInsideAFailingSetStaysClosed() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.BEFORE_IT_TOOK;
        container.inSet = () -> {
            container.writes = Throwing.NEVER;
            assertEquals(Result.WRITTEN, keeper.quit(now(CHANGED)));
        };
        assertEquals(Result.FAILED, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(CHANGED, container.held());
        assertClosedForGood(keeper);
    }

    /** Fails without {@code readBegun}, and if the reading's end sets NEW again. */
    @Test
    void aQuitFromInsideTheReadingStaysClosedAndASecondReadingThereIsRefused() {
        container.holds(KIT);
        RecordKeeper<String> keeper = login();
        container.inRead = () -> {
            assertThrows(IllegalStateException.class, keeper::read);
            assertEquals(Result.NOTHING, keeper.quit(now(KIT)));
        };
        Reading reading = keeper.read();
        assertThrows(IllegalStateException.class, () -> keeper.open(restored(reading.record())));
        assertThrows(IllegalStateException.class, keeper::openOnThePackInMemory);
        assertClosedForGood(keeper);
    }

    /** Fails without the {@code if} in {@code moveTo}: the outer call then opens it. */
    @Test
    void aQuitFromInsideTheFirstSetStaysClosed() {
        RecordKeeper<String> keeper = login();
        keeper.read();
        container.inSet = () -> assertEquals(Result.NOTHING, keeper.quit(now(KIT)));
        keeper.openWithFirst(now(KIT));
        assertClosedForGood(keeper);
        assertEquals(Reading.Kind.FOUND, login().read().kind(), "it was taken: no second kit");
    }

    /** Fails without the look at the state between the building and the set. */
    @Test
    void afterAQuitFromInsideTheBuildingTheOuterRecordIsNotSet() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.inBuild = () -> assertEquals(Result.WRITTEN, keeper.quit(now(CHANGED)));
        assertEquals(Result.NOTHING, keeper.compareAndWrite(now(pack(Map.of(0, "older")))));
        assertEquals(CHANGED, container.held());
        assertEquals(1, container.taken);
        assertClosedForGood(keeper);
    }

    // The freeze (3 and 10.6).

    @Test
    void aWriteThatThrowsLeavesTheOldRecordAndSaysItsCauseOnce() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.BEFORE_IT_TOOK;
        assertEquals(Result.FAILED, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(OptionalInt.empty(), keeper.mend(now(CHANGED)));
        assertEquals(OptionalInt.empty(), keeper.mend(now(CHANGED)));
        assertEquals(KIT, container.held());
        assertEquals(1, said.size(), said.toString());
        assertEquals(0, keeper.waitSeconds(), "no save was made, so none has failed");
    }

    /** Fails without the {@code writeThrew} of an Error. */
    @Test
    void anErrorInAWriteFreezesTooIsLoggedOnceAndGoesOnToTheCaller() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.AN_ERROR;
        assertThrows(OutOfMemoryError.class, () -> keeper.compareAndWrite(now(CHANGED)));
        assertEquals(State.FROZEN, keeper.state());
        assertThrows(OutOfMemoryError.class, () -> keeper.mend(now(CHANGED)));
        assertEquals(State.FROZEN, keeper.state());
        assertEquals(1, said.size(), said.toString());

        container.writes = Throwing.NEVER;
        assertEquals(OptionalInt.of(2), keeper.mend(now(CHANGED)), "the number of the try that threw is used up");
    }

    /** Fails if the number is not handed on to the container, or if any other write is given one. */
    @Test
    void onlyAWriteThatBeginsATryCarriesItsNumber() {
        RecordKeeper<String> keeper = login();
        keeper.read();
        keeper.openWithFirst(now(KIT));
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.compareAndWrite(now(CHANGED));
        keeper.mend(now(CHANGED));
        container.writes = Throwing.NEVER;
        keeper.markFound(keeper.mend(now(CHANGED)).orElseThrow());
        keeper.compareAndWrite(now(KIT));
        keeper.quit(now(CHANGED));
        OptionalInt none = OptionalInt.empty();
        assertEquals(List.of(none, none, OptionalInt.of(1), OptionalInt.of(2), none, none), container.numbers);
    }

    /** Fails if {@code tryNumber++} comes after the write: both tries are then 1, and the old mark confirms the new. */
    @Test
    void theMarkOfATryThatWasTakenAndThenThrewConfirmsNoLaterTry() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        container.writes = Throwing.AFTER_IT_TOOK;
        assertEquals(OptionalInt.empty(), keeper.mend(now(CHANGED)));
        container.save();
        int inTheFile = container.markInTheFile.orElseThrow();

        container.writes = Throwing.NEVER;
        int repair = keeper.mend(now(KIT)).orElseThrow();
        // The save of this repair does nothing, so the file still has the mark from before.
        assertNotEquals(inTheFile, repair);
        keeper.markFound(inTheFile);
        assertEquals(State.FROZEN, keeper.state());

        container.save();
        assertEquals(repair, container.markInTheFile.orElseThrow());
        keeper.markFound(repair);
        assertEquals(State.OPEN, keeper.state());
    }

    /**
     * Each keeper counts from 1, so the caller must bring an answer to the keeper that began the try; there it lifts
     * nothing after the quit. Fails without {@code state == State.FROZEN} in {@code isOpenTry}.
     */
    @Test
    void anAnswerForAnEarlierLoginsTryOfTheSameNumberLiftsNeither() {
        RecordKeeper<String> earlier = keeperIn(State.FROZEN);
        int ofTheEarlier = earlier.mend(now(CHANGED)).orElseThrow();
        earlier.quit(now(CHANGED));

        RecordKeeper<String> present = login();
        present.open(restored(present.read().record()));
        container.writes = Throwing.BEFORE_IT_TOOK;
        present.compareAndWrite(now(KIT));
        container.writes = Throwing.NEVER;
        assertEquals(ofTheEarlier, present.mend(now(KIT)).orElseThrow(), "the same number");

        earlier.markFound(ofTheEarlier);
        assertEquals(State.CLOSED, earlier.state());
        assertEquals(State.FROZEN, present.state());
    }

    /** Fails without {@code waitSeconds = 0} in {@code freeze}, and if a freeze sets the number back. */
    @Test
    void aFreshFreezeStartsTheWaitAgainButNotTheNumber() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        keeper.markNotFound(keeper.mend(now(CHANGED)).orElseThrow());
        keeper.markNotFound(keeper.mend(now(CHANGED)).orElseThrow());
        assertEquals(2, keeper.waitSeconds());
        keeper.markFound(keeper.mend(now(CHANGED)).orElseThrow());

        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.compareAndWrite(now(KIT));
        container.writes = Throwing.NEVER;
        assertEquals(0, keeper.waitSeconds());
        int next = keeper.mend(now(KIT)).orElseThrow();
        assertEquals(4, next);
        keeper.markNotFound(next);
        assertEquals(1, keeper.waitSeconds());
    }

    @Test
    void theMendedWriteIsWholeEvenIfThePackIsAsTheBaseSinceTheContainerMayHaveTakenTheOther() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.AFTER_IT_TOOK;
        assertEquals(Result.FAILED, keeper.compareAndWrite(now(CHANGED)));
        container.writes = Throwing.NEVER;
        assertEquals(CHANGED, container.held());
        assertTrue(keeper.mend(now(KIT)).isPresent());
        assertEquals(KIT, container.held());
    }

    @Test
    void theNextSaveWaitsTwiceAsLongEachTimeUpToAMinute() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        List<Integer> waits = new ArrayList<>();
        for (int saves = 0; saves < 8; saves++) {
            keeper.markNotFound(keeper.mend(now(CHANGED)).orElseThrow());
            waits.add(keeper.waitSeconds());
        }
        assertEquals(List.of(1, 2, 4, 8, 16, 32, 60, 60), waits);
        assertEquals(State.FROZEN, keeper.state());
    }

    @Test
    void oneTryAtATime() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        keeper.mend(now(CHANGED));
        assertThrows(IllegalStateException.class, () -> keeper.mend(now(CHANGED)));
        assertEquals(1, container.asked);
    }

    @Test
    void aGoodAnswerAfterItsTryIsOverLiftsNothingEvenBeforeTheNextTryHasBegun() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        int first = keeper.mend(now(CHANGED)).orElseThrow();
        keeper.markNotFound(first);
        keeper.markFound(first);
        assertEquals(State.FROZEN, keeper.state());

        int second = keeper.mend(now(CHANGED)).orElseThrow();
        keeper.markFound(first);
        assertEquals(State.FROZEN, keeper.state(), "an earlier try's answer, with a later one open");
        keeper.markNotFound(first);
        assertEquals(1, keeper.waitSeconds(), "it ends no later try either");
        keeper.markFound(second);
        assertEquals(State.OPEN, keeper.state());
    }

    @Test
    void anAnswerOfAnEarlierFreezeDoesNotLiftALaterOne() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        int first = keeper.mend(now(CHANGED)).orElseThrow();
        keeper.markFound(first);
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.compareAndWrite(now(KIT));
        container.writes = Throwing.NEVER;
        int second = keeper.mend(now(KIT)).orElseThrow();
        keeper.markFound(first);
        assertFalse(first == second);
        assertEquals(State.FROZEN, keeper.state());
    }

    @Test
    void anAnswerAfterTheQuitOpensNothing() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        int open = keeper.mend(now(CHANGED)).orElseThrow();
        keeper.quit(now(CHANGED));
        keeper.markFound(open);
        assertEquals(State.CLOSED, keeper.state());
    }

    @Test
    void onceLiftedTheMendedRecordIsTheBase() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        keeper.markFound(keeper.mend(now(CHANGED)).orElseThrow());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(CHANGED, container.held());
    }

    // The quit and the stop (3 and 10.3).

    @Test
    void theQuitWritesThePackAndTheSecondFindsTheKeeperClosed() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.WRITTEN, keeper.quit(now(CHANGED)));
        assertEquals(CHANGED, container.held());
        assertEquals(Result.NOTHING, keeper.quit(now(KIT)));
        assertEquals(CHANGED, container.held());
    }

    @Test
    void aQuitWhoseWriteThrowsLeavesTheRecordAndStillCloses() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.BEFORE_IT_TOOK;
        assertEquals(Result.FAILED, keeper.quit(now(CHANGED)));
        assertEquals(State.CLOSED, keeper.state());
        assertEquals(KIT, container.held());
    }

    @Test
    void aFrozenPackIsTriedOnceMoreAtTheQuit() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        assertEquals(Result.WRITTEN, keeper.quit(now(CHANGED)));
        assertEquals(1, container.asked);
        assertEquals(CHANGED, container.held());
    }

    /** Fails if the quit of a frozen keeper compares: the pack is as the base, and the container has the other. */
    @Test
    void aFrozenPackIsWrittenWholeAtTheQuitThoughNothingDiffersFromTheBase() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.AFTER_IT_TOOK;
        keeper.compareAndWrite(now(CHANGED));
        container.writes = Throwing.NEVER;
        assertEquals(Result.WRITTEN, keeper.quit(now(KIT)));
        assertEquals(KIT, container.held());
    }

    /** Fails if {@code moveTo(State.CLOSED)} comes after the last write in {@code quit}. */
    @ParameterizedTest
    @EnumSource(value = State.class, names = {"OPEN", "FROZEN"})
    void anErrorAtTheQuitGoesOnToTheCallerAndTheKeeperIsClosed(State from) {
        RecordKeeper<String> keeper = keeperIn(from);
        container.writes = Throwing.AN_ERROR;
        assertThrows(OutOfMemoryError.class, () -> keeper.quit(now(CHANGED)));
        assertEquals(State.CLOSED, keeper.state());
        container.writes = Throwing.NEVER;
        assertEquals(Result.NOTHING, keeper.quit(now(CHANGED)));
        assertEquals(KIT, container.held());
    }

    @Test
    void aFrozenPackWhoseLastTryThrowsLeavesTheOldRecord() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        container.writes = Throwing.BEFORE_IT_TOOK;
        assertEquals(Result.FAILED, keeper.quit(now(CHANGED)));
        assertEquals(State.CLOSED, keeper.state());
        assertEquals(1, container.asked);
        assertEquals(KIT, container.held());
    }

    @Test
    void aClosedKeeperWritesNothing() {
        RecordKeeper<String> old = keeperIn(State.CLOSED);
        RecordKeeper<String> present = login();
        present.open(restored(present.read().record()));
        present.compareAndWrite(now(CHANGED));
        assertEquals(Result.NOTHING, old.compareAndWrite(now(KIT)));
        assertEquals(OptionalInt.empty(), old.mend(now(KIT)));
        assertEquals(Result.NOTHING, old.quit(now(KIT)));
        assertEquals(CHANGED, container.held(), "the present login's record");
    }
}
