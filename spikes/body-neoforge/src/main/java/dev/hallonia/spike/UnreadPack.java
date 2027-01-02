package dev.hallonia.spike;

import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Reading;
import java.util.Optional;

/**
 * What could not be read of a pack as its owner's file was read, for its owner and for the log. The owner reads what
 * they would on Paper.
 *
 * @param items how many of its items; 0 if it was the whole record
 * @param oldRecord where the record is now, in words; empty if only items could not be read, as they stay in it
 */
record UnreadPack(int items, String oldRecord) {
    static UnreadPack allOfIt(String oldRecord) {
        return new UnreadPack(0, oldRecord);
    }

    static Optional<UnreadPack> someItems(int items) {
        return items == 0 ? Optional.empty() : Optional.of(new UnreadPack(items, ""));
    }

    String forItsOwner(String companionName) {
        return items == 0 ? JoinLines.cannotReadWhatTheyCarry(companionName, Reading.Cause.NOT_OUR_SHAPE)
                : JoinLines.cannotReadSomeOfWhatTheyCarry(items);
    }

    /** The known error, if it was the whole record: the log has its line after {@link #forTheLog}. */
    Optional<KnownError> error() {
        return items == 0 ? Optional.of(KnownError.NOT_OUR_SHAPE) : Optional.empty();
    }

    String forTheLog(String owner) {
        return items == 0 ? "the saved pack of " + owner + " cannot be read, and the companion came with an empty pack"
                + " and no kit; the old record is " + oldRecord : JoinLines.unreadItemsForTheLog(items, owner);
    }
}
