package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.AskRule;
import java.util.UUID;

/**
 * How the game side tells the AI loop about its companions: one made or ended (the demo on join, quit and
 * {@code /companion fresh}, and the check harness for its own companions), its owner's request
 * ({@code /companion ask}), and an order its owner typed. All on the main server thread.
 */
interface LoopCompanions {
    /**
     * With the loop off, nothing is told, and the game behaves as with no AI attached (Epic 0 design, S0.2.1,
     * criterion 10): a request gets the checks before it, and then the line of open point a2.
     */
    LoopCompanions NONE = new LoopCompanions() {
        @Override
        public void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner) {
        }

        @Override
        public void ended(UUID ownerId) {
        }

        @Override
        public AskRule.Answer ask(UUID ownerId, String typedWords, boolean arrived) {
            return AskRule.answer(AskRule.words(typedWords), arrived, true, false);
        }

        @Override
        public void typedOrderApplied(UUID ownerId) {
        }
    };

    void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner);

    void ended(UUID ownerId);

    /**
     * {@code /companion ask <words>}: what came of it, by criterion 14's checks. Only {@link AskRule.Answer#RAISED} raises
     * an event; in every other case nothing is kept.
     */
    AskRule.Answer ask(UUID ownerId, String typedWords, boolean arrived);

    /** An order the owner typed was carried out, with a word that raises the version (loop contract, section 6). */
    void typedOrderApplied(UUID ownerId);
}
