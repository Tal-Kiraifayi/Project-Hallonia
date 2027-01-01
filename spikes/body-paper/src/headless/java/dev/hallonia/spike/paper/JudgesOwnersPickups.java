package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;

/**
 * A stand-in for a protection plugin that judges the pickups of a player (GriefPrevention, WorldGuard; design of
 * 2026-12-29, check P1). It answers for one owner, writes down each item it was asked about, and can refuse the
 * companion's body instead, as WorldGuard can outside a region. A question that names a mannequin is a stray: the
 * companion is never asked about in its own name.
 */
final class JudgesOwnersPickups implements Listener {
    /** One question as the listener saw it: which item entity, of what, and how many. */
    record Asked(UUID item, Material kind, int amount) {
    }

    /** Whom one event named for which item entity. */
    private record Named(UUID item, UUID who) {
    }

    private final UUID owner;
    private Predicate<Item> refusesOwner = item -> false;
    private boolean refusesBody;
    /** Whose question the staged work waits for; none once it is done. */
    private Predicate<Item> staged = item -> false;
    private Consumer<Item> duringTheQuestion = item -> { };
    private final List<Asked> asked = new ArrayList<>();
    private final List<String> strays = new ArrayList<>();
    private final List<Named> namedInEvents = new ArrayList<>();

    JudgesOwnersPickups(UUID owner) {
        this.owner = owner;
    }

    JudgesOwnersPickups listen() {
        Checks.listen(this);
        return this;
    }

    void stop() {
        HandlerList.unregisterAll(this);
    }

    /** Cancels the owner's pickup of every item this says yes to. */
    JudgesOwnersPickups refusesOwner(Predicate<Item> refused) {
        refusesOwner = refused;
        return this;
    }

    /** Cancels every pickup that names a mannequin, and writes each down as a stray. */
    JudgesOwnersPickups refusesBody() {
        refusesBody = true;
        return this;
    }

    /** What another plugin's listener does inside the first question about an item of this kind, once. */
    void duringTheFirstQuestionAbout(Material kind, Consumer<Item> listenersWork) {
        duringTheFirstQuestion(item -> item.getItemStack().getType() == kind, listenersWork);
    }

    /** The same for the first question about an item this says yes to. */
    void duringTheFirstQuestion(Predicate<Item> about, Consumer<Item> listenersWork) {
        staged = about;
        duringTheQuestion = listenersWork;
    }

    List<Asked> asked() {
        return asked;
    }

    /**
     * True if the owner was asked about at least one item, and no event about any of those items named anybody else.
     * Events about other items are other scenes': the listener hears the whole server, and checks run side by side.
     * An item asked about only in another player's name is not seen here: the claim reaches the items the owner
     * was asked about, which in the checks that use it is the wheat.
     */
    boolean onlyTheOwnerWasNamed() {
        Set<UUID> itsItems = asked.stream().map(Asked::item).collect(Collectors.toSet());
        return !itsItems.isEmpty() && namedInEvents.stream().filter(named -> itsItems.contains(named.item()))
                .allMatch(named -> named.who().equals(owner));
    }

    List<String> strays() {
        return strays;
    }

    /** True if no item entity was asked about twice. */
    boolean askedOncePerItem() {
        return asked.stream().map(Asked::item).distinct().count() == asked.size();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent event) {
        namedInEvents.add(new Named(event.getItem().getUniqueId(), event.getEntity().getUniqueId()));
        if (event.getEntity() instanceof Mannequin) {
            strays.add("EntityPickupItemEvent in a mannequin's name");
            event.setCancelled(refusesBody);
            return;
        }
        if (!event.getEntity().getUniqueId().equals(owner)) {
            return;
        }
        Item item = event.getItem();
        asked.add(new Asked(item.getUniqueId(), item.getItemStack().getType(), item.getItemStack().getAmount()));
        // Judged as the item lies there when it is asked about, before what the staged listener does to it.
        boolean refused = refusesOwner.test(item);
        if (staged.test(item)) {
            staged = other -> false;
            duringTheQuestion.accept(item);
        }
        event.setCancelled(refused);
    }
}
