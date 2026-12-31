package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Doors for the tests: each is "closed" or "open" (or any text a test sets); a place with none is unloaded. */
final class FakeDoors implements Doors {
    final Map<Place, String> data = new HashMap<>();
    final Set<Place> forbidden = new HashSet<>();
    /** The body's owner can't be asked now, about any door. */
    boolean notNow;
    final Map<Place, Space> space = new HashMap<>();
    final List<Position> players = new ArrayList<>();
    final List<Place> openTries = new ArrayList<>();
    final List<Place> closes = new ArrayList<>();
    final List<Place> dataReads = new ArrayList<>();
    Cell lastCameFrom;
    /** Its chunk is unloaded right after an opening. */
    boolean unloadsAfterOpening;

    void closedDoor(Place place) {
        data.put(place, "closed");
    }

    void openDoor(Place place) {
        data.put(place, "open");
    }

    @Override
    public boolean isClosedAndOpenable(Place place) {
        return "closed".equals(data.get(place));
    }

    @Override
    public Optional<Place> doorAt(String world, Cell cell) {
        return Optional.of(new Place(world, cell)).filter(data::containsKey);
    }

    @Override
    public Opening open(Place place, Cell cameFrom) {
        openTries.add(place);
        lastCameFrom = cameFrom;
        if (notNow) {
            return Opening.NOT_NOW;
        }
        if (forbidden.contains(place)) {
            return Opening.FORBIDDEN;
        }
        data.put(place, "open");
        if (unloadsAfterOpening) {
            data.remove(place);
        }
        return Opening.opened("open");
    }

    @Override
    public void close(Place place) {
        closes.add(place);
        data.put(place, "closed");
    }

    @Override
    public Optional<String> dataAt(Place place) {
        dataReads.add(place);
        return Optional.ofNullable(data.get(place));
    }

    @Override
    public List<Position> playersNear(Place place) {
        return players;
    }

    @Override
    public Space spaceWhenClosed(Place place) {
        return space.getOrDefault(place, Space.FREE);
    }
}
