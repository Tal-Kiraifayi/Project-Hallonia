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
     * Owner ruling of 2026-12-25, for the AI app closed mid-play and no other case: told once, as the companion leaves
     * because their AI was gone and has not come back (contract W5; Proposed, the words are ours).
     */
    AI_NOT_BACK {
        @Override
        public String text(String companionName) {
            return companionName + " is leaving: their AI has not come back.";
        }
    };

    public abstract String text(String companionName);
}
