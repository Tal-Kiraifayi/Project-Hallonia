package dev.hallonia.spike.paper;

/**
 * How a crafting or smelting errand tells what happened: a line in the companion's log for whoever reads
 * the server log or runs a check, and a chat line for its owner.
 */
final class Report {
    private Report() {
    }

    /** For example "cannot craft stick: they need 2 more planks of any kind". Always returns false: the errand is over. */
    static boolean refuse(Worker worker, String task, String reason) {
        worker.say().accept("cannot " + task + ": " + reason);
        worker.owner().tell(DemoCompanion.NAME + " cannot " + task + ": " + reason + ".");
        return false;
    }

    /** For example "crafted 4 stick", told to the owner as "Ranger crafted 4 stick. Look in their pack." */
    static void done(Worker worker, String whatItDid) {
        worker.say().accept(whatItDid);
        worker.owner().tell(DemoCompanion.NAME + " " + whatItDid + ". Look in their pack.");
    }
}
