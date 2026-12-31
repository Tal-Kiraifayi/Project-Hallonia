package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * The server's side of the stop and kill start check (stop_kill_check.py, the stored-record page's section 6, step 5,
 * slice 8 of 10.8). It takes lines typed into the server's console, {@code startcheck <step> <id>}, and answers
 * each with one line, {@code HALLONIA|startcheck|<step>|...}, which the script reads. Registered only by
 * the start option, which counts in the start check's own world alone ({@link SpikePlugin}).
 *
 * <p>The owner is the game's own player on a connection in memory ({@link RealPlayer}): a real join, file, inventory,
 * container, window and clicks, with no client. A person at a client is what is left for a manual case. The pack and
 * the owner's things are set through the same seams the checks use; every move between them is a click of that player.
 * What a step changes after the demo's last tick (a task run once, scheduled after the demo's own) is what the
 * script's stop, and its save, have to find in the record.
 *
 * <p>The player does not answer the server's keep-alive, so the server takes it off after about 30 seconds: each case
 * stays well under that, and the script fails a case whose player left before its end.
 *
 * @platform.paper start-check-driver: ServerCommandEvent for the console's line, the scheduler for the moment after the
 *     demo's tick, Bukkit#savePlayers and Bukkit#shutdown. Tested in a local run on 2026-12-27.
 * @platform.neoforge start-check-driver: Not built.
 */
final class StartCheckDriver implements Listener {
    private static final String COMMAND = "startcheck ";
    private static final String LINE = "HALLONIA|startcheck|";
    /** What a case puts in the pack, by slot, and in the owner's inventory: the script's expectations are these. */
    static final Map<Integer, ItemStack> PACK_AT_FIRST = Map.of(0, new ItemStack(Material.BREAD, 8),
            1, new ItemStack(Material.OAK_LOG, 20), 2, new ItemStack(Material.COBBLESTONE, 10));
    private static final ItemStack INVENTORY_AT_FIRST = new ItemStack(Material.DIAMOND, 3);
    private static final ItemStack ADDED_LATER = new ItemStack(Material.DIAMOND, 5);
    /** What the companion picks up in the last tick before the stop: in no event, and in no record until the stop's. */
    private static final ItemStack PICKED_UP = new ItemStack(Material.COAL, 5);
    private static final int PICKED_UP_SLOT = 3;
    private static final int LOGS_SLOT = 1;
    private static final int COBBLE_SLOT = 2;
    /** Ticks to let the demo's own tick write what a step changed. */
    private static final long SETTLE_TICKS = 3;

    private final Plugin plugin;
    private final DemoMode demo;
    private final Map<UUID, RealPlayer> players = new TreeMap<>();

    StartCheckDriver(Plugin plugin, DemoMode demo) {
        this.plugin = plugin;
        this.demo = demo;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onConsole(ServerCommandEvent event) {
        String typed = event.getCommand();
        if (!typed.startsWith(COMMAND)) {
            return;
        }
        event.setCancelled(true);
        String[] words = typed.substring(COMMAND.length()).trim().split("\\s+");
        try {
            run(words[0], UUID.fromString(words[1]));
        } catch (RuntimeException threw) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "HALLONIA|startcheck|trace", threw);
            say(words[0], "broke " + threw.getClass().getSimpleName() + " " + threw.getMessage());
        }
    }

    private void run(String step, UUID id) {
        switch (step) {
            case "join" -> join(id);
            case "show" -> show(step, id);
            case "fill" -> fill(id);
            case "fillsave" -> fillSave(id);
            case "change" -> change(id);
            case "lastchange" -> lastChange(id);
            default -> say(step, "unknown step");
        }
    }

    // ---- the steps ----

    /** The login joins as a login does: its file read, the join event, the demo's companion made in that call. */
    private void join(UUID id) {
        Location spawn = Bukkit.getWorlds().getFirst().getSpawnLocation();
        players.put(id, RealPlayer.join(new RealPlayer.Login(id, "startcheck"), spawn));
        say("join", "companion=" + (demo.of(id) != null));
        show("state", id);
    }

    /** The owner has 3 diamonds and nothing else, the pack bread, logs and cobblestone, and all of it is in the record
     * a few ticks on. */
    private void fill(UUID id) {
        setUp(id);
        Bukkit.getScheduler().runTaskLater(plugin, () -> say("fill", "done"), SETTLE_TICKS);
    }

    /**
     * The owner's things and the pack are set at the start of the next tick, before the demo's own tick, and the game
     * saves its players in that tick's scheduler round after the demo's tick, with no other tick between: the file
     * has the record only if the demo wrote it in its tick, before the save.
     */
    private void fillSave(UUID id) {
        Bukkit.getScheduler().runTask(plugin, () -> setUp(id));
        afterTheDemosTick(() -> {
            Bukkit.savePlayers();
            say("fillsave", "saved");
        });
    }

    /**
     * What no save has seen: the owner opens the pack and shift-clicks the cobblestone out, and is given 5 diamonds
     * more; a few ticks later the demo has written all of it, and the file has none.
     */
    private void change(UUID id) {
        Player owner = players.get(id).asPlayer();
        owner.openInventory(companionOf(id).pack().getInventory());
        players.get(id).clickNow(COBBLE_SLOT, 0, "QUICK_MOVE");
        owner.getInventory().addItem(ADDED_LATER.clone());
        Bukkit.getScheduler().runTaskLater(plugin, () -> say("change", "done"), SETTLE_TICKS);
    }

    /**
     * The owner opens the pack and takes the logs into their hand: the click's own write and the tidying it queues are
     * done in the tick that follows. Then, after the demo's last tick, the companion picks something up and the server
     * is stopped through the plugin's own stop. Only the stop's own last write finds the pick-up, which no event, click
     * or tick has seen.
     */
    private void lastChange(UUID id) {
        Player owner = players.get(id).asPlayer();
        owner.openInventory(companionOf(id).pack().getInventory());
        players.get(id).clickNow(LOGS_SLOT, 0, "PICKUP");
        afterTheDemosTick(() -> {
            companionOf(id).pack().getInventory().setItem(PICKED_UP_SLOT, PICKED_UP.clone());
            show("beforeStop", id);
            Bukkit.shutdown();
        });
    }

    // ---- the setting up and the looking ----

    private void setUp(UUID id) {
        Player owner = players.get(id).asPlayer();
        owner.closeInventory();
        owner.getInventory().clear();
        owner.getInventory().setItem(0, INVENTORY_AT_FIRST.clone());
        DemoCompanion companion = companionOf(id);
        CompanionPack pack = companion.pack();
        for (int slot : CompanionPack.CARRIED_SLOTS) {
            ItemStack item = PACK_AT_FIRST.get(slot);
            pack.getInventory().setItem(slot, item == null ? null : item.clone());
        }
    }

    private DemoCompanion companionOf(UUID id) {
        DemoCompanion companion = demo.of(id);
        if (companion == null) {
            throw new IllegalStateException("no companion");
        }
        return companion;
    }

    /**
     * A task of the next tick, run after the demo's own tick: the demo's repeating task is due each tick, and a task
     * due at the same time runs after it if it was made later, which a task one tick on is (a task with no delay is
     * due now, and so before it).
     */
    private void afterTheDemosTick(Runnable action) {
        Bukkit.getScheduler().runTaskLater(plugin, action, 1L);
    }

    private void show(String label, UUID id) {
        RealPlayer player = players.get(id);
        if (player == null) {
            say(label, "nobody");
            return;
        }
        Player owner = player.asPlayer();
        DemoCompanion companion = demo.of(id);
        List<ItemStack> inPack = new ArrayList<>();
        if (companion != null) {
            for (int slot : CompanionPack.CARRIED_SLOTS) {
                ItemStack item = companion.pack().getInventory().getItem(slot);
                if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
                    inPack.add(item);
                }
            }
            inPack.addAll(companion.keptForThePack());
            if (companion.mealInHand() != null) {
                inPack.add(companion.mealInHand());
            }
        }
        List<ItemStack> onTheGround = owner.getWorld().getNearbyEntities(owner.getLocation(), 16, 16, 16,
                Item.class::isInstance).stream().map(each -> ((Item) each).getItemStack()).toList();
        List<ItemStack> inInventory = java.util.Arrays.asList(owner.getInventory().getContents());
        List<ItemStack> inHand = java.util.Arrays.asList(owner.getItemOnCursor());
        say(label, "online=" + owner.isOnline() + "|pack=" + tally(inPack) + "|inventory=" + tally(inInventory)
                + "|cursor=" + tally(inHand) + "|ground=" + tally(onTheGround));
    }

    /** Each kind with its amount, by name, "-" for nothing: {@code BREAD:8,OAK_LOG:20}. */
    static String tally(List<ItemStack> items) {
        Map<String, Integer> counted = new TreeMap<>();
        for (ItemStack item : items) {
            if (!Items.isNothing(item)) {
                counted.merge(item.getType().name(), item.getAmount(), Integer::sum);
            }
        }
        if (counted.isEmpty()) {
            return "-";
        }
        List<String> parts = new ArrayList<>();
        counted.forEach((kind, amount) -> parts.add(kind + ":" + amount));
        return String.join(",", parts);
    }

    private void say(String step, String what) {
        plugin.getLogger().info(LINE + step + "|" + what);
    }
}
