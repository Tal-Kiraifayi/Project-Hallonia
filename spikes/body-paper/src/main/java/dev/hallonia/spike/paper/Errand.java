package dev.hallonia.spike.paper;

import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.Location;

/**
 * Work a companion does on its own while nothing more urgent is going on: gathering, crafting, a task.
 * A companion has at most one errand in hand. A fight, a meal, or its owner going to bed comes first: the
 * errand is paused and picked up again afterwards. A new order is weighed against it ({@link Workload}): the
 * errand may be set aside on the backlog, as it is, and taken up again later, carrying on from where it was.
 * The companion's death ends it.
 *
 * <p>An errand that is never in the middle of a piece of work it must finish (crafting, smelting) keeps the
 * default answers for {@link #progress()} and {@link #partDone()}.
 */
interface Errand {
    /** A piece of work begun and not yet finished, which the house rules say must be finished. */
    record PartDone(String what, String state, Location place, boolean seedToPlant) {
        /** A piece of work whose seed is not in question, such as a tree. */
        PartDone(String what, String state, Location place) {
            this(what, state, place, false);
        }

        /** For example "the oak at 104 101 8, which is part cut". */
        String described() {
            return what + ", which " + state;
        }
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
     * Asks the errand to tell the owner its taken-on line once its own first checks have passed (ingredients, table or furnace
     * found), not before and not if it is refused at the start. By default an errand says nothing; a craft and a smelt
     * say it ({@link TakenOnAnnouncement}). The gather errands' line is said by {@link CompanionOrders}.
     */
    default void tellWhenChecksPass(String companionName, Consumer<String> tell) {
    }

    /** What it is doing, in ids as an AI app reads it, for example "crafting 4 oak_planks". */
    default String doing() {
        return name();
    }

    /** What it is doing, in the words a player reads: "crafting 4 \u00d7 Oak Planks". By default as {@link #doing()}. */
    default String doingForOwner() {
        return doing();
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

    /** Called every tick the companion is free to work. Returns false once the errand is finished. */
    boolean tick(Worker worker);

    /**
     * How it ended, asked once {@link #tick} has returned false: its code from the one table of stop reasons
     * ({@link StopReasons}) and the words the owner was told for that ending. The workload reads it there, the one stop
     * path every errand shares: a full pack's ending is followed by the owner's full-pack line, and the ending is what an
     * attached AI is told when nothing waits (the loop contract, section 2, {@code goal_finished}, and W4).
     */
    ErrandEnding ending();

    /**
     * Called when the errand is paused, set aside or ended early, and possibly on several ticks in a row.
     * Puts away whatever the errand put in the companion's hands.
     */
    default void pause(Worker worker) {
    }
}
