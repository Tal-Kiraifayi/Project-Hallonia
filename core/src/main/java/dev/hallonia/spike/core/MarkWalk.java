package dev.hallonia.spike.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * One walk through one player's tags (the game's binary tag format, root compound), to the one place a
 * {@link SavedMark} is looked for. It does not recurse: the open compounds and lists are arrays, bounded by
 * {@link SavedMark#MAX_DEPTH}. What is not on the path is skipped by its length, never read into memory. Any fault in
 * the data is an {@link IOException}.
 */
final class MarkWalk {
    private static final int END = 0;
    private static final int BYTE = 1;
    private static final int SHORT = 2;
    private static final int INT = 3;
    private static final int LONG = 4;
    private static final int FLOAT = 5;
    private static final int DOUBLE = 6;
    private static final int BYTE_ARRAY = 7;
    private static final int STRING = 8;
    private static final int LIST = 9;
    private static final int COMPOUND = 10;
    private static final int INT_ARRAY = 11;
    private static final int LONG_ARRAY = 12;
    private static final int LAST_TYPE = LONG_ARRAY;

    private static final int OFF_PATH = -1;
    private static final int ROOT_LEVEL = 0;
    private static final int RECORD_LEVEL = 2;
    private static final int RANDOM_SLOT = 0;
    private static final int ATTEMPT_SLOT = 1;
    /** The names looked for at each level of the path: the root, then BukkitValues, then the record. */
    private static final byte[][][] NAMES_AT_LEVEL = {
        {name("BukkitValues")},
        {name("hallonia:companion")},
        {name("hallonia:mark"), name("hallonia:mark_try")}};

    private final TagInput in;
    private final byte[] wantedRandom;
    private final int wantedAttempt;

    private final boolean[] isList = new boolean[SavedMark.MAX_DEPTH];
    private final int[] pathLevel = new int[SavedMark.MAX_DEPTH];
    private final int[] namesSeen = new int[SavedMark.MAX_DEPTH];
    private final int[] elementType = new int[SavedMark.MAX_DEPTH];
    private final int[] elementsLeft = new int[SavedMark.MAX_DEPTH];
    private int depth;
    private boolean randomStands;
    private boolean attemptStands;

    MarkWalk(TagInput in, byte[] wantedRandom, int wantedAttempt) {
        this.in = in;
        this.wantedRandom = wantedRandom;
        this.wantedAttempt = wantedAttempt;
    }

    /** True if both values stand at their place and the data is whole to its end. */
    boolean markStandsInWholeData() throws IOException {
        if (in.readUnsignedByte() != COMPOUND) {
            throw new IOException("the root is not a compound");
        }
        in.skipName();
        openCompound(ROOT_LEVEL);
        while (depth > 0) {
            stepInTopmost();
        }
        in.requireEnd();
        return randomStands && attemptStands;
    }

    private static byte[] name(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private void stepInTopmost() throws IOException {
        int top = depth - 1;
        if (isList[top]) {
            stepInList(top);
        } else {
            stepInCompound(top);
        }
    }

    private void stepInList(int top) throws IOException {
        if (elementsLeft[top] == 0) {
            depth--;
            return;
        }
        elementsLeft[top]--;
        openOrSkip(elementType[top], OFF_PATH);
    }

    private void stepInCompound(int top) throws IOException {
        int type = in.readUnsignedByte();
        if (type == END) {
            depth--;
            return;
        }
        requireKnownType(type);
        int level = pathLevel[top];
        if (level == OFF_PATH) {
            in.skipName();
            openOrSkip(type, OFF_PATH);
            return;
        }
        int slot = in.readNameAmong(NAMES_AT_LEVEL[level]);
        if (slot == TagInput.NO_NAME) {
            openOrSkip(type, OFF_PATH);
            return;
        }
        int bit = 1 << slot;
        if ((namesSeen[top] & bit) != 0) {
            throw new IOException("a name on the path stands twice in one compound");
        }
        namesSeen[top] |= bit;
        if (level < RECORD_LEVEL) {
            openOrSkip(type, type == COMPOUND ? level + 1 : OFF_PATH);
        } else {
            readMarkValue(slot, type);
        }
    }

    private void readMarkValue(int slot, int type) throws IOException {
        if (slot == RANDOM_SLOT && type == BYTE_ARRAY) {
            int length = readLength();
            if (length == wantedRandom.length) {
                randomStands = in.readEquals(wantedRandom);
            } else {
                in.skipExactly(length);
            }
        } else if (slot == ATTEMPT_SLOT && type == INT) {
            attemptStands = in.readInt() == wantedAttempt;
        } else {
            openOrSkip(type, OFF_PATH);
        }
    }

    private void openOrSkip(int type, int levelIfCompound) throws IOException {
        switch (type) {
            case COMPOUND -> openCompound(levelIfCompound);
            case LIST -> openList();
            case BYTE_ARRAY -> in.skipExactly(readLength());
            case INT_ARRAY -> in.skipExactly(readLength() * 4L);
            case LONG_ARRAY -> in.skipExactly(readLength() * 8L);
            case STRING -> in.skipName();
            default -> in.skipExactly(sizeOfFixed(type));
        }
    }

    private void openList() throws IOException {
        int type = in.readUnsignedByte();
        int count = readLength();
        if (type > LAST_TYPE) {
            throw new IOException("a list of an unknown type");
        }
        if (count == 0) {
            return;
        }
        if (type == END) {
            throw new IOException("a list of nothing that is not empty");
        }
        if (isFixedSize(type)) {
            in.skipExactly(count * (long) sizeOfFixed(type));
        } else {
            open(true, OFF_PATH);
            elementType[depth - 1] = type;
            elementsLeft[depth - 1] = count;
        }
    }

    private void openCompound(int level) throws IOException {
        open(false, level);
    }

    private void open(boolean list, int level) throws IOException {
        if (depth == SavedMark.MAX_DEPTH) {
            throw new IOException("nested deeper than " + SavedMark.MAX_DEPTH);
        }
        isList[depth] = list;
        pathLevel[depth] = level;
        namesSeen[depth] = 0;
        depth++;
    }

    /** A length the data gives: a negative one is a fault, a large one is only ever a count to skip. */
    private int readLength() throws IOException {
        int length = in.readInt();
        if (length < 0) {
            throw new IOException("a negative length");
        }
        return length;
    }

    private static void requireKnownType(int type) throws IOException {
        if (type > LAST_TYPE) {
            throw new IOException("an unknown tag type " + type);
        }
    }

    private static boolean isFixedSize(int type) {
        return type >= BYTE && type <= DOUBLE;
    }

    private static int sizeOfFixed(int type) {
        return switch (type) {
            case BYTE -> 1;
            case SHORT -> 2;
            case INT, FLOAT -> 4;
            case LONG, DOUBLE -> 8;
            default -> throw new IllegalArgumentException("not a fixed size type: " + type);
        };
    }
}
