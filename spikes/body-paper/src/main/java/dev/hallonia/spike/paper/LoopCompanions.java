package dev.hallonia.spike.paper;

import java.util.UUID;

/**
 * How the game side tells the AI loop that a companion was made or ended: the demo on join, quit and
 * {@code /companion fresh}, and the check harness for its own companions. With the loop off, nothing is told.
 */
interface LoopCompanions {
    LoopCompanions NONE = new LoopCompanions() {
        @Override
        public void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner) {
        }

        @Override
        public void ended(UUID ownerId) {
        }
    };

    void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner);

    void ended(UUID ownerId);
}
