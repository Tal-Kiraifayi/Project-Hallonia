package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.inventory.ItemStack;

/**
 * A stand-in for a protection plugin that judges a player's breaking and placing and does not judge a mob, as
 * GriefPrevention and Towny do (design of 2026-12-29, section 6). It answers for one owner as a check scripts it, block
 * by block, and writes down what it was asked. An owner's break that is not of a marked class, an event with
 * experience, and any block change raised in a mannequin's name at the check's own place are strays: wrong questions,
 * which it leaves alone. A change elsewhere is another check's: the listener hears the whole server, and checks run side
 * by side.
 */
final class JudgesOwnersBlocks implements Listener {
    enum Verdict {
        ALLOW,
        /** As a plugin that cancels the event. */
        CANCEL,
        /** Allowed, but with no drops: only for a break. */
        NO_DROPS,
        /** Not cancelled, but "may not build": only for a placing. */
        CANNOT_BUILD
    }

    /** One placing as the listener saw it: what stood there then, on what, and the piece in the hand. */
    record Placing(Block spot, BlockData standing, Block against, ItemStack hand, BlockData before) {
    }

    private final UUID owner;
    private final Arena place;
    private Function<Block, Verdict> breaks = block -> Verdict.ALLOW;
    private Function<Block, Verdict> places = block -> Verdict.ALLOW;
    private Runnable duringBreak = () -> { };
    private Runnable duringPlace = () -> { };
    private final List<Block> breaksAsked = new ArrayList<>();
    private final List<Placing> placesAsked = new ArrayList<>();
    private final List<String> strays = new ArrayList<>();

    /** Hears nothing until {@link #listen}. The place is the check's own arena. */
    JudgesOwnersBlocks(UUID owner, Arena place) {
        this.owner = owner;
        this.place = place;
    }

    JudgesOwnersBlocks listen() {
        Checks.listen(this);
        return this;
    }

    void stop() {
        HandlerList.unregisterAll(this);
    }

    JudgesOwnersBlocks breaks(Function<Block, Verdict> judged) {
        breaks = judged;
        return this;
    }

    JudgesOwnersBlocks places(Function<Block, Verdict> judged) {
        places = judged;
        return this;
    }

    /** What another plugin's listener does inside the next question about a break, once. */
    void duringTheNextBreak(Runnable listenersWork) {
        duringBreak = listenersWork;
    }

    /** What another plugin's listener does inside the next question about a placing, once. */
    void duringTheNextPlace(Runnable listenersWork) {
        duringPlace = listenersWork;
    }

    List<Block> breaksAsked() {
        return breaksAsked;
    }

    List<Placing> placesAsked() {
        return placesAsked;
    }

    List<String> strays() {
        return strays;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent event) {
        if (!event.getPlayer().getUniqueId().equals(owner)) {
            return;
        }
        if (event.getClass() == BlockBreakEvent.class || event.getExpToDrop() != 0) {
            strays.add(event.getClass().getSimpleName() + " with " + event.getExpToDrop() + " experience");
        }
        breaksAsked.add(event.getBlock());
        Runnable work = duringBreak;
        duringBreak = () -> { };
        work.run();
        Verdict verdict = breaks.apply(event.getBlock());
        event.setDropItems(verdict != Verdict.NO_DROPS);
        event.setCancelled(verdict == Verdict.CANCEL);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent event) {
        if (!event.getPlayer().getUniqueId().equals(owner)) {
            return;
        }
        placesAsked.add(new Placing(event.getBlock(), event.getBlock().getBlockData(), event.getBlockAgainst(),
                event.getItemInHand().clone(), event.getBlockReplacedState().getBlockData()));
        Runnable work = duringPlace;
        duringPlace = () -> { };
        work.run();
        Verdict verdict = places.apply(event.getBlock());
        event.setBuild(verdict != Verdict.CANNOT_BUILD);
        event.setCancelled(verdict == Verdict.CANCEL);
    }

    @EventHandler
    public void onChange(EntityChangeBlockEvent event) {
        Block changed = event.getBlock();
        if (event.getEntity() instanceof Mannequin && place.isNearestTo(changed)) {
            strays.add(Checks.fmt("EntityChangeBlockEvent in a mannequin's name, %s at %d %d %d", changed.getType(),
                    changed.getX(), changed.getY(), changed.getZ()));
        }
    }
}
