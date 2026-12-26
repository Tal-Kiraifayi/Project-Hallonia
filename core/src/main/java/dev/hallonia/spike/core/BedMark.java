package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;

/**
 * One marking of one bed as taken: the world, the cell of the bed's head block, and which way the bed pointed then, as
 * one step across. A bed there that points another way is another bed.
 */
public record BedMark(String world, Cell head, int facingX, int facingZ) {
    /** x, y, z of the head, then the step the bed points. */
    private static final int NUMBERS_EACH = 5;

    public int chunkX() {
        return head.x() >> 4;
    }

    public int chunkZ() {
        return head.z() >> 4;
    }

    boolean isIn(String otherWorld, int otherChunkX, int otherChunkZ) {
        return world.equals(otherWorld) && chunkX() == otherChunkX && chunkZ() == otherChunkZ;
    }

    /** The marks as numbers, five each, for a record kept with their chunk; the world is the chunk's own. */
    public static int[] toNumbers(List<BedMark> marks) {
        int[] numbers = new int[marks.size() * NUMBERS_EACH];
        int next = 0;
        for (BedMark mark : marks) {
            numbers[next++] = mark.head.x();
            numbers[next++] = mark.head.y();
            numbers[next++] = mark.head.z();
            numbers[next++] = mark.facingX;
            numbers[next++] = mark.facingZ;
        }
        return numbers;
    }

    /**
     * The marks {@link #toNumbers} wrote for this chunk, which reaches from {@code minY} up to below {@code maxY}. A
     * mark whose bed is not in the chunk is left out: the record came with a chunk copied or moved from elsewhere, and
     * says nothing of the bed at that place. Numbers left over after the last whole mark are no mark.
     */
    public static List<BedMark> fromNumbers(String world, int chunkX, int chunkZ, int minY, int maxY, int[] numbers) {
        List<BedMark> marks = new ArrayList<>();
        for (int at = 0; at + NUMBERS_EACH <= numbers.length; at += NUMBERS_EACH) {
            BedMark mark = new BedMark(world, new Cell(numbers[at], numbers[at + 1], numbers[at + 2]), numbers[at + 3],
                    numbers[at + 4]);
            if (mark.isIn(world, chunkX, chunkZ) && mark.head.y() >= minY && mark.head.y() < maxY) {
                marks.add(mark);
            }
        }
        return marks;
    }
}
