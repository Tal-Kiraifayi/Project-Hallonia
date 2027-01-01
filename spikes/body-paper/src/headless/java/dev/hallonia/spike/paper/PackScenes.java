package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;

/**
 * The staging of the cases of the stored-record page's section 10.4 that are one action over the pack's open window: b
 * to d, f to h, j to m, p, q and s of its table, and t. Shared by the checks of a write that is good
 * ({@link ShadowRecordChecks}) and those of one that throws ({@link StandstillChecks}). Not here: i (bundles), n, o, r,
 * and a handler before ours at HIGHEST or at MONITOR.
 */
final class PackScenes {
    /**
     * One case.
     *
     * @param setUp what lies in the pack and with the owner before the window is opened
     * @param cursor what is put on the cursor once the window is open; null for nothing
     * @param adds what the file holds after it more than before, apart from the cursor; null: not demanded
     * @param notSo what is not so in the slots, the cursor and the hands once it is done, null if all is; null: not
     *     demanded
     */
    record Scene(String name, Runnable setUp, ItemStack cursor, Runnable action, Map<Material, Integer> adds,
                 Supplier<String> notSo) {
    }

    private final ShadowRecordChecks.ShadowCheck check;
    private final List<Scene> scenes = new ArrayList<>();

    PackScenes(ShadowRecordChecks.ShadowCheck check) {
        this.check = check;
    }

    /** Made anew for each run: a case may count its own events. */
    List<Scene> all() {
        ItemStack bread = new ItemStack(Material.BREAD, 3);
        ItemStack logs = new ItemStack(Material.OAK_LOG, 6);
        Runnable nothing = () -> {
        };
        Runnable twoSlots = () -> drag(1, 2);
        // b. both in one tick
        scenes.add(new Scene("b. pick-up and put-down in one tick", () -> check.setSlot(0, bread.clone()), null, () -> {
            click(0, 0, "PICKUP");
            click(1, 0, "PICKUP");
        }, null, () -> unless(slot(0, null, 0) && slot(1, Material.BREAD, 3) && cursor(null, 0),
                "b: the three bread should be in slot 1, slot 0 and the cursor empty")));
        // c. a drag inside the pack only
        scenes.add(new Scene("c. a drag inside the pack only", nothing, logs, twoSlots, null, null));
        // d. a drag over the pack and the owner's inventory
        scenes.add(new Scene("d. a mixed drag", nothing, logs, () -> drag(1, ShadowRecordChecks.HOTBAR_RAW), null,
                null));
        // f. a number key swap: our own exchange, written by us; whether the game then announces the hotbar slot
        // too is in the trace, and not demanded
        scenes.add(new Scene("f. a number key swap", () -> {
            check.setSlot(0, bread.clone());
            check.self().getInventory().setItem(0, new ItemStack(Material.OAK_LOG, 5));
        }, null, () -> click(0, 0, "SWAP"), null, null));
        add("g. a right click puts one of three down", new ItemStack(Material.BREAD, 3), nothing,
                () -> click(1, 1, "PICKUP"), Map.of(Material.BREAD, 3),
                () -> unless(slot(1, Material.BREAD, 1) && cursor(Material.BREAD, 2),
                        "g: one bread should be in slot 1 and two on the cursor"));
        add("h. a swap with the cursor in the pack", logs, () -> check.setSlot(0, bread.clone()),
                () -> click(0, 0, "PICKUP"), Map.of(Material.OAK_LOG, 6),
                () -> unless(slot(0, Material.OAK_LOG, 6) && cursor(Material.BREAD, 3),
                        "h: the logs should be in slot 0 and the bread on the cursor"));
        // t. a merge into a held stack: all five are one stack in the pack, and the cursor is empty
        add("t. a put-down onto an equal stack", new ItemStack(Material.BREAD, 3),
                () -> check.setSlot(1, new ItemStack(Material.BREAD, 2)), () -> click(1, 0, "PICKUP"),
                Map.of(Material.BREAD, 3), () -> unless(slot(1, Material.BREAD, 5) && cursor(null, 0),
                        "t: five bread should be in slot 1 and the cursor empty"));
        add("j. one put down, then the rest into the hotbar, in one tick", logs, nothing, () -> {
            click(1, 1, "PICKUP");
            click(ShadowRecordChecks.HOTBAR_RAW, 0, "PICKUP");
        }, Map.of(Material.OAK_LOG, 6),
                () -> unless(slot(1, Material.OAK_LOG, 1) && ownersLogs(0, 5) && cursor(null, 0),
                        "j: one log should be in slot 1, five in the owner's slot 0, and the cursor empty"));
        // Cancelled before our HIGHEST: no write of ours counted the cursor, so the file has none of it.
        add("k. a click cancelled by another handler before ours", bread.clone(), nothing,
                with(probe -> probe.beforeOurs = click -> click.setCancelled(true),
                        () -> click(1, 0, "PICKUP")), Map.of(),
                () -> unless(slot(1, null, 0) && cursor(Material.BREAD, 3),
                        "k: nothing should have moved: slot 1 empty, the bread on the cursor"));
        add("k. a click cancelled by another handler after ours", bread.clone(), nothing,
                with(probe -> probe.afterOurs = click -> click.setCancelled(true),
                        () -> click(1, 0, "PICKUP")), Map.of(Material.BREAD, 3),
                () -> unless(slot(1, null, 0) && cursor(Material.BREAD, 3),
                        "k: nothing should have moved: slot 1 empty, the bread on the cursor"));
        // m. another handler after ours cancels, puts the stack into the off hand and clears the cursor: nothing
        // announces the off hand, and MONITOR must write what is left
        add("m. cancelled, and the stack put into the off hand", bread.clone(), nothing,
                with(probe -> probe.afterOurs = click -> {
                    click.setCancelled(true);
                    Player who = (Player) click.getWhoClicked();
                    who.getInventory().setItemInOffHand(who.getItemOnCursor().clone());
                    who.setItemOnCursor(null);
                }, () -> click(1, 0, "PICKUP")), Map.of(Material.BREAD, 3),
                () -> unless(slot(1, null, 0) && cursor(null, 0)
                        && check.self().getInventory().getItemInOffHand().getType() == Material.BREAD
                        && check.self().getInventory().getItemInOffHand().getAmount() == 3,
                        "m: all three bread should be in the off hand, slot 1 empty and the cursor empty"));
        // A refused or cancelled drag is not saved: its stack is back on the cursor, and a cursor is in no file.
        add("k. a drag cancelled by another handler after ours", logs, nothing,
                with(probe -> probe.dragAfterOurs = drag -> drag.setCancelled(true), twoSlots), Map.of(),
                () -> unless(slot(1, null, 0) && slot(2, null, 0) && cursor(Material.OAK_LOG, 6),
                        "k: the cancelled drag should leave slots 1 and 2 empty and the logs on the cursor"));
        add("l. cancelled, and the cursor's stack put into the inventory", bread.clone(), nothing,
                with(probe -> probe.afterOurs = click -> {
                    click.setCancelled(true);
                    Player who = (Player) click.getWhoClicked();
                    who.getInventory().addItem(who.getItemOnCursor().clone());
                    who.setItemOnCursor(null);
                }, () -> click(1, 0, "PICKUP")), Map.of(Material.BREAD, 3),
                () -> unless(slot(1, null, 0) && cursor(null, 0) && ownersBread() == 3,
                        "l: slot 1 and the cursor should be empty and the owner hold all three bread"));
        add("p. the window closed in the click", bread.clone(), nothing,
                with(probe -> probe.afterOurs = click -> click.getWhoClicked().closeInventory(),
                        () -> click(1, 0, "PICKUP")), Map.of(Material.BREAD, 3),
                () -> unless(slot(1, null, 0) && cursor(null, 0) && ownersBread() == 3,
                        "p: slot 1 should be empty and the three bread with the owner"));
        // p. the window closed by a handler after ours in a drag's own event: the game still fills the slots
        add("p. the window closed in a drag", logs, nothing,
                with(probe -> probe.dragMonitorAfterOurs = drag -> drag.getWhoClicked().closeInventory(), twoSlots),
                Map.of(Material.OAK_LOG, 6),
                () -> unless(slot(1, Material.OAK_LOG, 3) && slot(2, Material.OAK_LOG, 3) && cursor(null, 0),
                        "p: the drag should have filled slots 1 and 2 with three logs each"));
        int[] drags = {0};
        add("q. two drags in one tick, the first cancelled", logs, nothing,
                with(probe -> probe.dragAfterOurs = drag -> drag.setCancelled(drags[0]++ == 0), () -> {
                    twoSlots.run();
                    drag(3, 4);
                }), Map.of(Material.OAK_LOG, 6),
                () -> unless(slot(1, null, 0) && slot(2, null, 0) && slot(3, Material.OAK_LOG, 3)
                        && slot(4, Material.OAK_LOG, 3) && cursor(null, 0),
                        "q: slots 1 and 2 should be empty, 3 and 4 hold three logs each, and the cursor be empty"));
        // s. the cancel of a shift-click that wears a piece is taken back by another handler
        add("s. the cancel of a shift-click that wears is taken back", null, () -> {
            check.bare(36);
            check.self().getInventory().setItem(0, new ItemStack(Material.IRON_HELMET));
        }, with(probe -> probe.afterOurs = click -> click.setCancelled(false),
                () -> click(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE")), Map.of(),
                () -> unless(slot(36, Material.IRON_HELMET, 1) && check.self().getInventory().getItem(0) == null,
                        "s: the helmet should be worn in slot 36 and gone from the owner's slot"));
        // s2. a held piece put on a marker, cancelled before ours and un-cancelled after it: the game swaps it
        add("s. a marker click cancelled before ours and un-cancelled after", new ItemStack(Material.IRON_CHESTPLATE),
                () -> check.bare(37), with(probe -> {
                    probe.beforeOurs = click -> click.setCancelled(true);
                    probe.afterOurs = click -> click.setCancelled(false);
                }, () -> click(37, 0, "PICKUP")), Map.of(Material.IRON_CHESTPLATE, 1),
                () -> unless(slot(37, Material.IRON_CHESTPLATE, 1), "s: the chestplate should be in slot 37"));
        return scenes;
    }

    private void add(String name, ItemStack cursor, Runnable setUp, Runnable action, Map<Material, Integer> adds,
                     Supplier<String> notSo) {
        scenes.add(new Scene(name, setUp, cursor, action, adds, notSo));
    }

    /** One click of the owner's, handled at once. */
    private void click(int rawSlot, int button, String input) {
        check.player.clickNow(rawSlot, button, input);
    }

    /** What is on the cursor spread evenly over these two slots. */
    private void drag(int one, int other) {
        click(ShadowRecordChecks.OUTSIDE_THE_WINDOW, 0, "QUICK_CRAFT");
        click(one, 1, "QUICK_CRAFT");
        click(other, 1, "QUICK_CRAFT");
        click(ShadowRecordChecks.OUTSIDE_THE_WINDOW, 2, "QUICK_CRAFT");
    }

    /** The action with another plugin's handler listening for it, registered after ours, and gone again after. */
    private Runnable with(Consumer<ShadowRecordChecks.Interferer> how, Runnable action) {
        return () -> {
            ShadowRecordChecks.Interferer probe = new ShadowRecordChecks.Interferer();
            how.accept(probe);
            check.hear(probe);
            try {
                action.run();
            } finally {
                HandlerList.unregisterAll(probe);
            }
        };
    }

    private static String unless(boolean so, String line) {
        return so ? null : line;
    }

    private boolean slot(int index, Material kind, int amount) {
        ItemStack there = check.packInventory().getItem(index);
        if (kind == null) {
            return Items.isNothing(there) || CompanionPack.isMarker(there);
        }
        return there != null && there.getType() == kind && there.getAmount() == amount;
    }

    private boolean ownersLogs(int index, int amount) {
        ItemStack there = check.self().getInventory().getItem(index);
        return there != null && there.getType() == Material.OAK_LOG && there.getAmount() == amount;
    }

    private int ownersBread() {
        return check.inInventory(check.self()).getOrDefault(Material.BREAD, 0);
    }

    private boolean cursor(Material kind, int amount) {
        ItemStack held = check.self().getItemOnCursor();
        return kind == null ? Items.isNothing(held) : held.getType() == kind && held.getAmount() == amount;
    }
}
