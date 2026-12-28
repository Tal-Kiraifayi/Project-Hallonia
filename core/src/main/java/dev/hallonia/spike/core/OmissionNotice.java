package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * When a companion tells its owner of the pieces that are in no record: once for each, at the first settled write that
 * leaves it out. One for each login. Counted by name, so a further piece of a name is told of too, and one whose
 * amount or wear changes is not told of again.
 */
public final class OmissionNotice {
    private final OmissionCount<String> told = new OmissionCount<>(String::equals);

    /**
     * Asked after each settled write that is held, and not while the owner can take nothing out: what is not asked
     * about counts as untold. A line counts as told once its send has returned: one whose send threw is tried again at
     * the next ask, the others of this ask are sent all the same, and the first throw goes on to the caller after
     * the count is settled. A piece that has gone and comes back is told of again.
     *
     * @param leftOut the names of all pieces the record leaves out now, one for each piece
     * @param send tells the owner one line; one for each untold name
     */
    public void toTell(List<String> leftOut, Consumer<String> send) {
        List<String> counted = new ArrayList<>(told.pieces());
        List<String> stillTold = new ArrayList<>();
        List<String> untold = new ArrayList<>();
        for (String name : leftOut) {
            (counted.remove(name) ? stillTold : untold).add(name);
        }
        RuntimeException failed = null;
        try {
            for (String name : untold.stream().distinct().toList()) {
                try {
                    send.accept(WorkLines.cannotSave(name));
                    stillTold.addAll(untold.stream().filter(name::equals).toList());
                } catch (RuntimeException threw) {
                    if (failed == null) {
                        failed = threw;
                    } else if (failed != threw) {
                        failed.addSuppressed(threw);
                    }
                }
            }
        } finally {
            told.replaceWith(stillTold); // also on an Error: what was sent counts as told
        }
        if (failed != null) {
            throw failed;
        }
    }
}
