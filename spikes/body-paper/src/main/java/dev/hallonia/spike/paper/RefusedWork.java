package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.RefusedDeeds;
import dev.hallonia.spike.core.RefusedDeeds.Deed;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.Optional;

/**
 * What a gathering job could not do because its owner may not, or cannot be asked, and the words its owner reads of it:
 * once per job, in the line that says it has stopped. A refusal on the way is not told by itself, so three refused
 * trees are one line and not three.
 */
final class RefusedWork {
    /** The stop's reason for the log once the refusals are too many. */
    static final String TOO_MANY_FOR_LOG = "refused " + RefusedDeeds.LIMIT + " times";

    private final RefusedDeeds refused = new RefusedDeeds();
    private boolean ownerAway;

    /** Another plugin does not let the owner do this here. */
    void refused(Deed deed) {
        refused.refused(deed);
    }

    /** The owner could not be asked. */
    void ownerIsAway() {
        ownerAway = true;
    }

    /** The job was set aside: whether its owner can be asked is looked at afresh. What was refused stays counted. */
    void pause() {
        ownerAway = false;
    }

    boolean isOwnerAway() {
        return ownerAway;
    }

    boolean isTooMuch() {
        return refused.limitReached();
    }

    /** Why the job stops at the last refusal: "they may not cut 3 of the trees here: this place is protected, ...". */
    GatherStop.Reason tooMany() {
        return new GatherStop.Reason(TOO_MANY_FOR_LOG, mayNot("they").orElse(ProtectedPlaces.WHY_REFUSED));
    }

    /**
     * For a job that ends for another reason: "They may not cut 1 of the trees here: ...". Empty if nothing was
     * refused.
     */
    Optional<String> note() {
        return mayNot("They").map(sentence -> sentence + ".");
    }

    /**
     * For something left alone because another plugin allows its breaking and changes it, time and again: "They left
     * the oak at 1 2 3 standing: ...".
     */
    static String keptChanging(String thing) {
        return "They left " + thing + " standing: another plugin changed it each time they were about to break it.";
    }

    private Optional<String> mayNot(String who) {
        return refused.told().map(deeds -> ProtectedPlaces.mayNot(who, deeds));
    }
}
