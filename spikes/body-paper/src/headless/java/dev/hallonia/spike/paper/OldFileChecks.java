package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.paper.items.ItemBytes;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * The switch of the companion's stored pack for players (#434): what a join with live records
 * ({@link RecordUse#LIVE}) makes of a player's file from before, and what comes of the pack if the record is switched
 * off and on again. What each check demands is the stored-record page's rule (sections 5, 7 and 10.2), not what a run
 * gave: the companion comes, with one kit or with none, nothing is there twice, nothing of the player's own changes,
 * and bytes that cannot be read are kept as the page says.
 *
 * <p>What earlier builds left in a file, by the history of {@link PlayerRecord}: those before 49e33f3a nothing at all;
 * those since then the shadow under {@code hallonia:companion_trial}, format 1, its keys the same to this day; and
 * {@code hallonia:companion}, until the switch, only in the checks' own demos and the start check's world. So the files
 * here are written by the game for a player of the check's own, with that in it, but for the one of an older game
 * version, which is written byte by byte ({@link NbtRecipe}). Names and ids are made up.
 *
 * <p>Which run showed them, and what makes each check fail, is in the README.
 */
final class OldFileChecks {
    /** Something another plugin keeps in the player's data. */
    private static final NamespacedKey NOTE = new NamespacedKey("another_plugin", "note");
    private static final String KEPT = "kept";
    private static final int LEVEL = 7;
    /** The data version of Minecraft 26.3. */
    private static final int THIS_VERSION = 5023;
    private static final int FED = 20;
    private static final double WHOLE = 20.0;
    /** What {@link #aRecord} holds beside its rows: too hungry to heal, and hurt. */
    private static final int FOOD = 17;
    private static final double SATURATION = 3.5;
    private static final double HEALTH = 11.5;

    private OldFileChecks() {
    }

    static List<Check> all() {
        return List.of(new NeverHadACompanion(), new LeftByTheShadow(), new OfTheFirstShadowBuild(),
                new OfAnOlderGameVersion(), new OfANewerLayout(), new WithPartsOfANewerVersion(),
                new SetAsideTwice(), new OffAndOnAgain(), new AnUnreadableItemIsKeptAndTold());
    }

    // ---- what is the player's own ----

    /** What a player has that is no business of ours: what they carry and wear, their chest, level and a note. */
    private record Own(Map<Integer, ItemStack> carried, Map<Integer, ItemStack> chest, int level, String note) {
        static Own of(Player player) {
            return new Own(ShadowRecordChecks.filledSlots(player.getInventory()),
                    ShadowRecordChecks.filledSlots(player.getEnderChest()), player.getLevel(),
                    player.getPersistentDataContainer().getOrDefault(NOTE, PersistentDataType.STRING, "nothing"));
        }
    }

    // ---- a record, key by key ----

    private static NamespacedKey ours(String name) {
        return new NamespacedKey("hallonia", name);
    }

    /** A row of {@code slots}, as every build so far has written it. */
    private static PersistentDataContainer row(PersistentDataContainer owner, int slot, byte[] item) {
        PersistentDataContainer row = owner.getAdapterContext().newPersistentDataContainer();
        row.set(ours("slot"), PersistentDataType.INTEGER, slot);
        row.set(ours("item"), PersistentDataType.BYTE_ARRAY, item);
        return row;
    }

    /**
     * A record written key by key, as the first build that wrote one did (49e33f3a), and not by the code of today: a
     * later change of that code does not change this file.
     */
    private static PersistentDataContainer aRecord(PersistentDataContainer owner, int format,
                                                   PersistentDataContainer... rows) {
        PersistentDataContainer inside = owner.getAdapterContext().newPersistentDataContainer();
        PersistentDataContainer[] none = {};
        inside.set(ours("format"), PersistentDataType.INTEGER, format);
        inside.set(ours("slots"), PersistentDataType.TAG_CONTAINER_ARRAY, rows);
        inside.set(ours("beside"), PersistentDataType.TAG_CONTAINER_ARRAY, none);
        inside.set(ours("unread"), PersistentDataType.TAG_CONTAINER_ARRAY, none);
        inside.set(ours("food"), PersistentDataType.INTEGER, FOOD);
        inside.set(ours("saturation"), PersistentDataType.DOUBLE, SATURATION);
        inside.set(ours("health"), PersistentDataType.DOUBLE, HEALTH);
        return inside;
    }

    /** An item's bytes in the form items have had since 1.20.5, with this data version. */
    private static byte[] itemOf(int dataVersion, String id, int amount) {
        return NbtRecipe.packed(NbtRecipe.number("DataVersion", dataVersion), NbtRecipe.text("id", id),
                NbtRecipe.number("count", amount));
    }

    private static boolean has(Player player, NamespacedKey key) {
        return player.getPersistentDataContainer().has(key);
    }

    private static boolean hasNothingOfOurs(Player player) {
        return player.getPersistentDataContainer().getKeys().stream()
                .noneMatch(key -> key.getNamespace().equals("hallonia"));
    }

    // ---- the scene ----

    /** A demo that can be off, on with the shadow and on with live records, and a player with things of their own. */
    private abstract static class OldFileCheck extends JoinChecks.JoinCheck {
        private final String id;
        private final String claim;
        private RecordUse use = RecordUse.LIVE;
        /** What the player's file has of their own; nothing of a companion's may change it. */
        Own theirs;

        OldFileCheck(int number, String id, String claim) {
            super(number);
            this.id = id;
            this.claim = claim;
        }

        @Override
        public final String id() {
            return id;
        }

        @Override
        public final String claim() {
            return claim;
        }

        @Override
        final RecordUse use() {
            return use;
        }

        /** The plugin stops and starts with its records in this way, while the player is off. */
        final void startsAgainWith(RecordUse next) {
            stopTheDemo.run();
            use = next;
            putAtWork();
        }

        final void hasThingsOfTheirOwn() {
            Player owner = self();
            owner.getInventory().setItem(0, new ItemStack(Material.EMERALD, 2));
            owner.getInventory().setItem(9, JoinChecks.named(Material.DIAMOND_SWORD, "the owner's own sword"));
            owner.getInventory().setHelmet(new ItemStack(Material.LEATHER_HELMET));
            owner.getEnderChest().setItem(3, new ItemStack(Material.GOLD_INGOT, 5));
            owner.setLevel(LEVEL);
            owner.getPersistentDataContainer().set(NOTE, PersistentDataType.STRING, KEPT);
            theirs = Own.of(owner);
        }

        /**
         * Off the server, then {@code between} once the file is written, and on again in the same call.
         *
         * @param look asked in the call of the join, before any tick
         */
        final List<Step> againAfter(Runnable between, Runnable look) {
            return List.of(doIt(this::logOut), until(() -> !isOn()), doIt(() -> {
                atTheQuit(container -> { });
                between.run();
                logIn();
                look.run();
            }));
        }

        /**
         * A player who played without the plugin, whose file the game wrote with this in their container; then the
         * plugin with live records, and their join.
         *
         * @param isStaged whether the file has what was put in
         */
        final List<Step> aFileWith(String when, Consumer<PersistentDataContainer> put, Predicate<Player> isStaged,
                                   Runnable look) {
            return oneAfterTheOther(
                    asANewPlayer(() -> stopTheDemo.run(), () -> {
                        expect(companion == null, when + ": not staged, a companion came with the plugin off");
                        hasThingsOfTheirOwn();
                        atTheQuit(put);
                    }),
                    againAfter(() -> {
                        expectTheFile(when, isStaged);
                        startsAgainWith(RecordUse.LIVE);
                    }, look));
        }

        final void expectTheFile(String when, Predicate<Player> isStaged) {
            Player file = fromItsFile();
            expect(isStaged.test(file) && Own.of(file).equals(theirs), when + ": not staged, the file has "
                    + Own.of(file) + " and the keys " + file.getPersistentDataContainer().getKeys());
        }

        /** Ends the check if nobody came, else waits for their body. */
        final List<Step> cameWithABody() {
            return List.of(() -> companion == null ? verdict("nobody came") : null, until(this::hasABody));
        }

        /** The player's own as it was, and nothing given out beside it: none on the ground, none on the cursor. */
        final void expectTheirOwn(String when) {
            Own now = Own.of(self());
            expect(now.equals(theirs), when + ": the player's own is " + now + ", and should be " + theirs);
            expect(onTheGround().isEmpty() && onTheCursor().isEmpty(), when + ": " + whatIsLoose());
        }

        /** The kit and its record, no shadow, and the player's own as it was. */
        final void expectOneKit(String when) {
            expectPack(when, JoinChecks.theKit());
            expectRecord(when, JoinChecks.theKit());
            expect(!has(self(), PlayerRecord.TRIAL), when + ": the shadow is still there");
            expectTheirOwn(when);
        }

        /** With no kit and nothing else, full and fed; the player's own as it was. */
        final void expectNothingInThePack(String when) {
            expectPack(when, Map.of());
            expectState(when, FED, WHOLE);
            expectRecord(when, Map.of());
            expectTheirOwn(when);
        }

        final PersistentDataContainer setAsideIn(Player player) {
            return player.getPersistentDataContainer().get(stored.asideKey(), PersistentDataType.TAG_CONTAINER);
        }

        final void expectSetAside(String when, PersistentDataContainer old, Player player) {
            expect(old.equals(setAsideIn(player)), when + ": under " + stored.asideKey() + " is "
                    + setAsideIn(player));
        }
    }

    /** The file of a player who played here before there was a plugin. Fails if the join gives them anything else. */
    private static final class NeverHadACompanion extends OldFileCheck {
        NeverHadACompanion() {
            super(96, "old_file_with_no_companion_gets_one_kit", "A player's file from before the plugin, with nothing"
                    + " of ours in it: the companion comes with one kit, recorded in the same call, and with that kit"
                    + " at the next login; what the player has of their own is as it was");
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    aFileWith("the first join", container -> { }, OldFileChecks::hasNothingOfOurs,
                            () -> expectOneKit("the first join")),
                    cameWithABody(),
                    List.of(doIt(() -> expectTheirOwn("ticks on"))),
                    again(() -> expectOneKit("the next login")),
                    List.of(this::whatCame));
        }
    }

    /**
     * What a player's file is at the switch to the live record: the plugin ran with the shadow, by its own handlers,
     * and the companion carried something. That is lost, as at every log-out before the switch (section 7). Fails on a
     * shadow taken for a record.
     */
    private static final class LeftByTheShadow extends OldFileCheck {
        LeftByTheShadow() {
            super(97, "old_file_left_by_the_shadow_gets_one_kit", "A player's file as the plugin left it before the"
                    + " live record, with the shadow of what the companion carried: the first join with live records"
                    + " brings one kit and nothing of the shadow, which is gone; so does the next login, and what the"
                    + " player has of their own is as it was");
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    asANewPlayer(() -> startsAgainWith(RecordUse.SHADOW), this::hasThingsOfTheirOwn),
                    cameWithABody(),
                    List.of(doIt(() -> packIs(own))),
                    againAfter(() -> {
                        expectTheFile("the shadow's file", file -> !has(file, PlayerRecord.KEY)
                                && shadowItems(file) != null && own.equals(shadowItems(file).slots()));
                        startsAgainWith(RecordUse.LIVE);
                    }, () -> expectOneKit("the first live join")),
                    again(() -> expectOneKit("the next login")),
                    List.of(this::whatCame));
        }
    }

    /**
     * The shadow key by key as the first build wrote it, and a shadow that is no container at all. The page: a shadow
     * is deleted unread, so its form is of no matter. Fails if one that cannot be read stays or keeps the kit away.
     */
    private static final class OfTheFirstShadowBuild extends OldFileCheck {
        /** Written out here: the constant of today would follow a rename, and the files out there would not. */
        private static final NamespacedKey SHADOWS_KEY = new NamespacedKey("hallonia", "companion_trial");
        private static final Map<Integer, ItemStack> DIAMONDS = Map.of(5, new ItemStack(Material.DIAMOND, 3));

        OfTheFirstShadowBuild() {
            super(98, "old_file_of_the_first_shadow_build_gets_one_kit", "A player's file with the shadow as the first"
                    + " build that had one wrote it, and one with a shadow of no form we know: each time the companion"
                    + " comes with one kit and nothing of the shadow, which is gone, and what the player has of their"
                    + " own is as it was");
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    aFileWith("the first build's", container -> container.set(SHADOWS_KEY,
                                    PersistentDataType.TAG_CONTAINER, aRecord(container, 1,
                                            row(container, 5, itemOf(THIS_VERSION, "minecraft:diamond", 3)))),
                            OfTheFirstShadowBuild::hasTheDiamonds, () -> expectOneKitAndNoShadow("the first build's")),
                    again(() -> expectOneKitAndNoShadow("the first build's, the next login")),
                    aFileWith("of no form", container -> container.set(SHADOWS_KEY, PersistentDataType.STRING,
                                    "no container"),
                            file -> file.getPersistentDataContainer().has(SHADOWS_KEY, PersistentDataType.STRING),
                            () -> expectOneKitAndNoShadow("of no form")),
                    again(() -> expectOneKitAndNoShadow("of no form, the next login")),
                    List.of(this::whatCame));
        }

        private static boolean hasTheDiamonds(Player file) {
            Reading shadow = new PlayerRecord(SHADOWS_KEY).read(file.getPersistentDataContainer());
            return shadow.record() != null && DIAMONDS.equals(PlayerRecord.Items.of(shadow.record()).slots());
        }

        private void expectOneKitAndNoShadow(String when) {
            expectOneKit(when);
            expect(!has(self(), SHADOWS_KEY), when + ": there is still something under " + SHADOWS_KEY);
        }
    }

    /**
     * A whole file in the form of Minecraft 1.20.4, written from a recipe: an item then had a {@code Count} byte and a
     * {@code tag}, and the turtle's scute another id. No build of ours ran on a version that old: it is here because
     * only an upgrade can make these items of these bytes. One item has the present form and the number before this
     * version's, and one an id that nobody knows. The versions are mixed on purpose, one of each kind in one file: it
     * is no capture of a file that a server once wrote, and no server wrote such a mix. Fails if an older item is not
     * read, or if the unknown one's bytes are changed or lost.
     */
    private static final class OfAnOlderGameVersion extends OldFileCheck {
        /** Minecraft 1.20.4. */
        private static final int OLD = 3700;
        private static final int GONE_SLOT = 20;
        private final byte[] gone = oldItem("hallonia_gone:lamp", 1);

        OfAnOlderGameVersion() {
            super(99, "old_file_of_an_older_game_version_is_upgraded", "A player's file and a companion's record in the"
                    + " form of an older game version: the companion comes with no kit, each item upgraded and once in"
                    + " its slot, the hunger and the hurt as they were; the bytes of an item nobody knows are kept as"
                    + " they were, also at the next login, and what the player has of their own is there once");
        }

        /** An item as that version wrote it. */
        private static byte[] oldItem(String id, int amount, byte[]... tag) {
            byte[] noTag = {};
            return NbtRecipe.packed(NbtRecipe.number("DataVersion", OLD), NbtRecipe.text("id", id),
                    NbtRecipe.small("Count", amount), tag.length == 0 ? noTag : NbtRecipe.compound("tag", tag));
        }

        private static byte[] oldRow(int slot, byte[] item) {
            return NbtRecipe.row(NbtRecipe.number("hallonia:slot", slot), NbtRecipe.bytes("hallonia:item", item));
        }

        private byte[] oldFile() {
            byte[] pick = oldItem("minecraft:iron_pickaxe", 1, NbtRecipe.number("Damage", 30),
                    NbtRecipe.compound("display", NbtRecipe.text("Name", "{\"text\":\"an old pick\"}")));
            byte[] record = NbtRecipe.compound("hallonia:companion", NbtRecipe.number("hallonia:format", 1),
                    NbtRecipe.rows("hallonia:slots", oldRow(4, pick), oldRow(9, itemOf(THIS_VERSION - 1,
                            "minecraft:string", 5)), oldRow(17, oldItem("minecraft:scute", 7)),
                            oldRow(GONE_SLOT, gone)),
                    NbtRecipe.number("hallonia:food", JoinChecks.HUNGRY), NbtRecipe.decimal("hallonia:saturation", 0.0),
                    NbtRecipe.decimal("hallonia:health", JoinChecks.HURT));
            // The world the player was in: without it the server would put them in its first one.
            UUID world = floor.world().getUID();
            return NbtRecipe.packed(NbtRecipe.number("DataVersion", OLD),
                    NbtRecipe.large("WorldUUIDMost", world.getMostSignificantBits()),
                    NbtRecipe.large("WorldUUIDLeast", world.getLeastSignificantBits()),
                    NbtRecipe.text("Dimension", "minecraft:the_end"), NbtRecipe.real("Health", 20.0F),
                    NbtRecipe.number("XpLevel", LEVEL),
                    NbtRecipe.rows("Inventory", NbtRecipe.row(NbtRecipe.small("Slot", 0),
                            NbtRecipe.text("id", "minecraft:scute"), NbtRecipe.small("Count", 5))),
                    NbtRecipe.compound("BukkitValues", NbtRecipe.text(NOTE.toString(), KEPT), record));
        }

        private void writeTheOldFile() {
            try {
                Files.write(RealPlayer.ownFilesOf(login).getFirst(), oldFile());
            } catch (IOException unwritten) {
                throw new UncheckedIOException(unwritten);
            }
            theirs = new Own(Map.of(0, new ItemStack(Material.TURTLE_SCUTE, 5)), Map.of(), LEVEL, KEPT);
            expectTheFile("the old file", file -> has(file, PlayerRecord.KEY));
            expect(ItemBytes.read(gone).isEmpty(), "not staged: this server can read the item nobody knows");
        }

        private static Map<Integer, ItemStack> upgraded() {
            ItemStack pick = JoinChecks.named(Material.IRON_PICKAXE, "an old pick");
            pick.editMeta(Damageable.class, meta -> meta.setDamage(30));
            return new TreeMap<>(Map.of(4, pick, 9, new ItemStack(Material.STRING, 5),
                    17, new ItemStack(Material.TURTLE_SCUTE, 7)));
        }

        private void expectUpgraded(String when) {
            expect(self().getWorld().equals(floor.world()), when + ": not staged, the player is in "
                    + self().getWorld().getName());
            expectPack(when, upgraded());
            expectTheirOwn(when);
            expectKept(when, stored.read(self().getPersistentDataContainer()), upgraded(), GONE_SLOT, gone);
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    asANewPlayer(this::writeTheOldFile, () -> {
                        expectUpgraded("the first join");
                        expectState("the first join", JoinChecks.HUNGRY, JoinChecks.HURT);
                    }),
                    cameWithABody(),
                    again(() -> {
                        expectUpgraded("the next login");
                        Reading file = stored.read(fromItsFile().getPersistentDataContainer());
                        expectKept("the file", file, upgraded(), GONE_SLOT, gone);
                        expectAnUnreadRow(this, "the file", file, GONE_SLOT, gone);
                    }),
                    List.of(this::whatCame));
        }

        private void expectKept(String when, Reading read, Map<Integer, ItemStack> items, int slot, byte[] bytes) {
            expectItemsAndUnread(this, when, read, items, slot, bytes);
        }
    }

    /**
     * A join would make these items of the record, each in its slot, and find these bytes alone unreadable, with their
     * slot. In which list of the record they lie it does not say: {@link #expectAnUnreadRow} does.
     */
    private static void expectItemsAndUnread(OldFileCheck check, String when, Reading read,
                                             Map<Integer, ItemStack> items, int slot, byte[] bytes) {
        if (read.record() == null) {
            check.expect(false, when + ": the record is " + read.kind() + ", " + read.reason());
            return;
        }
        PlayerRecord.Items held = PlayerRecord.Items.of(read.record());
        check.expect(items.equals(held.slots()) && held.beside().isEmpty(), when + ": the record holds "
                + held.slots() + " and beside " + held.beside() + ", and should hold " + items);
        check.expect(held.unread().equals(List.of(new CompanionRecord.Unread(slot, bytes))), when
                + ": the unread rows are not the bytes as they were, but " + held.unread().size() + " rows");
    }

    /**
     * The record was written again since it was planted: the bytes have moved from {@code slots}, where the file had
     * them, to the one row of {@code unread} (section 5).
     */
    private static void expectAnUnreadRow(OldFileCheck check, String when, Reading read, int slot, byte[] bytes) {
        if (read.record() == null) {
            check.expect(false, when + ": the record is " + read.kind() + ", " + read.reason());
            return;
        }
        check.expect(read.record().unread().equals(List.of(new CompanionRecord.Unread(slot, bytes)))
                && !read.record().slots().containsKey(slot), when + ": the record has "
                + read.record().unread().size() + " rows of unread bytes (1), and in its slots are "
                + read.record().slots().keySet());
    }

    /**
     * The very next format, with rows of our shape and a key more in them, which is what raises the number (section 7).
     * Fails if it is read as ours, and on a kit.
     */
    private static final class OfANewerLayout extends OldFileCheck {
        private PersistentDataContainer planted;

        OfANewerLayout() {
            super(100, "old_file_of_a_newer_layout_comes_empty", "A player's file with a record of the next format,"
                    + " which this version does not know: the companion comes with an empty pack and no kit, the old"
                    + " record is set aside as it was and still so in the file of the next login, and what the player"
                    + " has of their own is as it was");
        }

        private void plant(PersistentDataContainer container) {
            PersistentDataContainer row = row(container, 4, itemOf(THIS_VERSION, "minecraft:diamond", 3));
            row.set(ours("key_of_a_newer_version"), PersistentDataType.INTEGER, 1);
            planted = aRecord(container, CompanionRecord.FORMAT + 1, row);
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, planted);
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    aFileWith("the first join", this::plant,
                            file -> planted.equals(recordIn(file.getPersistentDataContainer())), () -> {
                                expectNothingInThePack("the first join");
                                expectSetAside("the first join", planted, self());
                            }),
                    cameWithABody(),
                    again(() -> {
                        expectNothingInThePack("the next login");
                        expectSetAside("the next login", planted, self());
                        expectSetAside("the file", planted, fromItsFile());
                    }),
                    List.of(this::whatCame));
        }
    }

    /**
     * A record in the form we know, written by a newer version or on a newer game: a key at the top that we don't know,
     * which a writer leaves (section 7), and an item this server refuses (P12). Fails on either lost by a write.
     */
    private static final class WithPartsOfANewerVersion extends OldFileCheck {
        private static final NamespacedKey UNKNOWN = ours("key_of_a_newer_version");
        private static final int NEWER_SLOT = 5;
        private static final String NEWER_ID = "minecraft:string";
        private final byte[] newer = itemOf(THIS_VERSION + 100_000, NEWER_ID, 3);

        WithPartsOfANewerVersion() {
            super(101, "old_file_with_parts_of_a_newer_version_keeps_them", "A player's file with a record of the"
                    + " format we know, in it a key we don't know and an item of a newer game version: the companion"
                    + " comes with the other items, hungry and hurt as the record says, and no kit; the key and the"
                    + " item's bytes are kept as they were, also after the pack has changed and at the next login;"
                    + " what the player has of their own is as it was");
        }

        private void plant(PersistentDataContainer container) {
            PersistentDataContainer inside = aRecord(container, CompanionRecord.FORMAT,
                    row(container, 4, itemOf(THIS_VERSION, "minecraft:diamond", 3)), row(container, NEWER_SLOT, newer));
            inside.set(UNKNOWN, PersistentDataType.STRING, KEPT);
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, inside);
        }

        /** The item is refused for its version alone: the same recipe with this version's number is read. */
        private boolean isStaged(Player file) {
            return has(file, PlayerRecord.KEY) && ItemBytes.read(newer).isEmpty()
                    && ItemBytes.read(itemOf(THIS_VERSION, NEWER_ID, 3)).isPresent();
        }

        private void expectKept(String when, Player player, Map<Integer, ItemStack> items) {
            PersistentDataContainer container = player.getPersistentDataContainer();
            expectItemsAndUnread(this, when, stored.read(container), items, NEWER_SLOT, newer);
            expect(KEPT.equals(recordIn(container).get(UNKNOWN, PersistentDataType.STRING)), when
                    + ": the key we don't know is gone");
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> came = Map.of(4, new ItemStack(Material.DIAMOND, 3));
            Map<Integer, ItemStack> changed = Map.of(4, new ItemStack(Material.DIAMOND, 3),
                    11, new ItemStack(Material.BONE, 2));
            return oneAfterTheOther(
                    aFileWith("the first join", this::plant, this::isStaged, () -> {
                        expectPack("the first join", came);
                        expectState("the first join", FOOD, HEALTH);
                        expectKept("the first join", self(), came);
                        expectTheirOwn("the first join");
                    }),
                    cameWithABody(),
                    List.of(doIt(() -> packIs(changed))),
                    again(() -> {
                        expectPack("the next login", changed);
                        expectKept("the next login", self(), changed);
                        Player file = fromItsFile();
                        expectKept("the file", file, changed);
                        expectAnUnreadRow(this, "the file", stored.read(file.getPersistentDataContainer()),
                                NEWER_SLOT, newer);
                        expectTheirOwn("the next login");
                    }),
                    List.of(this::whatCame));
        }
    }

    /**
     * One item of the record that this server refuses (P12) beside one it reads: the companion comes with the readable
     * one, the owner is told once after the welcome, in the companion's words, and the log has one warning; the bytes
     * are in the file after the quit as they were; the next login is told once again. A record with every item
     * readable brings neither line. Fails if the owner's line or the log's warning is not sent, is sent twice, or if
     * either comes with nothing unread.
     */
    private static final class AnUnreadableItemIsKeptAndTold extends OldFileCheck {
        private static final int NEWER_SLOT = 5;
        private static final String NEWER_ID = "minecraft:string";
        private final byte[] newer = itemOf(THIS_VERSION + 100_000, NEWER_ID, 3);
        private long warnedBefore;

        AnUnreadableItemIsKeptAndTold() {
            super(150, "join_an_unreadable_item_is_kept_and_told", "A record with one item this server cannot read and"
                    + " one it can: the companion comes with the readable one, the owner is told once after the"
                    + " welcome and the log has one warning, the bytes are in the file after the quit as they were,"
                    + " and the next login is told once again; a record with every item readable brings no line");
        }

        private void plant(PersistentDataContainer container) {
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, aRecord(container,
                    CompanionRecord.FORMAT, row(container, 4, itemOf(THIS_VERSION, "minecraft:diamond", 3)),
                    row(container, NEWER_SLOT, newer)));
        }

        private void plantEveryItemReadable(PersistentDataContainer container) {
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, aRecord(container,
                    CompanionRecord.FORMAT, row(container, 4, itemOf(THIS_VERSION, "minecraft:diamond", 3)),
                    row(container, 11, itemOf(THIS_VERSION, "minecraft:bone", 2))));
        }

        private boolean isStaged(Player file) {
            return has(file, PlayerRecord.KEY) && ItemBytes.read(newer).isEmpty()
                    && ItemBytes.read(itemOf(THIS_VERSION, NEWER_ID, 3)).isPresent();
        }

        private long warnings() {
            String words = JoinLines.unreadItemsForTheLog(1, "owner " + self().getUniqueId());
            return lines.stream().filter(words::equals).count();
        }

        /** After the welcome, the owner was told the line this many times; the log has this many warnings more. */
        private void expectToldAndWarned(String when, int told, int warned) {
            List<String> heard = player.told();
            String welcome = JoinLines.welcome(DemoMode.COMPANION_NAME, CompanionCommand.HELP);
            String line = JoinLines.cannotReadSomeOfWhatTheyCarry(1);
            expect(heard.stream().filter(line::equals).count() == told, when + ": the owner should be told " + told
                    + " times, and was told " + heard);
            expect(heard.contains(welcome) && (told == 0 || heard.indexOf(welcome) < heard.indexOf(line)),
                    when + ": the welcome is missing or not first: " + heard);
            expect(warnings() == warnedBefore + warned, when + ": the log has " + (warnings() - warnedBefore)
                    + " warnings more, and should have " + warned);
            warnedBefore = warnings();
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> came = Map.of(4, new ItemStack(Material.DIAMOND, 3));
            Map<Integer, ItemStack> readable = Map.of(4, new ItemStack(Material.DIAMOND, 3),
                    11, new ItemStack(Material.BONE, 2));
            return oneAfterTheOther(
                    aFileWith("the first join", this::plant, this::isStaged, () -> {
                        expectPack("the first join", came);
                        expectItemsAndUnread(this, "the first join", stored.read(self().getPersistentDataContainer()),
                                came, NEWER_SLOT, newer);
                    }),
                    cameWithABody(),
                    List.of(ticks(3), doIt(() -> expectToldAndWarned("the first join", 1, 1))),
                    again(() -> {
                        Player file = fromItsFile();
                        expectItemsAndUnread(this, "the file", stored.read(file.getPersistentDataContainer()), came,
                                NEWER_SLOT, newer);
                        expectAnUnreadRow(this, "the file", stored.read(file.getPersistentDataContainer()),
                                NEWER_SLOT, newer);
                        expectPack("the next login", came);
                    }),
                    List.of(ticks(3), doIt(() -> expectToldAndWarned("the next login", 1, 1))),
                    List.of(doIt(() -> atTheQuit(this::plantEveryItemReadable))),
                    again(() -> expectPack("every item readable", readable)),
                    List.of(ticks(3), doIt(() -> expectToldAndWarned("every item readable", 0, 0))),
                    List.of(this::whatCame));
        }
    }

    /**
     * Which old bytes are kept, and which are gone for good (section 5, "set aside once"): one backup, the latest. A
     * second record that cannot be read takes the place of the first one's bytes; a value that is no container can't be
     * set aside and is dropped, and the backup of before stays. The log says each. What is shown of the first one's
     * bytes is that no container at the top of the player's plugin data is equal to them any more, not that no part of
     * them is anywhere in the file. That a throw while they are set aside drops them too is not shown: nothing between
     * this and the game can be made to throw there. Fails if the page's rule or the log's word for it changes.
     */
    private static final class SetAsideTwice extends OldFileCheck {
        private PersistentDataContainer first;
        private PersistentDataContainer second;
        private int linesBefore;

        SetAsideTwice() {
            super(102, "old_file_set_aside_twice_keeps_the_latest", "A second record that cannot be read, at a later"
                    + " login: its bytes are set aside in place of the first one's, and no container at the top of the"
                    + " player's plugin data is equal to those any more; one that is no container is dropped and the"
                    + " backup before it stays; the log says each, and each time the companion comes with an empty pack"
                    + " and no kit");
        }

        private PersistentDataContainer plant(PersistentDataContainer container, int format, String item) {
            PersistentDataContainer inside = aRecord(container, format,
                    row(container, 4, itemOf(THIS_VERSION, item, 3)));
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, inside);
            return inside;
        }

        /** The one line of this login's log says this of the old bytes. */
        private void expectTheLogSays(String when, String words) {
            List<String> said = lines.subList(linesBefore, lines.size()).stream()
                    .filter(line -> line.contains("cannot be read")).toList();
            expect(said.size() == 1 && said.getFirst().contains(words), when + ": the log should say once '" + words
                    + "', and says " + said);
        }

        /** Whether a container under any key at the top of the player's plugin data is equal to this one. */
        private boolean isUnderAnyKey(PersistentDataContainer old, Player player) {
            PersistentDataContainer container = player.getPersistentDataContainer();
            return container.getKeys().stream().anyMatch(key -> container.has(key, PersistentDataType.TAG_CONTAINER)
                    && old.equals(container.get(key, PersistentDataType.TAG_CONTAINER)));
        }

        /** The next quit leaves this in the player's file, and the login after it finds that. */
        private List<Step> againWith(Consumer<PersistentDataContainer> put, Predicate<Player> isStaged, String when,
                                     Runnable look) {
            return oneAfterTheOther(
                    List.of(doIt(() -> atTheQuit(put))),
                    againAfter(() -> {
                        expectTheFile(when, isStaged);
                        linesBefore = lines.size();
                    }, look));
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    aFileWith("the first", container -> first = plant(container, CompanionRecord.FORMAT + 1,
                                    "minecraft:diamond"),
                            file -> first.equals(recordIn(file.getPersistentDataContainer())), () -> {
                                expectNothingInThePack("the first");
                                expectSetAside("the first", first, self());
                            }),
                    againWith(container -> second = plant(container, CompanionRecord.FORMAT + 2,
                                    "minecraft:gold_ingot"),
                            file -> second.equals(recordIn(file.getPersistentDataContainer()))
                                    && first.equals(setAsideIn(file)), "the second", () -> {
                                expectNothingInThePack("the second");
                                expectSetAside("the second", second, self());
                                expect(!isUnderAnyKey(first, self()), "the second: the first one's bytes are still"
                                        + " under a key");
                                expectTheLogSays("the second", "replacing an earlier one set aside");
                            }),
                    againWith(container -> container.set(PlayerRecord.KEY, PersistentDataType.STRING, "no container"),
                            file -> file.getPersistentDataContainer().has(PlayerRecord.KEY, PersistentDataType.STRING),
                            "no container", () -> {
                                expectNothingInThePack("no container");
                                expectSetAside("no container", second, self());
                                expectTheLogSays("no container", "dropped: the key held something that is not a"
                                        + " container");
                            }),
                    List.of(this::whatCame));
        }
    }

    /**
     * The way back and forth again (sections 7 and 10.2): the record stays as it was while the plugin runs with the
     * shadow, out of reach of everybody, so nothing of it can have moved meanwhile. The player takes the bread out of
     * that time's kit and puts emeralds in, by clicks: the bread is theirs, and the emeralds are lost with that
     * companion, as the page says. Fails if anything reads, changes or deletes the record while it is off.
     */
    private static final class OffAndOnAgain extends OldFileCheck {
        /** In the pack's window: the pack's first slot, where the kit's bread is. */
        private static final int BREAD_RAW = 0;
        private PersistentDataContainer whenSwitchedOff;

        OffAndOnAgain() {
            super(103, "record_off_and_on_again_brings_the_pack_once", "Live records, then the plugin with the shadow"
                    + " while the player joins, moves items by clicks and leaves, then live records again: the pack is"
                    + " as it was when they were switched off, each item once in pack, inventory and on the ground; the"
                    + " record was not touched meanwhile, what the companion carried meanwhile is gone, and what the"
                    + " player has of their own is as they left it");
        }

        private boolean recordIsAsItWas(Player player) {
            return whenSwitchedOff.equals(recordIn(player.getPersistentDataContainer()));
        }

        private void movesItemsByClicks() {
            player.clickNow(BREAD_RAW, 0, "QUICK_MOVE");
            player.clickNow(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE");
            Map<Material, Integer> owners = inInventory(self());
            expect(owners.getOrDefault(Material.BREAD, 0) == 8 && !owners.containsKey(Material.EMERALD)
                    && inPack().getOrDefault(Material.EMERALD, 0) == 2 && !inPack().containsKey(Material.BREAD),
                    "off: not staged, the clicks left the owner " + owners + " and the pack " + inPack());
            theirs = Own.of(self());
        }

        private void expectEachOnce(String when, Map<Integer, ItemStack> own) {
            expectPack(when, own);
            expectState(when, JoinChecks.HUNGRY, JoinChecks.HURT);
            expectRecord(when, own);
            expectTheirOwn(when);
            expect(!has(self(), PlayerRecord.TRIAL), when + ": the shadow is still there");
            Map<Material, Integer> once = ShadowRecordChecks.plus(ShadowRecordChecks.tally(own.values()),
                    ShadowRecordChecks.tally(theirs.carried().values()));
            expect(once.equals(everything()), when + ": in all there is " + everything() + ", and should be " + once);
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        hasThingsOfTheirOwn();
                        packIs(own);
                        isHungryAndHurt();
                    })),
                    againAfter(() -> {
                        Player file = fromItsFile();
                        whenSwitchedOff = recordIn(file.getPersistentDataContainer());
                        Reading read = stored.read(file.getPersistentDataContainer());
                        expect(read.record() != null && own.equals(PlayerRecord.Items.of(read.record()).slots()),
                                "not staged: the record at the switch is " + read.kind());
                        startsAgainWith(RecordUse.SHADOW);
                    }, () -> {
                        expectPack("off", JoinChecks.theKit());
                        expectTheirOwn("off");
                    }),
                    cameWithABody(),
                    List.of(doIt(() -> self().openInventory(packInventory())), until(this::shadowIsPack),
                            doIt(this::movesItemsByClicks)),
                    againAfter(() -> {
                        expectTheFile("off", file -> inShadow(file).getOrDefault(Material.EMERALD, 0) == 2);
                        expect(recordIsAsItWas(fromItsFile()), "the record was touched while it was off");
                        startsAgainWith(RecordUse.LIVE);
                    }, () -> expectEachOnce("on again", own)),
                    again(() -> expectEachOnce("the next login", own)),
                    List.of(this::whatCame));
        }
    }
}
