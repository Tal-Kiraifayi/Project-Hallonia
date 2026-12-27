package dev.hallonia.spike.core;

/**
 * What an owner is told as their companion leaves by itself ({@link CompanionSession#putAway}), each at most once for
 * one leaving; the platform gives them, as it knows the word that brings a companion back.
 *
 * @param notYet told if the first try did not get the body out of the world: it is still trying
 * @param away told once the companion is put away
 */
public record PutAwayLines(String notYet, String away) {
    /** Where a thing that found no room in the pack is, as the companion left; the worst place, if it is in several. */
    public enum Place {
        INVENTORY("is in your inventory."),
        GROUND("is on the ground beside you."),
        /** Neither the owner nor the ground took it: the companion still has it, and brings it back. */
        KEPT("could not be put anywhere: they keep it.");

        private final String words;

        Place(String words) {
            this.words = words;
        }
    }

    /**
     * What the owner is told if what was left of a meal, as the companion of this name left, found no room in the pack:
     * "Ranger's pack is full: what was left of their meal is in your inventory." The wording is Proposed.
     */
    public static String mealWent(String name, Place place) {
        return name + "'s pack is full: what was left of their meal " + place.words;
    }
}
