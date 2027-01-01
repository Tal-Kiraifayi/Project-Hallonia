package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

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

        MapRecordStore store = new MapRecordStore();
        boolean there;
        boolean readThrows;
        Throwing writes = Throwing.NEVER;
        /** Writes asked for, those that threw too, and records the container took. */
        int asked;
        int taken;
        /** What calls back from inside a step, once each: a container that breaks its contract. */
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

        /** The format number of the record that cannot be read, once it is set aside; null: none is. */
        Integer setAside;

        @Override
        public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
            asked++;
            numbers.add(OptionalInt.empty());
            if (writes == Throwing.IN_THE_BUILDING) {
                throw new IllegalStateException("not built");
            }
            Integer old = store.integer("format");
            CompanionRecord.Written written = first.write(new MapRecordStore());
            return new RecordKeeper.SetAside(new RecordKeeper.Built(written, () -> {
                MapRecordStore unreadable = store;
                store = new MapRecordStore();
                try {
                    set(first, OptionalInt.empty());
                } catch (RuntimeException | Error threw) {
                    store = unreadable;
                    throw threw;
                }
                setAside = old;
            }), () -> "aside, format " + old);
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
        UNREADABLE_AND_THE_FIRST_SET_OVER_IT {
            @Override
            void happen(RecordKeeper<String> keeper, PlayersContainer container) {
                container.holdsANewerRecord();
                keeper.read();
                keeper.openOverWhatCannotBeRead(now(KIT));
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
    /** What calls back from inside the lookup of a piece that is too big, once. */
    private Runnable whenLookedUp = () -> { };

    private RecordKeeper<String> login() {
        return new RecordKeeper<>(container, new BoundedLog(this::say, 10), String::equals);
    }

    private void say(String line) {
        said.add(line);
        Runnable callback = whenSaid;
        whenSaid = () -> { };
        callback.run();
    }

    /**
     * The settled pack as this record, with these pieces whose bytes cannot be made; what is too big for an array is
     * HEAVY.
     */
    private static RecordKeeper.Pack<String> now(CompanionRecord asRecord, String... withoutBytes) {
        return new RecordKeeper.Pack<>(asRecord, List.of(withoutBytes), place -> HEAVY, true);
    }

    /** The same pack while a click is under way. */
    private static RecordKeeper.Pack<String> inAClick(CompanionRecord asRecord, String... withoutBytes) {
        return new RecordKeeper.Pack<>(asRecord, List.of(withoutBytes), place -> HEAVY, false);
    }

    /** The settled pack with a piece that is too big as well: its lookup calls back, and the log has a line to say. */
    private RecordKeeper.Pack<String> withAHeavyOne(CompanionRecord asRecord) {
        return new RecordKeeper.Pack<>(withOneTooBig(asRecord, 5), List.of(), place -> {
            Runnable callback = whenLookedUp;
            whenLookedUp = () -> { };
            callback.run();
            return HEAVY;
        }, true);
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

    // The table: every state with every event, 52 pairs. "asked" is how often the container is asked to write.

    @ParameterizedTest(name = "{0} and {1}: {2}, asked to write {3} times")
    @CsvSource(textBlock = """
            NEW,    UNREADABLE,                NEW,     0
            NEW,    UNREADABLE_AND_THE_FIRST_SET_OVER_IT, OPEN, 1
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
            OPEN,   UNREADABLE_AND_THE_FIRST_SET_OVER_IT, REFUSED, 0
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
            FROZEN, UNREADABLE_AND_THE_FIRST_SET_OVER_IT, REFUSED, 0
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
            CLOSED, UNREADABLE_AND_THE_FIRST_SET_OVER_IT, REFUSED, 0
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
        assertThrows(IllegalStateException.class, () -> keeper.openOverWhatCannotBeRead(now(KIT)));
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
    void aRecordThatCannotBeReadLeavesTheKeeperNewAndWritesNothing() {
        container.holdsANewerRecord();
        RecordKeeper<String> keeper = login();
        Reading reading = keeper.read();
        assertEquals(Reading.Kind.UNREADABLE, reading.kind());
        assertEquals(Reading.Cause.NEWER_FORMAT, reading.cause());
        assertEquals(Integer.valueOf(NEWER_FORMAT), reading.formatFound());
        assertEquals(State.NEW, keeper.state());
        assertThrows(IllegalStateException.class, () -> keeper.openWithFirst(now(KIT)), "it is no missing record");
        assertThrows(IllegalStateException.class, () -> keeper.open(restored(KIT)));
        assertEquals(Result.NOTHING, keeper.quit(now(KIT)), "a keeper that never opened writes nothing");
        assertEquals(0, container.asked);
        assertEquals(NEWER_FORMAT, container.store.integer("format"));
    }

    @Test
    void aRecordThatCannotBeReadIsReplacedByTheFirstRecordWithTheOldBytesAside() {
        container.holdsANewerRecord();
        RecordKeeper<String> keeper = login();
        keeper.read();
        assertEquals("aside, format " + NEWER_FORMAT, keeper.openOverWhatCannotBeRead(now(KIT)));
        assertEquals(State.OPEN, keeper.state());
        assertEquals(KIT, container.held());
        assertEquals(Integer.valueOf(NEWER_FORMAT), container.setAside);
        assertEquals(1, container.asked);
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(KIT)), "the first record is the base");
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(CHANGED)), "from then on it is saved as usual");
        assertEquals(CHANGED, container.held());
        assertEquals(2, container.asked);
    }

    @Test
    void aFirstRecordSetOverWhatCannotBeReadThatThrowsClosesTheKeeper() {
        container.holdsANewerRecord();
        container.writes = Throwing.BEFORE_IT_TOOK;
        RecordKeeper<String> keeper = login();
        keeper.read();
        assertThrows(IllegalStateException.class, () -> keeper.openOverWhatCannotBeRead(now(KIT)));
        assertEquals(State.CLOSED, keeper.state());
        assertEquals(NEWER_FORMAT, container.store.integer("format"), "nothing was written over it");
        assertNull(container.setAside);
        assertEquals(Result.NOTHING, keeper.quit(now(KIT)));
    }

    /** Issue 478: the same record handed over again is looked at once; another one, equal or not, is looked at. */
    @Test
    void oneHundredIdleLooksMakeTheWholeRecordOnce() {
        container.holds(KIT);
        RecordKeeper<String> keeper = login();
        keeper.open(restored(keeper.read().record()));
        RecordKeeper.Pack<String> same = now(KIT);
        for (int tick = 0; tick < 100; tick++) {
            assertEquals(Result.UNCHANGED, keeper.compareAndWrite(same));
        }
        assertEquals(1, keeper.fullLooks());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(KIT.copy())), "another record, equal: looked at");
        assertEquals(2, keeper.fullLooks());
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(CHANGED)), "a change is never missed");
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(same), "the base moved on: looked at again");
        assertEquals(KIT, container.held());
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

    /** What the door's rule 2 counts beside the pack (section 10.4). */
    @Test
    void theKeeperSaysWhatItCarriesOnUnread() {
        CompanionRecord.Unread ruby = new CompanionRecord.Unread(3, bytes("ruby"));
        container.holds(KIT.withUnread(List.of(ruby)));
        RecordKeeper<String> keeper = login();
        assertEquals(List.of(), keeper.stillUnread(), "before the opening");
        CompanionRecord found = keeper.read().record();
        keeper.open(Restored.of(found, raw -> Optional.of(new String(raw, StandardCharsets.UTF_8))
                .filter(item -> !item.equals("ruby"))));
        assertEquals(List.of(ruby), keeper.stillUnread());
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

    // The image the quit leaves for a second login (3 and 10.2).

    /** With the unread bytes and without what was left out; also when the quit had nothing to write. */
    @ParameterizedTest(name = "the quit has something to write: {0}")
    @ValueSource(booleans = {true, false})
    void theQuitLeavesAnImageOfWhatTheContainerHoldsWrittenAnewOrNot(boolean changed) {
        CompanionRecord.Unread ruby = new CompanionRecord.Unread(3, bytes("ruby"));
        container.holds(KIT.withUnread(List.of(ruby)));
        RecordKeeper<String> keeper = login();
        keeper.read();
        keeper.openOnThePackInMemory();
        assertEquals(Optional.empty(), keeper.imageOfTheQuit(), "before the quit");
        CompanionRecord last = changed ? CHANGED : KIT;
        assertEquals(changed ? Result.WRITTEN : Result.UNCHANGED, keeper.quit(now(withOneTooBig(last, 5), X)));
        assertEquals(Optional.of(last.withUnread(List.of(ruby))), keeper.imageOfTheQuit());
        assertEquals(Optional.of(container.held()), keeper.imageOfTheQuit());
        keeper.quit(now(pack(Map.of())));
        assertEquals(Optional.of(container.held()), keeper.imageOfTheQuit(), "a second quit changes nothing");
    }

    @ParameterizedTest
    @EnumSource(value = Throwing.class, names = "NEVER", mode = EnumSource.Mode.EXCLUDE)
    void aQuitWhoseLastWriteThrewLeavesNoImage(Throwing how) {
        for (State from : List.of(State.OPEN, State.FROZEN)) {
            container.there = false;
            RecordKeeper<String> keeper = keeperIn(from);
            container.writes = how;
            if (how == Throwing.AN_ERROR) {
                assertThrows(OutOfMemoryError.class, () -> keeper.quit(now(CHANGED)));
            } else {
                assertEquals(Result.FAILED, keeper.quit(now(CHANGED)));
            }
            container.writes = Throwing.NEVER;
            assertEquals(Optional.empty(), keeper.imageOfTheQuit(), "from " + from);
        }
    }

    @Test
    void aFrozenKeeperWhoseLastTryIsGoodLeavesAnImageAndOneThatNeverOpenedNone() {
        RecordKeeper<String> frozen = keeperIn(State.FROZEN);
        frozen.quit(now(CHANGED));
        assertEquals(Optional.of(CHANGED), frozen.imageOfTheQuit());
        RecordKeeper<String> never = login();
        never.quit(now(KIT));
        assertEquals(Optional.empty(), never.imageOfTheQuit());
    }

    /** Fails if the image shares an array with the record the keeper holds. */
    @Test
    void theImageCannotBeChangedThroughTheRecordItWasMadeOf() {
        CompanionRecord found = pack(Map.of(0, "sword"), "bread")
                .withUnread(List.of(new CompanionRecord.Unread(3, bytes("ruby"))));
        CompanionRecord copy = found.copy();
        found.slots().get(0)[0]++;
        found.beside().getFirst()[0]++;
        found.unread().getFirst().bytes()[0]++;
        assertEquals(pack(Map.of(0, "sword"), "bread")
                .withUnread(List.of(new CompanionRecord.Unread(3, bytes("ruby")))), copy);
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
        assertTrue(said.getFirst().contains("written whole"), said.toString());
    }

    private static CompanionRecord withOneTooBig(CompanionRecord pack, int slot) {
        Map<Integer, byte[]> slots = new TreeMap<>(pack.slots());
        slots.put(slot, new byte[RecordBound.ARRAY_LIMIT]);
        return new CompanionRecord(slots, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
    }

    @Test
    void aNewPieceTooBigForOneArrayIsLeftOutWithNoWriteAndCounted() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(withOneTooBig(KIT, 5))));
        assertEquals(List.of(HEAVY), keeper.leftOut());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(withOneTooBig(KIT, 7))));
        assertEquals(List.of(HEAVY), keeper.leftOut(), "once, wherever it lies");
        assertEquals(1, said.size(), said.toString());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(KIT)));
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

    /** Fails if the line looks only at what is too big for an array. */
    @Test
    void norWhenOnlyAPieceWithoutBytesWasLeftOut() {
        CompanionRecord.Unread heavy = new CompanionRecord.Unread(2, new byte[RecordBound.BYTES]);
        container.holds(KIT.withUnread(List.of(heavy)));
        RecordKeeper<String> keeper = login();
        keeper.read();
        keeper.openOnThePackInMemory();
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(now(CHANGED, X)));
        assertEquals(1, said.size(), said.toString());
        assertTrue(said.getFirst().contains("over the bound"), said.toString());
        assertFalse(said.getFirst().contains("whole"), said.toString());
    }

    // What is in no record the container may hold now (3).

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
        keeper.compareAndWrite(now(holding(2 - leftOut, false), times(leftOut)));
        assertEquals(List.of(times(leftOut)), keeper.leftOut(), "the case's start");
        return keeper;
    }

    private static String[] times(int count) {
        return Collections.nCopies(count, X).toArray(String[]::new);
    }

    /**
     * Two equal pieces; the container may hold the old record or the new one after the throw, so those left out of both
     * are counted. Fails without {@code cutTo}, or with it after the set; and if a quit that throws counts anew.
     */
    @ParameterizedTest(name = "left out of the old {0}, of the new {1}: counted {2}")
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
    void afterASetThatThrewOnlyWhatIsInNeitherRecordIsCounted(int old, int fresh, int inNeither) {
        for (Throwing when : List.of(Throwing.BEFORE_IT_TOOK, Throwing.AFTER_IT_TOOK)) {
            for (Throwing atTheQuit : List.of(Throwing.NEVER, when)) {
                container.writes = Throwing.NEVER;
                container.there = false;
                RecordKeeper<String> keeper = keeperLeavingOut(old);
                container.writes = when;
                RecordKeeper.Pack<String> pack = now(holding(2 - fresh, true), times(fresh));
                assertEquals(Result.FAILED, keeper.compareAndWrite(pack));
                assertEquals(List.of(times(inNeither)), keeper.leftOut(), when.toString());

                container.writes = atTheQuit;
                keeper.quit(pack);
                int handedOver = atTheQuit == Throwing.NEVER ? fresh : inNeither;
                assertEquals(List.of(times(handedOver)), keeper.leftOut(), when + ", then at the quit " + atTheQuit);
            }
        }
    }

    /** Nothing was set, so the container has the old record. Fails if the cut comes before the building. */
    @Test
    void aBuildingThatThrowsKeepsTheCountAlsoAtTheQuit() {
        RecordKeeper<String> keeper = keeperLeavingOut(1);
        container.writes = Throwing.IN_THE_BUILDING;
        assertEquals(Result.FAILED, keeper.compareAndWrite(now(holding(2, true))));
        assertEquals(List.of(X), keeper.leftOut());
        assertEquals(State.FROZEN, keeper.state());
        assertEquals(Result.FAILED, keeper.quit(now(holding(2, true))));
        assertEquals(List.of(X), keeper.leftOut());
    }

    /** The container still holds A, which has the X. Fails if a cut starts from the base again. */
    @Test
    void theCutNeverGivesBackWhatAnEarlierOneTook() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        keeper.compareAndWrite(now(KIT, X));
        assertEquals(List.of(X), keeper.leftOut());
        container.writes = Throwing.AFTER_IT_TOOK;
        keeper.compareAndWrite(now(holding(1, false)));
        assertEquals(List.of(), keeper.leftOut());
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.mend(now(KIT, X));
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(Result.FAILED, keeper.quit(now(KIT, X)));
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(holding(1, false), container.held());
    }

    @Test
    void aStoredPieceWhoseBytesCanNoLongerBeMadeIsCountedOnceAGoodWriteLeftItOut() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        keeper.compareAndWrite(now(holding(1, false)));
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.compareAndWrite(now(KIT, X));
        assertEquals(List.of(), keeper.leftOut(), "the record still has it");
        container.writes = Throwing.NEVER;
        assertTrue(keeper.mend(now(KIT, X)).isPresent());
        assertEquals(KIT, container.held());
        assertEquals(List.of(X), keeper.leftOut(), "it is in no record");
    }

    /** Fails if an unsettled comparison or a good unsettled write counts anew: a piece may be on its way out then. */
    @Test
    void insideAClickNothingIsCountedAnew() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(inAClick(KIT, X)));
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(inAClick(CHANGED, X)));
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(now(CHANGED, X)));
        assertEquals(List.of(X), keeper.leftOut(), "the next tick counts it");
    }

    /** Fails if an unsettled write replaces the count, or takes it all away. */
    @Test
    void insideAClickAGoodWriteStillCutsTheCount() {
        RecordKeeper<String> keeper = keeperLeavingOut(2);
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(inAClick(holding(1, true), X)));
        assertEquals(List.of(X), keeper.leftOut());
    }

    /** Fails without {@code pack.settled()} in {@code mend}, and if a refused call uses a number up. */
    @Test
    void aFreezeIsNotMendedInsideAClick() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        assertThrows(IllegalStateException.class, () -> keeper.mend(inAClick(CHANGED, X)));
        assertEquals(State.FROZEN, keeper.state());
        assertEquals(0, container.asked);
        assertEquals(List.of(), keeper.leftOut());
        assertEquals(OptionalInt.of(1), keeper.mend(now(CHANGED, X)));
    }

    @Test
    void afterTheQuitTheListIsReadable() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        assertEquals(Result.UNCHANGED, keeper.quit(now(KIT, X)));
        assertEquals(List.of(X), keeper.leftOut(), "for the hand-over");
        assertEquals(List.of(), login().leftOut(), "none before the opening");
    }

    // One call at a time, and what the log may do (10.6: closed, for good).

    private static final CompanionRecord LAST = pack(Map.of(0, "last"));

    /** The calls inside which code that is not the keeper's runs. */
    private enum Call { READ, OPEN_WITH_FIRST, COMPARE_CHANGED, COMPARE_THE_SAME, MEND, QUIT }

    /** Where it runs. */
    private enum Point { READING, BUILDING, LOOKING_UP, SETTING }

    private RecordKeeper<String> keeperReadyFor(Call call) {
        return switch (call) {
            case READ -> {
                container.holds(KIT);
                yield login();
            }
            case OPEN_WITH_FIRST -> {
                RecordKeeper<String> keeper = login();
                keeper.read();
                yield keeper;
            }
            case COMPARE_CHANGED, COMPARE_THE_SAME, QUIT -> keeperIn(State.OPEN);
            case MEND -> keeperIn(State.FROZEN);
        };
    }

    /** Makes the call with a pack that brings it to every point it has. */
    private void make(Call call, RecordKeeper<String> keeper) {
        switch (call) {
            case READ -> keeper.read();
            case OPEN_WITH_FIRST -> keeper.openWithFirst(withAHeavyOne(KIT));
            case COMPARE_CHANGED -> keeper.compareAndWrite(withAHeavyOne(CHANGED));
            case COMPARE_THE_SAME -> keeper.compareAndWrite(withAHeavyOne(KIT));
            case MEND -> begun = keeper.mend(withAHeavyOne(CHANGED));
            case QUIT -> keeper.quit(withAHeavyOne(CHANGED));
        }
    }

    /** What the last {@code mend} of {@link #make} gave. */
    private OptionalInt begun = OptionalInt.empty();

    private void callBackAt(Point point, Runnable callback) {
        switch (point) {
            case READING -> container.inRead = callback;
            case BUILDING -> container.inBuild = callback;
            case LOOKING_UP -> whenLookedUp = callback;
            case SETTING -> container.inSet = callback;
        }
    }

    /** Every call that can change something is refused because another one runs, not only for the state. */
    private void assertAllIsRefusedAndNothingChanges(RecordKeeper<String> keeper) {
        State state = keeper.state();
        List<String> leftOut = keeper.leftOut();
        int asked = container.asked;
        int taken = container.taken;
        RecordKeeper.Pack<String> other = now(LAST, X);
        List<Executable> calls = List.of(
                () -> keeper.read(),
                () -> keeper.openWithFirst(other),
                () -> keeper.open(restored(LAST)),
                () -> keeper.openOnThePackInMemory(),
                () -> keeper.joinThrew(),
                () -> keeper.compareAndWrite(other),
                () -> keeper.compareAndWrite(inAClick(LAST, X)),
                () -> keeper.mend(other),
                () -> keeper.markFound(1),
                () -> keeper.markNotFound(1),
                () -> keeper.quit(other));
        for (Executable each : calls) {
            String why = assertThrows(IllegalStateException.class, each).getMessage();
            assertTrue(why.contains("in the middle of another call"), why);
        }
        assertEquals(state, keeper.state());
        assertEquals(leftOut, keeper.leftOut());
        assertEquals(asked, container.asked);
        assertEquals(taken, container.taken);
    }

    /**
     * The container and the lookups break their contract here and call back. The call that runs ends as if they had
     * not. Fails without {@code running} in {@code alone}, for each call that does not go through it.
     */
    @ParameterizedTest(name = "inside {0}, {1}: then {2}, holding {3}, {4} times set")
    @CsvSource(textBlock = """
            READ,             READING,    NEW,    KIT,     0
            OPEN_WITH_FIRST,  BUILDING,   OPEN,   KIT,     1
            OPEN_WITH_FIRST,  LOOKING_UP, OPEN,   KIT,     1
            OPEN_WITH_FIRST,  SETTING,    OPEN,   KIT,     1
            COMPARE_CHANGED,  BUILDING,   OPEN,   CHANGED, 1
            COMPARE_CHANGED,  LOOKING_UP, OPEN,   CHANGED, 1
            COMPARE_CHANGED,  SETTING,    OPEN,   CHANGED, 1
            COMPARE_THE_SAME, LOOKING_UP, OPEN,   KIT,     0
            MEND,             BUILDING,   FROZEN, CHANGED, 1
            MEND,             LOOKING_UP, FROZEN, CHANGED, 1
            MEND,             SETTING,    FROZEN, CHANGED, 1
            QUIT,             BUILDING,   CLOSED, CHANGED, 1
            QUIT,             LOOKING_UP, CLOSED, CHANGED, 1
            QUIT,             SETTING,    CLOSED, CHANGED, 1
            """)
    void aCallFromInsideAnotherIsRefusedAndChangesNothing(Call call, Point point, State after, String held, int taken) {
        RecordKeeper<String> keeper = keeperReadyFor(call);
        List<Point> reached = new ArrayList<>();
        callBackAt(point, () -> {
            assertAllIsRefusedAndNothingChanges(keeper);
            reached.add(point);
        });
        make(call, keeper);
        assertEquals(List.of(point), reached, "the case came to its point");
        assertEquals(after, keeper.state());
        assertEquals(held.equals("KIT") ? KIT : CHANGED, container.held());
        assertEquals(taken, container.taken);
        assertEquals(call == Call.READ ? List.of() : List.of(HEAVY), keeper.leftOut());
        assertEquals(call == Call.MEND ? OptionalInt.of(1) : OptionalInt.empty(), begun);
    }

    /** Fails if the guard is not left after a throw. */
    @Test
    void aRefusalTheContainerDoesNotCatchIsAThrowOfItsWriteAndTheRealQuitStillComes() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.inSet = () -> keeper.quit(now(LAST));
        assertEquals(Result.FAILED, keeper.compareAndWrite(now(CHANGED)));
        assertEquals(State.FROZEN, keeper.state());
        assertEquals(KIT, container.held());
        assertEquals(Result.WRITTEN, keeper.quit(now(LAST)));
        assertEquals(LAST, container.held());
    }

    /**
     * The game may save the player as soon as the quit returns, so all must be right by then and not only when the call
     * whose line it was returns. Fails if a line is said inside the guard, or if {@code mend} does not ask for its try
     * again after the lines.
     */
    @ParameterizedTest(name = "a line of {0}, throwing {1}: {2} times set")
    @CsvSource(textBlock = """
            OPEN_WITH_FIRST,  NEVER,           2
            COMPARE_CHANGED,  NEVER,           2
            COMPARE_CHANGED,  IN_THE_BUILDING, 1
            COMPARE_CHANGED,  BEFORE_IT_TOOK,  1
            COMPARE_CHANGED,  AFTER_IT_TOOK,   2
            COMPARE_CHANGED,  AN_ERROR,        1
            COMPARE_THE_SAME, NEVER,           1
            MEND,             NEVER,           2
            """)
    void aQuitFromTheLogIsARealOneAndASaveRightAfterItHasTheLastRecord(Call call, Throwing throwing, int taken) {
        RecordKeeper<String> keeper = keeperReadyFor(call);
        container.writes = throwing;
        List<CompanionRecord> saved = new ArrayList<>();
        whenSaid = () -> {
            container.writes = Throwing.NEVER;
            assertEquals(Result.WRITTEN, keeper.quit(now(LAST, X)));
            saved.add(container.held());
            assertEquals(State.CLOSED, keeper.state());
            assertEquals(List.of(X), keeper.leftOut(), "for the hand-over");
        };
        if (throwing == Throwing.AN_ERROR) {
            assertThrows(OutOfMemoryError.class, () -> make(call, keeper));
        } else {
            make(call, keeper);
        }
        assertEquals(List.of(LAST), saved);
        assertEquals(LAST, container.held());
        assertEquals(taken, container.taken);
        assertEquals(OptionalInt.empty(), begun, "no try is given out for a closed login");
        assertEquals(OptionalInt.empty(), container.mark);
        assertEquals(List.of(X), keeper.leftOut());
        assertClosedForGood(keeper);
    }

    /** A keeper whose next good write has two lines to say: over the bound, and one piece too big. */
    private RecordKeeper<String> keeperWithTwoLinesToSay() {
        container.holds(KIT.withUnread(List.of(new CompanionRecord.Unread(2, new byte[RecordBound.BYTES]))));
        RecordKeeper<String> keeper = login();
        keeper.read();
        keeper.openOnThePackInMemory();
        return keeper;
    }

    @Test
    void aLogLineThatThrowsLosesNoOtherAndChangesNothing() {
        RecordKeeper<String> keeper = keeperWithTwoLinesToSay();
        whenSaid = () -> {
            throw new IllegalStateException("the log's");
        };
        assertEquals(Result.WRITTEN, keeper.compareAndWrite(withAHeavyOne(CHANGED)));
        assertEquals(2, said.size(), said.toString());
        assertEquals(State.OPEN, keeper.state());
        assertEquals(List.of(HEAVY), keeper.leftOut());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(withAHeavyOne(CHANGED)));
    }

    /** Fails if the lines are said inside the guard, where an Error freezes, and without the {@code finally}. */
    @Test
    void anErrorOfTheLogGoesOnButFreezesNothingAndLosesNoOtherLine() {
        RecordKeeper<String> keeper = keeperWithTwoLinesToSay();
        whenSaid = () -> {
            throw new OutOfMemoryError("the log's");
        };
        assertThrows(OutOfMemoryError.class, () -> keeper.compareAndWrite(withAHeavyOne(CHANGED)));
        assertEquals(2, said.size(), said.toString());
        assertEquals(State.OPEN, keeper.state());
        assertEquals(Result.UNCHANGED, keeper.compareAndWrite(withAHeavyOne(CHANGED)));
    }

    /** Fails if the try stays open: its number was given to nobody, so no other could begin until the quit. */
    @Test
    void anErrorOfTheLogAfterAGoodMendEndsThatTryAndTheNextOneMayBegin() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        whenSaid = () -> {
            throw new OutOfMemoryError("the log's");
        };
        assertThrows(OutOfMemoryError.class, () -> keeper.mend(withAHeavyOne(CHANGED)));
        assertEquals(State.FROZEN, keeper.state());
        int lost = container.mark.orElseThrow();
        whenSaid = () -> { };
        int next = keeper.mend(now(CHANGED)).orElseThrow();
        assertNotEquals(lost, next, "the lost number is used up");
        keeper.markFound(lost);
        assertEquals(State.FROZEN, keeper.state(), "an answer for the lost try");
        keeper.markFound(next);
        assertEquals(State.OPEN, keeper.state());
    }

    /** Fails if a call gives out whichever try is open: two callers would then act on one. */
    @Test
    void aTryBegunFromTheLogOfAnotherMendIsGivenToItsOwnCallerOnly() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        List<Integer> begunInside = new ArrayList<>();
        int first = keeper.mend(now(CHANGED)).orElseThrow() + 1;
        keeper.markNotFound(first - 1);
        whenSaid = () -> {
            keeper.markNotFound(first);
            begunInside.add(keeper.mend(now(CHANGED)).orElseThrow());
        };
        assertTrue(keeper.mend(withAHeavyOne(CHANGED)).isEmpty(), "the outer call's own try is over");
        assertEquals(List.of(first + 1), begunInside);
        keeper.markFound(first);
        assertEquals(State.FROZEN, keeper.state());
        keeper.markFound(first + 1);
        assertEquals(State.OPEN, keeper.state());
    }

    /** Fails if a refused call ends the try that is open. */
    @Test
    void aMendRefusedWhileATryIsOpenLeavesThatTryOpen() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        int open = keeper.mend(now(CHANGED)).orElseThrow();
        assertThrows(IllegalStateException.class, () -> keeper.mend(now(CHANGED)));
        keeper.markFound(open);
        assertEquals(State.OPEN, keeper.state());
    }

    /** Fails if a plain {@code finally} says the lines: the log's Error then hides the write's. */
    @Test
    void ofTwoErrorsTheWritesGoesOnWithTheLogsBesideIt() {
        RecordKeeper<String> keeper = keeperIn(State.OPEN);
        container.writes = Throwing.AN_ERROR;
        OutOfMemoryError ofTheLog = new OutOfMemoryError("the log's");
        whenSaid = () -> {
            throw ofTheLog;
        };
        Error thrown = assertThrows(OutOfMemoryError.class, () -> keeper.compareAndWrite(now(CHANGED)));
        assertNotEquals(ofTheLog, thrown);
        assertEquals(List.of(ofTheLog), List.of(thrown.getSuppressed()));
        assertEquals(State.FROZEN, keeper.state());
        container.writes = Throwing.NEVER;
        assertTrue(keeper.mend(now(CHANGED)).isPresent(), "the guard was left");
    }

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
     * after the log: the quit then compares and writes nothing.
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

    /** Fails if {@code contained} takes no Error. */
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
     * nothing after the quit. Fails if {@code close} leaves the try open.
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

    /** Fails without {@code waitSeconds = 0} in {@code contained}, and if a freeze sets the number back. */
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

    /** Fails if a write that throws counts as a save that was not confirmed, or starts the waits again. */
    @ParameterizedTest
    @EnumSource(value = Throwing.class, names = "NEVER", mode = EnumSource.Mode.EXCLUDE)
    void aMendedWriteThatThrowsLeavesTheWaitAsItIs(Throwing throwing) {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        keeper.markNotFound(keeper.mend(now(CHANGED)).orElseThrow());
        keeper.markNotFound(keeper.mend(now(CHANGED)).orElseThrow());
        assertEquals(2, keeper.waitSeconds());
        container.writes = throwing;
        if (throwing == Throwing.AN_ERROR) {
            assertThrows(OutOfMemoryError.class, () -> keeper.mend(now(CHANGED)));
        } else {
            assertEquals(OptionalInt.empty(), keeper.mend(now(CHANGED)));
        }
        assertEquals(2, keeper.waitSeconds());
        container.writes = Throwing.NEVER;
        keeper.markNotFound(keeper.mend(now(CHANGED)).orElseThrow());
        assertEquals(4, keeper.waitSeconds());
    }

    /** Fails without {@code isOver(WRITE_THREW)} in {@code markFound}. */
    @Test
    void aSecondFreezeIsLoggedAgainOnceTheFirstWasLifted() {
        RecordKeeper<String> keeper = keeperIn(State.FROZEN);
        assertEquals(1, said.size(), said.toString());
        keeper.markFound(keeper.mend(now(CHANGED)).orElseThrow());
        container.writes = Throwing.BEFORE_IT_TOOK;
        keeper.compareAndWrite(now(KIT));
        assertEquals(State.FROZEN, keeper.state());
        assertEquals(2, said.size(), said.toString());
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

    /** Fails if {@code close()} comes after the last write in {@code quit}. */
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
