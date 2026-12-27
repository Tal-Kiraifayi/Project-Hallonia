package dev.hallonia.spike.core;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Big-endian reads of the game's binary tag format from a stream (java.io.DataInputStream, which the format is: lengths
 * and numbers big-endian, text as modified UTF-8 with an unsigned short length). A skip is a count and
 * allocates nothing for what it skips; a name or text is read whole, at most 65,535 encoded bytes, the most its length
 * can say.
 */
final class TagInput {
    private static final int CHUNK = 8192;

    private final DataInputStream data;

    TagInput(InputStream source) {
        this.data = new DataInputStream(new BufferedInputStream(source, CHUNK));
    }

    int readUnsignedByte() throws IOException {
        return data.readUnsignedByte();
    }

    int readInt() throws IOException {
        return data.readInt();
    }

    /** A name or a string value; text that is not well formed is a fault. */
    String readText() throws IOException {
        return data.readUTF();
    }

    void skipExactly(long count) throws IOException {
        long left = count;
        while (left > 0) {
            int skipped = data.skipBytes((int) Math.min(left, Integer.MAX_VALUE));
            if (skipped == 0) {
                data.readByte();
                skipped = 1;
            }
            left -= skipped;
        }
    }

    /** Reads as many bytes as {@code expected} has, and says whether they are the same. */
    boolean readEquals(byte[] expected) throws IOException {
        boolean same = true;
        for (byte each : expected) {
            same &= data.readByte() == each;
        }
        return same;
    }

    /** A fault unless the stream is at its end: bytes after the root are as wrong as bytes missing. */
    void requireEnd() throws IOException {
        if (data.read() >= 0) {
            throw new IOException("bytes follow the root tag");
        }
    }
}
