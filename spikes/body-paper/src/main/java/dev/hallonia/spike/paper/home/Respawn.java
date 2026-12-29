package dev.hallonia.spike.paper.home;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.DeathLines;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.MonsterClearance;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.Resurrection;
import dev.hallonia.spike.core.StandingPlace;
import dev.hallonia.spike.paper.owner.Owner;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.entity.Enemy;

/**
 * What happens while a companion is dead: it lets go of what it was doing, waits, and comes back once that is safe, at
 * its owner's respawn point or the world's spawn, or beside its owner when the owner is away from home, fed as a respawned player is. What letting go and coming back mean for the rest
 * of the companion is passed in; the countdown and its rules are {@link Resurrection}'s, and this class asks the game
 * what they need and tells the owner what they say.
 *
 * @platform.paper death-return: Built: the companion comes back at their owner's respawn point or the world's spawn, or
 * beside their owner when the owner is more than 128 blocks from it or in the Nether or the End.
 */
public final class Respawn implements BodyPresence.DeathReturn {
    private static final double RETURN_CLEARANCE = MonsterClearance.BLOCKS;

    /** The name of the companion it brings back, which every line it tells carries. */
    private final String name;
    private final Owner owner;
    private final Hunger hunger;
    private final Consumer<String> say;
    private final Runnable letGo;
    private final BooleanSupplier newBody;
    private final ReturnPlace place;
    private final Resurrection resurrection;

    /**
     * @param letGo runs once, on the first tick dead, before the death is reported
     * @param newBody runs when it is safe to come back and spawns the new body; false if there was no ground
     *     to put it on, and it is run again on a later tick
     */
    Respawn(String name, Owner owner, Hunger hunger, Consumer<String> say, Runnable letGo, BooleanSupplier newBody) {
        this(name, owner, new ReturnPlace(owner), hunger, say, letGo, newBody);
    }

    /** As above, with the place the return resolves in each try, which the arrival of the same try reads too. */
    public Respawn(String name, Owner owner, ReturnPlace place, Hunger hunger, Consumer<String> say, Runnable letGo,
            BooleanSupplier newBody) {
        this.place = place;
        this.name = name;
        this.owner = owner;
        this.hunger = hunger;
        this.say = say;
        this.resurrection = new Resurrection(say);
        this.letGo = letGo;
        this.newBody = newBody;
    }

    /**
     * Call every tick the body is dead. It comes back at its owner's respawn point, or the world's spawn
     * ({@link Home}), or beside its owner when the owner is away from home ({@link ReturnPlace}, decided afresh in each
     * try), 5 seconds after dying, or later: not while a monster is close enough to that place to put it
     * straight into a fight, and not until there is ground there to put it on. Its owner being dead does not hold it
     * back (the owner, 2026-12-07: "So why not resurrect the companions while I am dead? That is fine as long as I am
     * still logged into the server"); an owner who leaves ends it with their visit, as at any other time. Its owner is
     * told in chat when a hold begins and when it is back (the owner, 2026-12-07: "All these should be in chat.").
     * Then it follows on foot, as at any other time.
     */
    @Override
    public void tick() {
        if (!resurrection.hasBegun()) {
            resurrection.begin();
            letGo.run();
            say.accept("killed");
            owner.tell(killedLine(name, place.decide().called()));
            return;
        }
        resurrection.tick(this::monsterNearHome, newBody).ifPresent(this::told);
    }

    /**
     * What the owner is told when the companion is killed: where they come back ({@code called}: what their home is
     * called, or "your side" when it is to be beside them), after how long, and on what condition.
     * The time is the countdown's own ({@link Resurrection#countdownSeconds}), so the line cannot say a time the countdown
     * does not run.
     */
    static String killedLine(String name, String called) {
        return name + " was killed. They come back at " + called + " in "
                + Plural.of(Resurrection.countdownSeconds(), "second") + ", once no monster is within " + (int) RETURN_CLEARANCE
                + " blocks there.";
    }

    /**
     * True from its first tick dead until it is back: the companion's own state, not what the game says of its body. In
     * the tick it is killed, before that first tick, it is not yet underway.
     */
    @Override
    public boolean isUnderway() {
        return resurrection.hasBegun();
    }

    /**
     * What its owner hears on {@code /companion come} while it is dead: that it is dead, then the time left to its return
     * or what holds it, for example "Ranger is dead. Resurrection at your bed in 00:04", or "at your side" (loop contract, W3; Proposed). In
     * the tick it is killed, before its countdown has begun, the time left is the whole countdown it begins with, "00:05".
     */
    @Override
    public String comeLine() {
        DeathLines.Values values = DeathLines.Values.of(name).in(resurrection.ticksLeft());
        if (resurrection.hold().isEmpty()) {
            // Only the timer names a place; a hold's lines do not, and look nothing up.
            values = values.at(place.decide().called());
        }
        List<DeathLines> parts = resurrection.heardOnCome();
        return DeathLines.join(parts.get(0).fill(values), parts.get(1).fill(values));
    }

    /** A hold that begins, or the return, as its owner hears it; the log keeps its own line for each. */
    private void told(DeathLines part) {
        switch (part) {
            case monsterNearby -> say.accept("return delayed: a monster is near where it comes back");
            case resurrectedStatus -> returnFed();
            default -> {
                // No ground there: the arrival has logged where it waits.
            }
        }
        owner.tell(part.fill(DeathLines.Values.of(name).at(place.last().called())));
    }

    /**
     * Whether a monster is within the clearance of the place it comes back in this try: its owner's side when the owner
     * is away from home ({@link ReturnPlace}), else its home. A home whose world is not loaded has no monster to ask about; its return is then held as for lack of ground, by
     * {@link StandingPlace#nearest}.
     *
     * @platform.paper home-world-loaded: Location#isWorldLoaded, false for a place with no world or one unloaded since.
     *     Tested headless with a place with no world.
     */
    private boolean monsterNearHome() {
        ReturnPlace.Place now = place.decide();
        Location at = now.isBesideTheOwner() ? owner.location() : now.home().at();
        return at.isWorldLoaded() && at.getWorld().getNearbyEntities(at, RETURN_CLEARANCE, RETURN_CLEARANCE, RETURN_CLEARANCE).stream()
                .anyMatch(near -> near instanceof Enemy && !near.isDead());
    }

    /** A companion that returns after dying comes back as a respawned player does: full food level, 5 saturation. */
    private void returnFed() {
        hunger.respawn();
        say.accept(String.format(Locale.ROOT, "returned fed: food %d of %d, saturation %.1f",
                hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation()));
    }
}
