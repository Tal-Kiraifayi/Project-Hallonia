package dev.hallonia.spike.core;

/**
 * What an owner is told as their companion leaves by itself ({@link CompanionSession#putAway}), each at most once for
 * one leaving; the platform gives them, as it knows the word that brings a companion back.
 *
 * @param notYet told if the first try did not get the body out of the world: it is still trying
 * @param away told once the companion is put away
 */
public record PutAwayLines(String notYet, String away) {
}
