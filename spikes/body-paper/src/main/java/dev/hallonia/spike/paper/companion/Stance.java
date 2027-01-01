package dev.hallonia.spike.paper.companion;

import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.world.FollowSteering;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

/**
 * The companion's standing order, which is the core's, with what only the Paper side asks of it: being put beside its
 * owner, and the leash a fight keeps to. It keeps no body: each call is given the body or its steering.
 */
public final class Stance extends dev.hallonia.spike.core.Stance {
    private final Owner owner;

    public Stance(Owner owner) {
        super(owner);
        this.owner = owner;
    }

    /**
     * Brought to a standing place beside its owner; with none, or a body that cannot be moved, it stays. True if moved.
     */
    public boolean moveTo(Location place, FollowSteering steering) {
        return place != null && steering.putAt(place);
    }

    /** A fight never pulls the companion further from its owner than this; past it, following wins. */
    public boolean ownerWithinLeash(Mannequin body) {
        Location at = owner.location();
        return at.getWorld() == body.getWorld()
                && FollowSteering.horizontalDistance(body.getLocation(), at) <= WorkArea.LEASH;
    }

    /**
     * True while the owner is in the body's world, however far. For the walk to a bed at night only: the leash yields
     * to it, and the way-finding's own budget bounds the walk (owner, 2026-12-26, a free bed within 30 blocks of
     * theirs).
     */
    public boolean ownerInTheWorld(Mannequin body) {
        return owner.location().getWorld() == body.getWorld();
    }
}
