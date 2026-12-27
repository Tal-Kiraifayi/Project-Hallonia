package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RecordKeeper.Result;
import dev.hallonia.spike.core.RecordKeeper.State;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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

    /** When a write that throws does so: before the container took the record, or after. */
    private enum Throwing { NEVER, BEFORE_IT_TOOK, AFTER_IT_TOOK }

    /** One player's container, which outlives a login. */
    private static final class PlayersContainer implements RecordKeeper.Container {
        final MapRecordStore store = new MapRecordStore();
        boolean there;
        boolean readThrows;
        Throwing writes = Throwing.NEVER;
        /** Writes asked for, those that threw too. */
        int asked;

        @Override
        public Reading read() {
            if (readThrows) {
                throw new IllegalStateException("cannot read");
            }
            return there ? CompanionRecord.read(store) : Reading.missing();
        }

        @Override
        public CompanionRecord.Written write(CompanionRecord record) {
            asked++;
            if (writes == Throwing.BEFORE_IT_TOOK) {
                throw new IllegalStateException("not taken");
            }
            CompanionRecord.Written written = there ? record.replace(store) : record.write(store);
            there = true;
            if (writes == Throwing.AFTER_IT_TOOK) {
                throw new IllegalStateException("taken, then thrown");
            }
            return written;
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
            void happen(RecordKeeper keeper, PlayersContainer container) {
                container.holdsANewerRecord();
                keeper.read();
            }
        },
        MISSING_AND_THE_FIRST_SET {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                keeper.read();
                keeper.openWithFirst(KIT);
            }
        },
        FOUND_AND_THE_PACK_WHOLE {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                container.holds(KIT);
                keeper.read();
                keeper.open(List.of());
            }
        },
        THE_JOIN_THROWS {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                keeper.joinThrew();
            }
        },
        A_GOOD_WRITE {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                keeper.compareAndWrite(CHANGED);
            }
        },
        A_WRITE_THROWS {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                container.writes = Throwing.BEFORE_IT_TOOK;
                keeper.compareAndWrite(CHANGED);
            }
        },
        A_GOOD_MENDED_WRITE {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                keeper.mend(CHANGED);
            }
        },
        A_MENDED_WRITE_THROWS {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                container.writes = Throwing.BEFORE_IT_TOOK;
                keeper.mend(CHANGED);
            }
        },
        THE_MARK_FOUND {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                keeper.markFound(aTryOf(keeper));
            }
        },
        THE_MARK_NOT_FOUND {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                keeper.markNotFound(aTryOf(keeper));
            }
        },
        QUIT_OR_STOP {
            @Override
            void happen(RecordKeeper keeper, PlayersContainer container) {
                keeper.quit(CHANGED);
            }
        };

        abstract void happen(RecordKeeper keeper, PlayersContainer container);

        /** A try begun now if the keeper is frozen; elsewhere there is none, and an answer names the first. */
        private static int aTryOf(RecordKeeper keeper) {
            return keeper.state() == State.FROZEN ? keeper.mend(CHANGED).orElseThrow() : 1;
        }
    }

    private final List<String> said = new ArrayList<>();
    private final PlayersContainer container = new PlayersContainer();

    private RecordKeeper login() {
        return new RecordKeeper(container, new BoundedLog(said::add, 10));
    }

    /** A keeper brought to this state from an owner with no record. */
    private RecordKeeper keeperIn(State state) {
        RecordKeeper keeper = login();
        if (state != State.NEW) {
            keeper.read();
            keeper.openWithFirst(KIT);
        }
        if (state == State.FROZEN) {
            container.writes = Throwing.BEFORE_IT_TOOK;
            keeper.compareAndWrite(CHANGED);
            container.writes = Throwing.NEVER;
        }
        if (state == State.CLOSED) {
            keeper.quit(KIT);
        }
        assertEquals(state, keeper.state(), "the state the case starts from");
        container.asked = 0;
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

    // The table: every state with every event, 44 pairs. "asked" is how often the container is asked to write.

    @ParameterizedTest(name = "{0} and {1}: {2}, asked to write {3} times")
    @CsvSource(textBlock = """
            NEW,    UNREADABLE,                CLOSED,  0
            NEW,    MISSING_AND_THE_FIRST_SET, OPEN,    1
            NEW,    FOUND_AND_THE_PACK_WHOLE,  OPEN,    0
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
        RecordKeeper keeper = keeperIn(from);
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
        RecordKeeper keeper = keeperIn(state);
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(KIT));
        assertThrows(IllegalStateException.class, () -> keeper.open(List.of()));
        assertEquals(state, keeper.state());
        assertEquals(0, container.asked);
    }

    // The reading at a join (10.2).

    @Test
    void anOwnerWithNoRecordGetsTheFirstOneAndTheNextLoginFindsIt() {
        RecordKeeper first = login();
        assertEquals(Reading.Kind.MISSING, first.read().kind());
        first.openWithFirst(KIT);
        assertEquals(KIT, container.held());
        assertEquals(Result.UNCHANGED, first.compareAndWrite(KIT), "the first record is the base");
        first.quit(KIT);
        assertEquals(Reading.Kind.FOUND, login().read().kind());
    }

    @Test
    void aRecordEmptiedByItsOwnerOpensWithNoKitAndNoWrite() {
        container.holds(pack(Map.of()));
        RecordKeeper keeper = login();
        assertEquals(Reading.Kind.EMPTY, keeper.read().kind());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(KIT));
        keeper.open(List.of());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(pack(Map.of())));
        assertEquals(State.OPEN, keeper.state());
        assertEquals(0, container.asked);
    }

    @Test
    void aRecordThatIsFoundGetsNoKitAndIsWrittenOnlyIfThePackDiffers() {
        container.holds(KIT);
        RecordKeeper keeper = login();
        assertEquals(Reading.Kind.FOUND, keeper.read().kind());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(KIT));
        keeper.open(List.of());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(KIT));
        assertEquals(0, container.asked);
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(CHANGED));
        assertEquals(CHANGED, container.held());
    }

    @Test
    void anOwnerWithNoRecordIsNotOpenedAsIfOneWereFound() {
        RecordKeeper keeper = login();
        keeper.read();
        assertThrows(IllegalStateException.class, () -> keeper.open(List.of()));
        assertEquals(State.NEW, keeper.state());
    }

    @Test
    void aRecordThatCannotBeReadIsNeverWrittenOverInThisLogin() {
        container.holdsANewerRecord();
        RecordKeeper keeper = login();
        assertEquals(Reading.Kind.UNREADABLE, keeper.read().kind());
        assertEquals(State.CLOSED, keeper.state());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(KIT));
        assertEquals(Result.NOTHING, keeper.compareAndWrite(KIT));
        assertEquals(Result.NOTHING, keeper.quit(KIT));
        assertEquals(0, container.asked);
        assertEquals(NEWER_FORMAT, container.store.integer("format"));
    }

    @Test
    void aReadingThatThrowsIsNotTakenForAMissingRecord() {
        container.holds(KIT);
        container.readThrows = true;
        RecordKeeper keeper = login();
        assertThrows(IllegalStateException.class, keeper::read);
        assertEquals(State.CLOSED, keeper.state());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(KIT));
        assertEquals(Result.NOTHING, keeper.quit(CHANGED));
        assertEquals(KIT, container.held());
        container.readThrows = false;
        assertEquals(Reading.Kind.FOUND, login().read().kind(), "the next login reads again");
    }

    @Test
    void theRecordIsReadOnceForEachLogin() {
        container.holds(KIT);
        RecordKeeper keeper = login();
        keeper.read();
        assertThrows(IllegalStateException.class, keeper::read);
        assertEquals(State.NEW, keeper.state());
    }

    @Test
    void aFirstWriteThatThrowsClosesAndDoesNotFreezeAndTheKitIsGivenOnce() {
        container.writes = Throwing.BEFORE_IT_TOOK;
        RecordKeeper before = login();
        before.read();
        assertThrows(IllegalStateException.class, () -> before.openWithFirst(KIT));
        assertEquals(State.CLOSED, before.state());

        container.writes = Throwing.AFTER_IT_TOOK;
        RecordKeeper after = login();
        assertEquals(Reading.Kind.MISSING, after.read().kind(), "nothing was taken, so the kit is still due");
        assertThrows(IllegalStateException.class, () -> after.openWithFirst(KIT));
        assertEquals(State.CLOSED, after.state());

        container.writes = Throwing.NEVER;
        assertEquals(Reading.Kind.FOUND, login().read().kind(), "it was taken: no second kit");
        assertEquals(KIT, container.held());
    }

    @Test
    void aJoinThatThrowsAfterTheOpeningWritesNothing() {
        container.holds(KIT);
        RecordKeeper keeper = login();
        keeper.read();
        keeper.open(List.of());
        keeper.joinThrew();
        assertEquals(Result.NOTHING, keeper.quit(CHANGED));
        assertEquals(0, container.asked);
        assertEquals(KIT, container.held());
    }

    // What could not be read (5 and 10.2).

    /** The pack a restore gives, as a record; the keeper adds what is still unread. */
    private static CompanionRecord packOf(Restored<String> restored) {
        return pack(restored.slots(), restored.beside().toArray(String[]::new));
    }

    private Restored<String> restore(RecordKeeper keeper, boolean theDataPackIsThere) {
        Restored<String> restored = Restored.of(keeper.read().record(),
                raw -> Optional.of(new String(raw, StandardCharsets.UTF_8))
                        .filter(item -> theDataPackIsThere || !item.equals("ruby")));
        keeper.open(restored.unread());
        return restored;
    }

    @Test
    void anUnreadAndAKnownItemForOneSlotAreEachThereOnceThroughTheLogins() {
        CompanionRecord.Unread ruby = new CompanionRecord.Unread(3, bytes("ruby"));
        container.holds(pack(Map.of(3, "sword")).withUnread(List.of(ruby)));

        RecordKeeper without = login();
        CompanionRecord known = packOf(restore(without, false));
        assertEquals(pack(Map.of(3, "sword")), known);
        assertEquals(Result.UNCHANGED, without.quit(known));
        assertEquals(known.withUnread(List.of(ruby)), container.held(), "carried as it was");

        RecordKeeper with = login();
        CompanionRecord both = packOf(restore(with, true));
        assertEquals(pack(Map.of(3, "sword"), "ruby"), both);
        assertEquals(Result.WRITTEN, with.compareAndWrite(both), "an item was read that could not be before");
        assertEquals(both, container.held(), "it left unread, or it would be there twice");
        with.quit(both);

        RecordKeeper again = login();
        assertEquals(both, packOf(restore(again, true)));
        assertEquals(Result.UNCHANGED, again.quit(both));
    }

    @Test
    void anItemThatCannotBeReadAnyMoreKeepsItsBytesInTheRecord() {
        container.holds(pack(Map.of(0, "sword", 3, "ruby")));
        RecordKeeper keeper = login();
        CompanionRecord known = packOf(restore(keeper, false));
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(known));
        assertEquals(pack(Map.of(0, "sword"))
                .withUnread(List.of(new CompanionRecord.Unread(3, bytes("ruby")))), container.held());
    }

    // The base and the write while the companion is there (3, 5 and 10.3).

    @Test
    void theSamePackTwiceIsWrittenOnce() {
        RecordKeeper keeper = keeperIn(State.OPEN);
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(CHANGED));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(CHANGED));
        assertEquals(1, container.asked);
    }

    @Test
    void aRecordOverTheBoundIsAGoodWriteAndOneWarning() {
        byte[] heavy = new byte[RecordBound.BYTES];
        container.holds(KIT.withUnread(List.of(new CompanionRecord.Unread(2, heavy))));
        RecordKeeper keeper = login();
        keeper.open(keeper.read().record().unread());
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(CHANGED));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(CHANGED));
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(KIT));
        assertEquals(State.OPEN, keeper.state());
        assertEquals(1, said.size(), said.toString());
    }

    @Test
    void anItemTooBigForOneArrayIsLeftOutWithNoFreezeAndNoWriteUntilThePackChanges() {
        Map<Integer, byte[]> slots = new TreeMap<>(KIT.slots());
        slots.put(5, new byte[RecordBound.ARRAY_LIMIT]);
        CompanionRecord withIt = new CompanionRecord(slots, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
        RecordKeeper keeper = keeperIn(State.OPEN);
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(withIt));
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(withIt));
        assertEquals(State.OPEN, keeper.state());
        assertEquals(KIT, container.held());
        assertEquals(1, said.size(), said.toString());
    }

    // The freeze (3 and 10.6).

    @Test
    void aWriteThatThrowsLeavesTheOldRecordAndSaysItsCauseOnce() {
        RecordKeeper keeper = keeperIn(State.OPEN);
        container.writes = Throwing.BEFORE_IT_TOOK;
        assertEquals(Result.FAILED, keeper.compareAndWrite(CHANGED));
        assertEquals(OptionalInt.empty(), keeper.mend(CHANGED));
        assertEquals(OptionalInt.empty(), keeper.mend(CHANGED));
        assertEquals(KIT, container.held());
        assertEquals(1, said.size(), said.toString());
        assertEquals(0, keeper.waitSeconds(), "no save was made, so none has failed");
    }

    @Test
    void anErrorInAWriteFreezesTooAndGoesOnToTheCaller() {
        RecordKeeper keeper = new RecordKeeper(new RecordKeeper.Container() {
            @Override
            public Reading read() {
                return Reading.of(KIT);
            }

            @Override
            public CompanionRecord.Written write(CompanionRecord record) {
                throw new OutOfMemoryError("as section 3 names it");
            }
        }, new BoundedLog(said::add, 10));
        keeper.read();
        keeper.open(List.of());
        assertThrows(OutOfMemoryError.class, () -> keeper.compareAndWrite(CHANGED));
        assertEquals(State.FROZEN, keeper.state());
    }

    @Test
    void theMendedWriteIsWholeEvenIfThePackIsAsTheBaseSinceTheContainerMayHaveTakenTheOther() {
        RecordKeeper keeper = keeperIn(State.OPEN);
        container.writes = Throwing.AFTER_IT_TOOK;
        assertEquals(Result.FAILED, keeper.compareAndWrite(CHANGED));
        container.writes = Throwing.NEVER;
        assertEquals(CHANGED, container.held());
        assertTrue(keeper.mend(KIT).isPresent());
        assertEquals(KIT, container.held());
    }

    @Test
    void theNextSaveWaitsTwiceAsLongEachTimeUpToAMinute() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        List<Integer> waits = new ArrayList<>();
        for (int saves = 0; saves < 8; saves++) {
            keeper.markNotFound(keeper.mend(CHANGED).orElseThrow());
            waits.add(keeper.waitSeconds());
        }
        assertEquals(List.of(1, 2, 4, 8, 16, 32, 60, 60), waits);
        assertEquals(State.FROZEN, keeper.state());
    }

    @Test
    void oneTryAtATime() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        keeper.mend(CHANGED);
        assertThrows(IllegalStateException.class, () -> keeper.mend(CHANGED));
        assertEquals(1, container.asked);
    }

    @Test
    void aGoodAnswerAfterItsTryIsOverLiftsNothingEvenBeforeTheNextTryHasBegun() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        int first = keeper.mend(CHANGED).orElseThrow();
        keeper.markNotFound(first);
        keeper.markFound(first);
        assertEquals(State.FROZEN, keeper.state());

        int second = keeper.mend(CHANGED).orElseThrow();
        keeper.markFound(first);
        assertEquals(State.FROZEN, keeper.state(), "an earlier try's answer, with a later one open");
        keeper.markNotFound(first);
        assertEquals(1, keeper.waitSeconds(), "it ends no later try either");
        keeper.markFound(second);
        assertEquals(State.OPEN, keeper.state());
    }

    @Test
    void anAnswerOfAnEarlierFreezeDoesNotLiftALaterOne() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        int first = keeper.mend(CHANGED).orElseThrow();
        keeper.markFound(first);
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.compareAndWrite(KIT);
        container.writes = Throwing.NEVER;
        int second = keeper.mend(KIT).orElseThrow();
        keeper.markFound(first);
        assertFalse(first == second);
        assertEquals(State.FROZEN, keeper.state());
    }

    @Test
    void anAnswerAfterTheQuitOpensNothing() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        int open = keeper.mend(CHANGED).orElseThrow();
        keeper.quit(CHANGED);
        keeper.markFound(open);
        assertEquals(State.CLOSED, keeper.state());
    }

    @Test
    void onceLiftedTheMendedRecordIsTheBase() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        keeper.markFound(keeper.mend(CHANGED).orElseThrow());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(CHANGED));
        assertEquals(CHANGED, container.held());
    }

    // The quit and the stop (3 and 10.3).

    @Test
    void theQuitWritesThePackAndTheSecondFindsTheKeeperClosed() {
        RecordKeeper keeper = keeperIn(State.OPEN);
        assertEquals(Result.WRITTEN, keeper.quit(CHANGED));
        assertEquals(CHANGED, container.held());
        assertEquals(Result.NOTHING, keeper.quit(KIT));
        assertEquals(CHANGED, container.held());
    }

    @Test
    void aQuitWhoseWriteThrowsLeavesTheRecordAndStillCloses() {
        RecordKeeper keeper = keeperIn(State.OPEN);
        container.writes = Throwing.BEFORE_IT_TOOK;
        assertEquals(Result.FAILED, keeper.quit(CHANGED));
        assertEquals(State.CLOSED, keeper.state());
        assertEquals(KIT, container.held());
    }

    @Test
    void aFrozenPackIsTriedOnceMoreAtTheQuit() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        assertEquals(Result.WRITTEN, keeper.quit(CHANGED));
        assertEquals(1, container.asked);
        assertEquals(CHANGED, container.held());
    }

    @Test
    void aFrozenPackWhoseLastTryThrowsLeavesTheOldRecord() {
        RecordKeeper keeper = keeperIn(State.FROZEN);
        container.writes = Throwing.BEFORE_IT_TOOK;
        assertEquals(Result.FAILED, keeper.quit(CHANGED));
        assertEquals(State.CLOSED, keeper.state());
        assertEquals(1, container.asked);
        assertEquals(KIT, container.held());
    }

    @Test
    void aClosedKeeperWritesNothing() {
        RecordKeeper old = keeperIn(State.CLOSED);
        RecordKeeper present = login();
        present.read();
        present.open(List.of());
        present.compareAndWrite(CHANGED);
        assertEquals(Result.NOTHING, old.compareAndWrite(KIT));
        assertEquals(OptionalInt.empty(), old.mend(KIT));
        assertEquals(Result.NOTHING, old.quit(KIT));
        assertEquals(CHANGED, container.held(), "the present login's record");
    }
}
