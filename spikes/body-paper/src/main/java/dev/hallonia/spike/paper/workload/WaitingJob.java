package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.world.FollowSteering;
import org.bukkit.Location;

/**
 * An errand set aside on the backlog, with where it waits: the place of the piece of work it left half done,
 * or else where the companion stood when it set the errand aside. It is taken up again only when that place
 * is within the companion's search range of its owner, so that it is never sent back to work far from them.
 */
public final class WaitingJob {
    private final Errand errand;
    private final Location setAsideAt;
    private final boolean keptOverADeath;
    private boolean ownerToldWhereItWaits;

    WaitingJob(Errand errand, Location setAsideAt) {
        this(errand, setAsideAt, false);
    }

    private WaitingJob(Errand errand, Location setAsideAt, boolean keptOverADeath) {
        this.errand = errand;
        this.setAsideAt = setAsideAt.clone();
        this.keptOverADeath = keptOverADeath;
    }

    /** Not set aside: they died at it, here. */
    static WaitingJob keptOverADeath(Errand errand, Location diedAt) {
        return new WaitingJob(errand, diedAt, true);
    }

    public Errand errand() {
        return errand;
    }

    public Location place() {
        return errand.partDone().map(Errand.PartDone::place).orElse(setAsideAt).clone();
    }

    boolean isKeptOverADeath() {
        return keptOverADeath;
    }

    boolean isNear(Owner owner) {
        Location at = owner.location();
        Location place = place();
        return at.getWorld() == place.getWorld() && FollowSteering.horizontalDistance(at, place) <= WorkArea.SEARCH_RANGE;
    }

    /** The owner hears once of each job that waits out of range, unless they ask. */
    boolean ownerToldWhereItWaits() {
        return ownerToldWhereItWaits;
    }

    void noteOwnerToldWhereItWaits() {
        ownerToldWhereItWaits = true;
    }
}
