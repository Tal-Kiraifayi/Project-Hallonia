package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.ChangedSlots;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordShadow;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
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
 *     base, and at the moments of section 3 of the page; read only as the base of a new login. Hypothesis: the shadow's
 *     checks have not run on a server yet.
 * @platform.neoforge stored-record-shadow: A player attachment with a serializer and copyOnDeath. Not built.
 */
final class ShadowRecord {
    /** At most this many lines for one login: the work is never a nuisance. */
    static final int LOG_LINES = 10;

    /** The pack as a record would hold it, and the places of the pieces whose bytes cannot be made. */
    record Draft(CompanionRecord record, List<String> withoutBytes) {
    }

    private final Consumer<String> sink;
    private final UnaryOperator<RecordShadow.Target> through;
    private volatile long bound;
    private Player login;
    private BoundedLog log;
    private RecordShadow shadow;
    private ChangedSlots<ItemStack> changes;
    private ChangedSlots<ItemStack> besideChanges;
    private final Set<String> told = new HashSet<>();
    /** Section 10.4: a click that can put the cursor into the pack is under way until its end; a drag has its image. */
    private boolean clickUnderWay;
    private DragImage<ItemStack> drag;
    private RecordShadow.Cost lastLogin = new RecordShadow.Cost(0, 0, 0, 0, 0, 0);

    ShadowRecord(Consumer<String> sink) {
        this(sink, target -> target, RecordBound.BYTES);
    }

    /**
     * For the checks: {@code through} wraps the container of each login (one that throws), and {@code bound} is the
     * bound for the sum, made small to be crossed by a few items.
     */
    ShadowRecord(Consumer<String> sink, UnaryOperator<RecordShadow.Target> through, long bound) {
        this.sink = sink;
        this.through = through;
        this.bound = bound;
    }

    /** How many lines of refusal a job told its owner: once for each line, however often it was refused. */
    int toldByJobs() {
        return told.size();
    }

    /**
     * Writes the shadow if the pack differs from it. Contained: whatever throws is logged, and play goes on.
     *
     * @param player the login the seat holds now
     */
    boolean write(Player player, DemoCompanion companion) {
        try {
            follow(player);
            Draft draft = draftOf(companion, true);
            return shadow.update(draft.record(), draft.withoutBytes()) != RecordShadow.Result.FAILED;
        } catch (RuntimeException threw) {
            say("record-shadow-entry", "the record's shadow's work threw; play goes on: " + threw);
            return false;
        }
    }

    /** A click that can put the cursor into the pack is under way: every write counts the cursor beside the pack. */
    void beginClick() {
        clickUnderWay = true;
        drag = null;
    }

    /** A drag into the pack is under way: a write has the pack as the drag will leave it, and no cursor. */
    void beginDrag(DragImage<ItemStack> image) {
        clickUnderWay = false;
        drag = image;
    }

    /** The end of a click under way, not of a drag's image. True if a click was under way. */
    boolean endClick() {
        boolean was = clickUnderWay;
        clickUnderWay = false;
        return was;
    }

    /** The end of what is under way: the next write has the pack as it is. True if something was under way. */
    boolean endMove() {
        boolean was = clickUnderWay || drag != null;
        clickUnderWay = false;
        drag = null;
        return was;
    }

    /** For the checks: what the pack in memory takes of the record, counted as the door and a write count it. */
    long counted(DemoCompanion companion) {
        return draftOf(companion).record().counted(0L);
    }

    /** For the checks: the bound for the sum from now on, so that a check can set it to a size it has counted. */
    void boundTo(long newBound) {
        bound = newBound;
    }

    /** What this login's shadow has cost so far; the last one's if there is none now. */
    RecordShadow.Cost cost() {
        return shadow == null ? lastLogin : shadow.cost();
    }

    /** One line of what the shadow cost this login, for the log at its end. */
    String costLine() {
        RecordShadow.Cost cost = cost();
        return "SPIKE|record|shadow|cost: " + cost.writes() + " writes of " + cost.checks() + " checks, "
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
        changes = ItemBytes.changes();
        besideChanges = ItemBytes.changes();
        PlayerRecord record = new PlayerRecord(PlayerRecord.TRIAL);
        shadow = new RecordShadow(through.apply(new RecordShadow.Target() {
            @Override
            public Reading read() {
                return record.read(player.getPersistentDataContainer());
            }

            @Override
            public CompanionRecord.Written write(CompanionRecord whole) {
                return record.write(player.getPersistentDataContainer(), whole, bound);
            }
        }), log, System::nanoTime);
    }

    /** The pack as it is now. The bytes of a slot that did not change are not made again. */
    Draft draftOf(DemoCompanion companion) {
        return draftOf(companion, false);
    }

    /** As above; for a write, what is under way is in it, and a door's measure is of the pack as it is. */
    private Draft draftOf(DemoCompanion companion, boolean forAWrite) {
        if (changes == null) {
            changes = ItemBytes.changes();
            besideChanges = ItemBytes.changes();
        }
        Inventory inventory = companion.pack().getInventory();
        Map<Integer, ItemStack> carried = new TreeMap<>();
        for (int slot : CompanionPack.CARRIED_SLOTS) {
            ItemStack item = inventory.getItem(slot);
            if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
                carried.put(slot, item);
            }
        }
        if (forAWrite && drag != null) {
            Optional<Map<Integer, ItemStack>> end = drag.endState(carried);
            if (end.isPresent()) {
                carried = end.get();
            } else {
                drag = null;
            }
        }
        ChangedSlots.Result result = changes.update(carried);
        List<String> without = new ArrayList<>();
        result.failed().forEach(slot -> without.add("slot " + slot));
        // The pieces beside the pack are compared first, as the slots are: only a changed one is made into bytes again.
        Map<Integer, ItemStack> besideNow = new TreeMap<>();
        for (ItemStack kept : companion.keptForThePack()) {
            besideNow.put(besideNow.size(), kept);
        }
        ItemStack inHand = companion.mealInHand();
        if (inHand != null) {
            besideNow.put(besideNow.size(), inHand);
        }
        if (forAWrite && clickUnderWay && login != null && !Items.isNothing(login.getItemOnCursor())) {
            besideNow.put(besideNow.size(), login.getItemOnCursor().clone());
        }
        ChangedSlots.Result besideResult = besideChanges.update(besideNow);
        besideResult.failed().forEach(index -> without.add("beside " + index));
        List<byte[]> beside = new ArrayList<>(besideResult.slots().values());
        boolean dead = companion.presence() == Presence.DEAD;
        int food = dead ? HungerRules.MAX_FOOD : companion.hunger().foodLevel();
        double saturation = dead ? HungerRules.START_SATURATION : companion.hunger().saturation();
        OptionalDouble health = dead ? OptionalDouble.empty() : companion.healthToStore();
        return new Draft(new CompanionRecord(result.slots(), beside, List.of(), food, saturation, health), without);
    }

    /**
     * The door of the pack for this companion: why this item may not come in, a line for the owner; null if it may.
     * Section 5 of the page: the item must be made into bytes, and a move that makes the record larger must leave the
     * whole under the bound. Judged on the pack in memory and the item, never on the shadow's own state. A throw lets
     * the item in, as before, and is logged.
     */
    String refusal(DemoCompanion companion, List<ItemStack> incoming, List<ItemStack> displaced,
                   CompanionPack.Door.Move move) {
        boolean forAJob = move == CompanionPack.Door.Move.JOB;
        String first = null;
        try {
            for (ItemStack part : incoming) {
                if (!Items.isNothing(part) && !CompanionPack.isMarker(part)) {
                    first = first == null ? Toolbelt.name(part) : first;
                }
            }
            if (first == null) {
                return null;
            }
            long before = draftOf(companion).record().counted(0L);
            long delta;
            try {
                delta = move == CompanionPack.Door.Move.CLICK ? rowsOf(incoming) - rowsOf(displaced)
                        : growthOfAdding(companion, incoming, move);
            } catch (RuntimeException cannot) {
                return tell(forAJob, first + " cannot be saved, so it is not taken in.");
            }
            // Judged on the pack in memory with nothing kept outside it: the shadow's state never governs a door.
            if (!RecordBound.doorTakes(before, before + delta, true, bound)) {
                return tell(forAJob, first + " is too heavy to keep safely in the pack, so it is not taken in.");
            }
            return null;
        } catch (RuntimeException threw) {
            say("record-shadow-door", "the record's shadow's door threw; the item is let in as before: " + threw);
            return null;
        }
    }

    /** The rows these stacks would be, one for each; a stack whose bytes cannot be made throws. */
    private static long rowsOf(List<ItemStack> stacks) {
        long rows = 0L;
        for (ItemStack stack : stacks) {
            rows += costOf(stack);
        }
        return rows;
    }

    private static long costOf(ItemStack stack) {
        if (Items.isNothing(stack) || CompanionPack.isMarker(stack)) {
            return 0L;
        }
        return RecordBound.rowCost(ItemBytes.write(stack).length);
    }

    /**
     * What the record grows by if these stacks are added as the real add does it, tried on a copy: a part that merges
     * into a stack adds no row, one that splits over a partial stack and a new slot adds one, and every slot the add
     * may reach counts (a job's add and a shift-click reach all of the window's 45, a hand-over's only the 36).
     */
    private static long growthOfAdding(DemoCompanion companion, List<ItemStack> incoming, CompanionPack.Door.Move move) {
        Inventory real = companion.pack().getInventory();
        int slots = move == CompanionPack.Door.Move.HAND_OVER ? CompanionPack.STORAGE_SLOTS : real.getSize();
        Inventory scratch = org.bukkit.Bukkit.createInventory(null, slots);
        for (int slot = 0; slot < slots; slot++) {
            ItemStack item = real.getItem(slot);
            scratch.setItem(slot, item == null ? null : item.clone());
        }
        for (ItemStack part : incoming) {
            if (!Items.isNothing(part) && !CompanionPack.isMarker(part)) {
                scratch.addItem(part.clone());
            }
        }
        long growth = 0L;
        for (int slot = 0; slot < slots; slot++) {
            ItemStack was = real.getItem(slot);
            ItemStack now = scratch.getItem(slot);
            if (!java.util.Objects.equals(was, now)) {
                growth += costOf(now) - costOf(was);
            }
        }
        return growth;
    }

    private static long outOf(ItemStack displaced) {
        if (Items.isNothing(displaced) || CompanionPack.isMarker(displaced)) {
            return 0L;
        }
        try {
            return RecordBound.rowCost(ItemBytes.write(displaced).length);
        } catch (RuntimeException cannot) {
            return 0L;
        }
    }

    /** A click's refusal is told by its caller each time; a job's is told here, once for each line. */
    private String tell(boolean forAJob, String line) {
        if (forAJob && login != null && told.add(line)) {
            try {
                login.sendMessage(Component.text(line));
            } catch (RuntimeException unsent) {
                // The refusal stands whether or not the owner could be told.
                say("record-shadow-tell", "the owner could not be told why an item was not taken in: " + unsent);
            }
        }
        return line;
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
