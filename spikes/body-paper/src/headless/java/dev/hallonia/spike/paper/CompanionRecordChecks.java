package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.ChangedSlots;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.ShulkerBox;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * The form of a companion's stored record (step 2 of the fix for #434): items go through their bytes, a container and
 * back unchanged, and an item this server cannot read is kept as the bytes it was. Each runs on a container of its own,
 * taken from an item's meta: no player, no file, no companion. Nobody calls the record in play yet.
 *
 * <p>Expected values come from the stored-record page: section 2 (what the record holds), section 5 (what cannot be
 * read) and fact P12 (a newer item's bytes are refused with an exception).
 */
final class CompanionRecordChecks {
    private static final NamespacedKey UNKNOWN = new NamespacedKey("hallonia", "key_of_a_newer_version");
    private static final int FOOD = 17;
    private static final double SATURATION = 3.5;
    private static final double HEALTH = 11.5;

    private CompanionRecordChecks() {
    }

    static List<Check> all() {
        return List.of(new ItemsGoRound(), new NewerItemIsKeptAsBytes(), new UnreadableContainerIsRefused(),
                new KeptValueIsMeasured());
    }

    /** A check that needs no scene: it is decided on its first tick. */
    private abstract static class OnItsOwn implements Check {
        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            try {
                return decide();
            } catch (IOException | RuntimeException thrown) {
                return Outcome.fail("threw " + thrown);
            }
        }

        abstract Outcome decide() throws IOException;
    }

    /** A container with nothing in it, as a player's would be, taken from an item's meta. */
    private static PersistentDataContainer containerOfItsOwn() {
        return new ItemStack(Material.STONE).getItemMeta().getPersistentDataContainer();
    }

    private static ItemStack named(Material type, String name) {
        ItemStack item = new ItemStack(type);
        item.editMeta(meta -> meta.displayName(Component.text(name)));
        return item;
    }

    private static ItemStack wornDown(Material type, int damage) {
        ItemStack item = new ItemStack(type);
        item.editMeta(Damageable.class, meta -> meta.setDamage(damage));
        return item;
    }

    private static ItemStack enchanted(Material type) {
        ItemStack item = new ItemStack(type);
        item.editMeta(meta -> meta.addEnchant(Enchantment.SHARPNESS, 3, true));
        return item;
    }

    private static ItemStack fullBox() {
        ItemStack box = new ItemStack(Material.SHULKER_BOX);
        BlockStateMeta meta = (BlockStateMeta) box.getItemMeta();
        ShulkerBox state = (ShulkerBox) meta.getBlockState();
        for (int slot = 0; slot < state.getInventory().getSize(); slot++) {
            state.getInventory().setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
        }
        meta.setBlockState(state);
        box.setItemMeta(meta);
        return box;
    }

    /** One item in each of the pack's kinds, and one in each worn slot: 36 to 41 are helmet to off hand. */
    private static Map<Integer, ItemStack> aPackOfEveryKind() {
        Map<Integer, ItemStack> pack = new TreeMap<>();
        pack.put(0, named(Material.DIAMOND_PICKAXE, "Ranger's own pick"));
        pack.put(1, wornDown(Material.IRON_SWORD, 100));
        pack.put(2, enchanted(Material.IRON_AXE));
        pack.put(3, fullBox());
        pack.put(4, new ItemStack(Material.MUSHROOM_STEW));
        pack.put(5, new ItemStack(Material.OAK_LOG, 37));
        pack.put(36, new ItemStack(Material.IRON_HELMET));
        pack.put(37, wornDown(Material.IRON_CHESTPLATE, 30));
        pack.put(38, new ItemStack(Material.IRON_LEGGINGS));
        pack.put(39, enchanted(Material.IRON_BOOTS));
        pack.put(40, named(Material.IRON_SWORD, "In hand"));
        pack.put(41, new ItemStack(Material.SHIELD));
        return pack;
    }

    private static CompanionRecord recordOf(Map<Integer, ItemStack> pack, List<ItemStack> beside,
            List<CompanionRecord.Unread> unread, ChangedSlots<ItemStack> changes) {
        ChangedSlots.Result result = changes.update(pack);
        if (!result.failed().isEmpty()) {
            throw new IllegalStateException("slots that could not be encoded: " + result.failed());
        }
        List<byte[]> besideBytes = new ArrayList<>();
        for (ItemStack item : beside) {
            besideBytes.add(ItemBytes.write(item));
        }
        return new CompanionRecord(result.slots(), besideBytes, unread, FOOD, SATURATION, OptionalDouble.of(HEALTH));
    }

    /** Where two packs differ, in words; empty if they do not. */
    private static String differences(Map<Integer, ItemStack> expected, Map<Integer, ItemStack> found) {
        List<String> differing = new ArrayList<>();
        for (int slot = 0; slot < CompanionRecord.SLOT_COUNT; slot++) {
            ItemStack want = expected.get(slot);
            ItemStack got = found.get(slot);
            if (want == null ? got != null : !want.equals(got)) {
                differing.add(slot + ": " + (want == null ? "nothing" : want.getType()) + " became "
                        + (got == null ? "nothing" : got.getType() + " x" + got.getAmount()));
            }
        }
        return String.join("; ", differing);
    }

    /**
     * Named, worn down, enchanted, a full box, a stew and one in each worn slot are made into a record, written into a
     * container of its own, read back and made into items: every item equals what went in, the food, saturation and
     * health are as they were, and a key the container holds that nobody here knows is still there after a second
     * write. Fails on any item that does not equal.
     */
    private static final class ItemsGoRound extends OnItsOwn {
        @Override
        public String id() {
            return "record_items_go_round";
        }

        @Override
        public String claim() {
            return "A named, a worn down and an enchanted item, a full box, a stew, a stack and one in each worn"
                    + " slot go into a record in a container of its own and come out equal, with food, saturation and"
                    + " health, and a key that nobody here knows survives a second write, and a stack"
                    + " changed in place is written again";
        }

        @Override
        Outcome decide() {
            PlayerRecord record = new PlayerRecord(PlayerRecord.KEY);
            PersistentDataContainer owner = containerOfItsOwn();
            Reading before = record.read(owner);
            Map<Integer, ItemStack> pack = aPackOfEveryKind();
            List<ItemStack> beside = List.of(new ItemStack(Material.BREAD, 3));
            ChangedSlots<ItemStack> changes = ItemBytes.changes();
            record.write(owner, recordOf(pack, beside, List.of(), changes));
            PersistentDataContainer inside = owner.get(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER);
            inside.set(UNKNOWN, PersistentDataType.STRING, "kept");
            owner.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, inside);
            // The same stack object changed in place: it is written again, which only a kept copy shows.
            pack.get(5).setAmount(38);
            record.write(owner, recordOf(pack, beside, List.of(), changes));
            boolean unknownKept = "kept".equals(owner.get(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER)
                    .get(UNKNOWN, PersistentDataType.STRING));
            Reading after = record.read(owner);
            if (after.kind() != Reading.Kind.FOUND) {
                return Outcome.fail("read back as " + after.kind() + " " + after.reason());
            }
            PlayerRecord.Items items = PlayerRecord.Items.of(after.record());
            String differing = differences(pack, items.slots());
            boolean besideEqual = items.beside().equals(beside);
            boolean rest = items.unread().isEmpty() && after.record().food() == FOOD
                    && after.record().saturation() == SATURATION && after.record().health().orElse(-1) == HEALTH;
            boolean slotCount = CompanionPack.CARRIED_SLOTS.size() == CompanionRecord.SLOT_COUNT;
            String detail = Checks.fmt("before the first write: %s; %d slots written (%d bytes), differing slots: [%s];"
                            + " beside equal: %b; food, saturation, health and no unread as written: %b; unknown key"
                            + " kept: %b; the core's 42 slots are the pack's: %b",
                    before.kind(), pack.size(), after.record().size(), differing, besideEqual, rest, unknownKept,
                    slotCount);
            boolean pass = before.kind() == Reading.Kind.MISSING && differing.isEmpty() && besideEqual && rest
                    && unknownKept && slotCount;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * An item whose bytes carry a newer data version than this server's cannot be read (P12). It is stored as unread,
     * with its slot, beside a pack that loads whole; through a container, a read, a decode and a second write, its
     * bytes are still the bytes they were. Bytes that were unread and can be read go to their slot, or beside if it is
     * taken. Fails on a lost item or a lost pack.
     */
    private static final class NewerItemIsKeptAsBytes extends OnItsOwn {
        private static final int NEWER_SLOT = 5;
        private static final int AIR_SLOT = 6;

        @Override
        public String id() {
            return "record_newer_item_is_kept_as_bytes";
        }

        @Override
        public String claim() {
            return "An item in the bytes of a newer data version is not read, the rest of the pack is, and its"
                    + " bytes are written back as they were; once readable it goes to its slot, or beside if that is"
                    + " taken";
        }

        @Override
        Outcome decide() throws IOException {
            ItemStack pick = named(Material.DIAMOND_PICKAXE, "Ranger's own pick");
            ItemStack sword = wornDown(Material.IRON_SWORD, 100);
            byte[] readable = ItemBytes.write(enchanted(Material.DIAMOND_AXE));
            byte[] newer = withNewerDataVersion(readable);
            byte[] air = withItemId(ItemBytes.write(new ItemStack(Material.STICK)), "minecraft:air");
            boolean airThrows = throwsOnRead(air);
            if (ItemBytes.read(readable).isEmpty() || ItemBytes.read(newer).isPresent()
                    || ItemBytes.read(air).isPresent()) {
                return Outcome.fail("not staged: the item's own bytes read " + ItemBytes.read(readable).isPresent()
                        + " and the newer ones read " + ItemBytes.read(newer).isPresent());
            }
            PlayerRecord record = new PlayerRecord(PlayerRecord.KEY);
            PersistentDataContainer owner = containerOfItsOwn();
            Map<Integer, ItemStack> pack = new TreeMap<>(Map.of(0, pick, 1, sword));
            Map<Integer, byte[]> slotBytes = new TreeMap<>(Map.of(0, ItemBytes.write(pick), 1, ItemBytes.write(sword),
                    NEWER_SLOT, newer, AIR_SLOT, air));
            // The undecodable bytes start in `slots` and in `beside`, as a record of a newer version has them.
            record.write(owner, new CompanionRecord(slotBytes, List.of(newer), List.of(), FOOD, SATURATION,
                    OptionalDouble.empty()));
            ChangedSlots<ItemStack> changes = ItemBytes.changes();
            PlayerRecord.Items first = PlayerRecord.Items.of(record.read(owner).record());
            record.write(owner, recordOf(first.slots(), first.beside(), first.unread(), changes));
            Reading again = record.read(owner);
            PlayerRecord.Items second = PlayerRecord.Items.of(again.record());
            boolean packWhole = differences(pack, second.slots()).isEmpty();
            boolean bytesKept = second.unread().size() == 3 && second.unread().get(0).slot() == NEWER_SLOT
                    && Arrays.equals(second.unread().get(0).bytes(), newer)
                    && second.unread().get(1).slot() == AIR_SLOT
                    && Arrays.equals(second.unread().get(1).bytes(), air)
                    && second.unread().get(2).slot() == CompanionRecord.BESIDE
                    && Arrays.equals(second.unread().get(2).bytes(), newer);
            boolean noItemBeside = second.beside().isEmpty() && !second.slots().containsKey(NEWER_SLOT);
            PlayerRecord.Items retried = PlayerRecord.Items.of(new CompanionRecord(Map.of(0, ItemBytes.write(pick)),
                    List.of(), List.of(new CompanionRecord.Unread(NEWER_SLOT, readable),
                            new CompanionRecord.Unread(0, readable)), FOOD, SATURATION, OptionalDouble.empty()));
            boolean toSlot = retried.slots().containsKey(NEWER_SLOT) && retried.beside().size() == 1
                    && retried.unread().isEmpty();
            String detail = Checks.fmt("newer bytes %d long; after a write, a read, a decode and a second write: pack"
                            + " whole %b, unread %d (two from slots, one from beside; bytes of air %s) kept as the same"
                            + " bytes %b, no item beside or in its slot %b; the"
                            + " same bytes read later: to a free slot %b, beside from a taken one %b",
                    newer.length, packWhole, second.unread().size(), airThrows ? "throw" : "decode to nothing",
                    bytesKept, noItemBeside, retried.slots().containsKey(NEWER_SLOT), retried.beside().size() == 1);
            boolean pass = again.kind() == Reading.Kind.FOUND && packWhole && bytesKept && noItemBeside && toSlot;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        /** The same item with its data version raised: the tag's name is found in the game's own bytes (gzip, NBT). */
        private static byte[] withNewerDataVersion(byte[] bytes) throws IOException {
            byte[] nbt = gunzip(bytes);
            byte[] tag = ("\u0003\u0000\u000bDataVersion").getBytes(StandardCharsets.ISO_8859_1);
            int at = indexOf(nbt, tag);
            if (at < 0) {
                throw new IllegalStateException("no DataVersion tag in the item's bytes");
            }
            int value = ByteBuffer.wrap(nbt, at + tag.length, 4).getInt();
            ByteBuffer.wrap(nbt, at + tag.length, 4).putInt(value + 100_000);
            return gzip(nbt);
        }

        /** The same bytes with the item's id tag (a string) replaced: the first "id" string in the compound. */
        private static byte[] withItemId(byte[] bytes, String id) throws IOException {
            byte[] nbt = gunzip(bytes);
            byte[] tag = {8, 0, 2, 'i', 'd'};
            int at = indexOf(nbt, tag);
            if (at < 0) {
                throw new IllegalStateException("no id tag in the item's bytes");
            }
            int start = at + tag.length;
            int oldLength = ByteBuffer.wrap(nbt, start, 2).getShort();
            byte[] text = id.getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(nbt, 0, start);
            out.write(text.length >> 8);
            out.write(text.length);
            out.write(text);
            out.write(nbt, start + 2 + oldLength, nbt.length - start - 2 - oldLength);
            return gzip(out.toByteArray());
        }

        private static boolean throwsOnRead(byte[] bytes) {
            try {
                ItemStack.deserializeBytes(bytes);
                return false;
            } catch (RuntimeException refused) {
                return true;
            }
        }

        private static byte[] gunzip(byte[] bytes) throws IOException {
            return new GZIPInputStream(new ByteArrayInputStream(bytes)).readAllBytes();
        }

        private static byte[] gzip(byte[] nbt) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (GZIPOutputStream zip = new GZIPOutputStream(out)) {
                zip.write(nbt);
            }
            return out.toByteArray();
        }

        private static int indexOf(byte[] whole, byte[] part) {
            for (int at = 0; at + part.length <= whole.length; at++) {
                if (Arrays.equals(whole, at, at + part.length, part, 0, part.length)) {
                    return at;
                }
            }
            return -1;
        }
    }

    private static CompanionRecord twoStacks() {
        Map<Integer, ItemStack> pack = new TreeMap<>(Map.of(0, new ItemStack(Material.BREAD, 3),
                1, new ItemStack(Material.OAK_LOG, 7)));
        return recordOf(pack, List.of(), List.of(), ItemBytes.changes());
    }

    private static boolean refused(PlayerRecord record, PersistentDataContainer owner) {
        try {
            record.write(owner, twoStacks());
            return false;
        } catch (IllegalStateException refusal) {
            return true;
        }
    }

    /**
     * A container that is there under the key and cannot be read is refused and left as it is: an empty one, and one
     * with only a key of a newer version. With the key absent, the record is created (the control). Fails on a write
     * that takes either for a new record.
     */
    private static final class UnreadableContainerIsRefused extends OnItsOwn {
        @Override
        public String id() {
            return "record_container_that_is_there_and_unreadable_is_refused";
        }

        @Override
        public String claim() {
            return "A container under the key that is empty, or holds only a key of a newer version, is refused with"
                    + " its bytes unchanged; with the key absent the record is created";
        }

        @Override
        Outcome decide() {
            PlayerRecord record = new PlayerRecord(PlayerRecord.KEY);
            PersistentDataContainer fresh = containerOfItsOwn();
            record.write(fresh, twoStacks());
            boolean created = record.read(fresh).kind() == Reading.Kind.FOUND;
            PersistentDataContainer empty = containerOfItsOwn();
            empty.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER,
                    empty.getAdapterContext().newPersistentDataContainer());
            boolean emptyRefused = refused(record, empty);
            PersistentDataContainer insideEmpty = empty.get(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER);
            boolean emptyKept = insideEmpty.getKeys().isEmpty();
            PersistentDataContainer future = containerOfItsOwn();
            PersistentDataContainer holdsOne = future.getAdapterContext().newPersistentDataContainer();
            holdsOne.set(UNKNOWN, PersistentDataType.STRING, "from the future");
            future.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, holdsOne);
            boolean futureRefused = refused(record, future);
            PersistentDataContainer insideFuture = future.get(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER);
            boolean futureKept = insideFuture.getKeys().size() == 1
                    && "from the future".equals(insideFuture.get(UNKNOWN, PersistentDataType.STRING));
            boolean unreadable = record.read(empty).kind() == Reading.Kind.UNREADABLE
                    && record.read(future).kind() == Reading.Kind.UNREADABLE;
            String detail = Checks.fmt("created when the key was absent: %b; empty container there: refused %b, left"
                            + " empty %b; one with only a key of a newer version there: refused %b, left as it was %b;"
                            + " both still read as unreadable: %b",
                    created, emptyRefused, emptyKept, futureRefused, futureKept, unreadable);
            boolean pass = created && emptyRefused && emptyKept && futureRefused && futureKept && unreadable;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * What a newer version keeps in the container is measured as the game serializes it, and never pushes the player's
     * own items out. Kept beside a pack of two stacks: a list of two strings (small), a list of two byte arrays of
     * 600,000 bytes, a list of two containers each holding such an array, twenty strings of 30,000 two-byte
     * characters (1,200,000 bytes; the game writes a string over 65,535 bytes as empty), and twenty of one-byte
     * characters (the control). In all, the pack is written whole, the key stays,
     * and the excess is said (over the bound for the three large ones, none for the two others).
     * Reports what 600,000 zero bytes serialize to, so that a compressed format would show. Fails on a size that is
     * short, and on an item left out.
     */
    private static final class KeptValueIsMeasured extends OnItsOwn {
        private static final int SIZE = 600_000;
        private static final int SHORT = 30_000;

        @Override
        public String id() {
            return "record_kept_values_are_measured_and_never_push_items_out";
        }

        @Override
        public String claim() {
            return "What a newer version keeps (two strings, two 600,000-byte arrays, two containers holding such"
                    + " arrays, twenty strings of 30,000 two-byte characters, twenty of one-byte characters) is"
                    + " measured as serialized and never pushes the pack out: it is written whole, the key stays as it"
                    + " was, and the excess is returned";
        }

        @Override
        Outcome decide() throws IOException {
            PlayerRecord record = new PlayerRecord(PlayerRecord.KEY);
            PersistentDataContainer zeros = containerOfItsOwn();
            zeros.set(UNKNOWN, PersistentDataType.BYTE_ARRAY, new byte[SIZE]);
            int zeroLength = zeros.serializeToBytes().length;
            PersistentDataContainer[] rows = new PersistentDataContainer[2];
            for (int row = 0; row < rows.length; row++) {
                rows[row] = zeros.getAdapterContext().newPersistentDataContainer();
                rows[row].set(UNKNOWN, PersistentDataType.BYTE_ARRAY, new byte[SIZE]);
            }
            Kept strings = keep(record, PersistentDataType.LIST.strings(), List.of("one", "two"));
            Kept arrays = keep(record, PersistentDataType.LIST.byteArrays(),
                    List.of(new byte[SIZE], new byte[SIZE]));
            Kept containers = keep(record, PersistentDataType.TAG_CONTAINER_ARRAY, rows);
            // The game writes a string of more than 65,535 bytes as empty: the long ones are lists of short strings.
            Kept twoByte = keep(record, PersistentDataType.LIST.strings(), shortStrings("\u00e9"));
            Kept oneByte = keep(record, PersistentDataType.LIST.strings(), shortStrings("e"));
            String detail = Checks.fmt("%d zero bytes serialize to %d; two strings: %s; two %d-byte arrays: %s; two"
                            + " containers of such an array: %s; 20 strings of %d two-byte characters: %s; 20 strings"
                            + " of %d one-byte characters: %s",
                    SIZE, zeroLength, strings, SIZE, arrays, containers, SHORT, twoByte, SHORT, oneByte);
            boolean pass = zeroLength >= SIZE && strings.intact() && arrays.intact() && containers.intact()
                    && twoByte.intact() && oneByte.intact() && strings.fits() && !arrays.fits() && !containers.fits()
                    && !twoByte.fits() && oneByte.fits();
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        /** Twenty strings of 30,000 characters, each under the game's limit of 65,535 bytes. */
        private static List<String> shortStrings(String character) {
            return java.util.Collections.nCopies(20, character.repeat(SHORT));
        }

        /** What a write gave: what it left out, how much over, whether the pack reads back whole, the key kept. */
        private record Kept(int leftOut, long stillOver, boolean measured, boolean whole, boolean kept) {
            boolean fits() {
                return stillOver == 0;
            }

            /** Measured, the pack whole and nothing left out, and the key kept with the content it had. */
            boolean intact() {
                return measured && whole && kept && leftOut == 0;
            }

            @Override
            public String toString() {
                return Checks.fmt("%d left out, %d still over, %s, pack %s, key %s", leftOut, stillOver,
                        measured ? "measured" : "not measured", whole ? "whole" : "not whole", kept ? "kept" : "lost");
            }
        }

        /** The same content, deep: lists and arrays by their elements, containers by what they serialize to. */
        private static boolean sameValue(Object expected, Object found) {
            if (expected instanceof List<?> list && found instanceof List<?> other) {
                if (list.size() != other.size()) {
                    return false;
                }
                for (int index = 0; index < list.size(); index++) {
                    if (!sameValue(list.get(index), other.get(index))) {
                        return false;
                    }
                }
                return true;
            }
            if (expected instanceof byte[] bytes) {
                return found instanceof byte[] other && Arrays.equals(bytes, other);
            }
            if (expected instanceof PersistentDataContainer[] rows) {
                if (!(found instanceof PersistentDataContainer[] others) || rows.length != others.length) {
                    return false;
                }
                for (int index = 0; index < rows.length; index++) {
                    if (!sameValue(rows[index], others[index])) {
                        return false;
                    }
                }
                return true;
            }
            if (expected instanceof PersistentDataContainer row) {
                try {
                    return found instanceof PersistentDataContainer other
                            && Arrays.equals(row.serializeToBytes(), other.serializeToBytes());
                } catch (IOException unserializable) {
                    return false;
                }
            }
            return expected.equals(found);
        }

        /** A record written once, a key of a newer version put beside it, and a pack of two stacks written over it. */
        private static <P, C> Kept keep(PlayerRecord record, PersistentDataType<P, C> type, C value) {
            PersistentDataContainer owner = containerOfItsOwn();
            record.write(owner, recordOf(new TreeMap<>(), List.of(), List.of(), ItemBytes.changes()));
            PersistentDataContainer inside = owner.get(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER);
            inside.set(UNKNOWN, type, value);
            owner.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, inside);
            CompanionRecord.Written written = record.write(owner, twoStacks());
            PlayerRecord.Items items = PlayerRecord.Items.of(record.read(owner).record());
            Map<Integer, ItemStack> expected = new TreeMap<>(Map.of(0, new ItemStack(Material.BREAD, 3),
                    1, new ItemStack(Material.OAK_LOG, 7)));
            boolean whole = differences(expected, items.slots()).isEmpty();
            PersistentDataContainer after = owner.get(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER);
            boolean kept = after.has(UNKNOWN, type) && sameValue(value, after.get(UNKNOWN, type));
            return new Kept(written.leftOut().size(), written.stillOver(), written.measured(), whole, kept);
        }
    }
}
