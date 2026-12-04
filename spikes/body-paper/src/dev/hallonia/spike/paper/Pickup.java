package dev.hallonia.spike.paper;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

/**
 * Picks up what lies within a player's pickup range into the pack, and counts what it took.
 *
 * <p>The range and the rules are a player's, read from the 26.1.2 source: the body's box widened by 1 block
 * to each side and 0.5 up and down ({@code Player.aiStep}), and only an item whose pickup delay has run out
 * and that is not reserved for someone else ({@code ItemEntity.playerTouch}). A freshly dropped item waits
 * 10 ticks. What does not fit in the pack stays on the ground.
 *
 * @platform.both item-pickup: The game picks items up for players, and for mobs through a helper that needs a
 *     mob, so a companion's pickup is Hallonia's code on both platforms.
 * @platform.paper item-pickup: Inventory#addItem, then LivingEntity#playPickupItemAnimation(item, count) for
 *     the fly-to-the-body animation, then the item entity is removed or shrunk. Tested for the pack and the
 *     item entity; the animation is untested, no client has looked. No EntityPickupItemEvent is raised: not built.
 * @platform.neoforge item-pickup: Add to the pack's container, then the game's LivingEntity.take(item, count),
 *     which sends the same animation. Not built.
 */
final class Pickup {
    private static final double REACH_SIDEWAYS = 1.0;
    private static final double REACH_UP_AND_DOWN = 0.5;
    private static final int STORAGE_SLOTS = 36;
    /** How far below and above the spot an item may lie for the companion to walk to it. */
    static final double LYING_BELOW = 1.0;
    private static final double LYING_ABOVE = 2.0;

    private final Map<Material, Integer> taken = new EnumMap<>(Material.class);

    /** Call every tick the companion is free to pick things up. */
    void tick(Worker worker) {
        Mannequin body = worker.body();
        BoundingBox range = body.getBoundingBox().expand(REACH_SIDEWAYS, REACH_UP_AND_DOWN, REACH_SIDEWAYS);
        for (Entity near : body.getWorld().getNearbyEntities(range, Item.class::isInstance)) {
            take(worker, (Item) near);
        }
    }

    /** How many items of these kinds have been picked up so far. */
    int taken(Predicate<Material> kinds) {
        return taken.entrySet().stream()
                .filter(entry -> kinds.test(entry.getKey()))
                .mapToInt(Map.Entry::getValue)
                .sum();
    }

    /**
     * Items within {@code radius} blocks of a spot that the companion could walk to and take: at about the
     * height of that spot, not reserved for someone else, with room for them in the pack, and not in
     * {@code ignored}. Nearest to the companion first. The height is measured from the spot and not from
     * the companion, which may be in the middle of a jump.
     */
    static List<Item> lyingNear(Worker worker, Location centre, double radius, Set<UUID> ignored) {
        Location here = worker.body().getLocation();
        return centre.getWorld().getNearbyEntitiesByType(Item.class, centre, radius, item ->
                        isFree(item)
                                && !ignored.contains(item.getUniqueId())
                                && item.getLocation().getY() >= centre.getY() - LYING_BELOW
                                && item.getLocation().getY() <= centre.getY() + LYING_ABOVE
                                && hasRoomFor(worker.pack(), item.getItemStack().getType(), 1))
                .stream()
                .sorted(Comparator.comparingDouble(item -> item.getLocation().distanceSquared(here)))
                .toList();
    }

    /** True if a player-like body could pick this item up now or once its delay has run out. */
    static boolean isFree(Item item) {
        return !item.isDead() && item.getOwner() == null;
    }

    /** True if the pack's storage rows can take this many more of a plain item of this kind. */
    static boolean hasRoomFor(CompanionPack pack, Material kind, int amount) {
        Inventory inventory = pack.getInventory();
        ItemStack plain = new ItemStack(kind);
        int room = 0;
        for (int slot = 0; slot < STORAGE_SLOTS && room < amount; slot++) {
            ItemStack held = inventory.getItem(slot);
            if (held == null) {
                room += plain.getMaxStackSize();
            } else if (held.isSimilar(plain)) {
                room += held.getMaxStackSize() - held.getAmount();
            }
        }
        return room >= amount;
    }

    private void take(Worker worker, Item item) {
        if (!isFree(item) || item.getPickupDelay() > 0) {
            return;
        }
        ItemStack lying = item.getItemStack();
        int left = worker.pack().getInventory().addItem(lying.clone()).values().stream()
                .mapToInt(ItemStack::getAmount)
                .sum();
        int picked = lying.getAmount() - left;
        if (picked == 0) {
            return;
        }
        worker.body().playPickupItemAnimation(item, picked);
        if (left == 0) {
            item.remove();
        } else {
            lying.setAmount(left);
            item.setItemStack(lying);
        }
        taken.merge(lying.getType(), picked, Integer::sum);
        worker.say().accept("picked up " + picked + " " + Toolbelt.name(lying));
    }
}
