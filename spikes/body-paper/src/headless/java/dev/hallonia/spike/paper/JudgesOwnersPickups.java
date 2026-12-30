package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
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

    private final UUID owner;
    private Predicate<Item> refusesOwner = item -> false;
    private boolean refusesBody;
    /** Whose question the staged work waits for; none once it is done. */
    private Predicate<Item> staged = item -> false;
    private Consumer<Item> duringTheQuestion = item -> { };
    private final List<Asked> asked = new ArrayList<>();
    private final List<String> strays = new ArrayList<>();
    private final List<UUID> namedInEvents = new ArrayList<>();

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

    /** The entity every pickup event named, the companion's too: a control for the rule that only the owner is named. */
    List<UUID> namedInEvents() {
        return namedInEvents;
    }

    /** True if at least one event was seen and each of them named the owner. */
    boolean onlyTheOwnerWasNamed() {
        return !namedInEvents.isEmpty() && namedInEvents.stream().allMatch(owner::equals);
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
        namedInEvents.add(event.getEntity().getUniqueId());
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
