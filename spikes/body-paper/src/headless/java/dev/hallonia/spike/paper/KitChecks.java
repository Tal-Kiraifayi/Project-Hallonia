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
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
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
                new KitKeepsWhatIsWorn(Home.GROUND), new KitWhenTheDropIsRefused(true),
                new KitWhenTheDropIsRefused(false));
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
            // The drops are counted beside the owner, and the body must stand further off than that count reaches.
            double apart = beside.distance(body().getLocation());
            boolean pass = expected.equals(after) && wornKit && whereRight && expectedLine.equals(line)
                    && apart > 2 * BESIDE;
            return verdict(pass, Checks.fmt("every item before %s; after %s; expected %s; kit worn %b; the chestplate"
                            + " in the pack %d, with the owner %d, on the ground %d; the line %s;"
                            + " owner and body %.1f blocks apart",
                    before, after, expected, wornKit, inPack, atOwner, onGround, line, apart));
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
        static Map<String, Integer> ground(Location beside) {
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

    /** Refuses every snowball dropped near the arena, as another plugin may: the drop throws nothing in the game. */
    private static final class RefusesSnowballs implements Listener {
        private final Location near;

        RefusesSnowballs(Location near) {
            this.near = near;
        }

        @EventHandler
        public void onItemSpawn(ItemSpawnEvent event) {
            if (event.getEntity().getItemStack().getType() == Material.SNOWBALL
                    && event.getLocation().getWorld().equals(near.getWorld())
                    && event.getLocation().distance(near) < 20.0) {
                event.setCancelled(true);
            }
        }
    }

    /**
     * Eight snowballs in the main hand, the pack full, the owner's inventory with room for three: three go to the
     * owner, the drop of the other five is refused, so five stay in the slot and the kit's sword is not put in. The
     * other five pieces go to the ground. Every item counted; the answer says three are with the owner and five
     * are still in the slot.
     */
    private static final class KitWhenTheDropIsRefused extends ScriptedCompanionCheck {
        private static final int ROOM_FOR = 3;
        private final boolean refused;
        private RefusesSnowballs refusal;

        KitWhenTheDropIsRefused(boolean refused) {
            this.refused = refused;
        }

        @Override
        public String id() {
            return refused ? "kit_with_a_part_taken_and_the_drop_refused_keeps_the_rest_in_the_slot"
                    : "kit_with_a_part_taken_gives_the_rest_to_the_ground_and_says_so";
        }

        @Override
        public String claim() {
            if (!refused) {
                return "/companion kit with 8 snowballs in the main hand, the pack full and room for 3 in the owner's"
                        + " inventory: 3 are with the owner and 5 lie beside them, the kit is worn, every item is"
                        + " counted (none lost, none doubled), and the owner is told 3 are in their inventory and 5 on"
                        + " the ground, not all 8 on the ground";
            }
            return "/companion kit with 8 snowballs in the main hand, the pack full and room for 3 in the owner's"
                    + " inventory, another plugin refusing the drop: 3 are with the owner and 5 stay in the hand slot,"
                    + " the kit's sword is not put in, every item is counted (none lost, none doubled), and the owner"
                    + " is told which piece is not on and where the snowballs are";
        }

        @Override
        public int timeoutTicks() {
            return WORK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            if (refused) {
                refusal = new RefusesSnowballs(arena.at(0, 0, 0.0F));
                Checks.listen(refusal);
            }
        }

        @Override
        public void onThrow(Arena arena) {
            if (refusal != null) {
                HandlerList.unregisterAll(refusal);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < WORK_AT || body() == null) {
                return null;
            }
            Inventory worn = companion.pack().getInventory();
            Inventory ownerCarries = Bukkit.createInventory(null, SLOTS);
            owner.carries(ownerCarries);
            for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                worn.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            for (int slot = 0; slot < SLOTS - 1; slot++) {
                ownerCarries.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            ownerCarries.setItem(SLOTS - 1, new ItemStack(Material.SNOWBALL, 16 - ROOM_FOR));
            worn.setItem(36, new ItemStack(Material.IRON_HELMET));
            worn.setItem(37, new ItemStack(Material.DIAMOND_CHESTPLATE));
            worn.setItem(38, new ItemStack(Material.CHAINMAIL_LEGGINGS));
            worn.setItem(39, new ItemStack(Material.GOLDEN_BOOTS));
            worn.setItem(40, new ItemStack(Material.SNOWBALL, 8));
            worn.setItem(41, new ItemStack(Material.SHIELD));
            companion.dress();
            Location beside = owner.location();
            Map<String, Integer> before = new ItemCount().with(companion).with(ownerCarries)
                    .lyingRound(List.of(beside, body().getLocation()), Set.of()).amounts();
            List<CompanionPack.Moved> moved = companion.giveKit();
            companion.dress();
            Map<String, Integer> after = new ItemCount().with(companion).with(ownerCarries)
                    .lyingRound(List.of(beside, body().getLocation()), Set.of()).amounts();
            Map<String, Integer> lyingBeside = KitKeepsWhatIsWorn.ground(beside);
            arena.world.getNearbyEntitiesByType(Item.class, beside, 20.0).forEach(arena::track);
            onThrow(arena);
            Map<String, Integer> expected = new TreeMap<>(before);
            for (String piece : List.of("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots", "shield")) {
                expected.merge(piece, 1, Integer::sum);
            }
            if (!refused) {
                expected.merge("iron_sword", 1, Integer::sum);
            }
            ItemStack inSlot = worn.getItem(40);
            int slotSnowballs = inSlot.getType() == Material.SNOWBALL ? inSlot.getAmount() : -1;
            int withOwner = new ItemCount().with(ownerCarries).amounts().getOrDefault("snowball", 0);
            String home = " on the ground beside you";
            String line = CompanionCommand.kitMovedLine(COMPANION, moved);
            String start = refused ? COMPANION + " has the kit on, but not the piece for Main hand: nothing could"
                    + " take what was there, so it stays and the kit piece was not put in." : COMPANION
                    + " has the kit on.";
            String snowballs = refused
                    ? "3 snowball in your inventory, 5 snowball still in its slot, as nothing took it"
                    : "3 snowball in your inventory, 5 snowball" + home;
            String expectedLine = start + " What was in those slots: 1 iron_helmet" + home + ", 1 diamond_chestplate"
                    + home + ", 1 chainmail_leggings" + home + ", 1 golden_boots" + home + ", " + snowballs
                    + ", 1 shield" + home + ".";
            int besideSnowballs = lyingBeside.getOrDefault("snowball", 0);
            boolean slotRight = refused ? slotSnowballs == 5 : inSlot.getType() == Material.IRON_SWORD;
            boolean pass = expected.equals(after) && slotRight && withOwner == ROOM_FOR + 13
                    && besideSnowballs == (refused ? 0 : 5) && lyingBeside.getOrDefault("shield", 0) == 1
                    && expectedLine.equals(line) && worn.getItem(41).getType() == Material.SHIELD
                    && beside.distance(body().getLocation()) > 2.0;
            return verdict(pass, Checks.fmt("every item before %s; after %s; expected %s; snowballs in the hand"
                            + " slot %d, with the owner %d, beside the owner %d; the line %s",
                    before, after, expected, slotSnowballs, withOwner, lyingBeside.getOrDefault("snowball", 0), line));
        }
    }
}
