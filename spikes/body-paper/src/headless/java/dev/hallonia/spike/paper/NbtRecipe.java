package dev.hallonia.spike.paper;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPOutputStream;

/**
 * Writes the game's binary tag format from a recipe, for a file or an item of a game version that this server can no
 * longer write itself. An entry is a tag id, a name and a payload; a compound ends with a 0; a list is an element id, a
 * count and the payloads. The core's own tests have a fuller writer, which is no part of what the checks can reach.
 */
final class NbtRecipe {
    private static final int BYTE = 1;
    private static final int INT = 3;
    private static final int LONG = 4;
    private static final int FLOAT = 5;
    private static final int DOUBLE = 6;
    private static final int BYTES = 7;
    private static final int TEXT = 8;
    private static final int LIST = 9;
    private static final int COMPOUND = 10;

    private NbtRecipe() {
    }

    /** What a DataOutputStream is told to write. */
    @FunctionalInterface
    private interface Writing {
        void to(DataOutputStream out) throws IOException;
    }

    static byte[] small(String name, int value) {
        return entry(BYTE, name, out -> out.writeByte(value));
    }

    static byte[] number(String name, int value) {
        return entry(INT, name, out -> out.writeInt(value));
    }

    static byte[] large(String name, long value) {
        return entry(LONG, name, out -> out.writeLong(value));
    }

    static byte[] real(String name, float value) {
        return entry(FLOAT, name, out -> out.writeFloat(value));
    }

    static byte[] decimal(String name, double value) {
        return entry(DOUBLE, name, out -> out.writeDouble(value));
    }

    static byte[] text(String name, String value) {
        return entry(TEXT, name, out -> out.writeUTF(value));
    }

    static byte[] bytes(String name, byte[] value) {
        return entry(BYTES, name, out -> {
            out.writeInt(value.length);
            out.write(value);
        });
    }

    static byte[] compound(String name, byte[]... entries) {
        return entry(COMPOUND, name, out -> out.write(row(entries)));
    }

    /** A list of compounds, each made by {@link #row}. */
    static byte[] rows(String name, byte[]... rows) {
        return entry(LIST, name, out -> {
            out.writeByte(COMPOUND);
            out.writeInt(rows.length);
            for (byte[] row : rows) {
                out.write(row);
            }
        });
    }

    /** A compound with no name of its own, as it stands in a list. */
    static byte[] row(byte[]... entries) {
        return written(out -> {
            for (byte[] entry : entries) {
                out.write(entry);
            }
            out.writeByte(0);
        });
    }

    /** A whole file, or the bytes of an item: one nameless compound, packed as the game packs it. */
    static byte[] packed(byte[]... entries) {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(packed))) {
            out.writeByte(COMPOUND);
            out.writeUTF("");
            out.write(row(entries));
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return packed.toByteArray();
    }

    private static byte[] entry(int type, String name, Writing payload) {
        return written(out -> {
            out.writeByte(type);
            out.writeUTF(name);
            payload.to(out);
        });
    }

    private static byte[] written(Writing writing) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writing.to(out);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return bytes.toByteArray();
    }
}
