package dev.hallonia.spike.paper;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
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

    /** What the six staged slots held, by kind: the amounts every home must hold in full. */
    private static final Map<String, Integer> OLD_PIECES = Map.of("iron_helmet", 1, "diamond_chestplate", 1,
            "chainmail_leggings", 1, "golden_boots", 1, "snowball", 16);

    /** The kinds of the staged pieces with how many of each a place holds; a kind it holds none of is left out. */
    private static Map<String, Integer> restrictedToOld(java.util.function.ToIntFunction<String> count) {
        Map<String, Integer> held = new TreeMap<>();
        OLD_PIECES.keySet().forEach(kind -> {
            int amount = count.applyAsInt(kind);
            if (amount > 0) {
                held.put(kind, amount);
            }
        });
        return held;
    }

    private static int typeCount(Inventory inventory, String kind) {
        int amount = 0;
        for (ItemStack item : inventory.getContents()) {
            if (!Items.isNothing(item) && Items.id(item.getType()).equals(kind)) {
                amount += item.getAmount();
            }
        }
        return amount;
    }

    /** Every item entity now lying within 20 blocks of a place: what was there before is not the kit's. */
    private static Set<UUID> lyingIds(Location at) {
        Set<UUID> ids = new HashSet<>();
        at.getWorld().getNearbyEntitiesByType(Item.class, at, 20.0).forEach(item -> ids.add(item.getUniqueId()));
        return ids;
    }

    static List<Check> all() {
        return List.of(new KitKeepsWhatIsWorn(Home.PACK), new KitKeepsWhatIsWorn(Home.OWNER),
                new KitKeepsWhatIsWorn(Home.GROUND), new KitWhenTheDropIsRefused(true),
                new KitWhenTheDropIsRefused(false), new KitStopsWhenTheUndoThrowsToo(),
                new KitStopsWhenTheOwnersUndoThrowsToo());
    }

    private static final class KitKeepsWhatIsWorn extends ScriptedCompanionCheck {
        /** How near the owner's feet an item must lie to count as beside them. */
        static final double BESIDE = 1.0;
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
            Set<UUID> seen = lyingIds(beside);
            List<CompanionPack.Moved> moved = companion.giveKit();
            companion.dress();
            Map<String, Integer> after = everything(ownerCarries, beside);
            Map<String, Integer> expected = new TreeMap<>(before);
            for (String piece : List.of("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots", "iron_sword",
                    "shield")) {
                expected.merge(piece, 1, Integer::sum);
            }
            Map<String, Integer> inPack = restrictedToOld(PackStore.of(companion.pack()).stock()::count);
            Map<String, Integer> atOwner = restrictedToOld(kind -> typeCount(ownerCarries, kind));
            Map<String, Integer> lyingAtOwner = ground(beside, seen);
            Map<String, Integer> lyingAtBody = ground(body().getLocation(), seen);
            Map<String, Integer> onGround = restrictedToOld(kind -> lyingAtOwner.getOrDefault(kind, 0));
            Map<String, Integer> atBody = restrictedToOld(kind -> lyingAtBody.getOrDefault(kind, 0));
            clearGround(arena);
            boolean wornKit = worn.getItem(36).getType() == Material.IRON_HELMET
                    && worn.getItem(37).getType() == Material.IRON_CHESTPLATE
                    && worn.getItem(38).getType() == Material.IRON_LEGGINGS
                    && worn.getItem(39).getType() == Material.IRON_BOOTS
                    && worn.getItem(40).getType() == Material.IRON_SWORD
                    && worn.getItem(41).getType() == Material.SHIELD
                    && !worn.getItem(36).getItemMeta().hasDisplayName();
            // All six old pieces are judged by where they are, each place on its own: every one in the home asked for,
            // none in another place, none dropped where the body stands.
            Map<String, Integer> all = OLD_PIECES;
            Map<String, Integer> none = Map.of();
            boolean whereRight = atBody.isEmpty() && switch (home) {
                case PACK -> inPack.equals(all) && atOwner.equals(none) && onGround.equals(none);
                case OWNER -> inPack.equals(none) && atOwner.equals(all) && onGround.equals(none);
                case GROUND -> inPack.equals(none) && atOwner.equals(none) && onGround.equals(all);
            };
            String line = CompanionCommand.kitMovedLine(COMPANION, moved);
            String expectedLine = COMPANION + " has the kit on. What was in those slots: 1 iron_helmet " + home.words
                    + ", 1 diamond_chestplate " + home.words + ", 1 chainmail_leggings " + home.words
                    + ", 1 golden_boots " + home.words + ", " + SNOWBALLS + " snowball "
                    + home.words + ", " + SNOWBALLS + " snowball " + home.words + ".";
            // A drop at the owner is at least BESIDE from the body, and the reverse, so the two counts cannot mix.
            double apart = beside.distance(body().getLocation());
            boolean pass = expected.equals(after) && wornKit && whereRight && expectedLine.equals(line)
                    && apart > BESIDE;
            return verdict(pass, Checks.fmt("every item before %s; after %s; expected %s; kit worn %b; the old pieces"
                            + " in the pack %s, with the owner %s, new on the ground beside the owner %s, new at the"
                            + " body %s; the line %s; owner and body %.1f blocks apart",
                    before, after, expected, wornKit, inPack, atOwner, onGround, atBody, line, apart));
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

        /**
         * What lies within a block of a place, by kind, of the items that were not there before: the owner's feet and
         * the body's are two blocks apart, so a drop at one is not counted at the other.
         */
        static Map<String, Integer> ground(Location at, Set<UUID> seen) {
            Map<String, Integer> lying = new TreeMap<>();
            at.getWorld().getNearbyEntitiesByType(Item.class, at, BESIDE).stream()
                    .filter(item -> !seen.contains(item.getUniqueId()))
                    .forEach(item -> lying.merge(Items.id(item.getItemStack().getType()),
                            item.getItemStack().getAmount(), Integer::sum));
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
     * Eight snowballs in the main hand, the pack full, the owner's inventory with room for two: two go to the
     * owner, the drop of the other six is refused, so six stay in the slot and the kit's sword is not put in. The
     * other five pieces go to the ground. Every item counted; the answer says two are with the owner and six are
     * still in the slot. Without the refusal the case has room for three and the other five lie beside the owner, and
     * the answer says so, not eight on the ground.
     */
    private static final class KitWhenTheDropIsRefused extends ScriptedCompanionCheck {
        /** Room in the owner's inventory for part of the 8 snowballs; the drop of the rest is refused or taken. */
        private final int room;
        private final boolean refused;
        private RefusesSnowballs refusal;

        KitWhenTheDropIsRefused(boolean refused) {
            this.refused = refused;
            this.room = refused ? 2 : 3;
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
            return "/companion kit with 8 snowballs in the main hand, the pack full and room for 2 in the owner's"
                    + " inventory, another plugin refusing the drop: 2 are with the owner and 6 stay in the hand slot,"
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
            ownerCarries.setItem(SLOTS - 1, new ItemStack(Material.SNOWBALL, 16 - room));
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
            Set<UUID> seen = lyingIds(beside);
            List<CompanionPack.Moved> moved = companion.giveKit();
            companion.dress();
            Map<String, Integer> after = new ItemCount().with(companion).with(ownerCarries)
                    .lyingRound(List.of(beside, body().getLocation()), Set.of()).amounts();
            Map<String, Integer> lyingBeside = KitKeepsWhatIsWorn.ground(beside, seen);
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
            String home = " " + CompanionPack.Where.GROUND.words();
            String line = CompanionCommand.kitMovedLine(COMPANION, moved);
            // The fixed parts are the product's own (the constant and the places' words); the numbers and the slot are
            // asserted on their own below.
            String start = refused ? COMPANION + " has the kit on, but not the piece for Main hand"
                    + CompanionCommand.KIT_PIECE_NOT_PUT_IN : COMPANION + " has the kit on.";
            String inInventory = room + " snowball " + CompanionPack.Where.INVENTORY.words();
            String snowballs = refused
                    ? inInventory + ", " + (8 - room) + " snowball " + CompanionPack.Where.KEPT.words()
                    : inInventory + ", " + (8 - room) + " snowball" + home;
            String expectedLine = start + " What was in those slots: 1 iron_helmet" + home + ", 1 diamond_chestplate"
                    + home + ", 1 chainmail_leggings" + home + ", 1 golden_boots" + home + ", " + snowballs
                    + ", 1 shield" + home + ".";
            int besideSnowballs = lyingBeside.getOrDefault("snowball", 0);
            boolean slotRight = refused ? slotSnowballs == 8 - room : inSlot.getType() == Material.IRON_SWORD;
            boolean pass = expected.equals(after) && slotRight && withOwner == 16
                    && besideSnowballs == (refused ? 0 : 8 - room) && lyingBeside.getOrDefault("shield", 0) == 1
                    && expectedLine.equals(line) && worn.getItem(41).getType() == Material.SHIELD
                    && beside.distance(body().getLocation()) > KitKeepsWhatIsWorn.BESIDE;
            return verdict(pass, Checks.fmt("every item before %s; after %s; expected %s; snowballs in the hand"
                            + " slot %d, with the owner %d, beside the owner %d; the line %s",
                    before, after, expected, slotSnowballs, withOwner, lyingBeside.getOrDefault("snowball", 0), line));
        }
    }

    /**
     * A write into the pack that throws, and an undo that throws too: nothing is known, so the command stops at that
     * slot, gives the piece to nobody else, leaves it in its slot, does not touch the next slot, logs it, and says it
     * stopped. The pack is a stand-in that takes part of the 8 snowballs (the first write), then throws on every
     * write after it, the undo among them; the slots before the hand got their kit pieces. It calls the pack's own
     * giveIronKit and the answer's wording ({@code CompanionCommand#kitMovedLine}), not the command's dispatch or the
     * delivery of the message.
     */
    private static final class KitStopsWhenTheUndoThrowsToo implements Check {
        private static final String STAGED = "staged for the kit's stop";
        /** One object for the write and for its undo: it cannot be suppressed by itself. */
        private static final IllegalStateException SAME = new IllegalStateException(STAGED);

        @Override
        public String id() {
            return "kit_stops_when_a_pack_write_and_its_undo_both_throw";
        }

        @Override
        public String claim() {
            return "The kit given to a pack that takes part of 8 snowballs and then throws on every write, the undo"
                    + " too: the command stops at the hand, the snowballs stay in the hand slot, nothing is dropped or"
                    + " given to the owner, the off hand is not touched, the four pieces before the hand are on, a line"
                    + " says it stopped, and the answer says the command stopped";
        }

        @Override
        public int timeoutTicks() {
            return 10;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean[] armed = {false};
            int[] writes = {0};
            CompanionPack pack = new CompanionPack(COMPANION, real -> (Inventory) Proxy.newProxyInstance(
                    Inventory.class.getClassLoader(), new Class<?>[] {Inventory.class}, (proxy, method, args) -> {
                        boolean toTheCarriedRows = method.getName().equals("setItem")
                                && (int) args[0] < CompanionPack.STORAGE_SLOTS;
                        if (armed[0] && toTheCarriedRows && ++writes[0] > 1) {
                            throw SAME;
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (InvocationTargetException wrapped) {
                            throw wrapped.getCause();
                        }
                    }));
            Inventory inventory = pack.getInventory();
            for (int slot = 2; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                inventory.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            inventory.setItem(0, new ItemStack(Material.SNOWBALL, 13));
            inventory.setItem(1, new ItemStack(Material.SNOWBALL, 13));
            inventory.setItem(40, new ItemStack(Material.SNOWBALL, 8));
            inventory.setItem(41, new ItemStack(Material.STICK));
            StandInOwner standIn = new StandInOwner(arena.at(-6.0, 0, Arena.FACING_PLUS_X));
            Set<UUID> seen = lyingIds(standIn.location());
            List<String> said = new java.util.ArrayList<>();
            armed[0] = true;
            List<CompanionPack.Moved> moved = pack.giveIronKit(standIn, said::add);
            armed[0] = false;
            Map<String, Integer> dropped = KitKeepsWhatIsWorn.ground(standIn.location(), seen);
            arena.world.getNearbyEntitiesByType(Item.class, standIn.location(), 20.0).forEach(arena::track);
            boolean before = inventory.getItem(36).getType() == Material.IRON_HELMET
                    && inventory.getItem(37).getType() == Material.IRON_CHESTPLATE
                    && inventory.getItem(38).getType() == Material.IRON_LEGGINGS
                    && inventory.getItem(39).getType() == Material.IRON_BOOTS;
            ItemStack hand = inventory.getItem(40);
            ItemStack off = inventory.getItem(41);
            boolean kept = hand.getType() == Material.SNOWBALL && hand.getAmount() == 8;
            boolean untouched = off.getType() == Material.STICK && off.getAmount() == 1;
            String line = CompanionCommand.kitMovedLine(COMPANION, moved);
            String expectedLine = COMPANION + " does not have all of the kit on: the command stopped at Main hand"
                    + " because a write failed and could not be undone, so it is not known where what was there is."
                    + " Nothing after it was changed. What was in the slots before it: 8 snowball not known to be"
                    + " anywhere safe: the kit stopped here.";
            boolean logged = said.size() == 1 && said.getFirst().contains("the kit stopped at Main hand");
            boolean pass = before && kept && untouched && dropped.isEmpty() && moved.size() == 1 && logged
                    && expectedLine.equals(line);
            String saw = Checks.fmt("four pieces on %b, hand slot %s, off hand %s, dropped %s, moved %d, the line %s,"
                    + " logged %s", before, hand, off, dropped, moved.size(), line, said);
            return pass ? Outcome.pass(saw) : Outcome.fail(saw);
        }
    }

    /**
     * The same at the owner's side: the pack is full, the owner's inventory takes part of the 8 snowballs and throws,
     * and its undo throws the very same object. Nothing is known of it, so the snowballs are not dropped, they stay in
     * the hand slot, and the answer says the command stopped.
     */
    private static final class KitStopsWhenTheOwnersUndoThrowsToo implements Check {
        private static final IllegalStateException SAME = new IllegalStateException("staged for the owner's stop");

        @Override
        public String id() {
            return "kit_stops_when_the_owners_inventory_and_its_undo_throw_the_same_object";
        }

        @Override
        public String claim() {
            return "The kit given with the pack full and an owner whose inventory takes part of 8 snowballs, throws,"
                    + " and throws the same object as it is put back: the command stops, the snowballs stay in the"
                    + " hand slot, nothing is dropped, the off hand is not touched and the answer says it stopped";
        }

        @Override
        public int timeoutTicks() {
            return 10;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean[] armed = {false};
            Inventory real = Bukkit.createInventory(null, SLOTS);
            // Room for 3 snowballs only: a stack of 13 and stone in every other slot.
            for (int slot = 0; slot < SLOTS; slot++) {
                real.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            real.setItem(0, new ItemStack(Material.SNOWBALL, 13));
            Inventory carried = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                    new Class<?>[] {Inventory.class}, (proxy, method, args) -> {
                        if (armed[0] && method.getName().equals("setItem")) {
                            throw SAME;
                        }
                        try {
                            Object result = method.invoke(real, args);
                            if (armed[0] && method.getName().equals("addItem")) {
                                throw SAME;
                            }
                            return result;
                        } catch (InvocationTargetException wrapped) {
                            throw wrapped.getCause();
                        }
                    });
            CompanionPack pack = new CompanionPack(COMPANION);
            Inventory inventory = pack.getInventory();
            for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                inventory.setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            inventory.setItem(40, new ItemStack(Material.SNOWBALL, 8));
            inventory.setItem(41, new ItemStack(Material.STICK));
            StandInOwner standIn = new StandInOwner(arena.at(-6.0, 0, Arena.FACING_PLUS_X));
            standIn.carries(carried);
            Set<UUID> seen = lyingIds(standIn.location());
            List<String> said = new java.util.ArrayList<>();
            armed[0] = true;
            List<CompanionPack.Moved> moved = pack.giveIronKit(standIn, said::add);
            armed[0] = false;
            Map<String, Integer> dropped = KitKeepsWhatIsWorn.ground(standIn.location(), seen);
            arena.world.getNearbyEntitiesByType(Item.class, standIn.location(), 20.0).forEach(arena::track);
            ItemStack hand = inventory.getItem(40);
            ItemStack off = inventory.getItem(41);
            boolean kept = hand.getType() == Material.SNOWBALL && hand.getAmount() == 8;
            boolean untouched = off.getType() == Material.STICK;
            boolean stopped = moved.size() == 1 && moved.getFirst().where() == CompanionPack.Where.STOPPED;
            boolean logged = said.size() == 1 && said.getFirst().contains("the owner's inventory threw");
            // The 3 that landed before the throw stay where they are: the owner has 13 and 3, and nothing is claimed.
            int ownerHas = java.util.Arrays.stream(real.getContents())
                    .filter(item -> item != null && item.getType() == Material.SNOWBALL)
                    .mapToInt(ItemStack::getAmount).sum();
            String saw = Checks.fmt("hand slot %s, off hand %s, dropped %s, moved %s, logged %s, owner's snowballs %d"
                    + " (wanted 16)", hand, off, dropped, moved, said, ownerHas);
            boolean pass = kept && untouched && dropped.isEmpty() && stopped && logged && ownerHas == 16;
            return pass ? Outcome.pass(saw) : Outcome.fail(saw);
        }
    }
}
