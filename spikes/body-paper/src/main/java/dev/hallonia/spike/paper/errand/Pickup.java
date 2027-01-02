package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.AskedOnce;
import dev.hallonia.spike.core.AskedOnce.Answer;
import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.ItemMoves;
import dev.hallonia.spike.core.Pauses;
import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.paper.items.ItemPlaces;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.Worker;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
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
 * <p>One rule is Hallonia's own and stricter than a player's: an item a player threw down is left alone
 * unless that player is the companion's owner. A companion at work would otherwise walk off with what a
 * stranger dropped beside it, and count it as gathered.
 *
 * <p>Known limit: the game merges stacks of one kind that lie close together, and the merged stack keeps
 * the thrower of the larger one. Logs that drop beside more logs of the same kind a stranger threw become
 * the stranger's and are left; a few logs a stranger threw beside a larger pile nobody threw become
 * nobody's and are taken. Read from the game's item-merging rule, which compares who an item is reserved
 * for and not who threw it; not tried.
 *
 * @platform.both item-pickup: The game picks items up for players, and for mobs through a helper that needs a
 *     mob, so a companion's pickup is Hallonia's code on both platforms.
 * @platform.paper item-pickup: the pack's carried slots take it (PackStore#add, never a worn or held slot), then
 *     LivingEntity#playPickupItemAnimation(item, count) for
 *     the fly-to-the-body animation, then the item entity is removed or shrunk. Tested for the pack and the
 *     item entity; the animation is untested, no client has looked. The animation needs the item entity still
 *     there, so the order stays; an animation that throws is let out after the removal, so it leaves the item in the
 *     pack only, not on the ground as well. Read in the code and staged with a stand-in body; never seen in play.
 *     Before an item is taken the owner is asked, through {@code ProtectedPlaces#mayTake}: EntityPickupItemEvent with
 *     the owner as its entity (issue 511). A refusal is remembered for the job, a yes never. All that made the item one
 *     to take is looked at again after the question. Tested headless with a stand-in
 *     listener (PickupAskChecks, server run 188 (GitHub run 53145179547 at 45427a29)).
 * @platform.paper item-thrower: Item#getThrower is the id of the player who threw the item, and null for a
 *     block's or a mob's drop. Tested with a thrower set by a check, not with an item a client threw.
 * @platform.neoforge item-thrower: ItemEntity.getOwner() is the entity that threw it; the target a drop is
 *     reserved for is a separate field. Not built.
 * @platform.neoforge item-pickup: Add to the pack's container, then the game's LivingEntity.take(item, count),
 *     which sends the same animation. Not built.
 */
public final class Pickup {
    private static final double REACH_SIDEWAYS = 1.0;
    static final double REACH_UP_AND_DOWN = 0.5;
    /** How far below and above the spot an item may lie for the companion to walk to it. */
    static final double LYING_BELOW = 1.0;
    private static final double LYING_ABOVE = 2.0;

    private final Map<Material, Integer> taken = new EnumMap<>(Material.class);
    private final ObjIntConsumer<UUID> onTaken;
    private final AskedOnce asked;
    private final RefusedWork refusedWork;
    private final Pauses pauses;

    public Pickup() {
        this((item, amount) -> { });
    }

    /** {@code onTaken} hears of each item on the ground it took from, and how many. */
    Pickup(ObjIntConsumer<UUID> onTaken) {
        this(onTaken, new AskedOnce(), new RefusedWork(), new Pauses());
    }

    /**
     * {@code asked} is the job's memory of what its owner may not take; the job's drops look at it too.
     * {@code refusedWork} hears of each item refused, once for each item entity, and of an owner who could not be
     * asked. {@code pauses} is the job's: a listener that sets the job aside inside a question makes the
     * answer worth nothing.
     */
    Pickup(ObjIntConsumer<UUID> onTaken, AskedOnce asked, RefusedWork refusedWork, Pauses pauses) {
        this.onTaken = onTaken;
        this.asked = asked;
        this.refusedWork = refusedWork;
        this.pauses = pauses;
    }

    /**
     * Call every tick the companion is free to pick things up. False if the job may do nothing more this tick: a
     * listener set it aside inside a question, or the body is dead.
     */
    public boolean tick(Worker worker) {
        Mannequin body = worker.body();
        BooleanSupplier paused = pauses.sinceNow();
        for (Entity near : body.getWorld().getNearbyEntities(reachOf(body), Item.class::isInstance)) {
            if (paused.getAsBoolean() || !isAlive(body)) {
                return false;
            }
            take(worker, (Item) near);
        }
        return !paused.getAsBoolean() && isAlive(body);
    }

    /** True once the job's last refusal has come: no item is asked about any more, so none is taken or walked to. */
    boolean asksNoMore() {
        return refusedWork.isTooMuch();
    }

    private static BoundingBox reachOf(Mannequin body) {
        return body.getBoundingBox().expand(REACH_SIDEWAYS, REACH_UP_AND_DOWN, REACH_SIDEWAYS);
    }

    /** How many items of these kinds have been picked up so far. */
    public int taken(Predicate<Material> kinds) {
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
        return walkableNear(worker, centre, radius, ignored).stream()
                .filter(item -> hasRoomFor(worker.pack(), item.getItemStack().getType(), 1))
                .toList();
    }

    /** The same items, whether or not the pack has room for them. Nearest to the companion first. */
    static List<Item> walkableNear(Worker worker, Location centre, double radius, Set<UUID> ignored) {
        Location here = worker.body().getLocation();
        return centre.getWorld().getNearbyEntitiesByType(Item.class, centre, radius, item ->
                        isFree(item, worker.owner())
                                && !ignored.contains(item.getUniqueId())
                                && item.getLocation().getY() >= centre.getY() - LYING_BELOW
                                && item.getLocation().getY() <= centre.getY() + LYING_ABOVE)
                .stream()
                .sorted(Comparator.comparingDouble(item -> item.getLocation().distanceSquared(here)))
                .toList();
    }

    /**
     * True if this owner's companion may pick the item up now or once its delay has run out: it is not
     * reserved for someone, and nobody but the owner threw it.
     */
    static boolean isFree(Item item, Owner owner) {
        UUID thrower = item.getThrower();
        return !item.isDead() && item.getOwner() == null && (thrower == null || owner.hasId(thrower));
    }

    /** True if the pack's storage rows can take this many more of a plain item of this kind. */
    static boolean hasRoomFor(CompanionPack pack, Material kind, int amount) {
        Inventory inventory = pack.getInventory();
        ItemStack plain = new ItemStack(kind);
        int room = 0;
        for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS && room < amount; slot++) {
            ItemStack held = inventory.getItem(slot);
            if (held == null) {
                room += plain.getMaxStackSize();
            } else if (held.isSimilar(plain)) {
                room += PackStore.roomOn(held.getAmount(), held.getMaxStackSize());
            }
        }
        return room >= amount;
    }

    /** True if some storage slot is empty or holds a similar stack with room. */
    private static boolean hasRoomForStack(CompanionPack pack, ItemStack stack) {
        Inventory inventory = pack.getInventory();
        for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
            ItemStack held = inventory.getItem(slot);
            if (held == null || held.getType().isAir()
                    || held.isSimilar(stack) && held.getAmount() < held.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    private void take(Worker worker, Item item) {
        if (!isTakeableNow(worker, item)) {
            return;
        }
        // A copy: the entity's own stack is changed by setItemStack only.
        ItemStack lying = item.getItemStack().clone();
        if (!ownerMayTake(worker, item, lying)) {
            return;
        }
        // The home first, in the carried slots only: never a worn or held stack.
        PackStore store = PackStore.of(worker.pack());
        PutBack undo = store.snapshot().and(new PutBack(List.of(ItemPlaces.place("the item on the ground",
                () -> item.isDead() ? null : item.getItemStack(), item::setItemStack))));
        ItemMoves moves = worker.pack().moves();
        String what = lying + " off the ground";
        int[] left = {lying.getAmount()};
        moves.run(what, () -> left[0] = store.add(lying), undo);
        int picked = lying.getAmount() - left[0];
        if (picked == 0) {
            return;
        }
        TickParts late = new TickParts();
        late.run(() -> worker.body().playPickupItemAnimation(item, picked));
        // Then the old place. An item that is gone cannot be put back, so a throw is read back before any undo.
        moves.run(what, () -> GiveBack.write(() -> leaveOnGround(item, lying, left[0]),
                () -> amountOnGround(item) == left[0], late), undo);
        taken.merge(lying.getType(), picked, Integer::sum);
        onTaken.accept(item.getUniqueId(), picked);
        late.finish();
        worker.say().accept("picked up " + picked + " " + Toolbelt.name(lying));
    }

    /**
     * All that makes an item one to take, as it is at this moment: the body alive and near enough, the item there, free
     * and past its delay, and the pack able to take some of it. Looked at right before the owner is asked and once more
     * right before the item is taken, as other plugins' listeners run in between and may change any of it.
     */
    private static boolean isTakeableNow(Worker worker, Item item) {
        // The room before the door: a full pack makes no bytes and no draft on each attempt. The door is the stored
        // record's (section 5 of its page), the "no room" a job knows; what it refuses stays lying.
        return isAlive(worker.body())
                && item.isValid()
                && isFree(item, worker.owner())
                && item.getPickupDelay() <= 0
                && isInReach(worker.body(), item)
                && hasRoomForStack(worker.pack(), item.getItemStack())
                && worker.pack().refusalForAJob(item.getItemStack().clone()) == null;
    }

    private static boolean isInReach(Mannequin body, Item item) {
        return item.getWorld().getUID().equals(body.getWorld().getUID())
                && reachOf(body).overlaps(item.getBoundingBox());
    }

    /**
     * The owner's answer for this item, as it lies here now. A no is remembered for the job. A yes holds for this tick
     * only: an item that a listener moved or changed inside the question is not the one that was allowed, and is asked
     * about again on the next tick. Without such a listener a yes is not asked for twice: some of the item is taken at
     * once, and what then still lies there found no room, so it is not asked about while the pack is that full.
     */
    private boolean ownerMayTake(Worker worker, Item item, ItemStack lying) {
        Location was = item.getLocation();
        BooleanSupplier paused = pauses.sinceNow();
        Answer answer = asked.ask(item.getUniqueId(), () -> askOwner(worker, item));
        return answer == Answer.YES && !paused.getAsBoolean()
                && was.equals(item.getLocation()) && lying.equals(item.getItemStack())
                && isTakeableNow(worker, item);
    }

    private static boolean isAlive(Mannequin body) {
        return body.isValid() && !body.isDead();
    }

    /**
     * The question, only when it comes first: a refusal is told to the job, an owner who could not be asked too, and
     * neither is remembered as more than it was. After the job's last refusal nothing more is asked, and the answer is
     * none: the item stays, and nothing is remembered of it. So too while the owner is dead, and after a no they died
     * inside ({@link ProtectedPlaces#mustWaitToAskAbout}): the job waits, and is not told of it.
     */
    private Answer askOwner(Worker worker, Item item) {
        ProtectedPlaces owners = worker.owner().protectedPlaces();
        Block lyingIn = item.getLocation().getBlock();
        if (asksNoMore() || owners.mustWaitToAskAbout(lyingIn)) {
            return Answer.NO_ANSWER;
        }
        Answer answer = owners.mayTake(item);
        if (answer == Answer.NO && owners.mustWaitToAskAbout(lyingIn)) {
            return Answer.NO_ANSWER;
        }
        if (answer == Answer.NO) {
            refusedWork.refused(RefusedWork.PICK_UP);
        } else if (answer == Answer.NO_ANSWER) {
            refusedWork.ownerIsAwayForItems();
        }
        return answer;
    }

    private static void leaveOnGround(Item item, ItemStack lying, int left) {
        if (left == 0) {
            item.remove();
        } else {
            item.setItemStack(lying.asQuantity(left));
        }
    }

    private static int amountOnGround(Item item) {
        return item.isDead() ? 0 : item.getItemStack().getAmount();
    }
}
