package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordStore;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Reads and writes a companion's record in a player's own persistent data container, which the game saves in the
 * player's file beside the inventory. The key is a parameter: step 2 of the fix for #434 builds the form, and the
 * steps after it give the trial key and then the real one ({@link #KEY}). Nothing calls this in play yet.
 *
 * @platform.paper stored-record: One container under a key of ours in the player's PersistentDataContainer; the game
 *     saves it with the inventory, and keeps keys nobody knows. Tested only by the record checks, on a container of
 *     their own; not played.
 * @platform.neoforge stored-record: A player attachment with a serializer and copyOnDeath. Not built.
 */
final class PlayerRecord {
    /** The real key, written out here and not taken from the plugin's name, which is a spike's today. */
    static final NamespacedKey KEY = new NamespacedKey("hallonia", "companion");

    private final NamespacedKey key;

    PlayerRecord(NamespacedKey key) {
        this.key = key;
    }

    NamespacedKey key() {
        return key;
    }

    /** What the container holds under the key: missing, empty, found or unreadable. */
    Reading read(PersistentDataContainer owner) {
        if (!owner.has(key)) {
            return Reading.missing();
        }
        if (!owner.has(key, PersistentDataType.TAG_CONTAINER)) {
            return Reading.unreadable("the key holds something that is not a container");
        }
        return CompanionRecord.read(new Store(owner.get(key, PersistentDataType.TAG_CONTAINER)));
    }

    /**
     * Writes the record, leaving every key inside the container that this version does not know.
     *
     * @return what was left out to keep the container within the bound, for the caller to give back, and by how much
     *     it is still over
     * @throws IllegalStateException if what is there cannot be read: nothing is written over it
     */
    CompanionRecord.Written write(PersistentDataContainer owner, CompanionRecord record) {
        boolean there = owner.has(key);
        PersistentDataContainer inside;
        if (!there) {
            inside = owner.getAdapterContext().newPersistentDataContainer();
        } else if (owner.has(key, PersistentDataType.TAG_CONTAINER)) {
            inside = owner.get(key, PersistentDataType.TAG_CONTAINER);
        } else {
            throw new IllegalStateException("the key holds something that is not a container");
        }
        Store store = new Store(inside);
        // A container that is there must read as a record, empty or not: an empty one, or one with only keys of a
        // newer version, is refused and left as it is, never taken for a new one.
        CompanionRecord.Written written = there ? record.replace(store) : record.write(store);
        owner.set(key, PersistentDataType.TAG_CONTAINER, inside);
        return written;
    }

    /**
     * A record's items as the game's stacks. Bytes this server cannot read stay in {@code unread}, with their slot,
     * to be written back as they were; those that were unread before are tried again, and a readable one goes to
     * its slot, or to {@code beside} if the slot is taken.
     */
    record Items(Map<Integer, ItemStack> slots, List<ItemStack> beside, List<CompanionRecord.Unread> unread) {
        static Items of(CompanionRecord record) {
            Map<Integer, ItemStack> slots = new TreeMap<>();
            List<ItemStack> beside = new ArrayList<>();
            List<CompanionRecord.Unread> unread = new ArrayList<>();
            record.slots().forEach((number, bytes) -> ItemBytes.read(bytes).ifPresentOrElse(
                    item -> slots.put(number, item),
                    () -> unread.add(new CompanionRecord.Unread(number, bytes))));
            for (byte[] bytes : record.beside()) {
                ItemBytes.read(bytes).ifPresentOrElse(beside::add,
                        () -> unread.add(new CompanionRecord.Unread(CompanionRecord.BESIDE, bytes)));
            }
            for (CompanionRecord.Unread was : record.unread()) {
                ItemStack item = ItemBytes.read(was.bytes()).orElse(null);
                if (item == null) {
                    unread.add(was);
                } else if (was.slot() != CompanionRecord.BESIDE && !slots.containsKey(was.slot())) {
                    slots.put(was.slot(), item);
                } else {
                    beside.add(item);
                }
            }
            return new Items(slots, beside, unread);
        }
    }

    /** A game container as a {@link RecordStore}; the sub-keys are in the same namespace as the key. */
    private static final class Store implements RecordStore {
        private final PersistentDataContainer box;

        Store(PersistentDataContainer box) {
            this.box = box;
        }

        private static NamespacedKey key(String name) {
            return new NamespacedKey("hallonia", name);
        }

        @Override
        public boolean has(String name) {
            return box.has(key(name));
        }

        @Override
        public Integer integer(String name) {
            return box.has(key(name), PersistentDataType.INTEGER)
                    ? box.get(key(name), PersistentDataType.INTEGER) : null;
        }

        @Override
        public Double decimal(String name) {
            return box.has(key(name), PersistentDataType.DOUBLE)
                    ? box.get(key(name), PersistentDataType.DOUBLE) : null;
        }

        @Override
        public byte[] bytes(String name) {
            return box.has(key(name), PersistentDataType.BYTE_ARRAY)
                    ? box.get(key(name), PersistentDataType.BYTE_ARRAY) : null;
        }

        @Override
        public List<RecordStore> list(String name) {
            if (!box.has(key(name), PersistentDataType.TAG_CONTAINER_ARRAY)) {
                return null;
            }
            return Arrays.stream(box.get(key(name), PersistentDataType.TAG_CONTAINER_ARRAY))
                    .<RecordStore>map(Store::new).toList();
        }

        @Override
        public void putInteger(String name, int value) {
            box.set(key(name), PersistentDataType.INTEGER, value);
        }

        @Override
        public void putDecimal(String name, double value) {
            box.set(key(name), PersistentDataType.DOUBLE, value);
        }

        @Override
        public void putBytes(String name, byte[] value) {
            box.set(key(name), PersistentDataType.BYTE_ARRAY, value);
        }

        @Override
        public void putList(String name, List<RecordStore> rows) {
            box.set(key(name), PersistentDataType.TAG_CONTAINER_ARRAY,
                    rows.stream().map(row -> ((Store) row).box).toArray(PersistentDataContainer[]::new));
        }

        @Override
        public void remove(String name) {
            box.remove(key(name));
        }

        /**
         * @platform.paper stored-record-size: The game gives no cheap size of one key, so a key is sized by its type:
         *     arrays by length, strings by their UTF-8 bytes, numbers by width, containers and lists of containers by
         *     what they hold, each entry with 8 bytes of framing. What cannot be told, such as a list of anything
         *     else, which the API shows as a list of empty containers, is charged as over the bound. An estimate,
         *     not the serialized size.
         * @platform.neoforge stored-record-size: The serialized size of the attachment's tag. Not built.
         */
        @Override
        public long bytesOutside(Collection<String> ownKeys) {
            long total = 0;
            for (NamespacedKey each : box.getKeys()) {
                if (!(each.getNamespace().equals("hallonia") && ownKeys.contains(each.getKey()))) {
                    total += entrySize(box, each);
                }
            }
            return total;
        }

        /** What a value that cannot be measured is charged: more than the bound, so the container counts as over. */
        private static final long UNMEASURABLE = RecordBound.BYTES + 1L;
        private static final int ENTRY_FRAMING = 8;

        private static long entrySize(PersistentDataContainer box, NamespacedKey each) {
            return utf8(each.toString()) + ENTRY_FRAMING + valueSize(box, each);
        }

        private static long utf8(String text) {
            return text.getBytes(StandardCharsets.UTF_8).length;
        }

        private static long valueSize(PersistentDataContainer box, NamespacedKey each) {
            if (box.has(each, PersistentDataType.BYTE_ARRAY)) {
                return box.get(each, PersistentDataType.BYTE_ARRAY).length;
            }
            if (box.has(each, PersistentDataType.STRING)) {
                return utf8(box.get(each, PersistentDataType.STRING));
            }
            if (box.has(each, PersistentDataType.INTEGER_ARRAY)) {
                return 4L * box.get(each, PersistentDataType.INTEGER_ARRAY).length;
            }
            if (box.has(each, PersistentDataType.LONG_ARRAY)) {
                return 8L * box.get(each, PersistentDataType.LONG_ARRAY).length;
            }
            if (box.has(each, PersistentDataType.TAG_CONTAINER)) {
                return sizeOf(box.get(each, PersistentDataType.TAG_CONTAINER));
            }
            if (box.has(each, PersistentDataType.TAG_CONTAINER_ARRAY)) {
                return listSize(box.get(each, PersistentDataType.TAG_CONTAINER_ARRAY));
            }
            if (box.has(each, PersistentDataType.BYTE)) {
                return 1;
            }
            if (box.has(each, PersistentDataType.SHORT)) {
                return 2;
            }
            if (box.has(each, PersistentDataType.INTEGER) || box.has(each, PersistentDataType.FLOAT)) {
                return 4;
            }
            if (box.has(each, PersistentDataType.LONG) || box.has(each, PersistentDataType.DOUBLE)) {
                return 8;
            }
            return UNMEASURABLE;
        }

        /**
         * A list the API shows as containers. A list of anything else shows as empty containers, so a non-empty list
         * whose entries are all empty cannot be told from one: it is charged as over.
         */
        private static long listSize(PersistentDataContainer[] rows) {
            long total = 0;
            boolean anyHolds = false;
            for (PersistentDataContainer row : rows) {
                long size = sizeOf(row);
                anyHolds |= size > 0;
                total += size + ENTRY_FRAMING;
            }
            return rows.length > 0 && !anyHolds ? UNMEASURABLE : total;
        }

        private static long sizeOf(PersistentDataContainer box) {
            long total = 0;
            for (NamespacedKey each : box.getKeys()) {
                total += entrySize(box, each);
            }
            return total;
        }

        @Override
        public RecordStore child() {
            return new Store(box.getAdapterContext().newPersistentDataContainer());
        }
    }
}
