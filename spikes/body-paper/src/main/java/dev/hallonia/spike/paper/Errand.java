package dev.hallonia.spike.paper;

/**
 * Work a companion does on its own while nothing more urgent is going on: gathering, crafting, a task.
 * A companion has at most one errand. A fight, a meal, or its owner going to bed comes first: the errand
 * is paused and picked up again afterwards. A follow or hold order, a new errand, or the companion's
 * death ends it.
 */
interface Errand {
    /** A few words for the log, for example "gather logs". */
    String name();

    /** Called every tick the companion is free to work. Returns false once the errand is finished. */
    boolean tick(Worker worker);

    /**
     * Called when the errand is paused or ended early, and possibly on several ticks in a row.
     * Puts away whatever the errand put in the companion's hands.
     */
    default void pause(Worker worker) {
    }
}
