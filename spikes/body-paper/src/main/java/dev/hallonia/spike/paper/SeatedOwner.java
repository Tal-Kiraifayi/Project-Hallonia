package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.OwnerSeat;

/**
 * The owner of a companion in the session: whichever login sits in the session's seat when it is asked, so a new login
 * of the same player is answered with nothing of the companion changed.
 */
final class SeatedOwner extends PassingOwner {
    private final OwnerSeat<? extends Owner> seat;

    SeatedOwner(OwnerSeat<? extends Owner> seat) {
        this.seat = seat;
    }

    @Override
    Owner owner() {
        return seat.login();
    }
}
