package dev.hallonia.spike.core.loop;

/**
 * The lines the owner is told that are not an order's own (Epic 0 design, "What the one interface carries"), each built
 * in one method that takes the companion's name (decision 24, rule 4). The words are the owner's.
 */
public enum OwnerLine {
    /** Open point a2; the words are decision 19's (contract W1). */
    NO_AI_ATTACHED {
        @Override
        public String text(String companionName) {
            return "No AI is attached to " + companionName + ".";
        }
    },
    /** Open point n; the words are decision 21's (contract N14). */
    HEARD_YOU {
        @Override
        public String text(String companionName) {
            return companionName + " heard you and carries on as before.";
        }
    },
    /**
     * Open point f2, once for each change from attached to gone (contract W2). The words are the owner's line of
     * 2026-12-06, "It keeps its last order.", in the form the owner chose on 2026-12-08 for every line about a
     * companion: the name at the first mention, they after ("They/them (Recommended)").
     */
    AI_GONE {
        @Override
        public String text(String companionName) {
            return companionName + "'s AI has gone. They keep their last order.";
        }
    },
    /**
     * Owner ruling of 2026-12-25, for the AI app closed mid-play and no other case: told once, when the companion has
     * left because their AI was gone and has not come back, and is put away with their pack ("Kept for its return
     * (Recommended)", 2026-12-26). It says what is lost: the job, and the pack at a log-out before they are back
     * (contract W5; Proposed, the words are ours).
     */
    AI_NOT_BACK {
        @Override
        public String text(String companionName) {
            return companionName + " has left with their pack: their AI has not come back. /companion come brings them"
                    + " back. Their job was dropped, and if you log out before they are back, what they carry is lost.";
        }
    },
    /**
     * Told once if the companion's body could not be taken out of the world as they left, and the answer to every
     * {@code /companion} word until it is (contract W5; Proposed, the words are ours).
     */
    STILL_LEAVING {
        @Override
        public String text(String companionName) {
            return companionName + " is trying to leave and does nothing meanwhile.";
        }
    },
    /**
     * The answer to every {@code /companion} word but {@code come} while the companion is put away (contract W5;
     * Proposed, the words are ours).
     */
    HAS_LEFT {
        @Override
        public String text(String companionName) {
            return companionName + " has left. /companion come brings them back.";
        }
    },
    /**
     * Told once when a companion brought back after they had left stands beside their owner again, not before (contract
     * W5; Proposed, the words are ours).
     */
    IS_BACK {
        @Override
        public String text(String companionName) {
            return companionName + " is back.";
        }
    };

    public abstract String text(String companionName);
}
