package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import com.mojang.authlib.GameProfile;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.KeptCondition;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Standing;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Checks of a companion's pack. Its owners are players on no list, whose right click is the game's own
 * ({@code Player#interactOn}, NeoForge's event included) and whose clicks in the screen are the menu's own. No client
 * is there, so what a screen looks like is not judged. Slots are written as numbers, as Paper's pack has them.
 */
final class PackChecks {
    private static final int HELMET = 36;
    private static final int CHESTPLATE = 37;
    private static final int BOOTS = 39;
    private static final int MAIN_HAND = 40;
    private static final int OFF_HAND = 41;
    private static final int FILLER = 42;
    private static final String STORED_PACK = "hallonia_spike:companion_pack";
    private static final String TOLD_OF_AN_UNREADABLE_PACK = "[Ranger's saved pack can't be read: it is not in a form"
            + " this version of the server knows. That isn't supported, so they came with an empty pack.]";
    /** The player's own 36 slots follow the pack's 45 in the screen, their hotbar last. */
    private static final int HOTBAR = 45 + 27;
    /** Their off hand in their inventory, and the button of the key that swaps with it. */
    private static final int OFF_HAND_KEY = 40;
    private static final Map<Integer, String> NEW_PACK = Map.of(0, "8 bread", HELMET, "1 iron_helmet",
            CHESTPLATE, "1 iron_chestplate", 38, "1 iron_leggings", BOOTS, "1 iron_boots", MAIN_HAND, "1 iron_sword",
            OFF_HAND, "1 shield");

    private PackChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new OfANewCompanion(held), new OpensForItsOwnerAlone(held), new WornSlots(held),
                new PutsAWrongPieceRight(held), new TakesNothingTooHeavy(held),
                new LosesNothingOfALargeStack(held), new ATotemIsUsedUp(held), new OverItsDeath(held),
                new OverItsOwnersDeath(held), new OverARestart(held), new WithoutAnUnwritablePiece(held),
                new OfAnUnreadableRecord(held), new TellsAnOwnerWhoIsBack(held));
    }

    /** A player on no list. NeoForge's fake player opens no screen; this one keeps it open, as a real one does. */
    static final class PackPlayer extends FakePlayer {
        private final List<String> told = new ArrayList<>();
        private String title = "";

        PackPlayer(ServerLevel level, UUID id) {
            super(level, new GameProfile(id, "PackCheckOwner"));
        }

        @Override
        public OptionalInt openMenu(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> extraData) {
            containerMenu = provider.createMenu(1, getInventory(), this);
            title = provider.getDisplayName().getString();
            return OptionalInt.of(1);
        }

        @Override
        public void sendSystemMessage(Component line, boolean overlay) {
            told.add(line.getString());
        }

        /** The lines they were told, in order. */
        List<String> told() {
            return List.copyOf(told);
        }

        boolean hasAScreen() {
            return containerMenu != inventoryMenu;
        }

        CompanionPack pack() {
            return getData(CompanionPack.ON_ITS_OWNER);
        }

        void rightClicks(MannequinBody body, InteractionHand hand) {
            interactOn(body.mannequin(), hand, Vec3.ZERO);
        }

        void clicks(int slot, ContainerInput how) {
            clicks(slot, 0, how);
        }

        void clicks(int slot, int button, ContainerInput how) {
            containerMenu.clicked(slot, button, how, this);
        }

        String cursorAfterClicking(int slot, Item item) {
            return cursorAfterClicking(slot, new ItemStack(item));
        }

        /** What one click with this stack on the cursor leaves there; the cursor is then empty again. */
        String cursorAfterClicking(int slot, ItemStack stack) {
            containerMenu.setCarried(stack);
            clicks(slot, ContainerInput.PICKUP);
            String left = named(containerMenu.getCarried());
            containerMenu.setCarried(ItemStack.EMPTY);
            return left;
        }

        /** The game's own packets of a left drag over these slots: it starts, reaches each, and ends. */
        String cursorAfterDragging(ItemStack stack, List<Integer> slots) {
            containerMenu.setCarried(stack);
            clicks(-999, AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT);
            slots.forEach(slot ->
                    clicks(slot, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT));
            clicks(-999, AbstractContainerMenu.getQuickcraftMask(2, 0), ContainerInput.QUICK_CRAFT);
            String left = named(containerMenu.getCarried());
            containerMenu.setCarried(ItemStack.EMPTY);
            return left;
        }

        /** As the game writes a player's file. */
        CompoundTag saved() {
            return saved(ProblemReporter.DISCARDING);
        }

        /** As {@link #saved()}; what the game would log of it goes to {@code problems}. */
        CompoundTag saved(ProblemReporter problems) {
            TagValueOutput file = TagValueOutput.createWithContext(problems, registryAccess());
            saveWithoutId(file);
            return file.buildResult();
        }

        /** How many of this item they and their companion have, the cursor counted. */
        int count(Item item) {
            ItemStack carried = containerMenu.getCarried();
            return getInventory().countItem(item) + pack().countItem(item)
                    + (carried.is(item) ? carried.getCount() : 0);
        }
    }

    static String named(ItemStack stack) {
        return stack.isEmpty() ? "nothing"
                : stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    /** One with 600,000 bytes on it that no compression makes smaller, the same for the same seed. */
    static ItemStack heavy(Item item, long seed) {
        byte[] noise = new byte[600_000];
        new Random(seed).nextBytes(noise);
        CompoundTag written = new CompoundTag();
        written.putByteArray("noise", noise);
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(written));
        return stack;
    }

    /** What lies where, the empty slots left out. */
    private static Map<Integer, String> itemsIn(Container container) {
        Map<Integer, String> items = new TreeMap<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (!container.getItem(slot).isEmpty()) {
                items.put(slot, named(container.getItem(slot)));
            }
        }
        return items;
    }

    /** A session whose companions have packs: nothing dresses a body but its pack. */
    abstract static class Packed extends SessionCheck {
        final UUID id = idOf(id());
        CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        PackPlayer player;
        CompanionPacks packs;

        Packed(HeldBodies held) {
            super(held);
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        final CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session(MinecraftServer server) {
            packs = new CompanionPacks(NAME, lines::add);
            hears(EventPriority.NORMAL, PlayerInteractEvent.EntityInteract.class, packs::onRightClick);
            hears(EventPriority.NORMAL, VanillaGameEvent.class, packs::onPutOn);
            return session(server, new LevelGround(server), packs);
        }

        @Override
        final Consumer<MannequinBody> onBodyMade() {
            return body -> {
            };
        }

        /** The check's one player joins, with a companion whose pack is the one on the player. */
        final CheckOwner joins(Arena arena) {
            session = session(arena.level.getServer());
            player = new PackPlayer(arena.level, id);
            return joins(arena, id, player, 0);
        }

        /** As {@link #joins(Arena)}, with nothing in the pack, and its screen open. */
        final void opensAnEmptyPack(Arena arena) {
            session = session(arena.level.getServer());
            player = joinsWithAnEmptyPack(arena, id, 0);
            opens();
        }

        /** The player who joined the session under way, with nothing in the pack. */
        final PackPlayer joinsWithAnEmptyPack(Arena arena, UUID who, double dz) {
            PackPlayer as = new PackPlayer(arena.level, who);
            as.pack().clearContent();
            joins(arena, who, as, dz);
            return as;
        }

        final CheckOwner joins(Arena arena, UUID who, PackPlayer as, double dz) {
            CheckOwner owner = ownerAt(arena, 0, dz);
            owner.has(as.pack());
            session.joined(who, owner);
            return owner;
        }

        /** A player of the same owner, as the game reads them from this file. */
        final PackPlayer readFrom(CompoundTag file, Arena arena) {
            PackPlayer read = new PackPlayer(arena.level, id);
            read.load(TagValueInput.create(ProblemReporter.DISCARDING, arena.level.registryAccess(), file));
            return read;
        }

        /** A file as the game writes it, with this in the place of its stored pack. */
        final CompoundTag fileWith(Tag record, Arena arena) {
            PackPlayer before = new PackPlayer(arena.level, id);
            before.pack();
            CompoundTag file = before.saved();
            attachmentsIn(file).put(STORED_PACK, record.copy());
            return file;
        }

        /** The lines, of the log and to owners, of two ticks of telling what could not be read. */
        final List<String> linesOfTwoTicks() {
            int before = lines.size();
            packs.tellWhatCouldNotBeRead();
            packs.tellWhatCouldNotBeRead();
            return List.copyOf(lines.subList(before, lines.size()));
        }

        /** What this owner is told of what could not be read, in two ticks. */
        final String toldOfWhatCouldNotBeRead(CheckOwner owner) {
            int before = owner.told().size();
            linesOfTwoTicks();
            return owner.told().subList(before, owner.told().size()).toString();
        }

        final void opens() {
            player.rightClicks(made.getLast(), InteractionHand.MAIN_HAND);
            if (!player.hasAScreen()) {
                answers.cannotStage("no screen opened at the owner's click");
            }
        }

        final void recordItems(String whose, Container container, Map<Integer, String> expected) {
            Map<Integer, String> items = itemsIn(container);
            answers.record(fmt("%s: %s (%s)", whose, items, new TreeMap<>(expected)), items.equals(expected));
        }

        final void record(String what, String seen, String expected) {
            answers.record(fmt("%s: %s (%s)", what, seen, expected), seen.equals(expected));
        }

        final String worn(EquipmentSlot slot) {
            return named(made.getLast().mannequin().getItemBySlot(slot));
        }
    }

    private static CompoundTag attachmentsIn(CompoundTag file) {
        return file.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY);
    }

    static CompoundTag packIn(CompoundTag file) {
        return attachmentsIn(file).getCompoundOrEmpty(STORED_PACK);
    }

    private static CompoundTag storedItem(int slot, String id, int count) {
        CompoundTag stored = new CompoundTag();
        stored.putByte("Slot", (byte) slot);
        stored.putString("id", id);
        stored.putInt("count", count);
        return stored;
    }

    private static final class OfANewCompanion extends Packed {
        OfANewCompanion(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_of_a_new_companion";
        }

        @Override
        public String claim() {
            return "A new companion's pack holds the iron kit and 8 bread, its body wears the kit from it, and a helmet"
                    + " its owner takes out comes off its head and is theirs, once";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                return takesTheHelmet(arena);
            }
            session.tick();
            if (!worn(EquipmentSlot.HEAD).equals("nothing")) {
                return null;
            }
            recordItems("the player", player.getInventory(), Map.of(8, "1 iron_helmet"));
            record("helmets in all", "" + player.count(Items.IRON_HELMET), "1");
            return finish(arena.level);
        }

        private Outcome takesTheHelmet(Arena arena) {
            joins(arena);
            recordItems("the pack", player.pack(), NEW_PACK);
            for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                    EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND)) {
                record("on the body's " + slot, worn(slot), NEW_PACK.get(switch (slot) {
                    case HEAD -> HELMET;
                    case CHEST -> CHESTPLATE;
                    case LEGS -> 38;
                    case FEET -> BOOTS;
                    case MAINHAND -> MAIN_HAND;
                    default -> 41;
                }));
            }
            opens();
            if (!answers.staged()) {
                return finish(arena.level);
            }
            player.clicks(HELMET, ContainerInput.QUICK_MOVE);
            return null;
        }
    }

    private static final class OpensForItsOwnerAlone extends Packed {
        OpensForItsOwnerAlone(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_opens_for_its_owner_alone";
        }

        @Override
        public String claim() {
            return "Two players click one companion in the same tick: its owner gets its pack, the other nothing. Each"
                    + " then has their own companion's pack open at once, and what one puts in is in theirs alone";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            joins(arena);
            MannequinBody theirs = made.getLast();
            UUID otherId = idOf(id() + " other");
            PackPlayer other = new PackPlayer(arena.level, otherId);
            joins(arena, otherId, other, 4);
            MannequinBody others = made.getLast();
            player.rightClicks(theirs, InteractionHand.OFF_HAND);
            record("a screen at the owner's off hand", yesNo(player.hasAScreen()), "no");
            player.setShiftKeyDown(true);
            player.rightClicks(theirs, InteractionHand.MAIN_HAND);
            record("a screen at the sneaking owner's click", yesNo(player.hasAScreen()), "no");
            player.setShiftKeyDown(false);
            other.rightClicks(theirs, InteractionHand.MAIN_HAND);
            player.rightClicks(theirs, InteractionHand.MAIN_HAND);
            record("a screen for the other", yesNo(other.hasAScreen()), "no");
            record("the owner's screen", player.title, "Ranger's pack");
            other.rightClicks(others, InteractionHand.MAIN_HAND);
            record("the other's own screen", other.title, "Ranger's pack");
            if (player.hasAScreen() && other.hasAScreen()) {
                record("the owner's cursor", player.cursorAfterClicking(9, Items.DIAMOND), "nothing");
                record("the other's cursor", other.cursorAfterClicking(9, Items.EMERALD), "nothing");
            }
            record("in the owner's", named(player.pack().getItem(9)), "1 diamond");
            record("in the other's", named(other.pack().getItem(9)), "1 emerald");
            return finish(arena.level);
        }
    }

    private static final class WornSlots extends Packed {
        WornSlots(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_worn_slots_take_what_is_worn_there";
        }

        @Override
        public String claim() {
            return "An empty helmet slot refuses boots and takes a helmet; a shift-clicked chestplate goes on, and a"
                    + " second one into the pack; either hand takes anything; the off-hand key, a drag and a"
                    + " double click work as in a chest; and no click moves or copies a marker";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            opensAnEmptyPack(arena);
            if (!answers.staged()) {
                return finish(arena.level);
            }
            AbstractContainerMenu screen = player.containerMenu;
            record("shown in the empty helmet slot", screen.getSlot(HELMET).getItem().getHoverName().getString(),
                    "Helmet (empty)");
            for (int marker : List.of(HELMET, FILLER, 44)) {
                for (ContainerInput how : List.of(ContainerInput.PICKUP, ContainerInput.QUICK_MOVE,
                        ContainerInput.SWAP, ContainerInput.THROW)) {
                    player.clicks(marker, how);
                }
            }
            record("on the cursor after clicks on markers", named(screen.getCarried()), "nothing");
            recordItems("the player after them", player.getInventory(), Map.of());
            record("boots on the helmet slot stay on the cursor",
                    player.cursorAfterClicking(HELMET, Items.IRON_BOOTS), "1 iron_boots");
            record("bread on a filler stays on the cursor",
                    player.cursorAfterClicking(FILLER, Items.BREAD), "1 bread");
            record("the cursor after a helmet there",
                    player.cursorAfterClicking(HELMET, Items.IRON_HELMET), "nothing");
            record("the cursor after bread on the main hand", player.cursorAfterClicking(MAIN_HAND, Items.BREAD),
                    "nothing");
            player.getInventory().setItem(0, new ItemStack(Items.IRON_CHESTPLATE));
            player.getInventory().setItem(1, new ItemStack(Items.DIAMOND_CHESTPLATE));
            player.clicks(HOTBAR, ContainerInput.QUICK_MOVE);
            player.clicks(HOTBAR + 1, ContainerInput.QUICK_MOVE);
            recordItems("the pack", player.pack(), Map.of(0, "1 diamond_chestplate", HELMET, "1 iron_helmet",
                    CHESTPLATE, "1 iron_chestplate", MAIN_HAND, "1 bread"));
            keyDragAndDoubleClick(screen);
            recordItems("the pack at the end", player.pack(), Map.of(0, "1 diamond_chestplate", 10, "2 gravel",
                    11, "2 gravel", HELMET, "1 iron_helmet", CHESTPLATE, "1 iron_chestplate", OFF_HAND, "1 dirt"));
            recordItems("the player at the end", player.getInventory(), Map.of());
            return finish(arena.level);
        }

        private void keyDragAndDoubleClick(AbstractContainerMenu screen) {
            record("the cursor after dirt on the off hand", player.cursorAfterClicking(OFF_HAND, Items.DIRT),
                    "nothing");
            player.getInventory().setItem(OFF_HAND_KEY, new ItemStack(Items.BREAD, 3));
            player.clicks(9, OFF_HAND_KEY, ContainerInput.SWAP);
            record("in the pack after the off-hand key", named(player.pack().getItem(9)), "3 bread");
            record("the cursor after 5 gravel dragged over two slots",
                    player.cursorAfterDragging(new ItemStack(Items.GRAVEL, 5), List.of(10, 11)), "1 gravel");
            player.clicks(9, ContainerInput.PICKUP);
            player.clicks(9, ContainerInput.PICKUP_ALL);
            record("the cursor after a double click on 3 bread, 1 in the main hand", named(screen.getCarried()),
                    "4 bread");
            screen.setCarried(screen.getSlot(FILLER).getItem().copy());
            player.clicks(9, ContainerInput.PICKUP_ALL);
            record("a marker's look-alike on the cursor after a double click", named(screen.getCarried()),
                    "1 gray_stained_glass_pane");
            screen.setCarried(ItemStack.EMPTY);
        }
    }

    /** Paper's rule for a taken slot: {@code CompanionPack.tidy} there, and its check {@code pack_worn_row}. */
    private static final class PutsAWrongPieceRight extends Packed {
        PutsAWrongPieceRight(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_puts_a_wrong_piece_right";
        }

        @Override
        public String claim() {
            return "Boots put on a worn helmet take its place on the cursor and go to their own free slot; dirt put on"
                    + " a worn chestplate goes into the pack, and to its owner if the pack is full; nothing is lost";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            opensAnEmptyPack(arena);
            if (!answers.staged()) {
                return finish(arena.level);
            }
            CompanionPack pack = player.pack();
            pack.setItem(HELMET, new ItemStack(Items.IRON_HELMET));
            pack.setItem(CHESTPLATE, new ItemStack(Items.IRON_CHESTPLATE));
            record("the cursor after boots on a worn helmet",
                    player.cursorAfterClicking(HELMET, Items.IRON_BOOTS), "1 iron_helmet");
            record("the cursor after dirt on a worn chestplate",
                    player.cursorAfterClicking(CHESTPLATE, Items.DIRT), "1 iron_chestplate");
            recordItems("the pack", pack, Map.of(0, "1 dirt", BOOTS, "1 iron_boots"));
            for (int slot = 0; slot < HELMET; slot++) {
                pack.setItem(slot, new ItemStack(Items.IRON_SWORD));
            }
            record("the cursor after gravel on worn boots, the pack full",
                    player.cursorAfterClicking(BOOTS, Items.GRAVEL), "1 iron_boots");
            record("in the boots slot then", named(pack.getItem(BOOTS)), "nothing");
            recordItems("the player then", player.getInventory(), Map.of(0, "1 gravel"));
            return finish(arena.level);
        }
    }

    /** The bound is Paper's: 1,048,576 bytes for the whole pack, each stack counted as its compressed bytes. */
    private static final class TakesNothingTooHeavy extends Packed {
        private static final String REFUSED =
                "paper is too heavy to keep safely in the pack, so it is not taken in.";

        TakesNothingTooHeavy(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_takes_nothing_too_heavy";
        }

        @Override
        public String claim() {
            return "Of two things of 600,000 bytes each the pack takes one; the second is refused at a click, a"
                    + " shift-click, a number key and a drag, each told to its owner, and stays where it was; bread"
                    + " still goes in, and the first comes out";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            opensAnEmptyPack(arena);
            if (!answers.staged()) {
                return finish(arena.level);
            }
            record("the cursor after the first", player.cursorAfterClicking(0, heavy(1)), "nothing");
            record("the cursor after the second", player.cursorAfterClicking(1, heavy(2)), "1 paper");
            player.getInventory().setItem(0, heavy(2));
            player.clicks(HOTBAR, ContainerInput.QUICK_MOVE);
            player.clicks(1, ContainerInput.SWAP);
            recordItems("the player after a shift-click and a number key", player.getInventory(),
                    Map.of(0, "1 paper"));
            record("the cursor after a drag over two slots",
                    player.cursorAfterDragging(heavy(2).copyWithCount(2), List.of(3, 4)), "2 paper");
            record("the cursor after bread", player.cursorAfterClicking(2, Items.BREAD), "nothing");
            recordItems("the pack", player.pack(), Map.of(0, "1 paper", 2, "1 bread"));
            record("told", player.told.toString(), List.of(REFUSED, REFUSED, REFUSED, REFUSED).toString());
            player.getInventory().clearContent();
            player.clicks(0, ContainerInput.QUICK_MOVE);
            recordItems("the pack once the first is taken out", player.pack(), Map.of(2, "1 bread"));
            return finish(arena.level);
        }

        private static ItemStack heavy(long seed) {
            return PackChecks.heavy(Items.PAPER, seed);
        }
    }

    private static final class LosesNothingOfALargeStack extends Packed {
        LosesNothingOfALargeStack(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_loses_nothing_of_a_stack_over_its_most";
        }

        @Override
        public String claim() {
            return "Of 20 ender pearls put in a hand 16 go in and 4 stay on the cursor; of 3 helmets shift-clicked in"
                    + " one stack one goes on and two into the pack; 80 dirt in the file are 80 once read and saved";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            opensAnEmptyPack(arena);
            if (!answers.staged()) {
                return finish(arena.level);
            }
            record("the cursor after 20 ender pearls on the main hand",
                    player.cursorAfterClicking(MAIN_HAND, new ItemStack(Items.ENDER_PEARL, 20)), "4 ender_pearl");
            player.getInventory().setItem(0, new ItemStack(Items.IRON_HELMET, 3));
            player.clicks(HOTBAR, ContainerInput.QUICK_MOVE);
            recordItems("the player after a shift-click", player.getInventory(), Map.of());
            Map<Integer, String> expected = new TreeMap<>(Map.of(0, "1 iron_helmet", 1, "1 iron_helmet",
                    HELMET, "1 iron_helmet", MAIN_HAND, "16 ender_pearl"));
            recordItems("the pack after it", player.pack(), expected);
            CompoundTag file = player.saved();
            packIn(file).getListOrEmpty("items").add(storedItem(5, "minecraft:dirt", 80));
            expected.put(5, "80 dirt");
            PackPlayer read = readFrom(file, arena);
            recordItems("the pack read", read.pack(), expected);
            recordItems("the pack saved and read again", readFrom(read.saved(), arena).pack(), expected);
            return finish(arena.level);
        }
    }

    /** The game looks for a totem in the main hand first, and takes one off the stack the body holds. */
    private static final class ATotemIsUsedUp extends Packed {
        private static final String TOTEM = "1 totem_of_undying";

        ATotemIsUsedUp(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_totem_is_used_up";
        }

        @Override
        public String claim() {
            return "A companion with a totem in each hand survives two deadly hits and dies of the third: each totem is"
                    + " gone from the pack at once and stays gone. Bread taken from its hand is gone from the pack too;"
                    + " wear of its helmet is not the pack's";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            session = session(arena.level.getServer());
            player = new PackPlayer(arena.level, id);
            CompanionPack pack = player.pack();
            pack.clearContent();
            pack.setItem(MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            pack.setItem(OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            joins(arena, id, player, 0);
            Mannequin body = made.getLast().mannequin();
            record("in its hands", worn(EquipmentSlot.MAINHAND) + ", " + worn(EquipmentSlot.OFFHAND),
                    TOTEM + ", " + TOTEM);

            survives(arena, body, "the first hit", Map.of(OFF_HAND, TOTEM));
            survives(arena, body, "the second", Map.of());

            pack.setItem(MAIN_HAND, new ItemStack(Items.BREAD, 3));
            pack.setItem(HELMET, new ItemStack(Items.IRON_HELMET));
            session.tick();
            body.getItemBySlot(EquipmentSlot.MAINHAND).shrink(1);
            body.getItemBySlot(EquipmentSlot.HEAD).setDamageValue(50);
            session.tick();
            recordItems("the pack once one bread was taken", pack, Map.of(HELMET, "1 iron_helmet",
                    MAIN_HAND, "2 bread"));
            record("in its main hand", worn(EquipmentSlot.MAINHAND), "2 bread");
            record("wear on the pack's helmet", "" + pack.getItem(HELMET).getDamageValue(), "0");

            hitsDeadly(arena, body);
            record("alive after the third", yesNo(body.isAlive()), "no");
            return finish(arena.level);
        }

        private void survives(Arena arena, Mannequin body, String hit, Map<Integer, String> left) {
            hitsDeadly(arena, body);
            record("alive after " + hit, yesNo(body.isAlive()), "yes");
            recordItems("the pack after " + hit, player.pack(), left);
            session.tick();
            recordItems("the pack a tick later", player.pack(), left);
            record("in its main hand then", worn(EquipmentSlot.MAINHAND), "nothing");
        }

        /** With no wait for the game's time between two hits. */
        private static void hitsDeadly(Arena arena, Mannequin body) {
            body.damageCooldownTime = 0;
            body.hurtServer(arena.level, arena.level.damageSources().generic(), 1000.0F);
        }
    }

    private static final class OverItsDeath extends Packed {
        private static final int KILLED_AT = 5;
        private CheckOwner owner;
        private AbstractContainerMenu screen;

        OverItsDeath(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_kept_over_its_death";
        }

        @Override
        public String claim() {
            return "A companion killed with a diamond helmet on and its pack open drops nothing, the screen stays, and"
                    + " its new body wears the same helmet out of the same pack";
        }

        /** 5 seconds from the kill, and one try a second. */
        @Override
        public int timeoutTicks() {
            return KILLED_AT + 130;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                owner = joins(arena);
                owner.respawnsAt(() -> Optional.of(new Home(Optional.of(new Standing(
                        new Position(OVERWORLD, arena.x(-4), FEET, arena.z(0)), new Facing(0.0F, 0.0F))), "your bed")));
                opens();
                player.pack().setItem(HELMET, new ItemStack(Items.DIAMOND_HELMET));
                screen = player.containerMenu;
                return answers.staged() ? null : finish(arena.level);
            }
            if (tick == KILLED_AT) {
                record("on its head before", worn(EquipmentSlot.HEAD), "1 diamond_helmet");
                made.getFirst().mannequin().kill(arena.level);
            }
            session.tick();
            if (made.size() == 1) {
                return null;
            }
            Map<Integer, String> expected = new TreeMap<>(NEW_PACK);
            expected.put(HELMET, "1 diamond_helmet");
            recordItems("the pack", player.pack(), expected);
            record("on the new body's head", worn(EquipmentSlot.HEAD), "1 diamond_helmet");
            record("the same screen is still good", yesNo(player.containerMenu == screen && screen.stillValid(player)),
                    "yes");
            int lying = arena.level.getEntitiesOfClass(ItemEntity.class,
                    AABB.ofSize(new Vec3(arena.x(0), FEET + 2, arena.z(0)), 32, 8, 14)).size();
            record("items lying in the arena", "" + lying, "0");
            return finish(arena.level);
        }
    }

    private static final class OverItsOwnersDeath extends Packed {
        OverItsOwnersDeath(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_kept_over_its_owners_death";
        }

        @Override
        public String claim() {
            return "The player the game makes as an owner comes back from a death, and the one it makes as they come"
                    + " out of the End, have their companion's pack as it was, and no second kit";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            joins(arena);
            player.pack().setItem(0, new ItemStack(Items.DIAMOND, 3));
            Map<Integer, String> expected = new TreeMap<>(NEW_PACK);
            expected.put(0, "3 diamond");
            PackPlayer afterDeath = new PackPlayer(arena.level, id);
            afterDeath.restoreFrom(player, false);
            recordItems("after a death", afterDeath.pack(), expected);
            PackPlayer outOfTheEnd = new PackPlayer(arena.level, id);
            outOfTheEnd.restoreFrom(afterDeath, true);
            recordItems("out of the End", outOfTheEnd.pack(), expected);
            return finish(arena.level);
        }
    }

    private static final class OverARestart extends Packed {
        OverARestart(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_kept_over_a_restart";
        }

        @Override
        public String claim() {
            return "An owner takes the bread, puts on a diamond helmet and leaves: the screen is no good any more, and"
                    + " read back from the file they have the bread and the companion the helmet, once each, with no"
                    + " new kit; an item this game cannot read is written again as it was, and its owner is told once";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            joins(arena);
            opens();
            if (!answers.staged()) {
                return finish(arena.level);
            }
            player.pack().setItem(HELMET, new ItemStack(Items.DIAMOND_HELMET));
            player.clicks(0, ContainerInput.QUICK_MOVE);
            session.left(id);
            record("the screen is still good once they left",
                    yesNo(player.containerMenu.stillValid(player)), "no");

            CompoundTag file = player.saved();
            CompoundTag unreadable = storedItem(5, "hallonia_no_such_mod:thing", 3);
            packIn(file).getListOrEmpty("items").add(unreadable);

            player = readFrom(file, arena);
            session = session(arena.level.getServer());
            CheckOwner owner = joins(arena, id, player, 0);
            Map<Integer, String> expected = new TreeMap<>(NEW_PACK);
            expected.remove(0);
            expected.put(HELMET, "1 diamond_helmet");
            recordItems("the pack", player.pack(), expected);
            recordItems("the player", player.getInventory(), Map.of(8, "8 bread"));
            record("on the new body's head", worn(EquipmentSlot.HEAD), "1 diamond_helmet");
            record("the unreadable item written again",
                    yesNo(packIn(player.saved()).getListOrEmpty("items").contains(unreadable)), "yes");
            record("told", toldOfWhatCouldNotBeRead(owner), "[I can't read 1 of the things in my pack, so I'm keeping"
                    + " it safe but can't show it. It may come back when the server has what it was made with.]");
            return finish(arena.level);
        }
    }

    /** A damage below 0 is refused by the game's codec as it is written, as what another mod put on an item can be. */
    private static final class WithoutAnUnwritablePiece extends Packed {
        private static final String LEFT_OUT = "1 of the pieces in the pack cannot be written";

        WithoutAnUnwritablePiece(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_in_the_file_without_a_piece_that_cannot_be_written";
        }

        @Override
        public String claim() {
            return "A piece that was left of a meal goes into a slot of the pack, and the game cannot write it: the"
                    + " next save has the pack's other items, and the game's log one line of the piece left out";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            joins(arena);
            ItemStack unwritable = new ItemStack(Items.BOWL);
            unwritable.set(DataComponents.DAMAGE, -1);
            packs.nourishmentOf(id).orElseThrow()
                    .becomes(new KeptCondition<>(List.of(unwritable), 20, 5.0, OptionalDouble.empty()));
            session.tick();
            record("in the slot beside the bread", named(player.pack().getItem(1)), "1 bowl");

            List<String> logged = new ArrayList<>();
            ProblemReporter.Collector problems = new ProblemReporter.Collector();
            CompoundTag file = player.saved(problems);
            problems.forEach((where, problem) -> logged.add(problem.description()));
            record("log lines of the piece", "" + logged.stream().filter(line -> line.contains(LEFT_OUT)).count(), "1");
            session.left(id);

            player = readFrom(file, arena);
            session = session(arena.level.getServer());
            joins(arena, id, player, 0);
            recordItems("the pack read back", player.pack(), NEW_PACK);
            return finish(arena.level);
        }
    }

    /** What Paper does with a record it cannot read: the old bytes set aside, no second kit. */
    private static final class OfAnUnreadableRecord extends Packed {
        OfAnUnreadableRecord(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_that_cannot_be_read_is_set_aside";
        }

        @Override
        public String claim() {
            return "An owner whose stored pack cannot be read gets an empty pack, no kit, and is told once; the old"
                    + " record is written again as it was, also once a diamond is in the pack and after another login";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            CompoundTag noItems = new CompoundTag();
            noItems.putString("things", "gone");
            CompoundTag noList = new CompoundTag();
            noList.putString("items", "gone");
            ListTag entries = new ListTag();
            entries.add(storedItem(0, "minecraft:emerald", 7));
            entries.add(StringTag.valueOf("gone"));
            CompoundTag noItemInTheList = new CompoundTag();
            noItemInTheList.put("items", entries);
            isSetAside(arena, "no items", noItems);
            isSetAside(arena, "items that are no list", noList);
            isSetAside(arena, "a list with a thing that is no item", noItemInTheList);
            comesEmpty(arena, "no record but a word", StringTag.valueOf("gone"));
            return finish(arena.level);
        }

        private void isSetAside(Arena arena, String form, CompoundTag record) {
            PackPlayer owner = comesEmpty(arena, form, record);
            recordUnread(form + ", saved again", owner, record);
            owner.pack().setItem(9, new ItemStack(Items.DIAMOND));
            PackPlayer again = readFrom(owner.saved(), arena);
            recordItems(form + ", the pack after a diamond and another login", again.pack(), Map.of(9, "1 diamond"));
            recordUnread(form + ", saved then", again, record);
        }

        private PackPlayer comesEmpty(Arena arena, String form, Tag record) {
            PackPlayer owner = readFrom(fileWith(record, arena), arena);
            session = session(arena.level.getServer());
            CheckOwner joined = joins(arena, id, owner, 0);
            recordItems(form + ", the pack", owner.pack(), Map.of());
            record(form + ", told", toldOfWhatCouldNotBeRead(joined), TOLD_OF_AN_UNREADABLE_PACK);
            session.left(id);
            return owner;
        }

        private void recordUnread(String what, PackPlayer owner, CompoundTag expected) {
            Tag kept = packIn(owner.saved()).get("unreadable");
            answers.record(fmt("%s: %s (%s)", what, kept, expected), expected.equals(kept));
        }
    }

    /** Paper tells it on a tick too, and again if it throws: the core's {@code RecordAtJoin.ownerLine}. */
    private static final class TellsAnOwnerWhoIsBack extends Packed {
        TellsAnOwnerWhoIsBack(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "pack_owner_of_an_unreadable_one_is_told_once_back";
        }

        @Override
        public String claim() {
            return "While a companion waits for its owner's second login, nobody is asked or told of their unreadable"
                    + " pack and the log is quiet; the new login is told once, also if telling them threw twice before,"
                    + " with the pack's line and its known error's in the log, and one for the throws";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            CompoundTag noItems = new CompoundTag();
            noItems.putString("things", "gone");
            CompoundTag file = fileWith(noItems, arena);
            session = session(arena.level.getServer());
            CheckOwner first = joins(arena, id, readFrom(file, arena), 0);
            session.leftForSecondLogin(id);
            first.throwOnEveryAsk();
            record("lines while it waits", linesOfTwoTicks().toString(), "[]");

            CheckOwner second = joins(arena, id, readFrom(file, arena), 0);
            second.throwWhenTold();
            List<String> asItThrows = linesOfTwoTicks();
            answers.record(fmt("lines of two ticks that throw: %d %s (3, one the known error's)", asItThrows.size(),
                    asItThrows), asItThrows.size() == 3 && asItThrows.contains(KnownError.NOT_OUR_SHAPE.line()));
            second.stopThrowing();
            record("told then", toldOfWhatCouldNotBeRead(second), TOLD_OF_AN_UNREADABLE_PACK);
            record("bodies made", "" + made.size(), "1");
            return finish(arena.level);
        }
    }
}
