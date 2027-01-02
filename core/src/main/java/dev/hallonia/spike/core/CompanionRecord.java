package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * What a companion's owner's saved data holds of it, over plain bytes with no game class: the table of section 2 of
 * the stored-record page. Items are the bytes the platform made of them; this class never looks inside.
 *
 * <p>Writing sets the keys it knows and leaves every other key as it is, so a newer version's key survives. Reading
 * is tolerant: a key it does not know is ignored, a missing list is an empty one; but a missing or newer {@code
 * format}, or a row not of our shape, makes the record unreadable. The keeper then sets the old bytes aside (if it can) and writes a new record, so a
 * pack that cannot be read never keeps the companion away.
 *
 * <p>Only the top level keeps keys it does not know. A row of a list is written whole, so a key a newer version adds
 * to a row is lost by an older writer: a new key in a row needs a new {@code format}, which an older version refuses.
 *
 * <p>Beside them can stand the mark of a try to lift a freeze ({@link SavedMark}). It is given with a write and is no
 * part of the record: a write with another mark replaces it, any other write takes it out, and no reading, comparison
 * or size sees it.
 */
public final class CompanionRecord {
    /** The format this version writes and the newest it reads. */
    public static final int FORMAT = 1;
    /** Slots 0 to 41: the pack's rows and the worn row ({@code CompanionPack.CARRIED_SLOTS}). */
    public static final int SLOT_COUNT = 42;
    /** The slot of an {@link Unread} that came from {@code beside}. */
    public static final int BESIDE = -1;

    private static final String FORMAT_KEY = "format";
    private static final String SLOTS = "slots";
    private static final String BESIDE_KEY = "beside";
    private static final String UNREAD = "unread";
    private static final String SLOT = "slot";
    private static final String ITEM = "item";
    private static final String BYTES = "bytes";
    private static final String FOOD = "food";
    private static final String SATURATION = "saturation";
    private static final String HEALTH = "health";
    private static final String PAGES = "pages";

    /** Bytes this server could not read as an item, with the slot they were in; kept and written back as they were. */
    public record Unread(int slot, byte[] bytes) {
        /** The record owns its bytes: a caller changing the array it passed in changes nothing here. */
        public Unread {
            bytes = bytes.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Unread that && that.slot == slot && Arrays.equals(that.bytes, bytes);
        }

        @Override
        public int hashCode() {
            return 31 * slot + Arrays.hashCode(bytes);
        }
    }

    private final SortedMap<Integer, byte[]> slots;
    private final List<byte[]> beside;
    private final List<Unread> unread;
    private final int food;
    private final double saturation;
    private final OptionalDouble health;
    private final OwnerPages ownerPages;

    /**
     * The record owns its bytes: every array passed in is copied, so a later change of the caller's array (or of the
     * pack's own snapshot it came from) changes nothing here. The accessors give the record's own arrays back: they
     * are not to be changed.
     *
     * @param slots the bytes of each filled slot, by number 0 to {@link #SLOT_COUNT} - 1
     * @param beside items that are the companion's and in no slot
     * @param health the body's, or what was kept; empty: full
     */
    public CompanionRecord(Map<Integer, byte[]> slots, List<byte[]> beside, List<Unread> unread, int food,
            double saturation, OptionalDouble health) {
        this(slots, beside, unread, food, saturation, health, OwnerPages.BLANK);
    }

    /** As above, with what the owner has written in the companion's Book of Life. */
    public CompanionRecord(Map<Integer, byte[]> slots, List<byte[]> beside, List<Unread> unread, int food,
            double saturation, OptionalDouble health, OwnerPages ownerPages) {
        this.slots = new TreeMap<>();
        slots.forEach((number, bytes) -> this.slots.put(number, bytes.clone()));
        for (int slot : this.slots.keySet()) {
            if (slot < 0 || slot >= SLOT_COUNT) {
                throw new IllegalArgumentException("slot " + slot + " is not 0 to " + (SLOT_COUNT - 1));
            }
        }
        for (Unread each : unread) {
            if (!validUnreadSlot(each.slot())) {
                throw new IllegalArgumentException("unread slot " + each.slot() + " is not 0 to " + (SLOT_COUNT - 1)
                        + " or " + BESIDE);
            }
        }
        this.beside = beside.stream().map(byte[]::clone).toList();
        this.unread = List.copyOf(unread);
        this.food = food;
        this.saturation = saturation;
        this.health = health;
        this.ownerPages = ownerPages;
    }

    private static boolean validUnreadSlot(int slot) {
        return slot == BESIDE || (slot >= 0 && slot < SLOT_COUNT);
    }

    public SortedMap<Integer, byte[]> slots() {
        return new TreeMap<>(slots);
    }

    public List<byte[]> beside() {
        return beside;
    }

    public List<Unread> unread() {
        return unread;
    }

    public int food() {
        return food;
    }

    public double saturation() {
        return saturation;
    }

    public OptionalDouble health() {
        return health;
    }

    /** Blank in a record of an earlier version. */
    public OwnerPages ownerPages() {
        return ownerPages;
    }

    /**
     * What a companion has whose saved pack could not be read: no item, full food, the starting saturation, full
     * health. It is no kit: the record that could not be read is the proof that the kit was given once.
     */
    public static CompanionRecord emptyPack() {
        return new CompanionRecord(Map.of(), List.of(), List.of(), HungerRules.MAX_FOOD,
                HungerRules.START_SATURATION, OptionalDouble.empty());
    }

    public boolean hasItems() {
        return !slots.isEmpty() || !beside.isEmpty() || !unread.isEmpty();
    }

    /** All bytes of items together, those unread too: what the bound counts. */
    public int size() {
        int total = 0;
        for (byte[] bytes : slots.values()) {
            total += bytes.length;
        }
        for (byte[] bytes : beside) {
            total += bytes.length;
        }
        for (Unread each : unread) {
            total += each.bytes().length;
        }
        return total;
    }

    private static final List<String> KNOWN_KEYS =
            List.of(FORMAT_KEY, SLOTS, BESIDE_KEY, UNREAD, FOOD, SATURATION, HEALTH, PAGES,
                    SavedMark.RANDOM_KEY, SavedMark.ATTEMPT_KEY);

    /**
     * An item the write left out because its bytes cannot be an array of the record ({@link RecordBound#ARRAY_LIMIT}):
     * a pack slot, or a place in {@code beside}.
     *
     * @param slot the pack slot, or {@link #BESIDE}
     * @param besideIndex the place in the {@code beside} list, or -1 for a pack slot
     * @param bytes the item's bytes; the item stays in the pack in memory, it only has no row in the record
     */
    public record LeftOut(int slot, int besideIndex, byte[] bytes) {
    }

    /**
     * What a write did.
     *
     * @param leftOut what was left out because one array cannot hold it, for the caller to treat as a piece without
     *     bytes
     * @param stillOver how many bytes the whole container is over the bound, whole as it was written: 0 if it is not.
     *     A report, not a fault; the keys of a newer version kept and unread bytes count here
     * @param measured false if what a newer version keeps could not be measured: {@code stillOver} then leaves it out,
     *     and a caller must not read 0 as "fits"
     */
    public record Written(List<LeftOut> leftOut, long stillOver, boolean measured) {
    }

    /** {@link #write(RecordStore, long)} with the bound of the page, {@link RecordBound#BYTES}. */
    public Written write(RecordStore store) {
        return write(store, RecordBound.BYTES);
    }

    /**
     * Writes the record into a store that is new (the key was absent) or that holds a record. One rule, the reader's:
     * whatever {@link #read} calls unreadable is not written over, when the store holds any key of ours. A store with
     * none of our keys is taken as a new record, so this is only for a store the caller has just made; for a container
     * that was there, {@link #replace}.
     *
     * <p>The write is whole: no readable item is left out for the sum (the old record would stay in the file and an
     * item moved out since would be there twice). Only one that cannot be an array of the record, with bytes of
     * {@link RecordBound#ARRAY_LIMIT} or more, is left out and returned, for the caller to treat as a piece without
     * bytes. {@code unread} bytes are never cut. What the whole, the kept content of a newer version included, has
     * above {@code bound} is reported ({@link Written#stillOver}): a report, not a fault. If what a newer version keeps
     * cannot be measured, the items are written and it counts as 0, and {@link Written#measured} says so.
     *
     * @param bound the bound for the sum, only to say by how much the container is over it
     * @return what was left out and by how much the container is over the bound
     * @throws IllegalStateException if the store holds one of our keys and cannot be read; nothing is touched
     */
    public Written write(RecordStore store, long bound) {
        return write(store, bound, Optional.empty());
    }

    /** {@link #write(RecordStore, long)} with the mark of a try to lift a freeze; empty for any other write. */
    public Written write(RecordStore store, long bound, Optional<SavedMark> ofTry) {
        if (KNOWN_KEYS.stream().anyMatch(store::has)) {
            refuseIfUnreadable(store);
        }
        return put(store, bound, ofTry);
    }

    /** {@link #replace(RecordStore, long)} with the bound of the page, {@link RecordBound#BYTES}. */
    public Written replace(RecordStore store) {
        return replace(store, RecordBound.BYTES);
    }

    /**
     * Writes over a record that is there: the container the caller found under its key. The store must read as a
     * record, empty or not; one that holds nothing, or only keys of a newer version, is unreadable (no format) and is
     * refused with its bytes unchanged, never taken for a new one. {@link #write} is for a store the caller has just
     * made, because the key was absent.
     *
     * @throws IllegalStateException if the store cannot be read; nothing is touched
     */
    public Written replace(RecordStore store, long bound) {
        return replace(store, bound, Optional.empty());
    }

    /** {@link #replace(RecordStore, long)} with the mark of a try to lift a freeze; empty for any other write. */
    public Written replace(RecordStore store, long bound, Optional<SavedMark> ofTry) {
        refuseIfUnreadable(store);
        return put(store, bound, ofTry);
    }

    private static void refuseIfUnreadable(RecordStore store) {
        Reading found = read(store);
        if (found.kind() == Reading.Kind.UNREADABLE) {
            throw new IllegalStateException("the stored record cannot be read (" + found.reason() + ")");
        }
    }

    /**
     * What a store holds beside our keys: what a newer version keeps there, as {@link #counted} asks it.
     *
     * @throws RuntimeException if it cannot be measured
     */
    public static long outsideOf(RecordStore store) {
        return store.bytesOutside(KNOWN_KEYS);
    }

    /**
     * What the whole container takes, counted as a write counts and as the doors ask: the bytes of every item and of the
     * owner's pages, our keys (a mark's too, whether one is there or not) and the framing of each row, and
     * {@code outside}, what a newer version keeps beside them.
     */
    public long counted(long outside) {
        long rows = (long) slots.size() + beside.size() + unread.size();
        return (long) size() + ownerPages.bytes().length + RecordBound.FIXED + (long) RecordBound.PER_ROW * rows
                + outside;
    }

    /**
     * This record without what a write left out: a slot whose bytes are those left out, and the first place in
     * {@code beside} that holds them. What the caller compares with the base, so that a piece that was never written
     * does not make every tick a write.
     */
    public CompanionRecord without(List<LeftOut> gone) {
        Map<Integer, byte[]> keptSlots = new TreeMap<>(slots);
        List<byte[]> keptBeside = new ArrayList<>(beside);
        for (LeftOut each : gone) {
            if (each.besideIndex() < 0) {
                byte[] there = keptSlots.get(each.slot());
                if (there != null && Arrays.equals(there, each.bytes())) {
                    keptSlots.remove(each.slot());
                }
            } else {
                for (int index = 0; index < keptBeside.size(); index++) {
                    if (Arrays.equals(keptBeside.get(index), each.bytes())) {
                        keptBeside.remove(index);
                        break;
                    }
                }
            }
        }
        return new CompanionRecord(keptSlots, keptBeside, unread, food, saturation, health, ownerPages);
    }

    /** This record with these unread bytes, those a reading of the container found: written back as they were. */
    public CompanionRecord withUnread(List<Unread> carried) {
        return new CompanionRecord(slots, beside, carried, food, saturation, health, ownerPages);
    }

    /** This record in arrays of its own, those of the unread bytes too: no change of this one's reaches it. */
    public CompanionRecord copy() {
        return new CompanionRecord(slots, beside,
                unread.stream().map(each -> new Unread(each.slot(), each.bytes())).toList(), food, saturation, health,
                ownerPages);
    }

    /** What a write of this record leaves out, because its bytes cannot be an array of the record. */
    public List<LeftOut> tooBig() {
        List<LeftOut> found = new ArrayList<>();
        slots.forEach((slot, bytes) -> {
            if (!RecordBound.storable(bytes)) {
                found.add(new LeftOut(slot, -1, bytes));
            }
        });
        for (int index = 0; index < beside.size(); index++) {
            if (!RecordBound.storable(beside.get(index))) {
                found.add(new LeftOut(BESIDE, index, beside.get(index)));
            }
        }
        return found;
    }

    private Written put(RecordStore store, long bound, Optional<SavedMark> ofTry) {
        List<LeftOut> left = tooBig();
        CompanionRecord kept = without(left);
        kept.writeAll(store);
        ofTry.ifPresentOrElse(mark -> mark.putInto(store), () -> SavedMark.takeOutOf(store));
        // A failure to measure counts as 0 for the report only. It is no proof of room: a later step must not read
        // that 0 as space for new items; Written.measured says it was not measured.
        long outside = 0;
        boolean measured = true;
        try {
            outside = store.bytesOutside(KNOWN_KEYS);
        } catch (RuntimeException unmeasured) {
            measured = false;
        }
        return new Written(left, Math.max(0L, kept.counted(outside) - bound), measured);
    }

    private void writeAll(RecordStore store) {
        store.putInteger(FORMAT_KEY, FORMAT);
        List<RecordStore> slotRows = new ArrayList<>();
        slots.forEach((number, bytes) -> {
            RecordStore row = store.child();
            row.putInteger(SLOT, number);
            row.putBytes(ITEM, bytes);
            slotRows.add(row);
        });
        store.putList(SLOTS, slotRows);
        List<RecordStore> besideRows = new ArrayList<>();
        for (byte[] bytes : beside) {
            RecordStore row = store.child();
            row.putBytes(ITEM, bytes);
            besideRows.add(row);
        }
        store.putList(BESIDE_KEY, besideRows);
        List<RecordStore> unreadRows = new ArrayList<>();
        for (Unread each : unread) {
            RecordStore row = store.child();
            row.putInteger(SLOT, each.slot());
            row.putBytes(BYTES, each.bytes());
            unreadRows.add(row);
        }
        store.putList(UNREAD, unreadRows);
        store.putInteger(FOOD, food);
        store.putDecimal(SATURATION, saturation);
        if (health.isPresent()) {
            store.putDecimal(HEALTH, health.getAsDouble());
        } else {
            store.remove(HEALTH);
        }
        byte[] pages = ownerPages.bytes();
        if (pages.length > 0) {
            store.putBytes(PAGES, pages);
        } else {
            store.remove(PAGES); // as in a record of an earlier version
        }
    }

    /** Reads a store that holds a record's keys; "missing" is the caller's answer, for no store at all. */
    public static Reading read(RecordStore store) {
        Integer format = store.integer(FORMAT_KEY);
        Reading reading = readOfFormat(store, format);
        return reading.kind() == Reading.Kind.UNREADABLE ? reading.withFormat(format) : reading;
    }

    private static Reading readOfFormat(RecordStore store, Integer format) {
        if (format == null) {
            return Reading.unreadable("no format number");
        }
        if (format > FORMAT) {
            return Reading.newer("format " + format + ", this version reads up to " + FORMAT, format);
        }
        if (format < 1) {
            return Reading.unreadable("format " + format + ", this version reads from 1 up to " + FORMAT);
        }
        Map<Integer, byte[]> slots = new TreeMap<>();
        List<RecordStore> slotRows = rows(store, SLOTS);
        if (slotRows == null) {
            return Reading.unreadable("slots is not a list");
        }
        for (RecordStore row : slotRows) {
            Integer number = row.integer(SLOT);
            byte[] bytes = row.bytes(ITEM);
            if (number == null || bytes == null || number < 0 || number >= SLOT_COUNT || slots.containsKey(number)) {
                return Reading.unreadable("a slot row is not of our shape");
            }
            slots.put(number, bytes);
        }
        List<byte[]> beside = new ArrayList<>();
        List<RecordStore> besideRows = rows(store, BESIDE_KEY);
        if (besideRows == null) {
            return Reading.unreadable("beside is not a list");
        }
        for (RecordStore row : besideRows) {
            byte[] bytes = row.bytes(ITEM);
            if (bytes == null) {
                return Reading.unreadable("a beside row is not of our shape");
            }
            beside.add(bytes);
        }
        List<Unread> unread = new ArrayList<>();
        List<RecordStore> unreadRows = rows(store, UNREAD);
        if (unreadRows == null) {
            return Reading.unreadable("unread is not a list");
        }
        for (RecordStore row : unreadRows) {
            Integer number = row.integer(SLOT);
            byte[] bytes = row.bytes(BYTES);
            if (bytes == null) {
                return Reading.unreadable("an unread row has no bytes");
            }
            // A bad slot number loses nothing: the bytes are kept as those of an item beside.
            unread.add(new Unread(number != null && validUnreadSlot(number) ? number : BESIDE, bytes));
        }
        Integer food = store.integer(FOOD);
        Double saturation = store.decimal(SATURATION);
        if (food == null || saturation == null) {
            return Reading.unreadable("food or saturation is missing");
        }
        if (store.has(HEALTH) && store.decimal(HEALTH) == null) {
            return Reading.unreadable("health is not a number");
        }
        Double health = store.decimal(HEALTH);
        byte[] pages = store.bytes(PAGES);
        if (store.has(PAGES) && pages == null) {
            return Reading.unreadable("the owner's pages are not bytes");
        }
        return Reading.of(new CompanionRecord(slots, beside, unread, food, saturation,
                health == null ? OptionalDouble.empty() : OptionalDouble.of(health),
                pages == null ? OwnerPages.BLANK : OwnerPages.of(pages)));
    }

    /** The rows of a list key; an absent key is an empty list; null if the key holds something else. */
    private static List<RecordStore> rows(RecordStore store, String key) {
        if (!store.has(key)) {
            return List.of();
        }
        return store.list(key);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof CompanionRecord that)) {
            return false;
        }
        return food == that.food && Double.compare(saturation, that.saturation) == 0 && health.equals(that.health)
                && ownerPages.equals(that.ownerPages) && unread.equals(that.unread)
                && sameBytes(beside, that.beside) && sameSlots(that);
    }

    private boolean sameSlots(CompanionRecord that) {
        if (!slots.keySet().equals(that.slots.keySet())) {
            return false;
        }
        for (Map.Entry<Integer, byte[]> entry : slots.entrySet()) {
            if (!Arrays.equals(entry.getValue(), that.slots.get(entry.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameBytes(List<byte[]> a, List<byte[]> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!Arrays.equals(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        return 31 * food + slots.keySet().hashCode();
    }
}
