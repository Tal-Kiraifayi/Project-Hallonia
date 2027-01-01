package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where a body lies down in a bed from, and when it has got there (docs/lie-down-in-a-bed-design.md, D2 to D4). A cell
 * beside a bed shares a side with either half of it and has a standing place ({@link Terrain#standingHeight}) at the
 * bed's height or a block up or down. The foot end counts: a bed in an alcove can be reached only from there. A bed is
 * its head cell and the way the head points from the foot, as a step across, (dx, dz): one of them 0 and the other 1 or
 * -1.
 */
public final class BedSide {
    /** How far from the bed's height a cell beside it may stand, up or down. */
    static final int HEIGHT_SLACK = 1;

    private BedSide() {
    }

    /**
     * Every cell beside the bed it can stand in, the pillow end, the foot end and both long sides, with feet at the
     * bed's height or a block above or below. Nothing is read of the bed's own two cells.
     */
    public static List<Cell> cellsBeside(Terrain terrain, Cell head, int dx, int dz) {
        List<Cell> beside = new ArrayList<>();
        for (int[] column : columnsBeside(head, dx, dz)) {
            for (int rise : new int[] {0, -HEIGHT_SLACK, HEIGHT_SLACK}) {
                Cell cell = new Cell(column[0], head.y() + rise, column[1]);
                if (terrain.standingHeight(cell).isPresent()) {
                    beside.add(cell);
                }
            }
        }
        return beside;
    }

    /** The cell beside the bed nearest the point given, by the straight line to the cell's middle; empty if none. */
    public static Optional<Cell> nearest(Terrain terrain, Cell head, int dx, int dz, double fromX, double fromY,
            double fromZ) {
        Cell nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Cell cell : cellsBeside(terrain, head, dx, dz)) {
            double across = cell.middleX() - fromX;
            double along = cell.middleZ() - fromZ;
            double up = cell.y() - fromY;
            double distance = across * across + along * along + up * up;
            if (distance < nearestDistance) {
                nearest = cell;
                nearestDistance = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /**
     * True if the cell a body's feet are in is itself beside the bed: the one rule for where it was sent and where it
     * is.
     */
    public static boolean isBeside(Terrain terrain, Cell head, int dx, int dz, Cell feet) {
        boolean inAColumn = columnsBeside(head, dx, dz).stream().anyMatch(c -> c[0] == feet.x() && c[1] == feet.z());
        return inAColumn && Math.abs(feet.y() - head.y()) <= HEIGHT_SLACK && terrain.standingHeight(feet).isPresent();
    }

    /**
     * True once the walk to the place has answered, the body stands (a body can stand still for a stride and yet be
     * walking), on the ground, in a cell that is the place.
     */
    public static boolean hasArrived(boolean walkAnswered, boolean walking, boolean onGround, boolean inThePlace) {
        return walkAnswered && !walking && onGround && inThePlace;
    }

    /**
     * True if there is no way to the place: the walk did not answer (the place is beyond its reach), the way-finding
     * has no way or the body is left behind, it waits at a shut door that can't be asked about now, as its owner may
     * hold what they hold until they get up, or it is on the wrong floor ({@link #isOnTheWrongFloor}).
     */
    public static boolean hasNoWay(boolean walkAnswered, boolean noWay, boolean leftBehind,
            boolean waitingAtADoor, boolean walking, boolean onGround, boolean arrived) {
        return !walkAnswered || noWay || leftBehind || waitingAtADoor
                || isOnTheWrongFloor(walkAnswered, walking, onGround, arrived);
    }

    /**
     * True if the walk stands on the ground and has not arrived: the body is straight under or over the cell. The walk
     * measures across only, sees no distance to go and looks for no way up or down. In the air it is not yet said.
     */
    public static boolean isOnTheWrongFloor(boolean walkAnswered, boolean walking, boolean onGround, boolean arrived) {
        return walkAnswered && !walking && onGround && !arrived;
    }

    /**
     * The six columns that share a side with a half of the bed, as (x, z): the head end and sides, the foot end and
     * sides.
     */
    private static List<int[]> columnsBeside(Cell head, int dx, int dz) {
        int footX = head.x() - dx;
        int footZ = head.z() - dz;
        return List.of(
                new int[] {head.x() + dx, head.z() + dz},
                new int[] {head.x() + dz, head.z() + dx},
                new int[] {head.x() - dz, head.z() - dx},
                new int[] {footX - dx, footZ - dz},
                new int[] {footX + dz, footZ + dx},
                new int[] {footX - dz, footZ - dx});
    }
}
