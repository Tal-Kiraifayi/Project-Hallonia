package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * What the game itself does with a player's file, inventory and container, on which a companion's stored record is to
 * rest (issue #434): shown with a {@link RealPlayer} and nothing of the plugin's own. No companion is made for it: a
 * checks run does not start the demo, whose join handler makes them, so a failure here is the game's and not ours.
 *
 * <p>Each player stands on a small floor of its own in the End, 600 blocks from its middle. The other checks are all
 * in the first world, where some count the players or need that no mob spawns; the dragon's fight is nearer the middle.
 */
final class RealPlayerChecks {
    private static final NamespacedKey KEY = new NamespacedKey("hallonia_spike", "real_player_check");
    private static final String NOTHING = "nothing";

    private RealPlayerChecks() {
    }

    static List<Check> all() {
        return List.of(new FileHoldsBoth(), new QuitHandlerWrites(), new ClickIsTidied(), new HeldIsInNoFile(),
                new ContainerOutlives(), new SecondLogin(), new CleanUpIsExact());
    }

    static SpikePlugin plugin() {
        return JavaPlugin.getPlugin(SpikePlugin.class);
    }

    static void store(Player player, String value) {
        player.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, value);
    }

    private static String storedIn(Player player) {
        return player.getPersistentDataContainer().getOrDefault(KEY, PersistentDataType.STRING, NOTHING);
    }

    private static int count(Inventory inventory, Material kind) {
        int found = 0;
        for (ItemStack stack : inventory.getContents()) {
            found += stack != null && stack.getType() == kind ? stack.getAmount() : 0;
        }
        return found;
    }

    /**
     * A stone floor over the void of the End, its chunk held until {@link #clear}. The floors stand in rows between the
     * main island and the outer ones, which begin about 1000 blocks from the middle and grow chorus plants: a floor
     * built through one of those lets fruit fall into the scene (seen in one run, with the floors in one long line).
     * The rows of the first side stand at a positive x, those of the second as far off at a negative one; those of the
     * third and the fourth at a positive and a negative z in the same way, clear of the others, which reach no farther
     * than 512 blocks along z.
     */
    static final class EndFloor {
        private static final int FROM_THE_MIDDLE = 600;
        private static final int APART = 64;
        /** A row's floors reach from 504 blocks on one side of the axis to 456 on the other. */
        private static final int IN_A_ROW = 16;
        /** The last floor's far corner is about 890 blocks from the middle. */
        private static final int ROWS = 3;
        private static final int ON_A_SIDE = ROWS * IN_A_ROW;
        private static final int SIDES = 4;
        private static final int HEIGHT = 70;
        private static final int HALF = 4;
        /** From the floor's middle: past its edge, and far short of the next floor. */
        private static final double AROUND = 12.0;
        private final PutBack putBack = new PutBack();
        private final Location middle;
        private final CompletableFuture<Chunk> loading;
        private boolean built;
        private boolean held;

        EndFloor(int number) {
            if (number < 0 || number >= SIDES * ON_A_SIDE) {
                throw new IllegalArgumentException("floor " + number + " would leave the void between the islands");
            }
            World end = Bukkit.getWorlds().stream()
                    .filter(world -> world.getEnvironment() == World.Environment.THE_END).findFirst()
                    .orElseThrow(() -> new IllegalStateException("cannot stage: the server has no End"));
            int side = number / ON_A_SIDE;
            int row = number % ON_A_SIDE / IN_A_ROW;
            int inRow = number % IN_A_ROW - IN_A_ROW / 2;
            double away = (side % 2 == 0 ? 1 : -1) * (FROM_THE_MIDDLE + row * APART) + 0.5;
            double along = inRow * APART + 8.5;
            middle = side < 2 ? new Location(end, away, HEIGHT, along) : new Location(end, along, HEIGHT, away);
            loading = end.getChunkAtAsync(chunkX(), chunkZ());
        }

        boolean isLoaded() {
            return loading.isDone();
        }

        void build() {
            built = true;
            held = world().addPluginChunkTicket(chunkX(), chunkZ(), plugin());
            Block under = middle.getBlock().getRelative(0, -1, 0);
            for (int dx = -HALF; dx < HALF; dx++) {
                for (int dz = -HALF; dz < HALF; dz++) {
                    putBack.record(under.getRelative(dx, 0, dz)).setType(Material.STONE);
                }
            }
        }

        World world() {
            return middle.getWorld();
        }

        Location middle() {
            return middle.clone();
        }

        List<Item> itemsLying() {
            return List.copyOf(world().getNearbyEntitiesByType(Item.class, middle, AROUND));
        }

        /** Drops, blocks and ticket, each whatever happens to the one before. A ticket that was there before stays. */
        void clear() {
            if (!built) {
                return;
            }
            built = false;
            try {
                itemsLying().forEach(Item::remove);
            } finally {
                try {
                    putBack.putBack();
                } finally {
                    letGo();
                }
            }
        }

        private void letGo() {
            if (held) {
                held = false;
                world().removePluginChunkTicket(chunkX(), chunkZ(), plugin());
            }
        }

        private int chunkX() {
            return middle.getBlockX() >> 4;
        }

        private int chunkZ() {
            return middle.getBlockZ() >> 4;
        }
    }

    /**
     * One player on its floor. However the check ends, by an outcome, its timeout or a throw, the player goes off the
     * server and its files, floor and drops go with it; anything of the player still there then fails the check.
     */
    abstract static class RealPlayerCheck implements Check, Listener {
        /**
         * A cap, not a wait, in ticks: 20 seconds on a server that keeps up, and 42 were seen on one that did not. So
         * the run's server waits 300 seconds, not 30, for a client that never answers (build.gradle.kts).
         */
        private static final int WITHIN = 400;
        final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        private final int number;
        final RealPlayer.Login login;
        EndFloor floor;
        RealPlayer player;
        private int autosavesMissed;
        /** Why the server took this check's player off, if it did: the cause of its kick. */
        private String disconnectedFor;
        private final Listener kickNote = new KickNote();

        RealPlayerCheck(int number) {
            this(number, RealPlayer.Login.of("HalloniaCheck" + number));
        }

        RealPlayerCheck(int number, RealPlayer.Login login) {
            this.number = number;
            this.login = login;
        }

        /** Once, in the tick the player is to join, just before it does: what must be listening when it joins. */
        void beforeJoin() {
        }

        /** Once, in the tick the player joined. */
        void joined() {
        }

        /** Every tick after that; null to go on. */
        abstract Outcome play();

        /** Where the scene stands, for a check that ran out of time. */
        abstract String standing();

        @Override
        public final int timeoutTicks() {
            return WITHIN;
        }

        @Override
        public final void start(Arena arena) {
            setUp();
        }

        /** The clean-up of the player is promised only once it is known that nothing there is somebody else's. */
        final void setUp() {
            ending.guardedStart(() -> {
                RealPlayer.refuseIfTaken(login);
                ending.onEnd(() -> HandlerList.unregisterAll(this));
                ending.onEnd(() -> HandlerList.unregisterAll(kickNote));
                ending.onEnd(() -> RealPlayer.takeAway(login));
                floor = new EndFloor(number);
                ending.onEnd(floor::clear);
            });
        }

        @Override
        public final Outcome tick(Arena arena, int tick) {
            return endedClean(this::step);
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            return endedClean(() -> Outcome.fail("timed out: "
                    + (player == null ? "the floor's chunk did not load" : standing())));
        }

        private Outcome step() {
            if (player != null) {
                return play();
            }
            if (floor.isLoaded()) {
                floor.build();
                Checks.listen(this);
                Checks.listen(kickNote);
                beforeJoin();
                player = RealPlayer.join(login, floor.middle());
                joined();
            }
            return null;
        }

        private Outcome endedClean(Supplier<Outcome> step) {
            Outcome outcome = ending.guarded(step);
            if (outcome == null) {
                return null;
            }
            List<String> left = RealPlayer.leftOf(login);
            Outcome named = outcome.pass() || disconnectedFor == null ? outcome
                    : Outcome.fail("a kick was seen for this player: " + disconnectedFor + "; " + outcome.detail());
            return left.isEmpty() ? named : Outcome.fail("left behind: " + left + "; " + named.detail());
        }

        /** Names a kick, so that a failure that follows it is not guessed at. */
        private final class KickNote implements Listener {
            @EventHandler
            public void onKick(PlayerKickEvent event) {
                if (event.getPlayer().getUniqueId().equals(login.id())) {
                    disconnectedFor = String.valueOf(event.getCause());
                }
            }
        }

        final Player self() {
            return player.asPlayer();
        }

        /**
         * From now on, and to the check's end, the server's own autosave takes this check's player at the end of each
         * tick, and nobody else's ({@link RealPlayer#isDueForItsAutosave}).
         */
        final void isAutosavedEachTick() {
            player.isDueForItsAutosave();
            BukkitTask each = Bukkit.getScheduler().runTaskTimer(plugin(), () -> {
                if (isOn()) {
                    autosavesMissed += player.isStillDueForItsAutosave() ? 1 : 0;
                    player.isDueForItsAutosave();
                }
            }, 1L, 1L);
            ending.onEnd(each::cancel);
        }

        /** At how many ticks since {@link #isAutosavedEachTick} the server saved this player not. */
        final int autosavesMissed() {
            return autosavesMissed;
        }

        final boolean isOn() {
            return Bukkit.getPlayer(login.id()) != null;
        }

        final boolean isMine(Player other) {
            return other.getUniqueId().equals(login.id());
        }

        final Optional<Player> fromFile() {
            return RealPlayer.readFromFile(login, floor.world());
        }

        final Player fromItsFile() {
            return fromFile().orElseThrow(() -> new IllegalStateException("the player has no file"));
        }

        static Outcome judged(boolean asClaimed, String seen) {
            return new Outcome(asClaimed, seen);
        }
    }

    private static final class FileHoldsBoth extends RealPlayerCheck {
        private static final String VALUE = "kept";
        private static final int DIAMONDS = 3;

        FileHoldsBoth() {
            super(0);
        }

        FileHoldsBoth(RealPlayer.Login login) {
            super(0, login);
        }

        @Override
        public String id() {
            return "real_player_file_holds_container_and_inventory";
        }

        @Override
        public String claim() {
            return "A player's container and inventory are in one file: both set and saved, a second player of the same"
                    + " id reads both back";
        }

        @Override
        Outcome play() {
            store(self(), VALUE);
            self().getInventory().addItem(new ItemStack(Material.DIAMOND, DIAMONDS));
            self().saveData();
            Player second = fromItsFile();
            int diamonds = count(second.getInventory(), Material.DIAMOND);
            return judged(second != self() && storedIn(second).equals(VALUE) && diamonds == DIAMONDS,
                    "a second player read \"" + storedIn(second) + "\" (" + VALUE + ") and " + diamonds + " diamonds ("
                            + DIAMONDS + ") from the file");
        }

        @Override
        String standing() {
            return "it never judged";
        }
    }

    private static final class QuitHandlerWrites extends RealPlayerCheck {
        private static final String BEFORE = "before";
        private static final String AT_THE_QUIT = "at the quit";
        private final List<String> quits = new ArrayList<>();
        private boolean hungUp;

        QuitHandlerWrites() {
            super(1);
        }

        @Override
        public String id() {
            return "real_player_quit_handler_writes_into_the_last_save";
        }

        @Override
        public String claim() {
            return "What a handler of the quit event writes into the player's container is in the player's file";
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            if (isMine(event.getPlayer())) {
                quits.add(event.getReason() + ", connected " + event.getPlayer().isConnected());
                store(event.getPlayer(), AT_THE_QUIT);
            }
        }

        @Override
        Outcome play() {
            if (!hungUp) {
                store(self(), BEFORE);
                self().saveData();
                player.hangUp();
                hungUp = true;
                return null;
            }
            if (isOn()) {
                return null;
            }
            String inFile = storedIn(fromItsFile());
            return judged(quits.size() == 1 && inFile.equals(AT_THE_QUIT),
                    "quit events " + quits + " (one); the file holds \"" + inFile + "\" (" + AT_THE_QUIT + ")");
        }

        @Override
        String standing() {
            return "the client hung up, the player is still on; quit events " + quits;
        }
    }

    /**
     * The player is saved every tick. Each tick the check writes the tick into the container, so the file says at the
     * end of which tick it was written. The click's handler stores "untidy" and queues the task that stores "tidy";
     * that task first reads the file, which must be of the tick before and still hold what was stored before the click.
     *
     * <p>Only the autosave is measured. A quit, or the kick of a second login, between the click and its task also
     * saves the player, and that is not tried here.
     */
    private static final class ClickIsTidied extends RealPlayerCheck {
        private static final NamespacedKey WRITTEN = new NamespacedKey("hallonia_spike", "real_player_check_tick");
        private static final String CLEAN = "clean";
        private static final String UNTIDY = "untidy";
        private static final String TIDY = "tidy";
        /** The first slot of the hotbar, in the player's own screen. */
        private static final int HOTBAR_FIRST = 36;
        private int sentAt = -1;
        private int clickedAt = -1;
        private int tidiedAt = -1;
        private String inFileAtTheTask = NOTHING;
        private int fileOfTickAtTheTask = -1;

        ClickIsTidied() {
            super(2);
        }

        @Override
        public String id() {
            return "real_player_click_is_tidied_before_the_game_saves";
        }

        @Override
        public String claim() {
            return "A task that a click's handler queues has run before the next autosave of the player, who is "
                    + "saved every tick; a quit or a second login's kick before the task runs is not tried";
        }

        @Override
        void joined() {
            isAutosavedEachTick();
            self().getInventory().setItem(0, new ItemStack(Material.DIAMOND));
            store(self(), CLEAN);
        }

        @EventHandler
        public void onClick(InventoryClickEvent event) {
            if (isMine((Player) event.getWhoClicked())) {
                event.setCancelled(true);
                clickedAt = Bukkit.getCurrentTick();
                store(self(), UNTIDY);
                Bukkit.getScheduler().runTask(plugin(), this::tidy);
            }
        }

        private void tidy() {
            Player saved = fromItsFile();
            inFileAtTheTask = storedIn(saved);
            fileOfTickAtTheTask = writtenAt(saved);
            tidiedAt = Bukkit.getCurrentTick();
            store(self(), TIDY);
        }

        private static int writtenAt(Player saved) {
            return saved.getPersistentDataContainer().getOrDefault(WRITTEN, PersistentDataType.INTEGER, -1);
        }

        @Override
        Outcome play() {
            int now = Bukkit.getCurrentTick();
            self().getPersistentDataContainer().set(WRITTEN, PersistentDataType.INTEGER, now);
            if (sentAt < 0) {
                clickOnceSavedEveryTick(now);
                return null;
            }
            if (tidiedAt < 0 || tidiedAt == now) {
                return null;
            }
            String after = storedIn(fromItsFile());
            return judged(inFileAtTheTask.equals(CLEAN) && fileOfTickAtTheTask == tidiedAt - 1 && after.equals(TIDY),
                    standing() + "; the next save held \"" + after + "\" (" + TIDY + ")");
        }

        private void clickOnceSavedEveryTick(int now) {
            if (fromFile().map(ClickIsTidied::writtenAt).orElse(-1) == now - 1) {
                player.click(HOTBAR_FIRST);
                sentAt = now;
            }
        }

        @Override
        String standing() {
            return "click sent in tick " + sentAt + ", handled in " + clickedAt + ", its task ran in " + tidiedAt
                    + "; the file was then of tick " + fileOfTickAtTheTask + " (the one before) and held \""
                    + inFileAtTheTask + "\" (" + CLEAN + ")";
        }
    }

    /**
     * Three quits, one after the other, each of a player new to the server. The player ticks with the world, and the
     * server looks at its connections after that. So a client that goes away is mostly seen first by the player's own
     * tick, which closes the screen of a player who still counts as here. A client that goes between the two is seen
     * first by the connections, and then the player counts as gone when its screen closes. No check can run at that
     * moment, so the third quit is made by a call of the check's own ({@link RealPlayer#hangUpAfterItsTick}).
     *
     * <p>A trade screen is open each time. The cursor in the player's own inventory, or in another screen, is not
     * tried.
     *
     * @platform.paper screen-at-a-quit: ServerPlayer#tick closes the screen of a player whose connection is closed
     *     (CANT_USE), so cursor and trade slots go back into the inventory; else PlayerList#remove closes it
     *     (DISCONNECT) and they are dropped. Either way before the quit event and the save. After the save the player's
     *     own inventory is closed too (UNLOADED), which drops only what is in its small crafting grid. Read in the jar
     *     of 26.3 build 273 and seen on that server, the grid apart.
     * @platform.neoforge screen-at-a-quit: The game's own tick does not ask for the connection. It closes the screen as
     *     it removes the player, after the save, so they are always dropped. Read in the game's 26.3 jar. Not built.
     */
    private static final class HeldIsInNoFile extends RealPlayerCheck {
        private static final ItemStack ON_THE_CURSOR = new ItemStack(Material.DIAMOND, 3);
        private static final ItemStack FIRST_PAID = new ItemStack(Material.EMERALD, 5);
        private static final ItemStack SECOND_PAID = new ItemStack(Material.GOLD_INGOT, 7);
        /** In the inventory, so that a file that holds it is known to have been written. */
        private static final ItemStack CARRIED = new ItemStack(Material.BREAD, 2);
        /** Room for two of the three on the cursor. */
        private static final ItemStack NEARLY_A_STACK = new ItemStack(Material.DIAMOND, 62);
        private static final ItemStack FILLING = new ItemStack(Material.COBBLESTONE, 64);
        /** An inventory's 36 slots without the two of {@link #CARRIED} and {@link #NEARLY_A_STACK}. */
        private static final int FILLED = 34 * 64;

        private enum Quit {
            WITH_ROOM(InventoryCloseEvent.Reason.CANT_USE,
                    Map.of(Material.BREAD, 2),
                    Map.of(Material.BREAD, 2, Material.DIAMOND, 3, Material.EMERALD, 5, Material.GOLD_INGOT, 7),
                    Map.of()),
            WITHOUT_ROOM(InventoryCloseEvent.Reason.CANT_USE,
                    Map.of(Material.BREAD, 2, Material.DIAMOND, 62, Material.COBBLESTONE, FILLED),
                    Map.of(Material.BREAD, 2, Material.DIAMOND, 64, Material.COBBLESTONE, FILLED),
                    Map.of(Material.DIAMOND, 1, Material.EMERALD, 5, Material.GOLD_INGOT, 7)),
            SEEN_AFTER_THE_PLAYERS_TICK(InventoryCloseEvent.Reason.DISCONNECT,
                    Map.of(Material.BREAD, 2),
                    Map.of(Material.BREAD, 2),
                    Map.of(Material.DIAMOND, 3, Material.EMERALD, 5, Material.GOLD_INGOT, 7));

            private final List<String> events;
            private final Map<Material, Integer> inFileWhileHeld;
            private final Map<Material, Integer> inFileAfter;
            private final Map<Material, Integer> onTheGround;

            Quit(InventoryCloseEvent.Reason closing, Map<Material, Integer> inFileWhileHeld,
                 Map<Material, Integer> inFileAfter, Map<Material, Integer> onTheGround) {
                this.events = List.of(closed(closing), QUIT);
                this.inFileWhileHeld = new TreeMap<>(inFileWhileHeld);
                this.inFileAfter = new TreeMap<>(inFileAfter);
                this.onTheGround = new TreeMap<>(onTheGround);
            }
        }

        private static final String QUIT = "quit";
        /** Stored in the container at the quit: a file that holds it was written after the quit event. */
        private static final String SAVED_AFTER_THE_QUIT = "saved after the quit";
        private final Iterator<Quit> toCome = List.of(Quit.values()).iterator();
        /** What closed and the quit, in their order, up to the save that follows the quit. */
        private final List<String> events = new ArrayList<>();
        /** What closed after that save: told, not judged, as nothing of it can be in the file. */
        private final List<String> afterTheSave = new ArrayList<>();
        private final List<String> seen = new ArrayList<>();
        private boolean asClaimed = true;
        private Quit quit = toCome.next();
        private Map<Material, Integer> whileHeld;

        HeldIsInNoFile() {
            super(3);
        }

        @Override
        public String id() {
            return "real_player_cursor_and_trade_slots_are_in_no_file";
        }

        @Override
        public String claim() {
            return "With a trade screen open, what is on the cursor and in the trade's two slots is in no save while "
                    + "held. At a quit that screen closes before the quit event, and each piece is there once: in the "
                    + "inventory, what finds no room on the ground; all on the ground if the server handles the closed "
                    + "connection before the player's next tick, which the check brings about by its own call";
        }

        private static String closed(InventoryCloseEvent.Reason reason) {
            return "closed " + reason;
        }

        @EventHandler
        public void onClose(InventoryCloseEvent event) {
            if (!isMine((Player) event.getPlayer())) {
                return;
            }
            String closing = closed(event.getReason());
            events.add(closing);
            if (events.contains(QUIT) && storedIn(fromItsFile()).equals(SAVED_AFTER_THE_QUIT)) {
                events.remove(events.size() - 1);
                afterTheSave.add(closing);
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            if (isMine(event.getPlayer())) {
                events.add(QUIT);
                store(event.getPlayer(), SAVED_AFTER_THE_QUIT);
            }
        }

        @Override
        Outcome play() {
            if (whileHeld == null) {
                return holdSaveAndLeave();
            }
            if (isOn()) {
                return null;
            }
            compare();
            if (!toCome.hasNext()) {
                return judged(asClaimed, String.join("; ", seen));
            }
            startOver();
            return null;
        }

        private Outcome holdSaveAndLeave() {
            Inventory carried = self().getInventory();
            carried.addItem(CARRIED.clone());
            if (quit == Quit.WITHOUT_ROOM) {
                carried.addItem(NEARLY_A_STACK.clone());
                while (carried.firstEmpty() >= 0) {
                    carried.setItem(carried.firstEmpty(), FILLING.clone());
                }
            }
            Merchant merchant = Bukkit.createMerchant();
            MerchantRecipe trade = new MerchantRecipe(new ItemStack(Material.STICK), 1);
            trade.addIngredient(new ItemStack(Material.PAPER));
            merchant.setRecipes(List.of(trade));
            if (self().openMerchant(merchant, true) == null) {
                return Outcome.fail("cannot stage: the trade screen did not open");
            }
            Inventory slots = self().getOpenInventory().getTopInventory();
            slots.setItem(0, FIRST_PAID.clone());
            slots.setItem(1, SECOND_PAID.clone());
            self().setItemOnCursor(ON_THE_CURSOR.clone());
            if (!ON_THE_CURSOR.equals(self().getItemOnCursor()) || !FIRST_PAID.equals(slots.getItem(0))
                    || !SECOND_PAID.equals(slots.getItem(1))) {
                return Outcome.fail("cannot stage: held are " + self().getItemOnCursor() + ", " + slots.getItem(0)
                        + " and " + slots.getItem(1));
            }
            self().saveData();
            whileHeld = inTheFile();
            if (quit == Quit.SEEN_AFTER_THE_PLAYERS_TICK) {
                player.hangUpAfterItsTick();
            } else {
                player.hangUp();
            }
            return null;
        }

        private void compare() {
            Map<Material, Integer> after = inTheFile();
            Map<Material, Integer> lying = new TreeMap<>();
            floor.itemsLying().forEach(item -> add(lying, item.getItemStack()));
            asClaimed &= events.equals(quit.events) && whileHeld.equals(quit.inFileWhileHeld)
                    && after.equals(quit.inFileAfter) && lying.equals(quit.onTheGround);
            seen.add(quit + ": " + events + " (" + quit.events + "), after the save " + afterTheSave
                    + ", in the file while held " + whileHeld + " (" + quit.inFileWhileHeld + "), after the quit "
                    + after + " (" + quit.inFileAfter + "), on the ground " + lying + " (" + quit.onTheGround + ")");
        }

        /** The next quit, with nothing left of the one before. */
        private void startOver() {
            RealPlayer.takeAway(login);
            floor.itemsLying().forEach(Item::remove);
            events.clear();
            afterTheSave.clear();
            whileHeld = null;
            quit = toCome.next();
            player = RealPlayer.join(login, floor.middle());
        }

        /** How much of each kind a second player gets from the file, wherever the player had it. */
        private Map<Material, Integer> inTheFile() {
            Player saved = fromItsFile();
            Map<Material, Integer> found = new TreeMap<>();
            add(found, saved.getInventory().getContents());
            add(found, saved.getEnderChest().getContents());
            add(found, saved.getItemOnCursor());
            return found;
        }

        private static void add(Map<Material, Integer> found, ItemStack... stacks) {
            for (ItemStack stack : stacks) {
                if (stack != null && !stack.isEmpty()) {
                    found.merge(stack.getType(), stack.getAmount(), Integer::sum);
                }
            }
        }

        @Override
        String standing() {
            return quit + ": the client went with the screen open, the player is still on; in the file " + whileHeld
                    + ", events " + events + "; before that " + seen;
        }
    }

    /**
     * One player goes away and comes back three times; what is in its container is stored once, before the first. It
     * stands in the End and its respawn point is there too, so it never changes world: the third way is the game's
     * respawn after the End's credits, with the reason END_PORTAL, and not the arrival in another world.
     */
    private static final class ContainerOutlives extends RealPlayerCheck {
        private static final String VALUE = "kept";
        private static final int BREAD = 2;

        /** Each way, the reason the game gives as the player comes back, and the bread it then has. */
        private enum Way {
            DEATH_THAT_DROPS("DEATH", 0),
            DEATH_THAT_KEEPS("DEATH", BREAD),
            THE_END("END_PORTAL", BREAD);

            private final String reason;
            private final int breadLeft;

            Way(String reason, int breadLeft) {
                this.reason = reason;
                this.breadLeft = breadLeft;
            }
        }

        private final List<String> reasons = new ArrayList<>();
        private final List<String> seen = new ArrayList<>();
        private boolean asClaimed = true;
        private int next;

        ContainerOutlives() {
            super(4);
        }

        @Override
        public String id() {
            return "real_player_container_outlives_death_and_the_end";
        }

        @Override
        public String claim() {
            return "A player's container is as it was after a death with keepInventory off, one with it on, and the "
                    + "respawn after the End's credits; the respawn point is in the End, so no change of world is "
                    + "shown";
        }

        @Override
        void joined() {
            World end = floor.world();
            Boolean before = end.getGameRuleValue(GameRules.KEEP_INVENTORY);
            ending.onEnd(() -> end.setGameRule(GameRules.KEEP_INVENTORY, before));
            self().setRespawnLocation(floor.middle(), true);
            store(self(), VALUE);
            goAway(Way.values()[0]);
        }

        @EventHandler
        public void onRespawn(PlayerRespawnEvent event) {
            if (isMine(event.getPlayer())) {
                reasons.add(event.getRespawnReason().name());
            }
        }

        private void goAway(Way way) {
            floor.itemsLying().forEach(Item::remove);
            self().getInventory().clear();
            self().getInventory().addItem(new ItemStack(Material.BREAD, BREAD));
            if (way == Way.THE_END) {
                player.leaveTheEnd();
            } else {
                floor.world().setGameRule(GameRules.KEEP_INVENTORY, way == Way.DEATH_THAT_KEEPS);
                self().setHealth(0.0);
            }
            player.askToRespawn();
        }

        @Override
        Outcome play() {
            if (reasons.size() <= next) {
                return null;
            }
            judgeBackFrom(Way.values()[next]);
            next++;
            if (next < Way.values().length) {
                goAway(Way.values()[next]);
                return null;
            }
            backNow().saveData();
            String inFile = storedIn(fromItsFile());
            return judged(asClaimed && inFile.equals(VALUE),
                    String.join("; ", seen) + "; then in the file \"" + inFile + "\" (" + VALUE + ")");
        }

        /** Asked of the server, in case a player who comes back is another object. */
        private Player backNow() {
            Player back = Bukkit.getPlayer(login.id());
            if (back == null) {
                throw new IllegalStateException("back, but not on the server");
            }
            return back;
        }

        private void judgeBackFrom(Way way) {
            Player back = backNow();
            String reason = reasons.get(next);
            int bread = count(back.getInventory(), Material.BREAD);
            asClaimed &= !back.isDead() && back.getWorld().equals(floor.world()) && reason.equals(way.reason)
                    && bread == way.breadLeft && storedIn(back).equals(VALUE);
            seen.add(way + ": back by " + reason + " (" + way.reason + ") in " + back.getWorld().getName() + " with "
                    + bread + " bread (" + way.breadLeft + ") and \"" + storedIn(back) + "\" (" + VALUE + ")"
                    + (back.isDead() ? ", dead" : ""));
        }

        @Override
        String standing() {
            return "not back from " + Way.values()[Math.min(next, Way.values().length - 1)] + "; before that " + seen;
        }
    }

    private static final class SecondLogin extends RealPlayerCheck {
        private static final String BEFORE = "before";
        private static final String AT_THE_QUIT = "at the quit";
        private final List<String> events = new ArrayList<>();
        private boolean asked;

        SecondLogin() {
            super(5);
        }

        @Override
        public String id() {
            return "real_player_second_login_kicks_quits_and_saves_first";
        }

        @Override
        public String claim() {
            return "A second login of the same player kicks the first, who quits and is saved, and then the second "
                    + "reads that file; that the login waits for this is not shown here";
        }

        @EventHandler
        public void onKick(PlayerKickEvent event) {
            if (isMine(event.getPlayer())) {
                events.add("kick " + event.getCause());
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            if (isMine(event.getPlayer())) {
                events.add("quit " + event.getReason());
                store(event.getPlayer(), AT_THE_QUIT);
            }
        }

        @Override
        Outcome play() {
            if (!asked) {
                store(self(), BEFORE);
                self().saveData();
                RealPlayer.beginSecondLogin(login);
                asked = true;
                return null;
            }
            if (isOn()) {
                return null;
            }
            List<String> expected = List.of("kick DUPLICATE_LOGIN", "quit KICKED");
            Player second = RealPlayer.join(login, floor.middle()).asPlayer();
            return judged(events.equals(expected) && second != self() && storedIn(second).equals(AT_THE_QUIT),
                    "events " + events + " (" + expected + "); the second player joined with \"" + storedIn(second)
                            + "\" (" + AT_THE_QUIT + ")");
        }

        @Override
        String standing() {
            return "the first player is still on; events " + events;
        }
    }

    /**
     * The clean-up that every check here ends with, for a player who has all its files, beside two files and a folder
     * that only begin with its id. Then the set-up of a check whose login has a file already: it must refuse, and its
     * end must leave the file.
     */
    private static final class CleanUpIsExact extends RealPlayerCheck {
        private static final String WENT_THROUGH = "went through";
        private final RealPlayer.Login taken = RealPlayer.Login.of("HalloniaCheck6b");
        private boolean hungUp;

        CleanUpIsExact() {
            super(6);
        }

        @Override
        public String id() {
            return "real_player_clean_up_deletes_only_its_own_files";
        }

        @Override
        public String claim() {
            return "The clean-up of a real player deletes the files the server keeps of it, and none that only begins "
                    + "with its id; the set-up for an id that has a file already is refused, and that file stays";
        }

        @Override
        Outcome play() {
            if (!hungUp) {
                // The save at the quit then keeps this one as the data before it.
                self().saveData();
                player.hangUp();
                hungUp = true;
                return null;
            }
            if (isOn()) {
                return null;
            }
            List<Path> own = RealPlayer.ownFilesOf(login);
            Path data = own.get(0);
            Path statistics = own.get(2);
            List<Path> others = List.of(besides(data, ".dat.keep"), besides(statistics, "-note"),
                    besides(data, "-folder"));
            putFile(others.get(0));
            putFile(others.get(1));
            putFolder(others.get(2));
            List<String> ownBefore = there(own);
            RealPlayer.takeAway(login);
            List<String> ownAfter = there(own);
            List<String> othersAfter = there(others);

            Path file = RealPlayer.ownFilesOf(taken).get(0);
            putFile(file);
            String answer = setUpForTaken();
            boolean fileStays = Files.exists(file);
            boolean asClaimed = ownBefore.containsAll(named(own.subList(0, 2))) && ownAfter.isEmpty()
                    && othersAfter.equals(named(others)) && !answer.equals(WENT_THROUGH) && fileStays;
            return judged(asClaimed, withoutIds("its own files before " + ownBefore + ", after " + ownAfter
                    + " ([]); the others after " + othersAfter + " (" + named(others) + "); the set-up for an id with "
                    + "a file: \"" + answer + "\" (refused), that file " + (fileStays ? "stays" : "is gone")
                    + " (stays)"));
        }

        private String setUpForTaken() {
            RealPlayerCheck another = new FileHoldsBoth(taken);
            try {
                another.setUp();
                return WENT_THROUGH;
            } catch (IllegalStateException refused) {
                return refused.getMessage();
            } finally {
                another.ending.end();
            }
        }

        private Path besides(Path file, String afterTheId) {
            return file.resolveSibling(login.id() + afterTheId);
        }

        private void putFile(Path file) {
            putInPlace(file, () -> Files.writeString(file, "a check's own", StandardOpenOption.CREATE_NEW));
        }

        private void putFolder(Path folder) {
            putInPlace(folder, () -> Files.createDirectory(folder));
        }

        /** Made new, or not at all; and gone again at the check's end. */
        private void putInPlace(Path path, Callable<Path> making) {
            inFiles(making);
            ending.onEnd(() -> inFiles(() -> Files.deleteIfExists(path)));
        }

        private static void inFiles(Callable<?> step) {
            try {
                step.call();
            } catch (IOException failed) {
                throw new UncheckedIOException(failed);
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        }

        private static List<String> there(List<Path> paths) {
            return named(paths.stream().filter(Files::exists).toList());
        }

        private static List<String> named(List<Path> paths) {
            return paths.stream().map(path -> path.getParent().getFileName() + "/" + path.getFileName()).toList();
        }

        /** The ids are new in every run; the detail is not to be. */
        private String withoutIds(String detail) {
            return detail.replace(login.id().toString(), "<id>").replace(taken.id().toString(), "<taken>");
        }

        @Override
        String standing() {
            return "the client hung up, the player is still on";
        }
    }
}
