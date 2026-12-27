package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordStore;
import java.io.IOException;
import java.io.UncheckedIOException;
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
 * player's file beside the inventory. The key is a parameter: step 2 of the fix for #434 built the form; step 3 writes
 * a shadow under {@link #TRIAL} ({@link ShadowRecord}), and a later step the real record under {@link #KEY}. Nothing
 * in play comes from either.
 *
 * @platform.paper stored-record: One container under a key of ours in the player's PersistentDataContainer; the game
 *     saves it with the inventory, and keeps keys nobody knows. Tested only by the record checks, on a container of
 *     their own; not played.
 * @platform.neoforge stored-record: A player attachment with a serializer and copyOnDeath. Not built.
 */
final class PlayerRecord {
    /** The real key, written out here and not taken from the plugin's name, which is a spike's today. */
    static final NamespacedKey KEY = new NamespacedKey("hallonia", "companion");
    /** The shadow's key (step 3 of the fix for #434): everything the real record will hold, and never read for play. */
    static final NamespacedKey TRIAL = new NamespacedKey("hallonia", "companion_trial");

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

    /** {@link #write(PersistentDataContainer, CompanionRecord, long)} with the page's bound. */
    CompanionRecord.Written write(PersistentDataContainer owner, CompanionRecord record) {
        return write(owner, record, RecordBound.BYTES);
    }

    /**
     * Writes the record whole, leaving every key inside the container that this version does not know.
     *
     * @param bound the bound for the sum, only for what is reported as over it
     * @return what was left out because one array cannot hold it, and by how much the container is over the bound
     * @throws IllegalStateException if what is there cannot be read: nothing is written over it
     */
    CompanionRecord.Written write(PersistentDataContainer owner, CompanionRecord record, long bound) {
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
        CompanionRecord.Written written = there ? record.replace(store, bound) : record.write(store, bound);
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
         * @platform.paper stored-record-size: What the container holds beyond our keys is its serialized size
         *     (PersistentDataContainer#serializeToBytes, the game's own NBT framing) less that of a container holding
         *     only our keys, copied by their types. Whether that format is compressed is shown by the record checks:
         *     they serialize 600,000 zero bytes and report the length. A failure to measure throws.
         * @platform.neoforge stored-record-size: The serialized size of the attachment's tag. Not built.
         */
        @Override
        public long bytesOutside(Collection<String> ownKeys) {
            boolean anyOutside = box.getKeys().stream()
                    .anyMatch(each -> !(each.getNamespace().equals("hallonia") && ownKeys.contains(each.getKey())));
            if (!anyOutside) {
                return 0L;
            }
            try {
                PersistentDataContainer ours = box.getAdapterContext().newPersistentDataContainer();
                for (String name : ownKeys) {
                    copy(ours, name, PersistentDataType.INTEGER);
                    copy(ours, name, PersistentDataType.DOUBLE);
                    copy(ours, name, PersistentDataType.TAG_CONTAINER_ARRAY);
                }
                return Math.max(0L, (long) box.serializeToBytes().length - ours.serializeToBytes().length);
            } catch (IOException unmeasured) {
                throw new UncheckedIOException(unmeasured);
            }
        }

        private <P, C> void copy(PersistentDataContainer into, String name, PersistentDataType<P, C> type) {
            if (box.has(key(name), type)) {
                into.set(key(name), type, box.get(key(name), type));
            }
        }

        @Override
        public RecordStore child() {
            return new Store(box.getAdapterContext().newPersistentDataContainer());
        }
    }
}
