package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;

/**
 * How a crafting or smelting errand tells what happened: a line in the companion's log for whoever reads
 * the server log or runs a check, and a chat line for their owner. Each hands back the errand's ending in the words the
 * AI app is told: a refusal its reason and an empty tally, a success an empty reason and what it did (the Epic 0 design,
 * S0.2.3). Log and ending keep item ids ("oak_planks"); the owner's line may give the same in the words a player reads
 * ({@link dev.hallonia.spike.core.ItemNames}), and does where it names an item.
 */
final class Report {
    private Report() {
    }

    /** For example "cannot craft stick: they need 2 more planks of any kind", told to the owner as it is. */
    static ErrandEnding refuse(Worker worker, String task, ReasonCode code, String reason) {
        return refuse(worker, task, task, code, reason, reason);
    }

    /** As above, the owner told {@code taskInWords} and {@code reasonInWords}: "Ranger cannot craft Stick: ...". */
    static ErrandEnding refuse(Worker worker, String task, String taskInWords, ReasonCode code, String reason,
            String reasonInWords) {
        worker.say().accept("cannot " + task + ": " + reason);
        worker.owner().tell(worker.name() + " cannot " + taskInWords + ": " + reasonInWords + ".");
        return new ErrandEnding(code, reason, "");
    }

    /** For example "crafted 4 stick", told to the owner as "Ranger crafted 4 stick. Look in their pack.". */
    static ErrandEnding done(Worker worker, ReasonCode code, String whatItDid) {
        return done(worker, code, whatItDid, whatItDid);
    }

    /** As above, the owner told {@code whatItDidInWords}: "Ranger crafted 4 \u00d7 Stick. Look in their pack.". */
    static ErrandEnding done(Worker worker, ReasonCode code, String whatItDid, String whatItDidInWords) {
        worker.say().accept(whatItDid);
        worker.owner().tell(worker.name() + " " + whatItDidInWords + ". Look in their pack.");
        return new ErrandEnding(code, "", whatItDid);
    }
}
