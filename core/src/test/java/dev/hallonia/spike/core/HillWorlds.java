package dev.hallonia.spike.core;

import java.util.Random;

/**
 * Small worlds made from a fixed seed, for the tests that compare over many: 20 by 20 columns in patches of 4 by 4, each
 * patch at a height of 0 to 4, with single blocks, walls, fences, boards, water and harmful cells strewn on it. Patches
 * one apart are climbed, patches two or three apart only dropped down, and four apart neither: most of them are not
 * walked the same both ways.
 */
final class HillWorlds {
    static final int SIDE = 20;
    /** Above and below every block of them, by more than a step goes. */
    static final int HIGHEST = 12;
    static final int LOWEST = -5;
    private static final int PATCH = 4;

    private HillWorlds() {
    }

    static BlockWorld next(Random random) {
        int patches = SIDE / PATCH;
        int[][] heights = new int[patches][patches];
        for (int[] row : heights) {
            for (int i = 0; i < patches; i++) {
                row[i] = random.nextInt(5);
            }
        }
        BlockWorld world = new BlockWorld();
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                column(world, x, z, heights[x / PATCH][z / PATCH], random.nextInt(24));
            }
        }
        return world;
    }

    private static void column(BlockWorld world, int x, int z, int height, int kind) {
        int top = kind <= 2 ? height + 1 : height;
        world.fill(x, -1, z, x, top, z);
        switch (kind) {
            case 3 -> world.block(x, top + 1, z, BlockWorld.FENCE);
            case 4 -> world.harmful(x, top + 1, z);
            case 5 -> world.remove(x, top, z).water(x, top, z);
            case 6 -> world.board(x, top + 1, z, 1, 0);
            case 7 -> world.board(x, top + 1, z, 0, 1);
            case 8 -> world.fill(x, top + 1, z, x, top + 2, z);
            default -> { }
        }
    }

    /** The cell on top of a column's highest block; a body can't always stand there. */
    static Cell onTop(BlockWorld world, int x, int z) {
        int y = HIGHEST;
        while (!world.isInTheWay(x, y, z)) {
            y--;
        }
        return new Cell(x, y + 1, z);
    }
}
