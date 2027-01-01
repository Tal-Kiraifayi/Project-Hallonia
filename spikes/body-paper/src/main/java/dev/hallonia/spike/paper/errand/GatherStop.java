package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.TypedWord;
import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.work.Worker;
import java.util.function.Consumer;

/**
 * How a gathering errand ends: it puts away what is in its hand, stands still, and says why, in a few words
 * in its log and in a sentence to its owner, each followed by what it got done. What the owner was told is also handed
 * back as the errand's ending, the reason and the tally as they were said ({@link ErrandEnding}).
 */
public final class GatherStop {
    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    record Reason(String forLog, String forOwner) {
        /** The same reason, with one more sentence for the owner after it. */
        Reason and(String sentence) {
            return new Reason(forLog, forOwner + ". " + sentence);
        }
    }

    /** The same for every gathering errand: it does not work further from its owner than the leash. */
    static final Reason OWNER_FAR =
            new Reason("owner too far", "you are more than " + (int) WorkArea.LEASH + " blocks away");

    /** The log word of the wood errand: its stop line starts "gather stopped". */
    public static final String GATHER_WORD = TypedWord.GATHER.wire();
    /** The log word of the crops errand: its stop line starts "harvest stopped". */
    public static final String HARVEST_WORD = "harvest";

    /** The start of every stop line in the log, before its colon, for example "gather stopped". The checks match by it. */
    public static String stoppedPrefix(String logWord) {
        return logWord + " stopped";
    }

    private final String logWord;
    private final String errandWords;

    /** For example "gather" for the log line and "gathering wood" for the owner's. */
    GatherStop(String logWord, String errandWords) {
        this.logWord = logWord;
        this.errandWords = errandWords;
    }

    /**
     * For example "gather stopped: pack full; 1 log gathered", told to the owner as "Ranger has stopped
     * gathering wood: their pack is full. They picked up 1 log." Returns the errand's ending: the code, and the
     * reason and tally the owner was just told.
     */
    ErrandEnding report(Worker worker, Consumer<Worker> putAway, ReasonCode code, Reason why, String tallyForLog,
                        String tallyForOwner) {
        putAway.accept(worker);
        worker.steering().stop();
        worker.say().accept(logLine(why, tallyForLog));
        worker.owner().tell(ownerLine(worker.name(), why, tallyForOwner));
        return ending(code, why, tallyForOwner);
    }

    /** The stop line for the log, for example "gather stopped: pack full; 1 log gathered". */
    String logLine(Reason why, String tallyForLog) {
        return stoppedPrefix(logWord) + ": " + why.forLog() + "; " + tallyForLog;
    }

    /** "Ranger has stopped gathering wood: their pack is full. They picked up 1 log." */
    String ownerLine(String name, Reason why, String tallyForOwner) {
        return name + " has stopped " + errandWords + ": " + why.forOwner() + ". " + tallyForOwner;
    }

    /** The ending, in the words of {@link #ownerLine}: its reason and its tally, and nothing told after them. */
    static ErrandEnding ending(ReasonCode code, Reason why, String tallyForOwner) {
        return new ErrandEnding(code, why.forOwner(), tallyForOwner);
    }
}
