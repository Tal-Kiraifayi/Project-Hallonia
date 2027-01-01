package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * When one body opens a door or gate: only on a route, a closed one in the From or To cell of its present step.
 * Walking straight or standing still it opens nothing: a closed door stops the straight walk, and the search that
 * follows puts it on a route. A refusal is a door that its owner may not open, or one shut again while the body is
 * still on the step for which it opened it. A refused door is remembered by its world and place, and this body does not
 * try it again in that time, from any side: {@link #FORBIDDEN_FOR_TICKS} for one its owner may not open, as asking may
 * tell the owner something each time, and {@link StuckSteps#FORGET_AFTER_TICKS} for one that was shut again. Another
 * body remembers for itself, since a plugin may answer differently for it. A door that cannot be asked about now is no
 * refusal: the body waits at it.
 *
 * <p>Not in the design: a closed door that is still remembered as refused gives up the route again, with no new
 * try. Leaving the route forgets the step a door was opened for.
 */
public final class DoorsOnTheWay {
    /**
     * How long a door that its owner may not open is not asked about again: 5 minutes (the owner's answer of
     * 2026-12-31).
     */
    public static final int FORBIDDEN_FOR_TICKS = 6_000;

    /** What the doors on a step mean for the body on it. */
    public enum Passage {
        /** Nothing shut is in its way. */
        CLEAR,
        /** A shut door it can't ask about now: it stands, and looks again on the next tick. */
        WAIT,
        /** A door on the step was refused: the route is to be given up and searched again. */
        REFUSED
    }

    private record Refusal(long until, boolean forbidden) {
    }

    private final Doors doors;
    private final OpenedDoors opened;
    private final Map<Doors.Place, Refusal> refused = new HashMap<>();
    private final Map<Doors.Place, Step> openedOnStep = new HashMap<>();

    public DoorsOnTheWay(Doors doors, OpenedDoors opened) {
        this.doors = doors;
        this.opened = opened;
    }

    /**
     * The body is on this step of a route at tick {@code now}, one count for all worlds: opens a closed door in its
     * From or To cell. The one in To is left until the one in From is open.
     */
    public Passage onRoute(String world, Step step, long now) {
        refused.values().removeIf(refusal -> refusal.until() <= now);
        openedOnStep.values().removeIf(on -> !on.equals(step));
        Cell from = step.from();
        Cell to = step.to();
        Cell beforeFrom = new Cell(2 * from.x() - to.x(), from.y(), 2 * from.z() - to.z());
        Passage inFrom = meet(shutIn(world, from), beforeFrom, step, now);
        return inFrom == Passage.CLEAR ? meet(shutIn(world, to), from, step, now) : inFrom;
    }

    /** True if a door that a hand may open is shut in the step's From or To cell. Asks nobody and moves nothing. */
    public boolean isShutOn(String world, Step step) {
        return doors.isClosedAndOpenable(shutIn(world, step.from()))
                || doors.isClosedAndOpenable(shutIn(world, step.to()));
    }

    /**
     * The shut door a body meets with its feet in this cell: in the cell, or in the one above it where the floor is
     * less than a block high, as for a gate on a dirt path ({@link OpenedDoors#isMetIn}). The cell's own place if none
     * is.
     */
    private Doors.Place shutIn(String world, Cell feet) {
        Doors.Place above = new Doors.Place(world, feet.above());
        Doors.Place here = new Doors.Place(world, feet);
        return !doors.isClosedAndOpenable(here) && doors.isClosedAndOpenable(above) ? above : here;
    }

    /** The body walks straight or stands still: nothing is opened, and no step is remembered. */
    public void notOnRoute() {
        openedOnStep.clear();
    }

    /** The doors in this world that a search reads as they stand, not as if opened, at tick {@code now}. */
    public Set<Doors.Place> readAsTheyStand(String world, long now) {
        return refused.entrySet().stream()
                .filter(door -> door.getValue().until() > now && door.getKey().world().equals(world))
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * True if a door that its owner may not open stands shut beside one of these cells, which a search looked at and
     * found no way from: the search came as far as that door.
     */
    public boolean isForbiddenBeside(Set<Cell> lookedAt, String world, long now) {
        return refused.entrySet().stream()
                .filter(door -> door.getValue().forbidden() && door.getValue().until() > now)
                .map(Map.Entry::getKey)
                .filter(place -> place.world().equals(world) && doors.isClosedAndOpenable(place))
                .anyMatch(place -> isBeside(place.cell(), lookedAt));
    }

    /** From now on it may ask about every door again. True if there was one that it would not have. */
    public boolean forgetRefusals() {
        boolean any = !refused.isEmpty();
        refused.clear();
        return any;
    }

    /** On one of the door's four sides, or a step up or down from there. */
    private static boolean isBeside(Cell door, Set<Cell> cells) {
        for (int up = -1; up <= 1; up++) {
            if (cells.contains(door.offset(1, up, 0)) || cells.contains(door.offset(-1, up, 0))
                    || cells.contains(door.offset(0, up, 1)) || cells.contains(door.offset(0, up, -1))) {
                return true;
            }
        }
        return false;
    }

    private Passage meet(Doors.Place place, Cell cameFrom, Step step, long now) {
        if (!doors.isClosedAndOpenable(place)) {
            return Passage.CLEAR;
        }
        if (refused.containsKey(place)) {
            return Passage.REFUSED;
        }
        if (openedOnStep.containsKey(place)) {
            return refuse(place, new Refusal(now + StuckSteps.FORGET_AFTER_TICKS, false));
        }
        Doors.Opening opening = doors.open(place, cameFrom);
        return switch (opening.result()) {
            case NOT_NOW -> Passage.WAIT;
            case FORBIDDEN -> refuse(place, new Refusal(now + FORBIDDEN_FOR_TICKS, true));
            case OPENED -> {
                openedOnStep.put(place, step);
                opened.opened(place, cameFrom, opening.dataAfter().orElseThrow());
                yield Passage.CLEAR;
            }
        };
    }

    private Passage refuse(Doors.Place place, Refusal refusal) {
        refused.put(place, refusal);
        openedOnStep.remove(place);
        return Passage.REFUSED;
    }
}
