package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordShadow;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * One owner's shadow of their companion's record, step 3 of the fix for bug #434: the record of the stored-record page,
 * written into the owner's own container under {@link PlayerRecord#TRIAL}, in the background, while play stays as it
 * is. Nothing in play is ever read from it, and no throw in its work reaches play: every entry here is contained and
 * logged with a bound ({@link BoundedLog}).
 *
 * <p>It follows the owner's login: a new login's container is read afresh and is the base of that login, and writes
 * go to the player the seat holds now, never to one kept from before. Its doors ({@link #refusal}) judge the pack as it
 * is in memory and the item that would come in; the shadow's own state, readable or not, governs no door.
 *
 * @platform.paper stored-record-shadow: The record under hallonia:companion_trial in the owner's
 *     PersistentDataContainer (PlayerRecord), written once a tick after the session's tick if anything differs from the
 *     base, and at the moments of section 3 of the page; read only as the base of a new login. Tested in a local
 *     full run at ff9f3a9c (2026-12-27): the 30 record_ checks pass.
 * @platform.neoforge stored-record-shadow: A player attachment with a serializer and copyOnDeath. Not built.
 */
final class ShadowRecord implements OwnerRecord {
    /** At most this many lines for one login: the work is never a nuisance. */
    static final int LOG_LINES = 10;

    private final Consumer<String> sink;
    private final UnaryOperator<RecordShadow.Target> through;
    private final PackDraft pack = new PackDraft();
    private final PackDoor door;
    private Player login;
    private BoundedLog log;
    private RecordShadow shadow;
    private RecordShadow.Cost lastLogin = new RecordShadow.Cost(0, 0, 0, 0, 0, 0);

    /**
     * @param through for the checks: wraps the container of each login (one that throws); in play it changes nothing
     * @param bound the bound for the sum; a check makes it small, to be crossed by a few items
     */
    ShadowRecord(Consumer<String> sink, UnaryOperator<RecordShadow.Target> through, long bound) {
        this.sink = sink;
        this.through = through;
        this.door = new PackDoor(pack, bound, () -> RecordBound.Kept.NOTHING);
    }

    /** Contained: whatever throws is logged, and play goes on. */
    @Override
    public WriteOutcome write(Player player, DemoCompanion companion) {
        try {
            follow(player);
            PackDraft.Draft draft = pack.forAWrite(companion, player);
            return switch (shadow.update(draft.record(), draft.withoutBytes())) {
                case UNCHANGED, WRITTEN -> WriteOutcome.HELD;
                case SHUT -> WriteOutcome.SKIPPED;
                case FAILED -> WriteOutcome.FAILED;
            };
        } catch (RuntimeException threw) {
            say("record-shadow-entry", "the record's shadow's work threw; play goes on: " + threw);
            return WriteOutcome.FAILED;
        }
    }

    @Override
    public WriteOutcome writeSettled(Player player, DemoCompanion companion) {
        return write(player, companion);
    }

    @Override
    public WriteOutcome writeLast(Player player, DemoCompanion companion) {
        return write(player, companion);
    }

    @Override
    public void beginClick() {
        pack.beginClick();
    }

    @Override
    public void beginDrag(DragImage<ItemStack> image) {
        pack.beginDrag(image);
    }

    @Override
    public boolean endClick() {
        return pack.endClick();
    }

    @Override
    public boolean endMove() {
        return pack.endMove();
    }

    @Override
    public long counted(DemoCompanion companion) {
        return door.counted(companion);
    }

    @Override
    public void boundTo(long bound) {
        door.boundTo(bound);
    }

    @Override
    public int toldByJobs() {
        return door.toldByJobs();
    }

    /** What this login's shadow has cost so far; the last one's if there is none now. */
    RecordShadow.Cost cost() {
        return shadow == null ? lastLogin : shadow.cost();
    }

    /** One line of what the shadow cost this login, for the log at its end. */
    String costLine() {
        RecordShadow.Cost cost = cost();
        return "HALLONIA|record|shadow|cost: " + cost.writes() + " writes of " + cost.checks() + " checks, "
                + cost.failures() + " failed, " + cost.bytes() + " bytes in all, " + cost.nanos() / 1_000
                + " microseconds in all, the slowest " + cost.slowest() / 1_000 + " microseconds";
    }

    private void follow(Player player) {
        if (login == player && shadow != null) {
            return;
        }
        if (shadow != null) {
            lastLogin = shadow.cost();
        }
        login = player;
        log = new BoundedLog(sink, LOG_LINES);
        pack.forgetTheBytes();
        PlayerRecord record = new PlayerRecord(PlayerRecord.TRIAL);
        shadow = new RecordShadow(through.apply(new RecordShadow.Target() {
            @Override
            public Reading read() {
                return record.read(player.getPersistentDataContainer());
            }

            @Override
            public CompanionRecord.Written write(CompanionRecord whole) {
                return record.write(player.getPersistentDataContainer(), whole, door.bound());
            }
        }), log, System::nanoTime);
    }

    /**
     * Judged on the pack in memory and the item, never on the shadow's own state. A throw lets the item in, as before,
     * and is logged.
     */
    @Override
    public String refusal(DemoCompanion companion, List<ItemStack> incoming, List<ItemStack> displaced,
                          CompanionPack.Door.Move move) {
        try {
            String why = door.refusal(companion, incoming, displaced, move);
            if (why != null && move == CompanionPack.Door.Move.JOB && login != null) {
                door.tellOnce(login, why, untold -> say("record-shadow-tell",
                        "the owner could not be told why an item was not taken in: " + untold));
            }
            return why;
        } catch (RuntimeException threw) {
            say("record-shadow-door", "the record's shadow's door threw; the item is let in as before: " + threw);
            return null;
        }
    }

    private void say(String cause, String line) {
        BoundedLog into = log;
        if (into == null) {
            into = new BoundedLog(sink, LOG_LINES);
            log = into;
        }
        into.once(cause, line);
    }
}
