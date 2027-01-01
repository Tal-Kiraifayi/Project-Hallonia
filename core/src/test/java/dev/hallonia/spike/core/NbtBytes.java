package dev.hallonia.spike.core;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

/**
 * A tiny writer of the game's binary tag format, byte by byte, for tests. The numbers are the format's: tag ids 0 to
 * 12, big-endian, a name is an unsigned short length and its bytes, a compound ends with a 0, a list is an element id
 * and an int count.
 */
final class NbtBytes {
    static final int END = 0;
    static final int BYTE = 1;
    static final int SHORT = 2;
    static final int INT = 3;
    static final int LONG = 4;
    static final int FLOAT = 5;
    static final int DOUBLE = 6;
    static final int BYTE_ARRAY = 7;
    static final int STRING = 8;
    static final int LIST = 9;
    static final int COMPOUND = 10;
    static final int INT_ARRAY = 11;
    static final int LONG_ARRAY = 12;

    private NbtBytes() {
    }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            joined.writeBytes(part);
        }
        return joined.toByteArray();
    }

    /** What a DataOutputStream does, as bytes. */
    private static byte[] written(Writing writing) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writing.writeTo(out);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return bytes.toByteArray();
    }

    private interface Writing {
        void writeTo(DataOutputStream out) throws IOException;
    }

    static byte[] int16(int value) {
        return written(out -> out.writeShort(value));
    }

    static byte[] int32(int value) {
        return written(out -> out.writeInt(value));
    }

    static byte[] int64(long value) {
        return written(out -> out.writeLong(value));
    }

    /** One entry of a compound: the tag id, the name, the payload as the format has it. */
    static byte[] entry(int type, String name, byte[] payload) {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        return join(new byte[] {(byte) type}, int16(nameBytes.length), nameBytes, payload);
    }

    static byte[] compoundPayload(byte[]... entries) {
        return join(join(entries), new byte[] {END});
    }

    static byte[] compound(String name, byte[]... entries) {
        return entry(COMPOUND, name, compoundPayload(entries));
    }

    static byte[] byteArray(String name, byte[] values) {
        return entry(BYTE_ARRAY, name, join(int32(values.length), values));
    }

    static byte[] intNumber(String name, int value) {
        return entry(INT, name, int32(value));
    }

    static byte[] longNumber(String name, long value) {
        return entry(LONG, name, int64(value));
    }

    static byte[] text(String name, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        return entry(STRING, name, join(int16(bytes.length), bytes));
    }

    /** A list whose elements' payloads are given as they stand in the format. */
    static byte[] list(String name, int elementType, byte[]... payloads) {
        return entry(LIST, name, join(new byte[] {(byte) elementType}, int32(payloads.length), join(payloads)));
    }

    /** One entry of each of the twelve types, named with the prefix; the list and the compound are not empty. */
    static byte[] oneOfEachType(String prefix) {
        return join(
                entry(BYTE, prefix + "byte", new byte[] {7}),
                entry(SHORT, prefix + "short", int16(-2)),
                intNumber(prefix + "int", 33),
                longNumber(prefix + "long", -4L),
                entry(FLOAT, prefix + "float", int32(Float.floatToIntBits(1.5f))),
                entry(DOUBLE, prefix + "double", int64(Double.doubleToLongBits(2.5))),
                byteArray(prefix + "bytes", new byte[] {1, 2, 3}),
                text(prefix + "string", "h\u00e9llo"),
                list(prefix + "list", INT, int32(1), int32(2)),
                compound(prefix + "compound", intNumber("inner", 1), text("other", "x")),
                entry(INT_ARRAY, prefix + "ints", join(int32(2), int32(5), int32(6))),
                entry(LONG_ARRAY, prefix + "longs", join(int32(1), int64(9))));
    }

    /** The root compound, with the empty name the game gives it. */
    static byte[] root(byte[]... entries) {
        return join(new byte[] {COMPOUND}, int16(0), compoundPayload(entries));
    }

    /** The bytes as one gzip member, as GZIPOutputStream writes them. */
    static byte[] gzip(byte[] plain) {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(packed)) {
            out.write(plain);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return packed.toByteArray();
    }

    /** {@code levels} compounds, each inside the one before, named "d": the entry of a compound, not a whole file. */
    static byte[] nestedCompounds(int levels) {
        ByteArrayOutputStream chain = new ByteArrayOutputStream();
        for (int each = 0; each < levels; each++) {
            chain.writeBytes(join(new byte[] {COMPOUND}, int16(1), new byte[] {'d'}));
        }
        chain.writeBytes(new byte[levels]);
        return chain.toByteArray();
    }
}
