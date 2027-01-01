package dev.hallonia.spike.core;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.zip.GZIPInputStream;
import java.util.Arrays;

/**
 * A reader that looks for one mark in a player's saved file (design: docs/companion-persistence-stored-record.md,
 * section 10.6, "Confirmed by a mark"). The mark is 16 random bytes and the number of a try.
 *
 * <p><b>Proposed form of the mark</b> (the design leaves it open; this is the simplest that Paper's
 * PersistentDataContainer can write, Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes). {@link CompanionRecord} puts it there. Two
 * entries at the top of the record, which is the container under {@code hallonia:companion}; the keys of a nested
 * container are namespaced, as the record's other keys are ({@code PlayerRecord.Store.key}):
 * <pre>
 * root (compound) &gt; BukkitValues (compound) &gt; hallonia:companion (compound)
 *     &gt; hallonia:mark      ByteArray (tag 7), exactly 16 bytes   (PersistentDataType.BYTE_ARRAY)
 *     &gt; hallonia:mark_try  Int (tag 3), the number of the try    (PersistentDataType.INTEGER)
 * </pre>
 * {@code BukkitValues} is where the game saves an entity's container (an item's is another key,
 * {@code PublicBukkitValues}, so the same bytes in an item are not found).
 *
 * <p>{@link Result#FOUND} only if both values stand at that path with those tag types and are equal, and the whole
 * stream was read to its end without a fault. Everything else is {@link Result#NOT_FOUND}: the same bytes elsewhere,
 * another number, other bytes, a wrong type or length, a missing part, a file that is cut, a damaged gzip,
 * unpacked bytes after the root tag, a tag type nobody knows, nothing at all.
 *
 * <p><b>Duplicates:</b> a name on the path that stands twice in one compound, whatever its type, is a fault. The game
 * would keep the last of them; a file that says it twice is not one a keeper wrote, and which one counts is no
 * question to guess at.
 *
 * <p><b>Text and arrays.</b> Names and string values are read as modified UTF-8 (DataInputStream.readUTF, at most
 * 64 KiB each): malformed text is a fault, and names are compared decoded, so a second spelling of one name is a
 * duplicate. A byte array of 16,777,216 bytes or more is a fault (design P8: the game refuses it), whatever its place.
 *
 * <p><b>Limits.</b> The data is read as a stream through an 8 KiB buffer; arrays and
 * numbers off the path are skipped by their length with nothing allocated for them, so a length of -1 or
 * {@link Integer#MAX_VALUE} is a fault or an early end, never memory; a name or text is read, at most 65,535 encoded
 * bytes each. Nesting is bounded by {@link #MAX_DEPTH} and the walk does not recurse.
 * The JDK's read calls itself once for each joined empty member, so the stack is not bounded against a hostile
 * chain of empty members: the file is the server's own. A fault that is no
 * {@link IOException}, such as that StackOverflowError, goes on to the caller.
 *
 * <p><b>The gzip is read by the JDK's GZIPInputStream</b> (Hypothesis: the game reads its player files the same way,
 * with NbtIo.readCompressed; recalled, not read here). So FOUND proves one complete, marked root across the unpacked
 * data, each member's checksum checked; it does not prove one gzip member (the JDK joins valid ones; that the game
 * writes one is fact P19). A root split over two valid members is FOUND; two complete roots are NOT_FOUND. What is
 * not noticed: bytes after a sound member that are no gzip (the JDK takes them for the end), and a source that
 * fails only there; both leave the data proven. A second member that adds data after a complete root is a fault.
 * Optional header fields (a file name, say) are read: another tool may write them.
 *
 * <p><b>Fixtures.</b> Every unit test's file comes from our own writer. A file the game wrote is read by the server's
 * check {@code write_that_threw_is_lifted_by_the_mark} (Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes).
 *
 * <p><b>The time limit is the caller's.</b> This class has no clock. It stops soon when its thread is interrupted (the
 * flag is checked before each read from the stream, and stays set) and when its stream fails, as a closed stream does:
 * a stream that throws an {@link IOException} gives NOT_FOUND. A read already blocked inside the stream ends only when
 * that stream ends it; the caller that sets a limit closes the stream. The caller's stream is not closed here. This
 * class throws no exception for what the data holds.
 */
public final class SavedMark {
    /**
     * The most compounds and lists open at once, the root counted. Our number, taken from the game's own bound of 512
     * on nesting while reading tags (NbtAccounter, recalled, not read here: Hypothesis); a file the game itself
     * refuses is a fault here too.
     */
    public static final int MAX_DEPTH = 512;
    /** The length of the random part. */
    public static final int RANDOM_LENGTH = 16;

    /** The keys of the two values in a record; the platform's store puts the namespace before each. */
    static final String RANDOM_KEY = "mark";
    static final String ATTEMPT_KEY = "mark_try";

    /** What the walk found. */
    public enum Result { FOUND, NOT_FOUND }

    private final byte[] random;
    private final int attempt;

    /**
     * @param random the 16 random bytes drawn when the keeper opened; copied
     * @param attempt the number of the try
     * @throws IllegalArgumentException if {@code random} is not 16 bytes: that is the caller's mistake, not data
     */
    public SavedMark(byte[] random, int attempt) {
        if (random.length != RANDOM_LENGTH) {
            throw new IllegalArgumentException("the random part is " + RANDOM_LENGTH + " bytes, not " + random.length);
        }
        this.random = Arrays.copyOf(random, random.length);
        this.attempt = attempt;
    }

    /** Puts this mark into a record, in the place of the one before. */
    void putInto(RecordStore record) {
        record.putBytes(RANDOM_KEY, random.clone());
        record.putInteger(ATTEMPT_KEY, attempt);
    }

    /** Takes any mark out of a record. */
    static void takeOutOf(RecordStore record) {
        record.remove(RANDOM_KEY);
        record.remove(ATTEMPT_KEY);
    }

    /** Looks for this mark in a player's {@code .dat}: gzip, then tags. A null stream is nothing at all. */
    public Result lookIn(InputStream savedFile) {
        if (savedFile == null) {
            return Result.NOT_FOUND;
        }
        try (GZIPInputStream unpacked = new GZIPInputStream(new StoppableSource(savedFile))) {
            boolean found = new MarkWalk(new TagInput(unpacked), random, attempt).markStandsInWholeData();
            return found ? Result.FOUND : Result.NOT_FOUND;
        } catch (IOException fault) {
            return Result.NOT_FOUND;
        }
    }

    /** The caller's stream, read only while the thread is not interrupted, and never closed from here. */
    private static final class StoppableSource extends FilterInputStream {
        StoppableSource(InputStream source) {
            super(source);
        }

        @Override
        public int read() throws IOException {
            stopIfInterrupted();
            return super.read();
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            stopIfInterrupted();
            return super.read(target, offset, length);
        }

        @Override
        public void close() {
            // the caller's stream stays open
        }

        private static void stopIfInterrupted() throws InterruptedIOException {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("the reader's thread was interrupted");
            }
        }
    }
}
