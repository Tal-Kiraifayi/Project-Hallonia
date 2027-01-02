package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.Bearing;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.WorkArea;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Location;

/**
 * What the owner is told when an order is weighed against the job in hand, and about the backlog: one plain
 * sentence each, saying what happened, what is left undone and what it needs (heuristic X2). Made once with the
 * companion's name, which each line carries.
 */
public final class TriageLines {
    private static final String RESUME_OR_DROP = "/companion resume sends them back, /companion drop forgets it.";

    /** The name of the companion the lines are about. */
    private final String name;

    public TriageLines(String name) {
        this.name = name;
    }

    /** "Nothing waits: Ranger has no jobs set aside." */
    String nothingWaits() {
        return "Nothing waits: " + name + " has no jobs set aside.";
    }

    /** "Ranger will finish the oak at 3 101 8 first, then gather crops." */
    String finishUnitFirst(Errand.PartDone unit, Errand next) {
        return name + " will finish " + unit.what() + " first, then " + next.name() + ".";
    }

    /** "Ranger will finish the wheat plot at 3 101 8 first, then follow." For what waits for a seed. */
    String finishPlotFirst(Errand.PartDone unit, String then) {
        return name + " will finish " + unit.what() + " first, then " + then + ".";
    }

    /** "Ranger will finish the wheat plot at 3 101 8 first. Nothing is dropped yet: say /companion drop after that." */
    String dropAfterPlot(Errand.PartDone unit) {
        return name + " will finish " + unit.what() + " first. Nothing is dropped yet: say /companion drop after that.";
    }

    /** "Ranger has put gathering wood aside with 3 of 8 logs. They go back to it afterwards." */
    String setAsideForAnErrand(Errand aside) {
        return name + " has put " + aside.doing() + " aside" + withProgress(aside)
                + ". They go back to it afterwards.";
    }

    /** "Ranger has put gathering wood aside: the oak at 3 101 8 is part cut. /companion resume sends them back, ..." */
    String setAsideForAnOrder(Errand aside) {
        String state = aside.partDone()
                .map(unit -> ": " + unit.what() + " " + unit.state())
                .orElse(withProgress(aside));
        return name + " has put " + aside.doing() + " aside" + state + ". " + RESUME_OR_DROP;
    }

    /** "Ranger has put gathering wood aside: you are more than 16 blocks away, and the oak at 3 101 8 is part cut. ..." */
    String setAsideOwnerFar(Errand aside) {
        String unit = aside.partDone().map(done -> ", and " + done.what() + " " + done.state()).orElse("");
        return name + " has put " + aside.doing() + " aside: " + ownerIsFar() + unit + ". " + RESUME_OR_DROP;
    }

    /**
     * "Ranger has stopped crafting 1 stick for good: you are more than 16 blocks away." For an errand with no stop line
     * of its own for a far owner. Nothing in play says it: the core's table stops only a job in the middle of a unit,
     * and those have a line of their own.
     */
    String stoppedOwnerFar(Errand stopped) {
        String left = stopped.partDone().map(unit -> ", and nothing will finish " + unit.described()).orElse("");
        return name + " has stopped " + stopped.doing() + " for good: " + ownerIsFar() + left + ".";
    }

    /** "you are more than 16 blocks away". */
    String ownerIsFar() {
        return "you are more than " + (int) WorkArea.LEASH + " blocks away";
    }

    /** The backlog was full when a follow or hold order came, so the job in hand was stopped for good. */
    String stoppedForGood(Errand stopped) {
        String unfinished = stopped.partDone().map(unit -> ": nothing will finish " + unit.described()).orElse("");
        return name + " already has " + Backlog.MOST_WAITING + " jobs waiting, so they have stopped "
                + stopped.doing() + " for good" + unfinished + ".";
    }

    /**
     * An errand that threw on every try for 5 seconds is stopped for good. {@code doing} is empty (null) if the errand
     * could not say what it was doing. "Ranger has stopped gathering wood for good: it kept going wrong, and nothing
     * will finish the oak at 3 101 8, which is part cut."
     */
    String stoppedForGoingWrong(String doing, Optional<Errand.PartDone> unfinished) {
        String what = doing == null ? "their errand" : doing;
        String left = unfinished.map(unit -> ", and nothing will finish " + unit.described()).orElse("");
        return name + " has stopped " + what + " for good: it kept going wrong" + left + ".";
    }

    /** {@code waiting} is how many wait: one more than the backlog holds after a death with a full one. */
    String backlogFull(int waiting) {
        return name + " already has " + Plural.of(waiting, "job") + " waiting, so they will not take on"
                + " another. /companion backlog lists them, /companion drop forgets them.";
    }

    /** A hand-over put off: the backlog is full, and a follow or hold waits for the plot in hand to be finished. */
    String finishingBeforeTakingItems(Errand.PartDone unit) {
        return name + " is finishing " + unit.described() + " first, so they have taken nothing from you."
                + " Ask again in a moment.";
    }

    String cannotWeigh(String orderWord) {
        return name + " does not know how urgent or important \"" + orderWord
                + "\" is against their other work, so they have done nothing about it.";
    }

    String backTo(Errand job) {
        return name + " is back to " + job.doing() + ".";
    }

    /** "Ranger has gathering wood waiting 20 blocks to the east of you, at the oak at 3 101 8. They go back ..." */
    String waitsOutOfRange(WaitingJob job, Location owner) {
        Location place = job.place();
        Bearing bearing = Bearing.of(owner.getX(), owner.getZ(), place.getX(), place.getZ());
        int blocks = bearing.blocks();
        String way = bearing.way();
        String at = job.errand().partDone().map(Errand.PartDone::what).orElse(place.getBlockX() + " " + place.getBlockY()
                + " " + place.getBlockZ());
        return name + " has " + job.errand().doing() + " waiting " + blocks + " blocks to the " + way
                + " of you, at " + at + ". They go back to it when you are within " + (int) WorkArea.SEARCH_RANGE
                + " blocks of it.";
    }

    String busyWith(Errand inHand) {
        return name + " is busy " + inHand.doing() + ". They go back to their waiting jobs when that is done.";
    }

    /** The heading of the list, then one sentence for each waiting job, oldest first. */
    List<String> backlog(List<WaitingJob> waiting) {
        List<String> lines = new ArrayList<>();
        lines.add(name + " has " + Plural.of(waiting.size(), "job") + " waiting, oldest first:");
        for (int i = 0; i < waiting.size(); i++) {
            lines.add((i + 1) + ". " + waitingJob(waiting.get(i).errand()));
        }
        return lines;
    }

    /** "Ranger will gather crops once they have finished the oak at 3 101 8." Its own message, so it names the companion. */
    String nextAfterUnit(Errand next, Errand.PartDone unit) {
        return name + " will " + next.name() + " once they have finished " + unit.what() + ".";
    }

    /** "Ranger has forgotten 2 waiting jobs. Nothing will finish the oak at 3 101 8, which is part cut." */
    String dropped(List<WaitingJob> forgotten) {
        StringBuilder line = new StringBuilder(name + " has forgotten "
                + Plural.of(forgotten.size(), "waiting job") + ".");
        for (WaitingJob job : forgotten) {
            job.errand().partDone().ifPresent(unit -> line.append(" Nothing will finish ").append(unit.described()).append('.'));
        }
        return line.toString();
    }

    /** "Gathering wood, with 3 of 8 logs, and the oak at 3 101 8 is part cut." */
    private static String waitingJob(Errand job) {
        String doing = job.doing();
        String sentence = doing.substring(0, 1).toUpperCase(Locale.ROOT) + doing.substring(1);
        if (!job.progress().isEmpty()) {
            sentence += ", with " + job.progress();
        }
        return sentence + job.partDone().map(unit -> ", and " + unit.what() + " " + unit.state()).orElse("") + ".";
    }

    private static String withProgress(Errand job) {
        return job.progress().isEmpty() ? "" : " with " + job.progress();
    }
}
