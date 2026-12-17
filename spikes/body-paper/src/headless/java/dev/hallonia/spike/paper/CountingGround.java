package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.NearbyCells;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Terrain;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Optional;

/**
 * A ground that passes every call through to the one it wraps, and the calls of the terrain it gives, and counts two
 * things: the loads asked of it, and the cells its terrain was asked to stand a body in. A test spy, as the mod's
 * {@code LoadCountingGround}; where the mod's counts the loads only, this one counts the cells too, because Paper's
 * terrain asks whether a cell's chunk is loaded inside that question (the way-terrain-chunk note of
 * {@link BlockTerrain}), so each cell asked is one such ask.
 */
final class CountingGround implements Ground {
    private final Ground real;
    private int loads;
    private int cellsAsked;

    CountingGround(Ground real) {
        this.real = real;
    }

    /** The loads asked of this ground. */
    int loads() {
        return loads;
    }

    /** The cells its terrains were asked to stand a body in. */
    int cellsAsked() {
        return cellsAsked;
    }

    /**
     * How many cells the 16 blocks' search holds round an owner standing at {@code x} and {@code z}, by the rule
     * written out here, not by running the search: every column whose middle is within {@link JoinRule#WITHIN_BLOCKS}
     * blocks, straight across, of where they stand, and in each the cells {@link NearbyCells#UP_OR_DOWN} up and down of
     * their feet's block and that block. For an owner in the middle of their block: 797 columns, 3985 cells.
     */
    static int cellsWithinReach(double x, double z) {
        int reach = JoinRule.WITHIN_BLOCKS;
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        int columns = 0;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (Math.hypot(blockX + dx + 0.5 - x, blockZ + dz + 0.5 - z) <= reach) {
                    columns++;
                }
            }
        }
        return columns * (2 * NearbyCells.UP_OR_DOWN + 1);
    }

    @Override
    public Optional<Terrain> terrainOf(String world) {
        return real.terrainOf(world).map(this::counted);
    }

    @Override
    public boolean isChunkLoadedAt(Position at) {
        return real.isChunkLoadedAt(at);
    }

    @Override
    public void loadChunkAt(Position at) {
        loads++;
        real.loadChunkAt(at);
    }

    /**
     * The terrain, every call passed through, each ask to stand a body in a cell counted. A proxy over the core's
     * interface, as the stand-in player is over the game's: a call on it is a call of the search, and the terrain's own
     * calls to itself are not counted.
     */
    private Terrain counted(Terrain terrain) {
        return (Terrain) Proxy.newProxyInstance(Terrain.class.getClassLoader(), new Class<?>[] {Terrain.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("standingHeight")) {
                        cellsAsked++;
                    }
                    return passOn(method, terrain, args);
                });
    }

    private static Object passOn(Method method, Terrain terrain, Object[] args) throws Throwable {
        try {
            return method.invoke(terrain, args);
        } catch (InvocationTargetException thrown) {
            throw thrown.getCause();
        }
    }
}
