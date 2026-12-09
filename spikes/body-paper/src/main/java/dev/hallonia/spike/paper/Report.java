package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;

/**
 * How a crafting or smelting errand tells what happened: a line in the companion's log for whoever reads
 * the server log or runs a check, and a chat line for their owner. Each hands back the errand's ending in the words the
 * owner was told: a refusal its reason and an empty tally, a success an empty reason and what it did (the Epic 0 design,
 * S0.2.3).
 */
final class Report {
    private Report() {
    }

    /** For example "cannot craft stick: they need 2 more planks of any kind". */
    static ErrandEnding refuse(Worker worker, String task, ReasonCode code, String reason) {
        worker.say().accept("cannot " + task + ": " + reason);
        worker.owner().tell(DemoCompanion.NAME + " cannot " + task + ": " + reason + ".");
        return new ErrandEnding(code, reason, "");
    }

    /** For example "crafted 4 stick", told to the owner as "Ranger crafted 4 stick. Look in their pack." */
    static ErrandEnding done(Worker worker, ReasonCode code, String whatItDid) {
        worker.say().accept(whatItDid);
        worker.owner().tell(DemoCompanion.NAME + " " + whatItDid + ". Look in their pack.");
        return new ErrandEnding(code, "", whatItDid);
    }
}
