package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.core.RecordStore;
import dev.hallonia.spike.core.Restored;
import dev.hallonia.spike.core.SavedMark;
import dev.hallonia.spike.paper.items.ItemBytes;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Reads and writes a companion's record in a player's own persistent data container, which the game saves in the
 * player's file beside the inventory. The key is a parameter: step 2 of the fix for #434 built the form; step 3 writes
 * a shadow under {@link #TRIAL} ({@link ShadowRecord}), from which nothing in play comes, and step 4 the real record
 * under {@link #KEY} ({@link LiveRecord}), which a demo has when its {@link RecordUse} is LIVE (the plugin's own demo,
 * and the checks' demos).
 *
 * @platform.paper stored-record: One container under a key of ours in the player's PersistentDataContainer; the game
 *     saves it with the inventory, and keeps keys nobody knows. Tested only by the record checks, on a container of
 *     their own; not played.
 * @platform.neoforge stored-record: A player attachment with a serializer and copyOnDeath. Not built.
 */
final class PlayerRecord {
    /** The real key, written out here and not taken from the plugin's name, which an earlier build named for a spike. */
    static final NamespacedKey KEY = new NamespacedKey("hallonia", "companion");
    /** The shadow's key (step 3 of the fix for #434): everything the real record will hold, and never read for play. */
    static final NamespacedKey TRIAL = new NamespacedKey("hallonia", "companion_trial");

    private final NamespacedKey key;
    /** Where the bytes of a record that could not be read are set aside: the key's own name, then this ending. */
    private final NamespacedKey asideKey;

    PlayerRecord(NamespacedKey key) {
        this.key = key;
        this.asideKey = new NamespacedKey(key.getNamespace(), key.getKey() + "_unreadable");
    }

    NamespacedKey asideKey() {
        return asideKey;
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
        RecordKeeper.Built built = build(owner, record, bound, Optional.empty());
        built.set().run();
        return built.written();
    }

    /**
     * {@link #write(PersistentDataContainer, CompanionRecord, long)} in its two steps: nothing is set yet.
     *
     * @param ofTry the mark of a try to lift a freeze; empty for any other write, which takes out the one before
     */
    RecordKeeper.Built build(PersistentDataContainer owner, CompanionRecord record, long bound,
                             Optional<SavedMark> ofTry) {
        boolean there = owner.has(key);
        PersistentDataContainer inside = there ? copyOfWhatIsThere(owner)
                : owner.getAdapterContext().newPersistentDataContainer();
        Store store = new Store(inside);
        // A container that is there must read as a record, empty or not: an empty one, or one with only keys of a
        // newer version, is refused and left as it is, never taken for a new one.
        CompanionRecord.Written written = there ? record.replace(store, bound, ofTry)
                : record.write(store, bound, ofTry);
        return new RecordKeeper.Built(written, () -> owner.set(key, PersistentDataType.TAG_CONTAINER, inside));
    }

    /**
     * The first record, built aside, over one that cannot be read. Its set puts the new record under the key first, so
     * that the container is never left with no record, and then the old bytes under {@link #asideKey}, replacing any
     * that were set aside before. If the old value is no container, or the second step throws, the old bytes are
     * dropped, and the answer says so.
     *
     * @platform.paper set-aside: A nested container is copied whole under another key of ours in the player's own
     *     PersistentDataContainer (PersistentDataContainer#get and #set with TAG_CONTAINER), which the game saves with
     *     the inventory. Tested in one local full run at a064e740 by the join_with_a_pack_it_cannot_read_ checks,
     *     which plant a newer and a malformed record.
     * @platform.neoforge set-aside: A second player attachment, or the old tag in the same one. Not built.
     */
    RecordKeeper.SetAside buildOverWhatCannotBeRead(PersistentDataContainer owner, CompanionRecord first,
                                                    long bound) {
        PersistentDataContainer inside = owner.getAdapterContext().newPersistentDataContainer();
        CompanionRecord.Written written = first.write(new Store(inside), bound, Optional.empty());
        PersistentDataContainer old = owner.has(key, PersistentDataType.TAG_CONTAINER)
                ? owner.get(key, PersistentDataType.TAG_CONTAINER) : null;
        boolean earlier = owner.has(asideKey);
        String[] oldBytes = {"dropped"};
        Runnable set = () -> {
            owner.set(key, PersistentDataType.TAG_CONTAINER, inside);
            oldBytes[0] = setAside(owner, old, earlier);
        };
        return new RecordKeeper.SetAside(new RecordKeeper.Built(written, set), () -> oldBytes[0]);
    }

    private String setAside(PersistentDataContainer owner, PersistentDataContainer old, boolean earlier) {
        if (old == null) {
            return "dropped: the key held something that is not a container";
        }
        try {
            owner.set(asideKey, PersistentDataType.TAG_CONTAINER, old);
            return "set aside under " + asideKey + " in the player's data, unread"
                    + (earlier ? ", replacing an earlier one set aside" : "");
        } catch (RuntimeException threw) {
            return "dropped: setting them aside threw " + threw;
        }
    }

    private PersistentDataContainer copyOfWhatIsThere(PersistentDataContainer owner) {
        if (!owner.has(key, PersistentDataType.TAG_CONTAINER)) {
            throw new IllegalStateException("the key holds something that is not a container");
        }
        return owner.get(key, PersistentDataType.TAG_CONTAINER);
    }

    /**
     * What a newer version keeps inside the container beside our keys, in bytes; 0 with no container.
     *
     * @throws RuntimeException if it cannot be measured
     */
    long bytesOutside(PersistentDataContainer owner) {
        return owner.has(key) ? CompanionRecord.outsideOf(new Store(copyOfWhatIsThere(owner))) : 0L;
    }

    /** Takes the key out, whatever it holds, unread. */
    void remove(PersistentDataContainer owner) {
        owner.remove(key);
    }

    /** For the checks: a record's items as the game's stacks, by a join's own rule ({@link Restored}). */
    record Items(Map<Integer, ItemStack> slots, List<ItemStack> beside, List<CompanionRecord.Unread> unread) {
        static Items of(CompanionRecord record) {
            Restored<ItemStack> restored = Restored.of(record, ItemBytes::read);
            return new Items(restored.slots(), restored.beside(), restored.unread());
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
                    copy(ours, name, PersistentDataType.BYTE_ARRAY);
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
