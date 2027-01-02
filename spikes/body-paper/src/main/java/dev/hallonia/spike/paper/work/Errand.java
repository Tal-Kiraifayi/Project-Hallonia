package dev.hallonia.spike.paper.work;

import dev.hallonia.spike.core.ItemLine;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.Location;

/**
 * Work a companion does on its own while nothing more urgent is going on: gathering, crafting, a task.
 * A companion has at most one errand in hand. A fight, a meal, or its owner going to bed comes first: the
 * errand is paused and picked up again afterwards. A new order is weighed against it
 * ({@link dev.hallonia.spike.paper.workload.Workload}): the errand may be set aside on the backlog, as it is, and
 * taken up again later, carrying on from where it was.
 * So it is after the companion's death too: it goes on once they are back near their owner.
 *
 * <p>An errand that is never in the middle of a piece of work it must finish (crafting, smelting) keeps the
 * default answers for {@link #progress()} and {@link #partDone()}.
 */
public interface Errand {
    /** A piece of work begun and not yet finished, which the house rules say must be finished. */
    record PartDone(String what, String state, Location place, boolean seedToPlant) {
        /** A piece of work whose seed is not in question, such as a tree. */
        public PartDone(String what, String state, Location place) {
            this(what, state, place, false);
        }

        /** For example "the oak at 104 101 8, which is part cut". */
        public String described() {
            return what + ", which " + state;
        }
    }

    /** What came of asking an errand to stop for good because its owner is far ({@link #stopForOwnerFar}). */
    enum OwnerFarStop {
        /** It has stopped, its owner has been told why, and {@link #ending} says how. */
        STOPPED,
        /** Not on this tick: something took the tick from it, such as a listener that set it aside. */
        NOT_NOW,
        /** It has no stop of its own for this: whoever asked ends it and tells its owner. */
        NONE_OF_ITS_OWN
    }

    /** A few words for the log, for example "gather wood". Also how the owner hears what it will do next. */
    String name();

    /**
     * The word of the order that gave it, for example "gather". How urgent and important the errand is
     * comes from this word ({@link dev.hallonia.spike.core.Triage}).
     */
    String orderWord();

    /**
     * The order's arguments as the game checked them, for the decision log's {@code order_typed} line (loop contract,
     * section 5): none unless the order word takes some.
     */
    default Map<String, Object> arguments() {
        return Map.of();
    }

    /**
     * Asks the errand to tell the owner its taken-on line once its own first checks have passed (ingredients, table or
     * furnace found), not before and not if it is refused at the start. By default an errand says nothing; a craft and
     * a smelt say it ({@code dev.hallonia.spike.paper.errand.TakenOnAnnouncement}). The gather errands' line is said
     * by {@link dev.hallonia.spike.paper.CompanionOrders}.
     */
    default void tellWhenChecksPass(String companionName, Consumer<ItemLine> tell) {
    }

    /** What it is doing, for the owner, for example "gathering wood". */
    default String doing() {
        return name();
    }

    /** How far it has got, for the owner, for example "3 of 8 logs"; empty if there is nothing to count. */
    default String progress() {
        return "";
    }

    /**
     * The piece of work it is in the middle of, if setting it aside now would leave it half done: a tree cut
     * into and not yet down and replanted, a plot harvested and not yet planted again.
     */
    default Optional<PartDone> partDone() {
        return Optional.empty();
    }

    /**
     * Called every tick the companion is free to work, unless the companion events table answers that a far owner sets
     * the errand aside or stops it. Returns false once the errand is finished. With its owner far, what it does here is
     * its own rule (spike E-06, row 3a).
     */
    boolean tick(Worker worker);

    /**
     * Called instead of {@link #tick} when the companion events table answers that the job is stopped for good because
     * its owner is far (spike E-06, row 3), in the middle of a piece of work or not. By default an errand has no such
     * stop of its own.
     */
    default OwnerFarStop stopForOwnerFar(Worker worker) {
        return OwnerFarStop.NONE_OF_ITS_OWN;
    }

    /**
     * How it ended, asked once {@link #tick} has returned false or {@link #stopForOwnerFar} has stopped it: its code
     * from the one table of stop reasons ({@code dev.hallonia.spike.paper.errand.StopReasons}) and the words the owner
     * was told for that ending.
     * The workload reads it there, the one stop path every errand shares: a full pack's ending is followed by the
     * owner's full-pack line, and the ending is what an attached AI is told when nothing waits (the loop
     * contract, section 2, {@code goal_finished}, and W4).
     */
    ErrandEnding ending();

    /**
     * Called when the errand is paused, set aside or ended early, and possibly on several ticks in a row.
     * Puts away whatever the errand put in the companion's hands.
     */
    default void pause(Worker worker) {
    }
}
