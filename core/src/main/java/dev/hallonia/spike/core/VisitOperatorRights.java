package dev.hallonia.spike.core;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Operator rights the demo gives a player for their visit, so that none outlives it. Hallonia's own rule, from the
 * known issue HAL-DEF-5 in docs/known-issues.md: a right given for a visit is recorded, and taken back when the visit
 * ends, when the plugin stops, or at the next start after a stop that took nothing back.
 *
 * <table>
 *   <caption>The rule</caption>
 *   <tr><th>When</th><th>Order</th><th>If a step fails</th></tr>
 *   <tr><td>A player joins, the server on this machine only, the player no operator</td>
 *       <td>1. The id into the kept record, on disk. 2. The right given</td>
 *       <td>Record not read or written: no right, one line. Right refused: the id stays recorded, one line</td></tr>
 *   <tr><td>A player quits; the plugin stops</td>
 *       <td>For each id in the record or in this run's memory (at quit, the quitting player's only):
 *           1. the right taken back. 2. the id out of the record</td>
 *       <td>Right refused: the id stays recorded, one line. Record not written: the id stays, one line.
 *           Record not read: this run's memory alone, the file left as it is, one line</td></tr>
 *   <tr><td>At start, before any player can join</td><td>As when the plugin stops</td>
 *       <td>As when the plugin stops; the memory is empty then, so an unreadable record takes nothing back</td></tr>
 *   <tr><td>A player who already is an operator joins</td><td>Nothing recorded, nothing given</td><td>-</td></tr>
 *   <tr><td>Anything else</td><td>Nothing given</td><td>-</td></tr>
 * </table>
 *
 * <p>Write-ahead: the id is on disk before the right is given, and leaves the record only after the right is taken back,
 * so a stop between the two steps leaves the record, never the right alone. A right still out is always recorded: one
 * the game refuses to take back stays in the record, even when only this run's memory held it. Taking back is not tied
 * to where the server listens now: an id recorded while it listened on this machine only is taken back whatever it
 * listens on since.
 *
 * <p>Any failure of the record, checked or not, counts as "could not be read or written": a fault in the record never
 * stops a join, a quit or the plugin's stop.
 *
 * <p>This run's memory holds the ids it recorded and has not yet seen cleared from the record. It only widens what is
 * taken back, so that a record that cannot be read at quit or at stop still ends this run's rights. It never allows a
 * right: only the record on disk does.
 *
 * <p>The cost of keeping an id that could not be cleared: if that player is later made an operator by hand while the
 * id is still recorded, the next start takes that right back. It needs a failed write first.
 *
 * <p>Lines give counts and the kind of each failure (its class name), never a player's name or id and never a
 * failure's message, which could hold either, or a path.
 */
public final class VisitOperatorRights {
    private final boolean mayGive;
    private final KeptIds record;
    private final OperatorRights rights;
    private final Consumer<String> note;
    private final Consumer<String> trouble;
    private final Set<UUID> recordedThisRun = new LinkedHashSet<>();

    /** What taking back a set of rights came to: those the game took back, and the kinds of its refusals. */
    private record TakenBack(Set<UUID> ids, SortedSet<String> refusals) {
    }

    /**
     * {@code mayGive}: the server listens on this machine only. {@code note} takes lines about rights taken back,
     * {@code trouble} lines about a step that failed.
     */
    public VisitOperatorRights(boolean mayGive, KeptIds record, OperatorRights rights, Consumer<String> note,
            Consumer<String> trouble) {
        this.mayGive = mayGive;
        this.record = record;
        this.rights = rights;
        this.note = note;
        this.trouble = trouble;
    }

    /** A player joined; {@code alreadyOperator} is whether the game already counts them one. */
    public void joined(UUID player, boolean alreadyOperator) {
        if (!mayGive || alreadyOperator) {
            return;
        }
        try {
            Set<UUID> kept = new LinkedHashSet<>(record.read());
            kept.add(player);
            record.write(kept);
        } catch (IOException | RuntimeException notKept) {
            trouble.accept("1 player not made an operator: the record of rights given could not be read or written ("
                    + kind(notKept) + "); the visit goes on without it");
            return;
        }
        recordedThisRun.add(player);
        try {
            rights.give(player);
        } catch (RuntimeException refused) {
            trouble.accept("1 player recorded but not made an operator: the game refused (" + kind(refused) + "); the"
                    + " record keeps the id, to be taken back");
        }
    }

    /** A player quit: their right is taken back if the record or this run's memory says the demo gave it. */
    public void left(UUID player) {
        takeBackOwed(player::equals, "at quit");
    }

    /** At start, before any player can join: every right a stop left behind is taken back. */
    public void reconcile() {
        takeBackOwed(any -> true, "at start");
    }

    /** The plugin stops: every right the demo gave is taken back, the player online or not. */
    public void stopping() {
        takeBackOwed(any -> true, "as the plugin stops");
    }

    private void takeBackOwed(Predicate<UUID> inScope, String when) {
        Set<UUID> kept;
        try {
            kept = new LinkedHashSet<>(record.read());
        } catch (IOException | RuntimeException unreadable) {
            takeBackByMemoryAlone(inScope, when, unreadable);
            return;
        }
        Set<UUID> owed = new LinkedHashSet<>(kept);
        owed.addAll(recordedThisRun);
        owed.removeIf(inScope.negate());
        if (owed.isEmpty()) {
            return;
        }
        TakenBack takenBack = takeBackEach(owed);
        Set<UUID> stillOwed = new LinkedHashSet<>(kept);
        stillOwed.addAll(owed);
        stillOwed.removeAll(takenBack.ids());
        Optional<String> notWritten = stillOwed.equals(kept) ? Optional.empty() : failureWriting(stillOwed);
        if (notWritten.isEmpty()) {
            recordedThisRun.removeAll(takenBack.ids());
        }
        if (!takenBack.ids().isEmpty()) {
            note.accept(count(takenBack.ids().size()) + " given for a visit taken back " + when);
        }
        int refused = owed.size() - takenBack.ids().size();
        if (refused > 0) {
            trouble.accept(count(refused) + " not taken back " + when + ": the game refused (" + kinds(takenBack.refusals())
                    + "); the record keeps the ids for the next start");
        }
        notWritten.ifPresent(kind -> trouble.accept("the record of rights given could not be written " + when + " ("
                + kind + "): " + count(takenBack.ids().size()) + " taken back are still in it, and the next start takes"
                + " them back again"));
    }

    private void takeBackByMemoryAlone(Predicate<UUID> inScope, String when, Exception unreadable) {
        Set<UUID> owed = new LinkedHashSet<>(recordedThisRun);
        owed.removeIf(inScope.negate());
        TakenBack takenBack = takeBackEach(owed);
        String refusals = takenBack.refusals().isEmpty() ? "" : " (" + kinds(takenBack.refusals()) + ")";
        trouble.accept("the record of rights given could not be read " + when + " (" + kind(unreadable) + ") and is left"
                + " as it is; by this run's memory alone, " + count(takenBack.ids().size()) + " taken back, "
                + (owed.size() - takenBack.ids().size()) + " refused by the game" + refusals);
    }

    private TakenBack takeBackEach(Set<UUID> owed) {
        Set<UUID> ids = new LinkedHashSet<>();
        SortedSet<String> refusals = new TreeSet<>();
        for (UUID player : owed) {
            try {
                rights.takeBack(player);
                ids.add(player);
            } catch (RuntimeException refused) {
                refusals.add(kind(refused));
            }
        }
        return new TakenBack(ids, refusals);
    }

    /** Empty if the record now holds {@code ids}; else the kind of failure. */
    private Optional<String> failureWriting(Set<UUID> ids) {
        try {
            record.write(ids);
            return Optional.empty();
        } catch (IOException | RuntimeException notWritten) {
            return Optional.of(kind(notWritten));
        }
    }

    /** The failure's class name only, its full name for a class with none: its message could hold a name or a path. */
    private static String kind(Exception failure) {
        String simple = failure.getClass().getSimpleName();
        return simple.isEmpty() ? failure.getClass().getName() : simple;
    }

    private static String kinds(SortedSet<String> kinds) {
        return String.join(", ", kinds);
    }

    private static String count(int rights) {
        return rights + (rights == 1 ? " operator right" : " operator rights");
    }
}
