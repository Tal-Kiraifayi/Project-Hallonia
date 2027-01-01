package dev.hallonia.spike;

import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.SessionListener;
import dev.hallonia.spike.core.SessionLog;
import java.util.UUID;

/**
 * Gives each companion the session tells of its part in fights. Nothing is kept here: a companion that ends takes its
 * part along. The touch of slimes and magma cubes is not built on the mod yet (docs/neoforge-body-design.md, slice 4).
 *
 * @param log where a throw of another mod's listener is written
 */
record CompanionFights(SessionLog log) implements SessionListener<ModOwner, SessionCompanion<MannequinBody>> {
    @Override
    public void made(UUID ownerId, SessionCompanion<MannequinBody> companion, OwnerSeat<ModOwner> owner, Made how) {
        Contained contained = new Contained(log);
        companion.fights(body -> new MannequinFighter(body.mannequin(), owner, contained), body -> { });
    }

    @Override
    public void ended(UUID ownerId, Ended how) {
    }
}
