package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 3, the conditions of the ruling on a set that takes the record and
 * then throws, and the ruling on the hand-over: at the last write, once, by the call that closed the keeper, and after
 * a good or an unchanged one the keeper's own list. "X" is a piece with no bytes; a container that has a row "X" is
 * staged, for the count.
 */
class LeftOutAtTheQuitTest {
    private static final String X = "X";

    private CompanionRecord held;
    private boolean takes;
    private boolean throwing;
    private int readBack;
    /** Run once, inside the next set and before it takes the record; null: none. */
    private Runnable inTheNextSet;
    private Function<byte[], Optional<String>> decode = raw -> Optional.of(new String(raw, StandardCharsets.UTF_8));

    private final RecordKeeper.Container container = new RecordKeeper.Container() {
        @Override
        public Reading read() {
            return Reading.of(held);
        }

        @Override
        public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
            List<CompanionRecord.LeftOut> tooBig = record.tooBig();
            return new RecordKeeper.Built(new CompanionRecord.Written(tooBig, 0L, true), () -> {
                Runnable first = inTheNextSet;
                inTheNextSet = null;
                if (first != null) {
                    first.run();
                }
                if (!throwing || takes) {
                    held = record.without(tooBig);
                }
                if (throwing) {
                    throw new IllegalStateException("set");
                }
            });
        }

        @Override
        public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
            throw new UnsupportedOperationException("no record that cannot be read here");
        }
    };

    private static CompanionRecord record(String... slots) {
        Map<Integer, byte[]> rows = new TreeMap<>();
        for (String item : slots) {
            rows.put(rows.size(), item.getBytes(StandardCharsets.UTF_8));
        }
        return new CompanionRecord(rows, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
    }

    /** The same with one more, whose bytes no array of a record holds. */
    private static CompanionRecord withAHeavyOne(CompanionRecord others) {
        Map<Integer, byte[]> rows = new TreeMap<>(others.slots());
        rows.put(5, new byte[RecordBound.ARRAY_LIMIT]);
        return new CompanionRecord(rows, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
    }

    private static RecordKeeper.Pack<String> pack(CompanionRecord asRecord, String... withoutBytes) {
        return new RecordKeeper.Pack<>(asRecord, List.of(withoutBytes), place -> "heavy", true);
    }

    /** A login whose container holds this record, and whose last settled pack before the quit left out these. */
    private RecordKeeper<String> login(CompanionRecord before, String... leftOut) {
        held = before;
        RecordKeeper<String> keeper = new RecordKeeper<>(container, new BoundedLog(line -> { }, 10), String::equals);
        keeper.read();
        keeper.openOnThePackInMemory();
        keeper.compareAndWrite(pack(before, leftOut));
        return keeper;
    }

    private LeftOutAtTheQuit.Answer<String> afterAQuitThatThrew(RecordKeeper<String> keeper,
                                                                RecordKeeper.Pack<String> last) {
        throwing = true;
        assertEquals(RecordKeeper.Result.FAILED, keeper.quit(last), "the case's start");
        return asked(keeper, last, () -> Reading.of(held));
    }

    private LeftOutAtTheQuit.Answer<String> asked(RecordKeeper<String> keeper, RecordKeeper.Pack<String> last,
                                                  Supplier<Reading> reading) {
        return LeftOutAtTheQuit.after(keeper, last, () -> {
            readBack++;
            return reading.get();
        }, raw -> decode.apply(raw), String::equals);
    }

    private static void expect(List<String> goes, List<String> keptBack, LeftOutAtTheQuit.Answer<String> answer) {
        assertAll(
                () -> assertEquals(goes, answer.goes(), "goes to the owner"),
                () -> assertEquals(keptBack, answer.keptBack(), "kept back"),
                () -> assertEquals(keptBack.isEmpty(), answer.why().isEmpty(), "why: " + answer.why()));
    }

    /** The quit as the platform makes it: what each hand-over of this call was told to give. */
    private List<LeftOutAtTheQuit.Answer<String>> handedOverAt(RecordKeeper<String> keeper,
                                                               RecordKeeper.Pack<String> last) {
        List<LeftOutAtTheQuit.Answer<String>> handedOver = new ArrayList<>();
        LeftOutAtTheQuit.quit(keeper, last, () -> handedOver.add(asked(keeper, last, () -> Reading.of(held))));
        return handedOver;
    }

    /** Fails if a hand-over comes only after a write that threw. */
    @Test
    void afterAGoodLastWriteWhatTheRecordLeavesOutGoes() {
        List<LeftOutAtTheQuit.Answer<String>> handedOver =
                handedOverAt(login(record("sword")), pack(record("bread"), X, X));
        assertEquals(1, handedOver.size());
        expect(List.of(X, X), List.of(), handedOver.getFirst());
        assertEquals(record("bread"), held, "written, and without them");
        assertEquals(0, readBack, "the keeper's own list, not the container's");
    }

    /** The record has long been what the pack is but for this piece. */
    @Test
    void anUnchangedQuitHandsOverWhatAWriteOfBeforeLeftOut() {
        RecordKeeper<String> keeper = login(record("sword"), X);
        RecordKeeper.Pack<String> last = pack(record("sword"), X);
        List<LeftOutAtTheQuit.Answer<String>> handedOver = new ArrayList<>();
        assertEquals(RecordKeeper.Result.UNCHANGED, LeftOutAtTheQuit.quit(keeper, last,
                () -> handedOver.add(asked(keeper, last, () -> Reading.of(held)))));
        assertEquals(1, handedOver.size());
        expect(List.of(X), List.of(), handedOver.getFirst());
    }

    /** The image of the quit is what the next login compares: what is handed over is not in it. */
    @Test
    void theImageOfTheQuitHasNoneOfWhatGoes() {
        RecordKeeper<String> keeper = login(record("sword"));
        handedOverAt(keeper, pack(record("bread"), X));
        assertEquals(Optional.of(record("bread")), keeper.imageOfTheQuit());
    }

    @Test
    void whatIsTooBigForTheRecordGoesAfterAGoodWriteToo() {
        List<LeftOutAtTheQuit.Answer<String>> handedOver =
                handedOverAt(login(record("bread")), pack(withAHeavyOne(record("sword")), X));
        assertEquals(1, handedOver.size());
        expect(List.of(X, "heavy"), List.of(), handedOver.getFirst());
        assertEquals(record("sword"), held);
    }

    /** Fails if the keeper's list is given beside the container's: X would go twice. */
    @Test
    void afterAWriteThatThrewItIsTheOtherListAlone() {
        takes = true;
        RecordKeeper<String> keeper = login(record("sword"), X);
        throwing = true;
        List<LeftOutAtTheQuit.Answer<String>> handedOver = handedOverAt(keeper, pack(record("bread"), X));
        assertEquals(List.of(X), keeper.leftOut(), "it is on both lists");
        assertEquals(1, handedOver.size());
        expect(List.of(X), List.of(), handedOver.getFirst());
        assertEquals(1, readBack);
    }

    @Test
    void aFrozenKeepersLastWriteThatWorksHandsOverTheKeepersList() {
        RecordKeeper<String> keeper = login(record("sword"));
        throwing = true;
        keeper.compareAndWrite(pack(record("bread"), X));
        assertEquals(RecordKeeper.State.FROZEN, keeper.state(), "the case's start");
        throwing = false;
        List<LeftOutAtTheQuit.Answer<String>> handedOver = handedOverAt(keeper, pack(record("bread"), X));
        assertEquals(1, handedOver.size());
        expect(List.of(X), List.of(), handedOver.getFirst());
        assertEquals(0, readBack);
    }

    /** Fails if the hand-over asks only whether the keeper is closed. */
    @Test
    void onlyTheCallThatClosedTheKeeperHandsOver() {
        RecordKeeper<String> keeper = login(record("sword"), X);
        RecordKeeper.Pack<String> last = pack(record("sword"), X);
        assertEquals(1, handedOverAt(keeper, last).size());
        assertEquals(0, handedOverAt(keeper, last).size(), "the quit told twice");
        RecordKeeper<String> neverOpened =
                new RecordKeeper<>(container, new BoundedLog(line -> { }, 10), String::equals);
        assertEquals(0, handedOverAt(neverOpened, last).size(), "a login that never opened");
    }

    /** Fails if the hand-over asks only whether the keeper was at work: the quit that is refused closes nothing. */
    @Test
    void aQuitTheKeeperRefusesHandsNothingOver() {
        RecordKeeper<String> keeper = login(record("sword"), X);
        RecordKeeper.Pack<String> last = pack(record("sword"), X);
        List<LeftOutAtTheQuit.Answer<String>> handedOver = new ArrayList<>();
        inTheNextSet = () -> assertThrows(IllegalStateException.class, () -> LeftOutAtTheQuit.quit(keeper, last,
                () -> handedOver.add(asked(keeper, last, () -> Reading.of(held)))));
        keeper.compareAndWrite(pack(record("bread"), X));
        assertNull(inTheNextSet, "the case's start: the set ran");
        assertEquals(List.of(), handedOver);
        assertEquals(RecordKeeper.State.OPEN, keeper.state());
        assertEquals(1, handedOverAt(keeper, last).size(), "the real one does");
    }

    @Test
    void anErrorOfTheLastWriteGoesOnAfterTheHandOver() {
        RecordKeeper<String> keeper = login(record("sword"), X);
        RecordKeeper.Pack<String> last = pack(record("bread"), X);
        Error error = new AssertionError("set");
        inTheNextSet = () -> {
            throw error;
        };
        List<LeftOutAtTheQuit.Answer<String>> handedOver = new ArrayList<>();
        assertSame(error, assertThrows(AssertionError.class, () -> LeftOutAtTheQuit.quit(keeper, last,
                () -> handedOver.add(asked(keeper, last, () -> Reading.of(held))))));
        assertEquals(1, handedOver.size());
        expect(List.of(X), List.of(), handedOver.getFirst());
    }

    @Test
    void withNothingLeftOutTheContainerIsNotReadBack() {
        expect(List.of(), List.of(), afterAQuitThatThrew(login(record("sword")), pack(record("bread"))));
        assertEquals(0, readBack);
    }

    /** Left out by the last good write, and by this one: whichever the container holds, the piece is in neither. */
    @Test
    void aPieceTheKeeperCountedGoesWhetherTheSetTookOrNot() {
        for (boolean took : new boolean[] {false, true}) {
            throwing = false;
            takes = took;
            RecordKeeper<String> keeper = login(record("sword"), X);
            expect(List.of(X), List.of(), afterAQuitThatThrew(keeper, pack(record("bread"), X)));
        }
        assertEquals(2, readBack, "read back once each time");
    }

    /** The base held its earlier form. The new record took: the piece is in none, and off the keeper's list too. */
    @Test
    void aPieceThatLostItsBytesGoesIfTheNewRecordTook() {
        takes = true;
        RecordKeeper<String> keeper = login(record("sword", "x of before"));
        RecordKeeper.Pack<String> last = pack(record("sword"), X);
        LeftOutAtTheQuit.Answer<String> answer = afterAQuitThatThrew(keeper, last);
        assertEquals(List.of(), keeper.leftOut(), "the keeper has no proof of its own");
        expect(List.of(X), List.of(), answer);
    }

    /** Else it would be there twice: given now, and in its earlier form at the next login. */
    @Test
    void aPieceThatLostItsBytesIsKeptBackIfTheOldRecordStayed() {
        expect(List.of(), List.of(X),
                afterAQuitThatThrew(login(record("sword", "x of before")), pack(record("sword"), X)));
    }

    @Test
    void ofTwoEqualPiecesWithOneRowOneGoes() {
        expect(List.of(X), List.of(), afterAQuitThatThrew(login(record("sword", X)), pack(record("sword"), X, X)));
    }

    @Test
    void ofTwoEqualPiecesOnlyTheCountedOneGoesIfTheOtherMayBeStoredInAnEarlierForm() {
        expect(List.of(X), List.of(X),
                afterAQuitThatThrew(login(record("sword", "x of before"), X), pack(record("sword"), X, X)));
    }

    @Test
    void aPieceTooBigForOneArrayIsAskedAboutToo() {
        RecordKeeper<String> keeper = login(record("bread"));
        throwing = true;
        RecordKeeper.Pack<String> last = pack(withAHeavyOne(record("sword")));
        keeper.quit(last);
        expect(List.of("heavy"), List.of(), asked(keeper, last, () -> Reading.of(record("sword"))));
    }

    @Test
    void nothingGoesIfTheContainerCannotBeReadBack() {
        RecordKeeper<String> keeper = login(record("sword"), X);
        RecordKeeper.Pack<String> last = pack(record("bread"), X);
        throwing = true;
        keeper.quit(last);
        expect(List.of(), List.of(X), asked(keeper, last, () -> Reading.unreadable("newer")));
        LeftOutAtTheQuit.Answer<String> threw = asked(keeper, last, () -> {
            throw new IllegalStateException("read back");
        });
        expect(List.of(), List.of(X), threw);
        assertTrue(threw.why().contains("read back"), threw.why());
    }

    /** Bytes nobody can read may be the piece itself; those of before the pack was made are not. */
    @Test
    void nothingGoesIfTheContainerHoldsUnreadBytesThatAreNew() {
        CompanionRecord.Unread old = new CompanionRecord.Unread(3, new byte[] {1});
        CompanionRecord.Unread other = new CompanionRecord.Unread(4, new byte[] {2});
        RecordKeeper<String> keeper = login(record("sword").withUnread(List.of(old)), X);
        RecordKeeper.Pack<String> last = pack(record("sword", "bread"), X);
        expect(List.of(X), List.of(), afterAQuitThatThrew(keeper, last));
        expect(List.of(), List.of(X), asked(keeper, last,
                () -> Reading.of(record("sword").withUnread(List.of(old, other)))));
        decode = raw -> Optional.empty();
        expect(List.of(), List.of(X), asked(keeper, last, () -> Reading.of(record("sword", "something else"))));
    }

    @Test
    void everythingLeftOutGoesIfThereIsNoRecordAtAll() {
        RecordKeeper<String> keeper = login(record("sword"));
        RecordKeeper.Pack<String> last = pack(record("bread"), X);
        throwing = true;
        keeper.quit(last);
        expect(List.of(X), List.of(), asked(keeper, last, Reading::missing));
    }

    @Test
    void anErrorGoesOnToTheCaller() {
        RecordKeeper<String> keeper = login(record("sword"), X);
        Error error = new AssertionError("read back");
        assertSame(error, assertThrows(AssertionError.class, () -> asked(keeper, pack(record("sword"), X), () -> {
            throw error;
        })));
    }

    /** Fails if the log comes before the hand-over: a log that throws then keeps the proven pieces back. */
    @Test
    void allThatGoesIsHandedOutBeforeAnythingIsSaid() {
        List<String> done = new ArrayList<>();
        Error error = new AssertionError("log");
        assertSame(error, assertThrows(AssertionError.class, () -> LeftOutAtTheQuit.handOver(
                new LeftOutAtTheQuit.Answer<>(List.of("a", "b"), List.of("c"), "unknown"), () -> false, piece -> {
                    done.add("gives " + piece);
                    return List.of();
                }, (what, pieces) -> {
                    done.add("says " + pieces);
                    throw error;
                })));
        assertEquals(List.of("gives a", "gives b", "says [c]"), done);
    }

    /** The first piece is taken in part, the second throws, the third throws an Error; the fourth goes all the same. */
    @Test
    void whatWasNotTakenIsSaidAndNoPieceKeepsAnotherBack() {
        List<String> gives = new ArrayList<>();
        Map<String, List<String>> said = new TreeMap<>();
        Error error = new AssertionError("gives");
        assertSame(error, assertThrows(AssertionError.class, () -> LeftOutAtTheQuit.handOver(
                new LeftOutAtTheQuit.Answer<>(List.of("100 bones", "b", "c", "d"), List.of("e"), "unknown"),
                () -> false, piece -> {
                    gives.add(piece);
                    return switch (piece) {
                        case "100 bones" -> List.of("36 bones");
                        case "b" -> throw new IllegalStateException("gives");
                        case "c" -> throw error;
                        default -> List.of();
                    };
                }, said::put)));
        assertAll(
                () -> assertEquals(List.of("100 bones", "b", "c", "d"), gives),
                () -> assertEquals(Map.of(
                        "not proven to be in no record, so not handed over (unknown)", List.of("e"),
                        "in no record, and not surely taken by the owner or the ground",
                        List.of("36 bones", "b", "c")), said));
    }

    /** LIM-20: the first piece leaves items in doubt; the two after it are not given, and the log says so. */
    @Test
    void whatIsLeftOnceItemsAreInDoubtIsNotGivenAndSaidSo() {
        List<String> gives = new ArrayList<>();
        Map<String, List<String>> said = new TreeMap<>();
        LeftOutAtTheQuit.handOver(new LeftOutAtTheQuit.Answer<>(List.of("a", "b", "c"), List.of(), ""),
                () -> !gives.isEmpty(), piece -> {
                    gives.add(piece);
                    return List.of(piece);
                }, said::put);
        assertAll(
                () -> assertEquals(List.of("a"), gives),
                () -> assertEquals(Map.of(
                        "in no record, and not surely taken by the owner or the ground", List.of("a"),
                        "not handed back, and lost if it is still here when this companion ends: items are in doubt, so"
                                + " nothing is moved, and no record can hold it. This is not supported (known limit"
                                + " LIM-20)",
                        List.of("b", "c")), said));
    }

    /** The limit: with no pack there is nothing to compare, and the log says so. */
    @Test
    void aPackThatCannotBeDrawnUpIsSaidAndItsThrowGoesOn() {
        List<String> said = new ArrayList<>();
        Error error = new AssertionError("pack");
        assertSame(error, assertThrows(AssertionError.class,
                () -> LeftOutAtTheQuit.<String>drawnUp(() -> {
                    throw error;
                }, said::add)));
        assertEquals(List.of("the pack could not be drawn up for the quit's last write, so nothing was written, read"
                + " back or handed over: " + error), said);
    }
}
