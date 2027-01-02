package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.paper.companion.HungerUpkeep;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.ItemStack;

/**
 * Reads a companion and its owner into the loop's {@link Snapshot}, with only what the game holds or reads today (loop
 * contract, section 2, and its "Source on main" column). Call on the main server thread (G-08). The companion's state is
 * their one presence answer ({@link DemoCompanion#presence}), which the core puts in the contract's words.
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
        Presence presence = companion.presence();
        boolean here = presence == Presence.HERE;
        // A body in the world, alive or dead in the return: only then is there a health to give. With any other
        // presence the body is null here, so a body gone with its area cannot be read.
        boolean bodyInTheWorld = here || presence == Presence.DEAD;
        Mannequin body = bodyInTheWorld ? companion.body() : null;
        String held = here ? heldIn(body) : null;
        Mob opponent = here ? companion.opponent() : null;
        return new Snapshot.Companion(companion.name(), presence,
                here ? place(body.getLocation()) : null,
                bodyInTheWorld ? body.getHealth() : null,
                bodyInTheWorld ? body.getAttribute(Attribute.MAX_HEALTH).getValue() : null,
                companion.hunger().foodLevel(),
                hungerState(companion.hunger(), presence, body),
                companion.order() == Stance.Order.HOLD ? Snapshot.Order.HOLD : Snapshot.Order.FOLLOW,
                here ? walking(companion.steering()) : null,
                job(companion.workload().inHand()),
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
     * With no live body (none yet, unloaded, or dead in its return), nothing ticks and nobody is hurt: the game's food
     * tick branch for an unhurt body.
     */
    private static Snapshot.HungerState hungerState(Hunger hunger, Presence presence, Mannequin body) {
        Hunger.State state = presence == Presence.HERE ? HungerUpkeep.stateOf(hunger, body) : hunger.state(false, false);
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
        if (!steering.isWalking() || !steering.isAfterItsLeader()) {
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

    /** In the contract's words, or null with none. */
    static Snapshot.Job job(Optional<Errand> job) {
        return job.map(errand -> new Snapshot.Job(errand.name(), errand.doing(), errand.progress())).orElse(null);
    }

    /** A job waiting in another world than its owner's has no distance, as {@code owner.blocks_away} has none. */
    private static List<Snapshot.WaitingJob> waitingJobs(DemoCompanion companion, Owner owner) {
        Location ownerAt = owner.location();
        return companion.workload().waiting().stream()
                .map(job -> new Snapshot.WaitingJob(job.errand().name(), distance(job.place(), ownerAt)))
                .toList();
    }

    private static Double distance(Location place, Location ownerAt) {
        return place.getWorld().equals(ownerAt.getWorld()) ? FollowSteering.horizontalDistance(place, ownerAt) : null;
    }

    private static Map<String, Integer> pack(ItemStack[] storage) {
        Stock stock = CompanionPack.stockOf(storage);
        Map<String, Integer> counts = new LinkedHashMap<>();
        stock.ids().stream().sorted().forEach(id -> counts.put(id, stock.count(id)));
        return counts;
    }

    private static Snapshot.Owner ownerPart(DemoCompanion companion, Owner owner) {
        Location ownerAt = owner.location();
        Double blocksAway = companion.presence() == Presence.HERE ? blocksAway(companion.body(), ownerAt) : null;
        return new Snapshot.Owner(place(ownerAt), blocksAway, owner.isDead(), owner.isSleeping());
    }

    /** None with the body in another world than the owner's, as a waiting job has none then ({@link #waitingJobs}). */
    private static Double blocksAway(Mannequin body, Location ownerAt) {
        return body.getWorld().equals(ownerAt.getWorld())
                ? FollowSteering.horizontalDistance(body.getLocation(), ownerAt) : null;
    }

    static Snapshot.Place place(Location at) {
        return new Snapshot.Place(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }
}
