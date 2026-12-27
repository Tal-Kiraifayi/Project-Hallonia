package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * What one login's stored record comes to as its owner joins, all or nothing (the stored-record page of bug #434,
 * section 10.2, steps 1 to 5; step 6, the seat, the body and the welcome, is the session's). A throw at any step goes
 * on to the caller, and nobody is made; {@link #nobodyCame} is then to be called. A throw is never taken for a record
 * that is missing.
 *
 * @param <I> the platform's item
 * @param <M> the companion, as the platform makes it
 */
public final class RecordAtJoin<I, M> {
    /** What the platform makes. Nothing of it may be told, shown, given to the owner or put into the world here. */
    public interface Maker<I, M> {
        /** A new companion with its starting kit: only for an owner who has no record. */
        M withItsKit();

        /**
         * A companion as it went, with no kit: the items, food, saturation and health of its record. Throws if any slot
         * is not surely as the record has it: one that is unsure is the same as one that threw.
         */
        M asItWent(Restored<I> items, CompanionRecord record);

        /** What this companion has now, as the first record is to hold it. */
        RecordKeeper.Pack<I> packOf(M made);
    }

    private static final String SHADOW = "shadow";
    private static final String IN_MEMORY = "in memory";

    private final RecordKeeper<I> keeper;
    private final Function<byte[], Optional<I>> decode;
    private final Runnable deleteShadow;
    private final BoundedLog log;

    /**
     * @param keeper this login's own, not read yet
     * @param decode as {@link Restored#of} asks it
     * @param deleteShadow deletes the record's shadow of the version before, unread
     */
    public RecordAtJoin(RecordKeeper<I> keeper, Function<byte[], Optional<I>> decode, Runnable deleteShadow,
                        BoundedLog log) {
        this.keeper = keeper;
        this.decode = decode;
        this.deleteShadow = deleteShadow;
        this.log = log;
    }

    /**
     * The companion of a login that has none in memory.
     *
     * @param name the companion's, for the line its owner is told if the record cannot be read
     * @throws StaysAway if the record cannot be read: nothing is written over it in this login
     */
    public M make(String name, Maker<I, M> maker) {
        Reading reading = keeper.read();
        M made = switch (reading.kind()) {
            case MISSING -> withTheFirstRecord(maker);
            case EMPTY, FOUND -> asItWent(reading.record(), maker);
            case UNREADABLE -> throw new StaysAway(JoinLines.cannotReadWhatTheyCarry(name),
                    "the companion's record cannot be read, and is left as it is: " + reading.reason());
        };
        forgetTheShadow();
        return made;
    }

    private M withTheFirstRecord(Maker<I, M> maker) {
        M made = maker.withItsKit();
        keeper.openWithFirst(maker.packOf(made));
        return made;
    }

    private M asItWent(CompanionRecord record, Maker<I, M> maker) {
        Restored<I> items = Restored.of(record, decode);
        M made = maker.asItWent(items, record);
        // The point of no return: only now, with every item surely in the pack, may anything be written.
        keeper.open(items);
        return made;
    }

    /**
     * A second login while the companion is in memory: the memory goes on, whatever this login's container holds, and
     * is recorded there. The comparison with what the first login's quit left is not built yet (section 3, slice 5).
     * Contained: a record that cannot be read, or a throw, is logged, and nothing is written in this login.
     *
     * @param inMemory the pack as it is, asked for only if this login has no record
     */
    public void goesOn(Supplier<RecordKeeper.Pack<I>> inMemory) {
        try {
            Reading reading = keeper.read();
            switch (reading.kind()) {
                case MISSING -> keeper.openWithFirst(inMemory.get());
                case EMPTY, FOUND -> keeper.openOnThePackInMemory();
                case UNREADABLE -> log.once(IN_MEMORY, "the companion's record cannot be read, so what they carry is"
                        + " not written in this login: " + reading.reason());
            }
            forgetTheShadow();
        } catch (RuntimeException threw) {
            log.once(IN_MEMORY, "going on with the companion in memory threw, so what they carry is not written in this"
                    + " login: " + threw);
        }
    }

    /** The join made nobody, at whichever step: the keeper closes, and nothing is written in this login. */
    public void nobodyCame() {
        keeper.joinThrew();
    }

    /** Never read, and deleted beside a record that is good. A throw changes nothing: the next join tries again. */
    private void forgetTheShadow() {
        if (keeper.takesIn()) {
            try {
                deleteShadow.run();
            } catch (RuntimeException threw) {
                log.once(SHADOW, "the record's shadow could not be deleted; the next join tries again: " + threw);
            }
        }
    }
}
