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
    };

    public abstract String text(String companionName);
}
