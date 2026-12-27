package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.function.Function;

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

    /**
     * The companion a second login finds in memory. What it is made into takes the place of all it has: every slot,
     * what lies beside the pack, a piece in its hand, its food. Its body, its health, the job in hand and the waiting
     * ones stay. Nothing of the old may be given to the owner or dropped, also if a step throws half way: it never had
     * the word. Nothing is told or shown here.
     */
    public interface InMemory<I> {
        /** It has what the record says. Throws if any slot is not surely as the record has it. */
        void becomes(Restored<I> items, CompanionRecord record);

        /** It has a new companion's kit and nothing else. Throws if any slot is not surely so. */
        void startsAnew();

        /** What it has now, as the first record is to hold it. */
        RecordKeeper.Pack<I> packNow();
    }

    private static final String SHADOW = "shadow";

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
            case UNREADABLE -> throw cannotBeRead(name, reading);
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
     * A second login while the companion is in memory (section 10.2, the second table, steps 1 to 5). If the container
     * holds what the first login's quit left, the pack in memory goes on. Otherwise the container has the word, and the
     * companion is made as it says, or gets the first record and one kit if there is none. A throw goes on to the
     * caller, who then ends the companion with nothing handed out; {@link #nobodyCame} is to be called.
     *
     * @param name the companion's, for the line its owner is told if the record cannot be read
     * @param image what the container held as the first login's quit was done; empty if its last write threw, or if it
     *     never came
     * @return true if the companion in memory goes on as it was
     * @throws StaysAway if the record cannot be read: nothing is written over it in this login
     */
    public boolean goesOn(String name, Optional<CompanionRecord> image, InMemory<I> inMemory) {
        Reading reading = keeper.read();
        boolean asItWas = switch (reading.kind()) {
            case MISSING -> {
                inMemory.startsAnew();
                keeper.openWithFirst(inMemory.packNow());
                yield false;
            }
            case EMPTY, FOUND -> asTheQuitLeftIt(reading.record(), image) || becomes(reading.record(), inMemory);
            case UNREADABLE -> throw cannotBeRead(name, reading);
        };
        forgetTheShadow();
        return asItWas;
    }

    /** Opens on the pack in memory, with the record's own unread pieces, if the container is as the quit left it. */
    private boolean asTheQuitLeftIt(CompanionRecord record, Optional<CompanionRecord> image) {
        boolean same = image.filter(record::equals).isPresent();
        if (same) {
            keeper.openOnThePackInMemory();
        }
        return same;
    }

    /** Always false: the companion is not as it was. */
    private boolean becomes(CompanionRecord record, InMemory<I> inMemory) {
        Restored<I> items = Restored.of(record, decode);
        inMemory.becomes(items, record);
        // The point of no return, as at a first join: only now may anything be written.
        keeper.open(items);
        return false;
    }

    private static StaysAway cannotBeRead(String name, Reading reading) {
        return new StaysAway(JoinLines.cannotReadWhatTheyCarry(name),
                "the companion's record cannot be read, and is left as it is: " + reading.reason());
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
