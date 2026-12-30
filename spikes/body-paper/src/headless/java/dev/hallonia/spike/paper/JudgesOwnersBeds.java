package dev.hallonia.spike.paper;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Bed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * A stand-in for a protection plugin that judges a player's right click on a bed, as WorldGuard, GriefPrevention and
 * Towny do (decision 14). It answers for one owner and writes down each bed it was asked about. The right question is
 * a right click of the main hand with nothing in it on the head block of a bed. Any other click of the owner is a
 * stray, and so is an event that says the owner goes to bed or gets a new respawn point.
 */
final class JudgesOwnersBeds implements Listener {
    private final UUID owner;
    private Predicate<Block> refuses = head -> false;
    private Consumer<Block> duringTheAsk = head -> { };
    private final List<Block> asked = new ArrayList<>();
    private final List<String> strays = new ArrayList<>();

    JudgesOwnersBeds(UUID owner) {
        this.owner = owner;
    }

    JudgesOwnersBeds listen() {
        Checks.listen(this);
        return this;
    }

    void stop() {
        HandlerList.unregisterAll(this);
    }

    /** From now on the owner may not use the beds this says yes to. */
    JudgesOwnersBeds refuses(Predicate<Block> refused) {
        refuses = refused;
        return this;
    }

    /** What another plugin's listener does inside the next question, once. */
    void duringTheNextAsk(Consumer<Block> listenersWork) {
        duringTheAsk = listenersWork;
    }

    /** The head block of each bed asked about, in the order of the questions. */
    List<Block> asked() {
        return asked;
    }

    List<String> strays() {
        return strays;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (!isTheOwners(event)) {
            return;
        }
        Block clicked = event.getClickedBlock();
        boolean isAHead = clicked != null && clicked.getBlockData() instanceof Bed bed && bed.getPart() == Bed.Part.HEAD;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || event.getItem() != null || !isAHead) {
            strays.add(event.getAction() + " " + event.getHand() + " " + event.getItem() + " on " + clicked);
            return;
        }
        asked.add(clicked);
        // Judged as the bed stands there when it is asked about, before what the staged listener does to it.
        boolean refused = refuses.test(clicked);
        Consumer<Block> work = duringTheAsk;
        duringTheAsk = head -> { };
        work.accept(clicked);
        event.setCancelled(refused);
    }

    @EventHandler
    public void onBedEnter(PlayerBedEnterEvent event) {
        noteIfTheOwners(event);
    }

    @EventHandler
    public void onSpawnSet(PlayerSetSpawnEvent event) {
        noteIfTheOwners(event);
    }

    private void noteIfTheOwners(PlayerEvent event) {
        if (isTheOwners(event)) {
            strays.add(event.getEventName() + " in the owner's name");
        }
    }

    private boolean isTheOwners(PlayerEvent event) {
        return event.getPlayer().getUniqueId().equals(owner);
    }
}
