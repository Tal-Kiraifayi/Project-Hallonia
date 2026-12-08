package dev.hallonia.spike.paper;

import java.util.function.Consumer;

/**
 * How a gathering errand ends: it puts away what is in its hand, stands still, and says why, in a few words
 * in its log and in a sentence to its owner, each followed by what it got done.
 */
final class GatherStop {
    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    record Reason(String forLog, String forOwner) {
        /** The same reason, with one more sentence for the owner after it. */
        Reason and(String sentence) {
            return new Reason(forLog, forOwner + ". " + sentence);
        }
    }

    /** The same for every gathering errand: it does not work further from its owner than the leash. */
    static final Reason OWNER_FAR = new Reason("owner too far", "you are more than " + (int) WorkArea.LEASH + " blocks away");

    private final String logWord;
    private final String errandWords;

    /** For example "gather" for the log line and "gathering wood" for the owner's. */
    GatherStop(String logWord, String errandWords) {
        this.logWord = logWord;
        this.errandWords = errandWords;
    }

    /**
     * For example "gather stopped: pack full; 1 log gathered", told to the owner as "Ranger has stopped
     * gathering wood: their pack is full. They picked up 1 log." Always returns false: the errand is over.
     */
    boolean report(Worker worker, Consumer<Worker> putAway, Reason why, String tallyForLog, String tallyForOwner) {
        putAway.accept(worker);
        worker.steering().stop();
        worker.say().accept(logWord + " stopped: " + why.forLog() + "; " + tallyForLog);
        worker.owner().tell(DemoCompanion.NAME + " has stopped " + errandWords + ": " + why.forOwner() + ". " + tallyForOwner);
        return false;
    }
}
