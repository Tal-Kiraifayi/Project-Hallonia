package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.Compass;
import dev.hallonia.spike.core.Plural;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Location;

/**
 * What the owner is told when an order is weighed against the job in hand, and about the backlog: one plain
 * sentence each, saying what happened, what is left undone and what it needs (heuristic X2). Each builder is given the
 * companion's name as its first parameter.
 */
final class TriageLines {
    private static final String RESUME_OR_DROP = "/companion resume sends them back, /companion drop forgets it.";

    private TriageLines() {
    }

    /** "Nothing waits: Ranger has no jobs set aside." */
    static String nothingWaits(String name) {
        return "Nothing waits: " + DemoCompanion.NAME + " has no jobs set aside.";
    }

    /** "Ranger will finish the oak at 3 101 8 first, then gather crops." */
    static String finishUnitFirst(String name, Errand.PartDone unit, Errand next) {
        return DemoCompanion.NAME + " will finish " + unit.what() + " first, then " + next.name() + ".";
    }

    /** "Ranger has put gathering wood aside with 3 of 8 logs. They go back to it afterwards." */
    static String setAsideForAnErrand(String name, Errand aside) {
        return DemoCompanion.NAME + " has put " + aside.doing() + " aside" + withProgress(aside)
                + ". They go back to it afterwards.";
    }

    /** "Ranger has put gathering wood aside: the oak at 3 101 8 is part cut. /companion resume sends them back, ..." */
    static String setAsideForAnOrder(String name, Errand aside) {
        String state = aside.partDone()
                .map(unit -> ": " + unit.what() + " " + unit.state())
                .orElse(withProgress(aside));
        return DemoCompanion.NAME + " has put " + aside.doing() + " aside" + state + ". " + RESUME_OR_DROP;
    }

    /** "Ranger has put gathering wood aside: you are more than 16 blocks away, and the oak at 3 101 8 is part cut. ..." */
    static String setAsideOwnerFar(String name, Errand aside) {
        String unit = aside.partDone().map(done -> ", and " + done.what() + " " + done.state()).orElse("");
        return DemoCompanion.NAME + " has put " + aside.doing() + " aside: you are more than " + (int) WorkArea.LEASH
                + " blocks away" + unit + ". " + RESUME_OR_DROP;
    }

    /** The backlog was full when a follow or hold order came, so the job in hand was stopped for good. */
    static String stoppedForGood(String name, Errand stopped) {
        String unfinished = stopped.partDone().map(unit -> ": nothing will finish " + unit.described()).orElse("");
        return DemoCompanion.NAME + " already has " + Backlog.MOST_WAITING + " jobs waiting, so they have stopped "
                + stopped.doing() + " for good" + unfinished + ".";
    }

    static String backlogFull(String name) {
        return DemoCompanion.NAME + " already has " + Backlog.MOST_WAITING + " jobs waiting, so they will not take on"
                + " another. /companion backlog lists them, /companion drop forgets them.";
    }

    static String cannotWeigh(String name, String orderWord) {
        return DemoCompanion.NAME + " does not know how urgent or important \"" + orderWord
                + "\" is against their other work, so they have done nothing about it.";
    }

    static String backTo(String name, Errand job) {
        return DemoCompanion.NAME + " is back to " + job.doing() + ".";
    }

    /** "Ranger has gathering wood waiting 20 blocks to the east of you, at the oak at 3 101 8. They go back ..." */
    static String waitsOutOfRange(String name, WaitingJob job, Location owner) {
        Location place = job.place();
        int blocks = (int) Math.round(FollowSteering.horizontalDistance(owner, place));
        String way = Compass.way(place.getX() - owner.getX(), place.getZ() - owner.getZ());
        String at = job.errand().partDone().map(Errand.PartDone::what).orElse(place.getBlockX() + " " + place.getBlockY()
                + " " + place.getBlockZ());
        return DemoCompanion.NAME + " has " + job.errand().doing() + " waiting " + blocks + " blocks to the " + way
                + " of you, at " + at + ". They go back to it when you are within " + (int) WorkArea.SEARCH_RANGE
                + " blocks of it.";
    }

    static String busyWith(String name, Errand inHand) {
        return DemoCompanion.NAME + " is busy " + inHand.doing() + ". They go back to their waiting jobs when that is done.";
    }

    /** The heading of the list, then one sentence for each waiting job, oldest first. */
    static List<String> backlog(String name, List<WaitingJob> waiting) {
        List<String> lines = new ArrayList<>();
        lines.add(DemoCompanion.NAME + " has " + Plural.of(waiting.size(), "job") + " waiting, oldest first:");
        for (int i = 0; i < waiting.size(); i++) {
            lines.add((i + 1) + ". " + waitingJob(waiting.get(i).errand()));
        }
        return lines;
    }

    /** "Ranger will gather crops once they have finished the oak at 3 101 8." Its own message, so it names the companion. */
    static String nextAfterUnit(String name, Errand next, Errand.PartDone unit) {
        return DemoCompanion.NAME + " will " + next.name() + " once they have finished " + unit.what() + ".";
    }

    /** "Ranger has forgotten 2 waiting jobs. Nothing will finish the oak at 3 101 8, which is part cut." */
    static String dropped(String name, List<WaitingJob> forgotten) {
        StringBuilder line = new StringBuilder(DemoCompanion.NAME + " has forgotten "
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
