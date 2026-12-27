package dev.hallonia.spike.core;

import java.io.EOFException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Big-endian reads of the game's binary tag format from a stream, through one small buffer. It never allocates for a
 * length it was told by the data: a skip is a count, a name longer than {@link #LONGEST_WANTED_NAME} is skipped. Each
 * refill looks at the thread's interrupt flag first, and leaves the flag as it found it.
 */
final class TagInput {
    static final int NO_NAME = -1;
    private static final int CHUNK = 8192;
    private static final int LONGEST_WANTED_NAME = 64;

    private final InputStream source;
    private final byte[] buffer = new byte[CHUNK];
    private final byte[] nameScratch = new byte[LONGEST_WANTED_NAME];
    private int next;
    private int limit;

    TagInput(InputStream source) {
        this.source = source;
    }

    int readUnsignedByte() throws IOException {
        if (next == limit && !refill()) {
            throw new EOFException("the data ended inside a tag");
        }
        return buffer[next++] & 0xFF;
    }

    int readUnsignedShort() throws IOException {
        return (readUnsignedByte() << 8) | readUnsignedByte();
    }

    int readInt() throws IOException {
        return (readUnsignedByte() << 24) | (readUnsignedByte() << 16) | (readUnsignedByte() << 8)
                | readUnsignedByte();
    }

    void skipExactly(long count) throws IOException {
        long left = count;
        while (left > 0) {
            if (next == limit && !refill()) {
                throw new EOFException("the data ended inside a value");
            }
            int taken = (int) Math.min(left, limit - next);
            next += taken;
            left -= taken;
        }
    }

    /** Reads the length-prefixed name, and says which of the wanted names it is, or {@link #NO_NAME}. */
    int readNameAmong(byte[][] wanted) throws IOException {
        int length = readUnsignedShort();
        if (length > nameScratch.length) {
            skipExactly(length);
            return NO_NAME;
        }
        for (int each = 0; each < length; each++) {
            nameScratch[each] = (byte) readUnsignedByte();
        }
        for (int index = 0; index < wanted.length; index++) {
            if (Arrays.equals(wanted[index], 0, wanted[index].length, nameScratch, 0, length)) {
                return index;
            }
        }
        return NO_NAME;
    }

    void skipName() throws IOException {
        skipExactly(readUnsignedShort());
    }

    /** Reads as many bytes as {@code expected} has, and says whether they are the same. */
    boolean readEquals(byte[] expected) throws IOException {
        boolean same = true;
        for (byte each : expected) {
            same &= (byte) readUnsignedByte() == each;
        }
        return same;
    }

    /** A fault unless the stream is at its end: bytes after the root are as wrong as bytes missing. */
    void requireEnd() throws IOException {
        if (next < limit || refill()) {
            throw new IOException("bytes follow the root tag");
        }
    }

    private boolean refill() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("the reader's thread was interrupted");
        }
        int count = source.read(buffer, 0, CHUNK);
        if (count < 0) {
            return false;
        }
        if (count == 0) {
            throw new IOException("the stream gave no bytes and no end");
        }
        next = 0;
        limit = count;
        return true;
    }
}
