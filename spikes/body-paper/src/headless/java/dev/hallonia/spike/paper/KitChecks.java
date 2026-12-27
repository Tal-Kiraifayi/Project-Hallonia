package dev.hallonia.spike.paper;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * The operator's kit command puts the iron kit into the six worn and held slots without destroying what was there
 * (issue 441). What it demands is the issue's: what was in a slot goes to a free slot of the pack, else to the owner,
 * else to the ground beside them, before the new piece goes in; every item is counted before and after, by kind, name
 * and amount, so a lost item and a doubled one show alike. The expected counts are the six pieces the slots held plus
 * the six the kit adds, written out here, not read from the code. Not yet run on a server: Hypothesis.
 *
 * <p>Faults that each make a check fail, to be put into the code for a run (none has been run yet): giving the kit
 * with a plain {@code setItem} and no home for the old item fails all three; making the pack's home the whole
 * 45-slot inventory ({@code PackStore.of} with 45) fails all three by the line the owner is told, not by a lost item:
 * the snowballs of one hand join the other hand's stack, so the line says 16 where it should say two lots of 8;
 * skipping the owner step in {@code CompanionPack#findHome} fails the owner and ground cases; giving to the owner
 * as well as to the pack fails the pack case by a doubled item; dropping at the companion instead of beside the
 * owner fails the ground case, because the items on the ground are counted within one block of the owner and the
 * body stands two blocks off.
 */
final class KitChecks {
    private static final int WORK_AT = 5;
    private static final int SLOTS = 36;
    private static final String COMPANION = "Ranger";

    private KitChecks() {
    }

    /** Where what was worn has to end up, by what is full. */
    enum Home {
        PACK("a_free_slot_of_the_pack", "in their pack"),
        OWNER("the_owner_when_the_pack_is_full", "in your inventory"),
        GROUND("the_ground_when_the_owner_is_full_too", "on the ground beside you");

        private final String idPart;
        private final String words;

        Home(String idPart, String words) {
            this.idPart = idPart;
            this.words = words;
        }
    }

    static List<Check> all() {
        return List.of(new KitKeepsWhatIsWorn(Home.PACK), new KitKeepsWhatIsWorn(Home.OWNER),
                new KitKeepsWhatIsWorn(Home.GROUND));
    }

    private static final class KitKeepsWhatIsWorn extends ScriptedCompanionCheck {
        /** How near the owner's feet an item must lie to count as beside them. */
        private static final double BESIDE = 1.0;
        private static final int FILL = 64;
        private static final int SNOWBALLS = 8;
        private static final String KEEPSAKE = "Keepsake";
        private final Home home;

        KitKeepsWhatIsWorn(Home home) {
            this.home = home;
        }

        @Override
        public String id() {
            return "kit_keeps_what_is_worn_and_gives_it_to_" + home.idPart;
        }

        @Override
        public String claim() {
            String where = switch (home) {
                case PACK -> "the pack has free slots: all six go there";
                case OWNER -> "the pack is full: all six go to the owner's inventory";
                case GROUND -> "the pack and the owner's inventory are full: all six lie on the ground beside"
                        + " the owner";
            };
            return "/companion kit with six filled slots (a named iron helmet, a diamond chestplate, chainmail"
                    + " leggings,"
                    + " golden boots, 8 snowballs in each hand): " + where + ", the kit is worn, every item"
                    + " counted before and after (the six plus the kit's six, none lost, none doubled), and the owner"
                    + " is told what was moved and where";
        }

        @Override
        public int timeoutTicks() {
            return WORK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < WORK_AT || body() == null) {
                return null;
            }
            Inventory worn = companion.pack().getInventory();
            Inventory ownerCarries = Bukkit.createInventory(null, SLOTS);
            owner.carries(ownerCarries);
            stage(worn, ownerCarries);
            companion.dress();
            Location beside = owner.location();
            Map<String, Integer> before = everything(ownerCarries, beside);
            Map<String, Integer> groundBefore = ground(beside);
            List<CompanionPack.Moved> moved = companion.giveKit();
            companion.dress();
            Map<String, Integer> after = everything(ownerCarries, beside);
            Map<String, Integer> groundAfter = ground(beside);
            Map<String, Integer> expected = new TreeMap<>(before);
            for (String piece : List.of("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots", "iron_sword",
                    "shield")) {
                expected.merge(piece, 1, Integer::sum);
            }
            groundBefore.forEach((kind, amount) -> groundAfter.merge(kind, -amount, Integer::sum));
            clearGround(arena);
            boolean wornKit = worn.getItem(36).getType() == Material.IRON_HELMET
                    && worn.getItem(37).getType() == Material.IRON_CHESTPLATE
                    && worn.getItem(38).getType() == Material.IRON_LEGGINGS
                    && worn.getItem(39).getType() == Material.IRON_BOOTS
                    && worn.getItem(40).getType() == Material.IRON_SWORD
                    && worn.getItem(41).getType() == Material.SHIELD
                    && !worn.getItem(36).getItemMeta().hasDisplayName();
            int inPack = PackStore.of(companion.pack()).stock().count("diamond_chestplate");
            int atOwner = new ItemCount().with(ownerCarries).amounts().getOrDefault("diamond_chestplate", 0);
            int onGround = groundAfter.getOrDefault("diamond_chestplate", 0);
            boolean whereRight = switch (home) {
                case PACK -> inPack == 1 && atOwner == 0 && onGround == 0;
                case OWNER -> inPack == 0 && atOwner == 1 && onGround == 0;
                case GROUND -> inPack == 0 && atOwner == 0 && onGround == 1;
            };
            String line = CompanionCommand.kitMovedLine(COMPANION, moved);
            String expectedLine = COMPANION + " has the kit on. What was in those slots: 1 iron_helmet " + home.words
                    + ", 1 diamond_chestplate " + home.words + ", 1 chainmail_leggings " + home.words
                    + ", 1 golden_boots " + home.words + ", " + SNOWBALLS + " snowball "
                    + home.words + ", " + SNOWBALLS + " snowball " + home.words + ".";
            boolean pass = expected.equals(after) && wornKit && whereRight && expectedLine.equals(line);
            return verdict(pass, Checks.fmt("every item before %s; after %s; expected %s; kit worn %b; the chestplate"
                            + " in the pack %d, with the owner %d, on the ground %d; the line %s",
                    before, after, expected, wornKit, inPack, atOwner, onGround, line));
        }

        /** The six pieces in the worn row and hands, and what fills the pack and the owner where the case needs. */
        private void stage(Inventory worn, Inventory ownerCarries) {
            ItemStack keepsake = new ItemStack(Material.IRON_HELMET);
            keepsake.editMeta(meta -> meta.displayName(Component.text(KEEPSAKE)));
            worn.setItem(36, keepsake);
            worn.setItem(37, new ItemStack(Material.DIAMOND_CHESTPLATE));
            worn.setItem(38, new ItemStack(Material.CHAINMAIL_LEGGINGS));
            worn.setItem(39, new ItemStack(Material.GOLDEN_BOOTS));
            worn.setItem(40, new ItemStack(Material.SNOWBALL, SNOWBALLS));
            worn.setItem(41, new ItemStack(Material.SNOWBALL, SNOWBALLS));
            if (home != Home.PACK) {
                for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                    worn.setItem(slot, new ItemStack(Material.COBBLESTONE, FILL));
                }
            }
            if (home == Home.GROUND) {
                for (int slot = 0; slot < SLOTS; slot++) {
                    ownerCarries.setItem(slot, new ItemStack(Material.COBBLESTONE, FILL));
                }
            }
        }

        private Map<String, Integer> everything(Inventory ownerCarries, Location beside) {
            return new ItemCount().with(companion).with(ownerCarries)
                    .lyingRound(List.of(beside, body().getLocation()), Set.of()).amounts();
        }

        /** What lies within a block of the owner, by kind: the body stands two blocks off, so it is not counted. */
        private static Map<String, Integer> ground(Location beside) {
            Map<String, Integer> lying = new TreeMap<>();
            beside.getWorld().getNearbyEntitiesByType(Item.class, beside, BESIDE).forEach(item ->
                    lying.merge(Items.id(item.getItemStack().getType()), item.getItemStack().getAmount(),
                            Integer::sum));
            return lying;
        }

        @Override
        public void onThrow(Arena arena) {
            clearGround(arena);
        }

        private void clearGround(Arena arena) {
            arena.world.getNearbyEntitiesByType(Item.class, owner.location(), 20.0).forEach(arena::track);
        }
    }
}
