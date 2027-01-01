package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * A fake {@link Ground} for the tests: worlds by name, each a {@link BlockWorld}, and chunks that are not loaded. A cell
 * in a chunk that is not loaded is answered as an adapter must answer it: no standing place, no water, no harm, in the
 * way, no room. Every load asked for, and every question asked of a terrain, is written down in order.
 *
 * <p>It fails the test, at once, when a load is asked in a world that is not loaded (the port's precondition: the world
 * is tested first), or when loads are refused ({@link #refusingLoads}) and one is asked: the rules that must load
 * nothing are held to it here.
 */
final class FakeGround implements Ground {
    private final Map<String, BlockWorld> worlds = new HashMap<>();
    private final Set<List<Object>> notLoaded = new HashSet<>();
    private final List<String> asked = new ArrayList<>();
    private boolean loadsRefused;

    FakeGround with(String world, BlockWorld blocks) {
        worlds.put(world, blocks);
        return this;
    }

    /** The chunk (chunkX, chunkZ) of this world is not loaded until something loads it. */
    FakeGround notLoaded(String world, int chunkX, int chunkZ) {
        notLoaded.add(List.of(world, chunkX, chunkZ));
        return this;
    }

    /** The chunk is loaded by something else, as a player walking near loads it; no load is written down. */
    FakeGround loadedMeanwhile(String world, int chunkX, int chunkZ) {
        notLoaded.remove(List.of(world, chunkX, chunkZ));
        return this;
    }

    /** From now on, a load asked for fails the test. */
    FakeGround refusingLoads() {
        loadsRefused = true;
        return this;
    }

    /** What was asked, in order: "load world x z" for a load, "ask" for any question of a terrain. */
    List<String> asked() {
        return asked;
    }

    List<String> loads() {
        return asked.stream().filter(line -> line.startsWith("load")).toList();
    }

    boolean isLoaded(String world, int chunkX, int chunkZ) {
        return !notLoaded.contains(List.of(world, chunkX, chunkZ));
    }

    @Override
    public Optional<Terrain> terrainOf(String world) {
        BlockWorld blocks = worlds.get(world);
        return blocks == null ? Optional.empty() : Optional.of(new Seen(world, blocks));
    }

    @Override
    public boolean isChunkLoadedAt(Position at) {
        return worlds.containsKey(at.world()) && isLoaded(at.world(), at.cell().x() >> 4, at.cell().z() >> 4);
    }

    @Override
    public void loadChunkAt(Position at) {
        if (!worlds.containsKey(at.world())) {
            fail("a chunk was asked to load in " + at.world() + ", a world that is not loaded");
        }
        if (loadsRefused) {
            fail("a chunk was asked to load at " + at + " by a rule that must load nothing");
        }
        int chunkX = at.cell().x() >> 4;
        int chunkZ = at.cell().z() >> 4;
        asked.add("load " + at.world() + " " + chunkX + " " + chunkZ);
        notLoaded.remove(List.of(at.world(), chunkX, chunkZ));
    }

    /** A world's blocks as an adapter's terrain answers them, with the chunks that are not loaded refused. */
    private final class Seen implements Terrain {
        private final String world;
        private final BlockWorld blocks;

        Seen(String world, BlockWorld blocks) {
            this.world = world;
            this.blocks = blocks;
        }

        private boolean loaded(int x, int z) {
            asked.add("ask");
            return isLoaded(world, x >> 4, z >> 4);
        }

        @Override
        public OptionalDouble standingHeight(int x, int y, int z) {
            return loaded(x, z) ? blocks.standingHeight(x, y, z) : OptionalDouble.empty();
        }

        @Override
        public boolean hasRoom(int x, int y, int z) {
            return loaded(x, z) && blocks.hasRoom(x, y, z);
        }

        @Override
        public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
            return loaded(x, z) && loaded(x + dx, z + dz) && blocks.hasRoomAcross(x, z, dx, dz, feet);
        }

        @Override
        public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
            return loaded((int) Math.floor(x), (int) Math.floor(z)) && loaded(to.x(), to.z())
                    && blocks.hasRoomFrom(x, z, to, feet);
        }

        @Override
        public int lowestHeight() {
            return blocks.lowestHeight();
        }

        @Override
        public boolean isWater(int x, int y, int z) {
            return loaded(x, z) && blocks.isWater(x, y, z);
        }

        @Override
        public boolean isHarmful(int x, int y, int z) {
            return loaded(x, z) && blocks.isHarmful(x, y, z);
        }

        @Override
        public boolean isInTheWay(int x, int y, int z) {
            return !loaded(x, z) || blocks.isInTheWay(x, y, z);
        }

        @Override
        public boolean hasRoomAt(int x, int z, double feet) {
            return loaded(x, z) && blocks.hasRoomAt(x, z, feet);
        }
    }
}
