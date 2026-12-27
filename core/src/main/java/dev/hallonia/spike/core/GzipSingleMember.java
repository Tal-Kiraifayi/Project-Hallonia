package dev.hallonia.spike.core;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * The bytes of exactly one gzip member (RFC 1952), as the game writes a player's file (java.util.zip.GZIPOutputStream:
 * no optional header fields). It reports its end only after the trailer's CRC-32 and size were checked and nothing
 * follows the member: the JDK's own GZIPInputStream ignores bytes that follow, which would hide a file with garbage
 * after it. Every other fault is an {@link IOException}. {@link #close()} frees the inflater and leaves the source
 * open: it belongs to the caller.
 */
final class GzipSingleMember extends InputStream {
    private static final int FIRST_MAGIC = 0x1f;
    private static final int SECOND_MAGIC = 0x8b;
    private static final int DEFLATE = 8;
    private static final int HEADER_REST = 6;
    private static final int CHUNK = 8192;
    private static final long FOUR_BYTES = 0xFFFFFFFFL;

    private final InputStream source;
    private final Inflater inflater = new Inflater(true);
    private final CRC32 checksum = new CRC32();
    private final byte[] input = new byte[CHUNK];
    private int inputNext;
    private int inputLimit;
    private long unpackedSize;
    private boolean headerRead;
    private boolean ended;

    GzipSingleMember(InputStream source) {
        this.source = source;
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
    }

    @Override
    public int read(byte[] target, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (ended) {
            return -1;
        }
        if (!headerRead) {
            readHeader();
            headerRead = true;
        }
        while (true) {
            int count = inflate(target, offset, length);
            if (count > 0) {
                checksum.update(target, offset, count);
                unpackedSize += count;
                return count;
            }
            if (inflater.finished()) {
                inputNext = inputLimit - inflater.getRemaining();
                checkTrailerAndEnd();
                ended = true;
                return -1;
            }
            if (!inflater.needsInput()) {
                throw new IOException("the deflate data stalled");
            }
            feedInflater();
        }
    }

    @Override
    public void close() {
        inflater.end();
    }

    private int inflate(byte[] target, int offset, int length) throws IOException {
        try {
            return inflater.inflate(target, offset, length);
        } catch (DataFormatException damaged) {
            throw new IOException("damaged deflate data", damaged);
        }
    }

    private void feedInflater() throws IOException {
        if (inputNext == inputLimit) {
            fillInput();
        }
        inflater.setInput(input, inputNext, inputLimit - inputNext);
        inputNext = inputLimit;
    }

    private void readHeader() throws IOException {
        if (nextByte() != FIRST_MAGIC || nextByte() != SECOND_MAGIC) {
            throw new IOException("not gzip");
        }
        if (nextByte() != DEFLATE) {
            throw new IOException("not deflate");
        }
        if (nextByte() != 0) {
            throw new IOException("optional gzip header fields: the game writes none");
        }
        for (int each = 0; each < HEADER_REST; each++) {
            nextByte();
        }
    }

    private void checkTrailerAndEnd() throws IOException {
        long checksumRead = readFourBytesLittleEndian();
        long sizeRead = readFourBytesLittleEndian();
        if (checksumRead != checksum.getValue() || sizeRead != (unpackedSize & FOUR_BYTES)) {
            throw new IOException("the gzip trailer does not match the data");
        }
        if (inputNext < inputLimit) {
            throw new IOException("bytes follow the gzip member");
        }
        inputNext = 0;
        inputLimit = 0;
        try {
            fillInput();
        } catch (EOFException atTheEnd) {
            return;
        }
        throw new IOException("bytes follow the gzip member");
    }

    private long readFourBytesLittleEndian() throws IOException {
        long value = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            value |= (long) nextByte() << shift;
        }
        return value;
    }

    private int nextByte() throws IOException {
        if (inputNext == inputLimit) {
            fillInput();
        }
        return input[inputNext++] & 0xFF;
    }

    private void fillInput() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("the reader's thread was interrupted");
        }
        int count = source.read(input, 0, CHUNK);
        if (count < 0) {
            throw new EOFException("the gzip data ended early");
        }
        if (count == 0) {
            throw new IOException("the stream gave no bytes and no end");
        }
        inputNext = 0;
        inputLimit = count;
    }
}
