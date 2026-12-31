package dev.hallonia.spike.paper.work;

import dev.hallonia.spike.core.ItemLine;
import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;
import dev.hallonia.spike.paper.owner.OwnerLines;

/**
 * How a crafting or smelting errand tells what happened: a line in the companion's log for whoever reads
 * the server log or runs a check, and a chat line for their owner. Each hands back the errand's ending in the words the
 * AI app is told: a refusal its reason and an empty tally, a success an empty reason and what it did (the Epic 0 design,
 * S0.2.3). Log and ending keep item ids ("oak_planks"); the owner's line may be an {@link ItemLine}, which the
 * owner's client shows with each item by the game's own name.
 */
public final class Report {
    private Report() {
    }

    /** For example "cannot craft stick: they need 2 more planks of any kind", told to the owner as it is. */
    public static ErrandEnding refuse(Worker worker, String task, ReasonCode code, String reason) {
        worker.say().accept("cannot " + task + ": " + reason);
        worker.owner().tell(worker.name() + " cannot " + task + ": " + reason + ".");
        return new ErrandEnding(code, reason, "");
    }

    /** As above, the owner told the lines with the items in them: "Ranger cannot craft [Stick]: ...". */
    public static ErrandEnding refuse(Worker worker, String task, ItemLine taskLine, ReasonCode code, String reason,
            ItemLine reasonLine) {
        worker.say().accept("cannot " + task + ": " + reason);
        worker.owner().tell(OwnerLines.component(
                ItemLine.of(worker.name() + " cannot ").line(taskLine).then(": ").line(reasonLine).then(".")));
        return new ErrandEnding(code, reason, "");
    }

    /** For example "crafted 4 stick", told to the owner as "Ranger crafted 4 stick. Look in their pack.". */
    public static ErrandEnding done(Worker worker, ReasonCode code, String whatItDid) {
        worker.say().accept(whatItDid);
        worker.owner().tell(worker.name() + " " + whatItDid + ". Look in their pack.");
        return new ErrandEnding(code, "", whatItDid);
    }

    /** As above, the owner told the line with the items in it: "Ranger crafted 4 \u00d7 [Stick]. Look in their pack.". */
    public static ErrandEnding done(Worker worker, ReasonCode code, String whatItDid, ItemLine whatItDidLine) {
        worker.say().accept(whatItDid);
        worker.owner().tell(OwnerLines.component(
                ItemLine.of(worker.name() + " ").line(whatItDidLine).then(". Look in their pack.")));
        return new ErrandEnding(code, "", whatItDid);
    }
}
