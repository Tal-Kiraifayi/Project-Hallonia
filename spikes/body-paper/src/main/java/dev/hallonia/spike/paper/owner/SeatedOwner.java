package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.OwnerSeat;

/**
 * The owner of a companion in the session: whichever login sits in the session's seat when it is asked, so a new login
 * of the same player is answered with nothing of the companion changed.
 */
public final class SeatedOwner extends PassingOwner {
    private final OwnerSeat<? extends Owner> seat;

    public SeatedOwner(OwnerSeat<? extends Owner> seat) {
        this.seat = seat;
    }

    @Override
    public Owner owner() {
        return seat.login();
    }
}
