package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RecordKeeper.State;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Queue;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, sections 3 and 10.6. The keeper, the look and the marks are the real ones; the
 * container is a map, the player's file is bytes made from it, and the test has the clock and runs the looks.
 */
class FreezeTriesTest {
    private static final byte[] RANDOM = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final long SECOND = 1_000_000_000L;
    private static final CompanionRecord BEFORE = withItem("before");
    private static final CompanionRecord AFTER = withItem("after");

    private final Queue<Runnable> looks = new ArrayDeque<>();
    private final List<String> said = new ArrayList<>();
    private final BoundedLog log = new BoundedLog(said::add, 10);
    private MapRecordStore container;
    /** The player's file; null: there is none. */
    private byte[] file;
    /** What a set and a save do; a test makes them throw, or do nothing. */
    private Runnable atSet = () -> { };
    private Runnable atSave = this::theGameSaves;
    private int written;
    private int saved;
    private int opened;
    private long now = -5 * SECOND;
    private final RecordKeeper<String> keeper = new RecordKeeper<>(new PlayersContainer(), log, String::equals);
    private final FreezeTries<String> tries = new FreezeTries<>(keeper,
            new MarkLook(RANDOM, this::open, looks::add, () -> now), this::save, () -> now, log);

    private static CompanionRecord withItem(String item) {
        return new CompanionRecord(Map.of(3, item.getBytes(StandardCharsets.UTF_8)), List.of(),
                List.of(), 20, 5.0, OptionalDouble.empty());
    }

    private static RecordKeeper.Pack<String> pack(CompanionRecord asRecord) {
        return new RecordKeeper.Pack<>(asRecord, List.of(), place -> "", true);
    }

    private final class PlayersContainer implements RecordKeeper.Container {
        @Override
        public Reading read() {
            return container == null ? Reading.missing() : CompanionRecord.read(container);
        }

        @Override
        public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
            MapRecordStore next = new MapRecordStore();
            CompanionRecord.Written built = record.write(next, RecordBound.BYTES, ofTry.isPresent()
                    ? Optional.of(new SavedMark(RANDOM, ofTry.getAsInt())) : Optional.empty());
            return new RecordKeeper.Built(built, () -> {
                written++;
                atSet.run();
                container = next;
            });
        }

        @Override
        public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
            throw new UnsupportedOperationException("no record that cannot be read here");
        }
    }

    private void save() {
        saved++;
        atSave.run();
    }

    /** The file has the mark that the container has. */
    private void theGameSaves() {
        byte[] mark = container.has("mark") ? NbtBytes.join(NbtBytes.byteArray("hallonia:mark",
                container.bytes("mark")), NbtBytes.intNumber("hallonia:mark_try", container.integer("mark_try")))
                : new byte[0];
        file = NbtBytes.gzip(NbtBytes.root(NbtBytes.compound("BukkitValues",
                NbtBytes.compound("hallonia:companion", mark))));
    }

    private InputStream open() throws IOException {
        opened++;
        if (file == null) {
            throw new FileNotFoundException("no such file");
        }
        return new ByteArrayInputStream(file);
    }

    private static void throwing() {
        throw new IllegalStateException("staged");
    }

    private static void throwingAnError() {
        throw new OutOfMemoryError("staged");
    }

    private void freezes() {
        keeper.read();
        keeper.openWithFirst(pack(BEFORE));
        atSet = FreezeTriesTest::throwing;
        keeper.compareAndWrite(pack(AFTER));
        assertEquals(State.FROZEN, keeper.state(), "not staged");
        atSet = () -> { };
        written = 0;
    }

    private void tick() {
        tries.takeTheAnswer();
        tries.beginIfDue(() -> pack(AFTER));
    }

    private void theLooksRun() {
        while (!looks.isEmpty()) {
            looks.remove().run();
        }
    }

    private void tickAndLookAndTick() {
        tick();
        theLooksRun();
        tick();
    }

    @Test
    void theFirstTryComesAtOnceAndItsMarkInTheFileLiftsTheFreeze() {
        freezes();
        tick();
        assertEquals(1, saved);
        assertEquals(State.FROZEN, keeper.state(), "lifted without looking");
        theLooksRun();
        assertEquals(State.FROZEN, keeper.state(), "lifted beside the server's thread");
        tick();
        assertEquals(State.OPEN, keeper.state());
        assertEquals(AFTER, CompanionRecord.read(container).record());
        assertEquals(1, saved);
    }

    /** Fails if an open keeper is asked to mend, which it refuses, or its pack is drawn for nothing. */
    @Test
    void anOpenKeeperIsLeftAlone() {
        keeper.read();
        keeper.openWithFirst(pack(BEFORE));
        tries.takeTheAnswer();
        tries.beginIfDue(() -> {
            throw new AssertionError("the pack was drawn");
        });
        assertEquals(State.OPEN, keeper.state());
        assertEquals(0, saved);
    }

    /** Section 3: 1, 2, 4 and so on up to 60 seconds. Fails on a save each second or each tick. */
    @Test
    void afterSavesThatDidNothingTheNextOneWaitsTwiceAsLongUpToAMinute() {
        freezes();
        long begin = now;
        List<Long> savedAt = new ArrayList<>();
        atSave = () -> savedAt.add((now - begin) / SECOND);
        for (int second = 0; second < 190; second++) {
            tickAndLookAndTick();
            now += SECOND;
        }
        assertEquals(List.of(0L, 1L, 3L, 7L, 15L, 31L, 63L, 123L, 183L), savedAt);
        assertEquals(State.FROZEN, keeper.state());
    }

    /** The wait is for saves only: ruling 2. */
    @Test
    void aMendedWriteThatThrowsIsTriedAgainAtTheNextTickAndSavesNothing() {
        freezes();
        atSet = FreezeTriesTest::throwing;
        tick();
        tick();
        tick();
        assertEquals(3, written);
        assertEquals(0, saved);
        atSet = () -> { };
        tickAndLookAndTick();
        assertEquals(State.OPEN, keeper.state());
        assertEquals(1, said.size(), "said: " + said);
    }

    /** Fails if a write that threw after a failed save starts that save's wait again, or doubles it. */
    @Test
    void afterAFailedSaveItsWaitHoldsAndAWriteThatThrowsMakesItNoLonger() {
        freezes();
        atSave = () -> { };
        tickAndLookAndTick();
        atSet = FreezeTriesTest::throwing;
        tick();
        assertEquals(1, written, "the wait is not over");
        now += SECOND;
        tick();
        tick();
        assertEquals(3, written);
        atSet = () -> { };
        tick();
        assertEquals(2, saved);
    }

    @Test
    void anErrorOfTheMendedWriteIsContainedAndTheNextTryComesAtTheNextTick() {
        freezes();
        atSet = FreezeTriesTest::throwingAnError;
        tick();
        assertEquals(State.FROZEN, keeper.state());
        atSet = () -> { };
        tickAndLookAndTick();
        assertEquals(State.OPEN, keeper.state());
    }

    /** Fails if a save that threw leaves its try open: no other could begin. */
    @Test
    void aSaveThatThrowsIsAFailedOneSaidOnce() {
        freezes();
        for (Runnable threw : List.<Runnable>of(FreezeTriesTest::throwing, FreezeTriesTest::throwingAnError)) {
            atSave = threw;
            tick();
            assertTrue(looks.isEmpty(), "it looks for a mark that was not saved");
            assertEquals(State.FROZEN, keeper.state());
            now += 2 * SECOND;
        }
        assertEquals(2, saved);
        assertEquals(1, said.stream().filter(line -> line.contains("could not be saved")).count(), "said: " + said);
        atSave = this::theGameSaves;
        tickAndLookAndTick();
        assertEquals(State.OPEN, keeper.state());
    }

    /** The file has the mark of the try before; the try that looks now did not save. */
    @Test
    void theMarkOfAnEarlierTryLiftsNothing() {
        freezes();
        tick();
        now += MarkLook.LIMIT_NANOS;
        tick();
        theLooksRun();
        atSave = () -> { };
        now += SECOND;
        tickAndLookAndTick();
        assertEquals(2, saved);
        assertEquals(1, opened, "not staged: the second look did not read the file");
        assertEquals(State.FROZEN, keeper.state());
    }

    /** Fails if the time is only looked at as the next try begins, or if a look past it still counts. */
    @Test
    void aLookThatTakesTooLongIsOverAndItsAnswerChangesNothing() {
        freezes();
        tick();
        now += MarkLook.LIMIT_NANOS;
        tick();
        theLooksRun();
        tick();
        assertEquals(State.FROZEN, keeper.state());
        assertEquals(1, saved, "the wait goes on");
        now += SECOND;
        tickAndLookAndTick();
        assertEquals(2, saved);
        assertEquals(State.OPEN, keeper.state());
    }

    /** Fails if the quit's record keeps a mark, or if a look goes on for a login that is over. */
    @Test
    void afterTheQuitAnAnswerChangesNothingAndTheFileIsNotReadForIt() {
        freezes();
        tick();
        assertTrue(container.has("mark"), "not staged");
        assertEquals(RecordKeeper.Result.WRITTEN, keeper.quit(pack(AFTER)));
        tries.stop();
        theLooksRun();
        tick();
        assertEquals(0, opened);
        assertEquals(State.CLOSED, keeper.state());
        assertEquals(1, saved);
        assertFalse(container.has("mark"));
        assertNull(container.integer("mark_try"));
    }
}
