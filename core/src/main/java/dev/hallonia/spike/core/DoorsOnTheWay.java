package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * When one body opens a door or gate: only on a route, a closed one in the From or To cell of its present step.
 * Walking straight or standing still it opens nothing: a closed door stops the straight walk, and the search that
 * follows puts it on a route. A refusal is a plugin that forbids the opening, or the door shut again while the body is
 * still on the step for which it opened it. A refused door is remembered by its world and place for
 * {@link StuckSteps#FORGET_AFTER_TICKS}, and this body does not try it again in that time, from any side. Another body
 * remembers for itself, since a plugin may answer differently for it.
 *
 * <p>Not in the design: a closed door that is still remembered as refused gives up the route again, with no new
 * try. Leaving the route forgets the step a door was opened for. A door whose data is not known after opening
 * is not handed to {@link OpenedDoors}, so it is never closed.
 */
public final class DoorsOnTheWay {
    private final Doors doors;
    private final OpenedDoors opened;
    private final Map<Doors.Place, Long> refusedUntil = new HashMap<>();
    private final Map<Doors.Place, Step> openedOnStep = new HashMap<>();

    public DoorsOnTheWay(Doors doors, OpenedDoors opened) {
        this.doors = doors;
        this.opened = opened;
    }

    /**
     * The body is on this step of a route at tick {@code now}: opens a closed door in its From or To cell. True if
     * the route is to be given up and searched again, because a door on the step was refused.
     */
    public boolean onRoute(String world, Step step, long now) {
        refusedUntil.values().removeIf(until -> until <= now);
        openedOnStep.values().removeIf(on -> !on.equals(step));
        Cell from = step.from();
        Cell to = step.to();
        Cell beforeFrom = new Cell(2 * from.x() - to.x(), from.y(), 2 * from.z() - to.z());
        boolean inFrom = meet(new Doors.Place(world, from), beforeFrom, step, now);
        boolean inTo = meet(new Doors.Place(world, to), from, step, now);
        return inFrom || inTo;
    }

    /** The body walks straight or stands still: nothing is opened, and no step is remembered. */
    public void notOnRoute() {
        openedOnStep.clear();
    }

    /** The doors in this world that a search reads as they stand, not as if opened, at tick {@code now}. */
    public Set<Doors.Place> readAsTheyStand(String world, long now) {
        return refusedUntil.entrySet().stream()
                .filter(refused -> refused.getValue() > now && refused.getKey().world().equals(world))
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    private boolean meet(Doors.Place place, Cell cameFrom, Step step, long now) {
        if (!doors.isClosedAndOpenable(place)) {
            return false;
        }
        if (refusedUntil.containsKey(place)) {
            return true;
        }
        if (openedOnStep.containsKey(place) || !doors.open(place, cameFrom)) {
            refusedUntil.put(place, now + StuckSteps.FORGET_AFTER_TICKS);
            openedOnStep.remove(place);
            return true;
        }
        openedOnStep.put(place, step);
        doors.dataAt(place).ifPresent(data -> opened.opened(place, cameFrom, data));
        return false;
    }
}
