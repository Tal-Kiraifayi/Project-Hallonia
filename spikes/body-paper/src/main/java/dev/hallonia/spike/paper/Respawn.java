package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerRules;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.entity.Enemy;

/**
 * What happens while a companion is dead: it lets go of what it was doing, waits, and comes back beside its
 * owner once that is safe, fed as a respawned player is. What letting go and coming back mean for the rest
 * of the companion is passed in, so this class holds only the countdown and its rules.
 */
final class Respawn {
    private static final int RESPAWN_TICKS = 100;
    private static final double RETURN_CLEARANCE = 10.0;

    private final Owner owner;
    private final Hunger hunger;
    private final Consumer<String> say;
    private final Runnable letGo;
    private final BooleanSupplier newBody;
    private int countdown;
    private boolean returnDelayed;

    /**
     * @param letGo runs once, on the first tick dead, before the death is reported
     * @param newBody runs when it is safe to come back and spawns the new body; false if there was no ground
     *     to put it on, and it is run again on a later tick
     */
    Respawn(Owner owner, Hunger hunger, Consumer<String> say, Runnable letGo, BooleanSupplier newBody) {
        this.owner = owner;
        this.hunger = hunger;
        this.say = say;
        this.letGo = letGo;
        this.newBody = newBody;
    }

    /**
     * Call every tick the body is dead. It comes back beside its owner 5 seconds after dying, or later: not
     * while its owner is dead, and not while a monster is close enough to put it straight back into the
     * fight that killed it, and not until there is ground beside its owner to put it on.
     */
    void tick() {
        if (countdown == 0) {
            countdown = RESPAWN_TICKS;
            returnDelayed = false;
            letGo.run();
            say.accept("killed");
            owner.tell(DemoCompanion.NAME + " was killed. It comes back after 5 seconds, once no monster is within "
                    + (int) RETURN_CLEARANCE + " blocks of you.");
            return;
        }
        if (countdown > 1) {
            countdown--;
        } else if (!safeToReturn()) {
            sayDelayedOnce();
        } else if (newBody.getAsBoolean()) {
            countdown = 0;
            returnFed();
        }
    }

    private void sayDelayedOnce() {
        if (!returnDelayed) {
            returnDelayed = true;
            say.accept("return delayed: its owner is dead or a monster is near");
        }
    }

    private boolean safeToReturn() {
        Location at = owner.location();
        return !owner.isDead() && at.getWorld().getNearbyEntities(at, RETURN_CLEARANCE, RETURN_CLEARANCE, RETURN_CLEARANCE).stream()
                .noneMatch(near -> near instanceof Enemy && !near.isDead());
    }

    /** A companion that returns after dying comes back as a respawned player does: full food level, 5 saturation. */
    private void returnFed() {
        hunger.respawn();
        say.accept(String.format(Locale.ROOT, "returned fed: food %d of %d, saturation %.1f",
                hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation()));
    }
}
