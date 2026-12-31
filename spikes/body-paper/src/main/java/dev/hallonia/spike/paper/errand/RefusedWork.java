package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.RefusedDeeds;
import dev.hallonia.spike.core.RefusedDeeds.Deed;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.Optional;

/**
 * What a gathering job could not do because its owner may not, or cannot be asked, and the words its owner reads of it:
 * once per job, in the line that says it has stopped. A refusal on the way is not told by itself, so three refused
 * trees are one line and not three.
 */
public final class RefusedWork {
    /** The stop's reason for the log once the refusals are too many. */
    public static final String TOO_MANY_FOR_LOG = "refused " + RefusedDeeds.LIMIT + " times";

    /** An item on the ground the owner may not take: one refusal for each item entity, as a tree is one for a tree. */
    public static final Deed PICK_UP = new Deed("pick up", "items");
    /** Why the job stops when the owner could not be asked about an item (the owner's wording of 2026-12-30). */
    public static final GatherStop.Reason ITEMS_AWAY = new GatherStop.Reason("owner cannot be asked",
            ProtectedPlaces.mayNotWhileAway("they", "pick up items"));

    private final RefusedDeeds refused = new RefusedDeeds();
    /** The same without the items: whether a planting may still be asked. */
    private final RefusedDeeds blocks = new RefusedDeeds();
    private boolean ownerAway;
    private boolean ownerAwayForItems;

    /** Another plugin does not let the owner do this here. Items after the limit are not counted. */
    public void refused(Deed deed) {
        if (PICK_UP.equals(deed)) {
            if (!refused.limitReached()) {
                refused.refused(deed);
            }
            return;
        }
        refused.refused(deed);
        blocks.refused(deed);
    }

    /** The owner could not be asked about an item. */
    public void ownerIsAwayForItems() {
        ownerAwayForItems = true;
    }

    public boolean isOwnerAwayForItems() {
        return ownerAwayForItems;
    }

    /** True once trees, plots and plantings alone are refused too often: nothing more is asked of the blocks. */
    public boolean blocksAreTooMuch() {
        return blocks.limitReached();
    }

    /** The owner could not be asked. */
    public void ownerIsAway() {
        ownerAway = true;
    }

    /** The job was set aside: whether its owner can be asked is looked at afresh. What was refused stays counted. */
    public void pause() {
        ownerAway = false;
        ownerAwayForItems = false;
    }

    public boolean isOwnerAway() {
        return ownerAway;
    }

    public boolean isTooMuch() {
        return refused.limitReached();
    }

    /** Why the job stops at the last refusal: "they may not cut 3 of the trees here: this place is protected, ...". */
    public GatherStop.Reason tooMany() {
        return new GatherStop.Reason(TOO_MANY_FOR_LOG, mayNot("they").orElse(ProtectedPlaces.WHY_REFUSED));
    }

    /**
     * For a job that ends for another reason: "They may not cut 1 of the trees here: ...". Empty if nothing was
     * refused.
     */
    public Optional<String> note() {
        return mayNot("They").map(sentence -> sentence + ".");
    }

    /**
     * For something left alone because another plugin allows its breaking and changes it, time and again: "They left
     * the oak at 1 2 3 standing: ...".
     */
    public static String keptChanging(String thing) {
        return "They left " + thing + " standing: another plugin changed it each time they were about to break it.";
    }

    private Optional<String> mayNot(String who) {
        return refused.told().map(deeds -> ProtectedPlaces.mayNot(who, deeds));
    }
}
