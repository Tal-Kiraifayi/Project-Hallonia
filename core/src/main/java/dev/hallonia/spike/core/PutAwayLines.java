package dev.hallonia.spike.core;

/**
 * What an owner is told as their companion leaves by itself ({@link CompanionSession#putAway}), each at most once for
 * one leaving; the platform gives them, as it knows the word that brings a companion back.
 *
 * @param notYet told if the first try did not get the body out of the world: it is still trying
 * @param away told once the companion is put away
 */
public record PutAwayLines(String notYet, String away) {
    /**
     * What the owner is told if what was left of a meal, as the companion of this name left, found no room in the pack:
     * "Ranger's pack is full: what was left of their meal is in your inventory.", or "is on the ground beside you." if
     * some of it is. The wording is Proposed.
     */
    public static String mealGivenToYou(String name, boolean onTheGround) {
        return name + "'s pack is full: what was left of their meal is "
                + (onTheGround ? "on the ground beside you." : "in your inventory.");
    }
}
