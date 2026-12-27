package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * A {@link Terrain} that remembers what it was asked (memoisation, a caching Proxy: Gamma et al., <i>Design
 * Patterns</i>). It keeps the answers of {@link #standingHeight}, {@link #hasRoom} and {@link #hasRoomAcross}, the
 * three a search asks again and again; everything else goes straight to the world.
 *
 * <p>It is only right while the world it asks stays as it was. It is made for one search and dropped after it:
 * {@link WayFinder#find} makes one, and nothing is carried to the next search, not even in the same tick.
 *
 * <p>The keys say all that the question says. A cell is its three whole numbers. An edge is the column it starts
 * from, the signed direction and the exact height of the feet: the same edge asked from its other end is another
 * question, since the port does not promise the two answers agree, and so is the same edge at another height.
 */
public final class RememberedTerrain implements Terrain {
    /** The question {@link Terrain#hasRoomAcross} asks. A record: equal when every part, the height bit for bit, is. */
    private record Edge(int x, int z, int dx, int dz, double feet) {
    }

    private final Terrain world;
    private final Map<Cell, OptionalDouble> standing = new HashMap<>();
    private final Map<Cell, Boolean> room = new HashMap<>();
    private final Map<Edge, Boolean> across = new HashMap<>();

    public RememberedTerrain(Terrain world) {
        this.world = world;
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        return standingHeight(new Cell(x, y, z));
    }

    /** Overridden so that a caller that holds a cell does not make another to ask with. */
    @Override
    public OptionalDouble standingHeight(Cell cell) {
        OptionalDouble known = standing.get(cell);
        if (known == null) {
            known = world.standingHeight(cell);
            standing.put(cell, known);
        }
        return known;
    }

    @Override
    public boolean hasRoom(int x, int y, int z) {
        return hasRoom(new Cell(x, y, z));
    }

    @Override
    public boolean hasRoom(Cell cell) {
        Boolean known = room.get(cell);
        if (known == null) {
            known = world.hasRoom(cell);
            room.put(cell, known);
        }
        return known;
    }

    @Override
    public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
        Edge edge = new Edge(x, z, dx, dz, feet);
        Boolean known = across.get(edge);
        if (known == null) {
            known = world.hasRoomAcross(x, z, dx, dz, feet);
            across.put(edge, known);
        }
        return known;
    }

    @Override
    public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
        return world.hasRoomFrom(x, z, to, feet);
    }

    @Override
    public int lowestHeight() {
        return world.lowestHeight();
    }

    @Override
    public boolean isWater(int x, int y, int z) {
        return world.isWater(x, y, z);
    }

    @Override
    public boolean isHarmful(int x, int y, int z) {
        return world.isHarmful(x, y, z);
    }

    @Override
    public boolean isInTheWay(int x, int y, int z) {
        return world.isInTheWay(x, y, z);
    }

    @Override
    public boolean hasRoomAt(int x, int z, double feet) {
        return world.hasRoomAt(x, z, feet);
    }
}
