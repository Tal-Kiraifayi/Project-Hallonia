package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Restored;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.bukkit.inventory.ItemStack;

/**
 * Makes the demo's companions for the session: a new one with its starting kit, one that takes the place of a
 * companion whose tick kept throwing ({@link CompanionReplacement}), one made by {@code /companion fresh}, with the
 * old one's pack ({@link DemoCompanion#keepsThePackOf}), and one as its owner's stored record has it
 * ({@link #makeAsItWent}): the last three with no kit.
 */
final class CompanionMaker implements MemberMaker<PlayerOwner, DemoCompanion> {
    private final HeldBodies held;
    private final BedMarks beds;
    private final String name;
    private final Consumer<String> events;
    private final UnaryOperator<BodyMaker<MannequinBody>> making;
    private final PackHandOver.PackWrite write;
    private final PackHandOver.PackLook look;

    /**
     * @param held the plugin's one set of body ids
     * @param beds the plugin's one set of marked beds
     * @param name the name every companion made here is given
     * @param events where what a companion does goes: a line of the server's log
     */
    CompanionMaker(HeldBodies held, BedMarks beds, String name, Consumer<String> events) {
        this(held, beds, name, events, UnaryOperator.identity(), PackHandOver.PLAIN, PackHandOver.PLAIN_LOOK);
    }

    /**
     * As above, for the checks that make a new companion's body their own way and write a staged pack their own way, so
     * that they take the same road a player's {@code /companion fresh} or join takes.
     *
     * @param making how the body of a new, a fresh or a returning companion is made from the usual way
     * @param write how a slot is put into the new pack
     * @param look how a slot of the new pack is looked at after it was written
     */
    CompanionMaker(HeldBodies held, BedMarks beds, String name, Consumer<String> events,
                   UnaryOperator<BodyMaker<MannequinBody>> making, PackHandOver.PackWrite write,
                   PackHandOver.PackLook look) {
        this.held = held;
        this.beds = beds;
        this.name = name;
        this.events = events;
        this.making = making;
        this.write = write;
        this.look = look;
    }

    @Override
    public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
        return new DemoCompanion(held, beds, name, new SeatedOwner(seat), events, making);
    }

    /**
     * A companion as it was when its owner left, from their stored record, with no body yet. It throws if any slot is
     * not surely as the record has it; what was made is then thrown away, and nothing of it was told or given.
     */
    DemoCompanion makeAsItWent(OwnerSeat<PlayerOwner> seat, Restored<ItemStack> items, CompanionRecord record) {
        DemoCompanion next = DemoCompanion.keepingThePack(held, beds, name, new SeatedOwner(seat), events, making);
        next.isAsItWent(items, record, write, look);
        return next;
    }

    /**
     * A second login on another record than the one the first login's quit left: the companion in memory has what the
     * record says from now on, in the same body and with its jobs. A throw leaves it half done, and of no use.
     */
    void becomes(DemoCompanion inMemory, Restored<ItemStack> items, CompanionRecord record) {
        inMemory.becomes(items, record, write, look);
    }

    /** As {@link #becomes}, for a second login with no record at all: it has a new companion's kit and rations. */
    void startsAnew(DemoCompanion inMemory) {
        inMemory.startsAnew(write, look);
    }

    /** The name every companion made here is given. */
    String name() {
        return name;
    }

    /**
     * Not while the old one stands still. It was asked so before its screens were closed too, and the write at the
     * close may be what began it: it then goes on asking, and is replaced once it no longer stands still.
     */
    @Override
    public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
        if (old.standstill().isPresent()) {
            old.goesOnAskingToBeReplaced();
            return Optional.empty();
        }
        return CompanionReplacement.make(old,
                DemoCompanion.replacing(held, beds, name, new SeatedOwner(seat), events, old));
    }

    /**
     * Made while the old one's body still stands; what that is doing ends. Not if the old one stands still: it stays as
     * it is then, jobs and all, as {@link #stage} says no.
     */
    @Override
    public DemoCompanion makeFresh(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
        DemoCompanion next = DemoCompanion.keepingThePack(held, beds, name, new SeatedOwner(seat), events, making);
        if (old.standstill().isEmpty()) {
            old.settlesForFresh();
        }
        return next;
    }

    /**
     * Before the old one is touched: the new one's pack is staged with copies, and the old pack has the word. After
     * the swap the new pack has it and the old pack is retired, by the hand-over this gives back and by nothing else.
     * No if the old one stands still by now, as after a close whose write threw.
     */
    @Override
    public Optional<Staged> stage(DemoCompanion next, DemoCompanion old) {
        return old.standstill().isEmpty() && next.stagesThePackOf(old, write, look)
                ? Optional.of(() -> next.keepsThePackOf(old)) : Optional.empty();
    }
}
