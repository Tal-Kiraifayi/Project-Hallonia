package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;

/**
 * When a companion tells its owner of the pieces that are in no record: once for each, at the first settled write that
 * leaves it out. One for each login. Counted by name, so a further piece of a name is told of too, and one whose
 * amount or wear changes is not told of again.
 */
public final class OmissionNotice {
    private final OmissionCount<String> told = new OmissionCount<>(String::equals);

    /**
     * Asked after each settled write that is held, and not while the owner can take nothing out: what is not asked
     * about counts as untold.
     *
     * @param leftOut the names of all pieces the record leaves out now, one for each piece
     * @return the lines to tell the owner now, one for each name. They count as told once they are returned, so one
     *     that can't be sent isn't tried again at each tick. A piece that has gone and comes back is told of again
     */
    public List<String> toTell(List<String> leftOut) {
        List<String> untold = new ArrayList<>(leftOut);
        untold.removeIf(told::useUp);
        told.replaceWith(leftOut);
        return untold.stream().distinct().map(WorkLines::cannotSave).toList();
    }
}
