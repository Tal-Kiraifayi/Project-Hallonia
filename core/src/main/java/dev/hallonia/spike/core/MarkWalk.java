package dev.hallonia.spike.core;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * One walk through one player's tags (the game's binary tag format, root compound), to the one place a
 * {@link SavedMark} is looked for. It does not recurse: the open compounds and lists are a stack, bounded by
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
    private static final List<List<String>> NAMES_AT_LEVEL = List.of(
        List.of("BukkitValues"),
        List.of("hallonia:companion"),
        List.of("hallonia:" + SavedMark.RANDOM_KEY, "hallonia:" + SavedMark.ATTEMPT_KEY));
    /** The game refuses one byte array of this many bytes or more (design P8), so it could not read such a file. */
    private static final int BYTE_ARRAY_REFUSED_AT = 16_777_216;

    private final TagInput in;
    private final byte[] wantedRandom;
    private final int wantedAttempt;

    private final Deque<Frame> open = new ArrayDeque<>();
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
        in.readText();
        openCompound(ROOT_LEVEL);
        while (!open.isEmpty()) {
            stepIn(open.peek());
        }
        in.requireEnd();
        return randomStands && attemptStands;
    }

    private void stepIn(Frame top) throws IOException {
        if (top.isList) {
            stepInList(top);
        } else {
            stepInCompound(top);
        }
    }

    private void stepInList(Frame top) throws IOException {
        if (top.elementsLeft == 0) {
            open.pop();
            return;
        }
        top.elementsLeft--;
        openOrSkip(top.elementType, OFF_PATH);
    }

    private void stepInCompound(Frame top) throws IOException {
        int type = in.readUnsignedByte();
        if (type == END) {
            open.pop();
            return;
        }
        requireKnownType(type);
        int level = top.pathLevel;
        if (level == OFF_PATH) {
            in.readText();
            openOrSkip(type, OFF_PATH);
            return;
        }
        int slot = NAMES_AT_LEVEL.get(level).indexOf(in.readText());
        if (slot < 0) {
            openOrSkip(type, OFF_PATH);
            return;
        }
        int bit = 1 << slot;
        if ((top.namesSeen & bit) != 0) {
            throw new IOException("a name on the path stands twice in one compound");
        }
        top.namesSeen |= bit;
        if (level < RECORD_LEVEL) {
            openOrSkip(type, type == COMPOUND ? level + 1 : OFF_PATH);
        } else {
            readMarkValue(slot, type);
        }
    }

    private void readMarkValue(int slot, int type) throws IOException {
        if (slot == RANDOM_SLOT && type == BYTE_ARRAY) {
            int length = readByteArrayLength();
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
            case BYTE_ARRAY -> in.skipExactly(readByteArrayLength());
            case INT_ARRAY -> in.skipExactly(readLength() * 4L);
            case LONG_ARRAY -> in.skipExactly(readLength() * 8L);
            case STRING -> in.readText();
            default -> in.skipExactly(sizeOfFixed(type));
        }
    }

    private void openList() throws IOException {
        requireRoomForOneMore();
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
            push(Frame.listOf(type, count));
        }
    }

    private void openCompound(int level) throws IOException {
        push(Frame.compoundAt(level));
    }

    private void push(Frame frame) throws IOException {
        requireRoomForOneMore();
        open.push(frame);
    }

    /** Every list and compound counts for the depth, whether it is walked or skipped. */
    private void requireRoomForOneMore() throws IOException {
        if (open.size() == SavedMark.MAX_DEPTH) {
            throw new IOException("nested deeper than " + SavedMark.MAX_DEPTH);
        }
    }

    /** A length the data gives: a negative one is a fault, a large one is only ever a count to skip. */
    private int readLength() throws IOException {
        int length = in.readInt();
        if (length < 0) {
            throw new IOException("a negative length");
        }
        return length;
    }

    private int readByteArrayLength() throws IOException {
        int length = readLength();
        if (length >= BYTE_ARRAY_REFUSED_AT) {
            throw new IOException("a byte array the game refuses");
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

    /** One open compound or list. */
    private static final class Frame {
        final boolean isList;
        final int pathLevel;
        final int elementType;
        int elementsLeft;
        int namesSeen;

        private Frame(boolean isList, int pathLevel, int elementType, int elementsLeft) {
            this.isList = isList;
            this.pathLevel = pathLevel;
            this.elementType = elementType;
            this.elementsLeft = elementsLeft;
        }

        static Frame compoundAt(int pathLevel) {
            return new Frame(false, pathLevel, END, 0);
        }

        static Frame listOf(int elementType, int count) {
            return new Frame(true, OFF_PATH, elementType, count);
        }
    }
}
