package dev.hallonia.spike.core;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * A reader that looks for one mark in a player's saved file (design: docs/companion-persistence-stored-record.md,
 * section 10.6, "Confirmed by a mark"). The mark is 16 random bytes and the number of a try.
 *
 * <p><b>Proposed form of the mark</b> (the design leaves it open; this is the simplest that Paper's
 * PersistentDataContainer can write, Hypothesis: nothing here was run). Two entries at the top of the record, which is
 * the container under {@code hallonia:companion}; the keys of a nested container are namespaced, as the record's other
 * keys are ({@code PlayerRecord.Store.key}):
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
 * another number, other bytes, a wrong type or length, a missing part, a file that is cut, a damaged gzip, bytes after
 * the root tag or after the gzip member, a tag type nobody knows, nothing at all.
 *
 * <p><b>Duplicates:</b> a name on the path that stands twice in one compound, whatever its type, is a fault. The game
 * would keep the last of them; a file that says it twice is not one a keeper wrote, and which one counts is no
 * question to guess at.
 *
 * <p><b>Limits.</b> The data is read as a stream through an 8 KiB buffer; what is not on the path is skipped by its
 * length, and no length the data gives is allocated, so a length of -1 or {@link Integer#MAX_VALUE} is a fault or an
 * early end, never memory. Nesting is bounded by {@link #MAX_DEPTH} and the walk does not recurse.
 *
 * <p><b>The time limit is the caller's.</b> This class has no clock. It stops soon when its thread is interrupted (the
 * flag is checked before each refill of 8 KiB, and the flag stays set) and when its stream fails, as a closed stream
 * does: a stream that throws an {@link IOException} gives NOT_FOUND. A read already blocked inside the stream ends
 * only when that stream ends it; the caller that sets a limit closes the stream. The caller's stream is not closed
 * here. This class never throws to its caller for what the data holds.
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

    /** Looks for this mark in a player's {@code .dat}: gzip, then tags. A null stream is nothing at all. */
    public Result lookIn(InputStream savedFile) {
        if (savedFile == null) {
            return Result.NOT_FOUND;
        }
        try (GzipSingleMember unpacked = new GzipSingleMember(savedFile)) {
            boolean found = new MarkWalk(new TagInput(unpacked), random, attempt).markStandsInWholeData();
            return found ? Result.FOUND : Result.NOT_FOUND;
        } catch (IOException fault) {
            return Result.NOT_FOUND;
        }
    }
}
