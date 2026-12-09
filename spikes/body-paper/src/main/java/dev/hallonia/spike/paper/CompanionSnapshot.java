package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.loop.Snapshot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.ItemStack;

/**
 * Reads a companion and its owner into the loop's {@link Snapshot}, with only what the game holds or reads today (loop
 * contract, section 2, and its "Source on main" column). Call on the main server thread (G-08).
 *
 * @platform.paper ai-loop-snapshot: Reads the mannequin (getLocation, getHealth, the MAX_HEALTH attribute, isDead,
 *     isValid, the main hand of its equipment), the pack's inventory slots, the fight's Mob and its EntityType key, and the owner's Location, all through
 *     the public Paper API. Tested headless (loop_wait_returns_queued_request).
 */
final class CompanionSnapshot {
    private CompanionSnapshot() {
    }

    static Snapshot of(DemoCompanion companion, Owner owner) {
        return new Snapshot(companionPart(companion, owner), ownerPart(companion, owner));
    }

    private static Snapshot.Companion companionPart(DemoCompanion companion, Owner owner) {
        Snapshot.State state = stateOf(companion);
        Mannequin body = state == Snapshot.State.ALIVE || state == Snapshot.State.DEAD ? companion.body() : null;
        String held = state == Snapshot.State.ALIVE ? heldIn(body) : null;
        Mob opponent = state == Snapshot.State.ALIVE ? companion.opponent() : null;
        return new Snapshot.Companion(DemoCompanion.NAME, state,
                state == Snapshot.State.ALIVE ? place(body.getLocation()) : null,
                body == null ? null : body.getHealth(),
                body == null ? null : body.getAttribute(Attribute.MAX_HEALTH).getValue(),
                companion.hunger().foodLevel(),
                hungerState(companion.hunger(), state == Snapshot.State.ALIVE ? body : null),
                companion.order() == DemoCompanion.Order.HOLD ? Snapshot.Order.HOLD : Snapshot.Order.FOLLOW,
                state == Snapshot.State.ALIVE ? walking(companion.steering()) : null,
                companion.errandInHand().map(errand -> new Snapshot.Job(errand.name(), errand.doing(), errand.progress()))
                        .orElse(null),
                waitingJobs(companion, owner),
                pack(companion.pack().storage()),
                held,
                opponent == null ? null : opponent.getType().getKey().getKey());
    }

    /**
     * The item in its live body's main hand, or null for an empty hand (contract, section 2: "the item id in its hand").
     * The body's hand, not the pack's slot: a meal puts its food in the hand and leaves the slot as it was.
     */
    private static String heldIn(Mannequin body) {
        ItemStack inHand = body.getEquipment().getItemInMainHand();
        return Items.isNothing(inHand) ? null : Items.id(inHand.getType());
    }

    /**
     * The companion's one answer to their presence ({@link DemoCompanion#presence}), in the snapshot's words:
     * {@code arriving}: no body yet; {@code unloaded}: their body went with its chunk; {@code dead}: in the return.
     */
    private static Snapshot.State stateOf(DemoCompanion companion) {
        return switch (companion.presence()) {
            case AWAY -> Snapshot.State.UNLOADED;
            case NOT_ARRIVED -> Snapshot.State.ARRIVING;
            case DEAD -> Snapshot.State.DEAD;
            case HERE -> Snapshot.State.ALIVE;
        };
    }

    /**
     * With no live body (none yet, unloaded, or dead in its return), nothing ticks and nobody is hurt: the game's food
     * tick branch for an unhurt body.
     */
    private static Snapshot.HungerState hungerState(Hunger hunger, Mannequin body) {
        Hunger.State state = body == null ? hunger.state(false, false) : HungerUpkeep.stateOf(hunger, body);
        return switch (state) {
            case FAST_HEALING -> Snapshot.HungerState.FAST_HEALING;
            case HEALING -> Snapshot.HungerState.HEALING;
            case STARVING -> Snapshot.HungerState.STARVING;
            case STEADY -> Snapshot.HungerState.STEADY;
        };
    }

    /**
     * How it walks after its owner. A walk to work, to a fight or to a bed has no value in the contract's list, so it gives
     * no {@code walking} at all.
     */
    private static Snapshot.Walking walking(FollowSteering steering) {
        if (steering == null || !steering.isWalking() || !steering.isAfterItsLeader()) {
            return null;
        }
        if (steering.hasNoWay()) {
            return Snapshot.Walking.NO_WAY;
        }
        if (steering.isLeftBehind()) {
            return Snapshot.Walking.LEFT_BEHIND;
        }
        if (steering.isGoingRound()) {
            return Snapshot.Walking.GOING_ROUND;
        }
        return steering.isWalkingBack() ? Snapshot.Walking.WALKING_BACK : Snapshot.Walking.FOLLOWING;
    }

    /** A job waiting in another world than its owner's has no distance, as {@code owner.blocks_away} has none. */
    private static List<Snapshot.WaitingJob> waitingJobs(DemoCompanion companion, Owner owner) {
        Location ownerAt = owner.location();
        return companion.waitingJobList().stream()
                .map(job -> new Snapshot.WaitingJob(job.errand().name(), distance(job.place(), ownerAt)))
                .toList();
    }

    private static Double distance(Location place, Location ownerAt) {
        return place.getWorld().equals(ownerAt.getWorld()) ? FollowSteering.horizontalDistance(place, ownerAt) : null;
    }

    private static Map<String, Integer> pack(ItemStack[] storage) {
        Stock stock = Items.stockOf(storage);
        Map<String, Integer> counts = new LinkedHashMap<>();
        stock.ids().stream().sorted().forEach(id -> counts.put(id, stock.count(id)));
        return counts;
    }

    private static Snapshot.Owner ownerPart(DemoCompanion companion, Owner owner) {
        Location ownerAt = owner.location();
        Mannequin body = stateOf(companion) == Snapshot.State.ALIVE ? companion.body() : null;
        Double blocksAway = body != null && body.getWorld().equals(ownerAt.getWorld())
                ? FollowSteering.horizontalDistance(body.getLocation(), ownerAt) : null;
        return new Snapshot.Owner(place(ownerAt), blocksAway, owner.isDead(), owner.isSleeping());
    }

    private static Snapshot.Place place(Location at) {
        return new Snapshot.Place(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }
}
