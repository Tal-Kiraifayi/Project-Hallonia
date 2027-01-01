package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * What an owner is told when an item may not come into their companion's pack, as {@link RecordBound} judged it. The
 * lines are Confirmed (the owner, 2026-12-28).
 */
public final class PackDoorLines {
    private PackDoorLines() {
    }

    /** Empty if the item may come in. */
    public static Optional<String> refusal(RecordBound.DoorAnswer answer, String companionName, String item) {
        return switch (answer) {
            case TAKES -> Optional.empty();
            case TOO_HEAVY -> Optional.of(item + " is too heavy to keep safely in the pack, so it is not taken in.");
            case KEPT_FILLS_IT -> Optional.of(companionName
                    + " still keeps things this server can't read, so there is no room for this.");
        };
    }

    /** For an item that cannot be written into a file at all. */
    public static String cannotBeSaved(String item) {
        return item + " cannot be saved, so it is not taken in.";
    }
}
