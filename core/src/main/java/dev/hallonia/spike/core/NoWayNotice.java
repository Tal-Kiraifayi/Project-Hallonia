package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Saying, once, that a following companion cannot get to its owner (player heuristics M4 and X2: being stuck is
 * said aloud and early, in one plain sentence; M8: when it cannot keep up, it stays and says where it is). Two
 * cases, each said once: it has found no way to an owner within its search's reach; or it cannot get nearer at all, its
 * owner being out of every reach or beyond its search with no way nearer. Where a door that its owner may not open is
 * why, in either case, that is what is said, in the first case's turn. The log gets where it stands and why; the owner
 * gets the sentence.
 * Each is said again only after it has reached its owner since.
 */
public final class NoWayNotice {
    /** Why a place is refused, as far as a platform tells: it does not say which plugin or mod refused. */
    public static final String WHY_REFUSED = "this place is protected, or you may not build here";
    /** Each is filled with where it waits, as whole-block coordinates. */
    private static final String NO_WAY = " cannot find a way to you. They wait at %d %d %d.";
    /** The owner's words of 2026-12-31. */
    private static final String MAY_NOT_OPEN = " may not open a door on the way to you: " + WHY_REFUSED
            + ". They wait at %d %d %d.";
    private static final String CANNOT_KEEP_UP = " cannot keep up with you. They wait at %d %d %d.";

    /** The name of the companion it speaks for. */
    private final String name;
    private final Owner owner;
    private final Consumer<String> say;
    private boolean toldNoWay;
    private boolean toldBehind;

    public NoWayNotice(String name, Owner owner, Consumer<String> say) {
        this.name = name;
        this.owner = owner;
        this.say = say;
    }

    /** The sentence its owner gets when it finds no way to them, standing at this place. */
    static String cannotFindAWay(String name, Position at) {
        return sentence(name, NO_WAY, at);
    }

    /** The sentence its owner gets when a door on its way is one they may not open, standing at this place. */
    static String mayNotOpenADoor(String name, Position at) {
        return sentence(name, MAY_NOT_OPEN, at);
    }

    /** The sentence its owner gets when it cannot keep up, standing at this place. */
    static String cannotKeepUp(String name, Position at) {
        return sentence(name, CANNOT_KEEP_UP, at);
    }

    private static String sentence(String name, String words, Position at) {
        Cell cell = at.cell();
        return name + String.format(Locale.ROOT, words, cell.x(), cell.y(), cell.z());
    }

    /** Call each tick it follows, after the steering has had its tick. */
    void update(Steering steering) {
        boolean atADoor = steering.isKeptOutByADoor();
        if ((steering.hasNoWay() || atADoor) && !toldNoWay) {
            toldNoWay = true;
            Position bodyAt = steering.here();
            log("no way to its owner", bodyAt, steering.reason());
            owner.tell(atADoor ? mayNotOpenADoor(name, bodyAt) : cannotFindAWay(name, bodyAt));
        } else if (steering.isLeftBehind() && !atADoor) {
            leftBehind(steering.here(), steering.reason());
        } else if (!steering.isWalking()) {
            toldNoWay = false;
            toldBehind = false;
        }
    }

    /**
     * It cannot keep up, standing at this place, for this reason: said once, as above. Its body unloaded with its
     * chunk while it followed an owner out of its reach says it here, since no tick of its steering may come to say it.
     */
    public void leftBehind(Position bodyAt, String why) {
        if (!toldBehind) {
            toldBehind = true;
            log("cannot keep up", bodyAt, why);
            owner.tell(cannotKeepUp(name, bodyAt));
        }
    }

    private void log(String what, Position bodyAt, String why) {
        Cell body = bodyAt.cell();
        Cell ownerAt = owner.position().cell();
        say.accept(String.format(Locale.ROOT, "%s: waits at %d %d %d, owner at %d %d %d; %s", what,
                body.x(), body.y(), body.z(), ownerAt.x(), ownerAt.y(), ownerAt.z(), why));
    }
}
