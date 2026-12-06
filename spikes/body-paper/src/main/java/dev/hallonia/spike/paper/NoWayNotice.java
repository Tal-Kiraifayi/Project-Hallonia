package dev.hallonia.spike.paper;

import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.Location;

/**
 * Saying, once, that a following companion has found no way to its owner (player heuristics M4 and X2: being
 * stuck is said aloud and early, in one plain sentence). The log gets where it stands and what the search came
 * to; the owner gets the sentence. It is said again only after it has reached its owner since.
 */
final class NoWayNotice {
    static final String NO_WAY = " cannot find a way to you. It waits here.";

    private final Owner owner;
    private final Consumer<String> say;
    private boolean told;

    NoWayNotice(Owner owner, Consumer<String> say) {
        this.owner = owner;
        this.say = say;
    }

    /** Call each tick it follows, after the steering has had its tick. */
    void update(FollowSteering steering, Location bodyAt) {
        if (steering.hasNoWay() && !told) {
            told = true;
            Location ownerAt = owner.location();
            say.accept(String.format(Locale.ROOT, "no way to its owner: waits at %d %d %d, owner at %d %d %d; %s",
                    bodyAt.getBlockX(), bodyAt.getBlockY(), bodyAt.getBlockZ(),
                    ownerAt.getBlockX(), ownerAt.getBlockY(), ownerAt.getBlockZ(), steering.noWayReason()));
            owner.tell(DemoCompanion.NAME + NO_WAY);
        } else if (!steering.isWalking()) {
            told = false;
        }
    }
}
