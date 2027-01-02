package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.function.Function;

/**
 * What one login's stored record comes to as its owner joins, all or nothing (the stored-record page of bug #434,
 * section 10.2, steps 1 to 5; step 6, the seat, the body and the welcome, is the session's). A throw at any step goes
 * on to the caller, and nobody is made; {@link #nobodyCame} is then to be called. A throw is never taken for a record
 * that is missing. A record that cannot be read is no throw and keeps no companion away: it comes with an empty pack
 * and no kit (the record is the proof that the kit was given), the old bytes are set aside or dropped, the new pack is
 * saved as usual from then on, and the owner and the log are told why ({@link #takeTheOwnerLine}).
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
    private static final String UNREAD_ITEMS = "unread items";

    private final RecordKeeper<I> keeper;
    private final Function<byte[], Optional<I>> decode;
    private final Runnable deleteShadow;
    private final BoundedLog log;
    private final String owner;
    /** What the owner is still to be told of a pack that could not be read; empty once it is taken. */
    private Optional<String> ownerLine = Optional.empty();
    /** Why a pack could not be read; empty once it is taken. */
    private Optional<KnownError> error = Optional.empty();
    /** What the owner is still to be told of items that could not be read; told by the tick, not by the join. */
    private Optional<String> unreadLine = Optional.empty();

    /**
     * @param keeper this login's own, not read yet
     * @param decode as {@link Restored#of} asks it
     * @param deleteShadow deletes the record's shadow of the version before, unread
     * @param owner the owner as other lines of the log name them, for the line of a pack that cannot be read
     */
    public RecordAtJoin(RecordKeeper<I> keeper, Function<byte[], Optional<I>> decode, Runnable deleteShadow,
                        BoundedLog log, String owner) {
        this.keeper = keeper;
        this.decode = decode;
        this.deleteShadow = deleteShadow;
        this.log = log;
        this.owner = owner;
    }

    /**
     * The companion of a login that has none in memory.
     *
     * @param name the companion's, for the line its owner is told if the record cannot be read
     */
    public M make(String name, Maker<I, M> maker) {
        Reading reading = keeper.read();
        M made = switch (reading.kind()) {
            case MISSING -> withTheFirstRecord(maker);
            case EMPTY, FOUND -> asItWent(reading.record(), maker);
            case UNREADABLE -> withAnEmptyPack(name, reading, maker);
        };
        forgetTheShadow();
        return made;
    }

    private M withTheFirstRecord(Maker<I, M> maker) {
        M made = maker.withItsKit();
        keeper.openWithFirst(maker.packOf(made));
        return made;
    }

    /** No kit: a record is there, and it is the proof that the kit was given. The old bytes are set aside. */
    private M withAnEmptyPack(String name, Reading reading, Maker<I, M> maker) {
        CompanionRecord empty = CompanionRecord.emptyPack();
        M made = maker.asItWent(Restored.of(empty, decode), empty);
        sayWhy(name, reading, keeper.openOverWhatCannotBeRead(maker.packOf(made)));
        return made;
    }

    private void sayWhy(String name, Reading reading, String oldBytes) {
        KnownError why = KnownError.of(reading.cause());
        error = Optional.of(why);
        ownerLine = why.ownerLine(name);
        log.once(why.code(), JoinLines.unreadablePackForTheLog(reading, owner, oldBytes));
        log.once(why.line(), why.line());
    }

    /** Why this login's pack could not be read, once, for the companion's own log. Empty after that. */
    public Optional<KnownError> takeTheError() {
        Optional<KnownError> taken = error;
        error = Optional.empty();
        return taken;
    }

    /**
     * What the owner is told of a pack that could not be read, once, if this login's join met one; the join tells it
     * once it has surely come. Empty after that.
     */
    public Optional<String> takeTheOwnerLine() {
        Optional<String> line = ownerLine;
        ownerLine = Optional.empty();
        return line;
    }

    /**
     * The same line, kept: it is cleared by {@link #ownerLineTold} once the send has succeeded. It is also the line of
     * items that could not be read, at a first login and at a second one; the caller tries it on a tick and again if
     * it throws, so an owner who quits at once may not see it. The log's line stands in any case.
     */
    public Optional<String> ownerLine() {
        return ownerLine.or(() -> unreadLine);
    }

    /** The send of {@link #ownerLine} succeeded: it is not told again. */
    public void ownerLineTold() {
        ownerLine = Optional.empty();
        unreadLine = Optional.empty();
    }

    /**
     * Items of the record that this server cannot read are kept in it and written back as they were. The owner and the
     * log are told once for each login, after the keeper is open; the companion has come with the others all the same.
     */
    private void sayOfWhatStaysUnread() {
        int count = keeper.stillUnread().size();
        if (count > 0) {
            unreadLine = Optional.of(JoinLines.cannotReadSomeOfWhatTheyCarry(count));
            log.once(UNREAD_ITEMS, JoinLines.unreadItemsForTheLog(count, owner));
        }
    }

    private M asItWent(CompanionRecord record, Maker<I, M> maker) {
        Restored<I> items = Restored.of(record, decode);
        M made = maker.asItWent(items, record);
        // The point of no return: only now, with every item surely in the pack, may anything be written.
        keeper.open(items);
        sayOfWhatStaysUnread();
        return made;
    }

    /**
     * A second login while the companion is in memory (section 10.2, the second table, steps 1 to 5). If the container
     * holds what the first login's quit left, the pack in memory goes on. Otherwise the container has the word, and the
     * companion is made as it says, or gets the first record and one kit if there is none; if the record cannot be
     * read, it has an empty pack and no kit, and the first record is set over it. A throw goes on to the caller, who
     * then ends the companion with nothing handed out; {@link #nobodyCame} is to be called.
     *
     * @param name the companion's, for the line its owner is told if the record cannot be read
     * @param image what the container held as the first login's quit was done; empty if its last write threw, or if it
     *     never came
     * @return true if the companion in memory goes on as it was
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
            case UNREADABLE -> {
                CompanionRecord empty = CompanionRecord.emptyPack();
                inMemory.becomes(Restored.of(empty, decode), empty);
                sayWhy(name, reading, keeper.openOverWhatCannotBeRead(inMemory.packNow()));
                yield false;
            }
        };
        forgetTheShadow();
        return asItWas;
    }

    /** Opens on the pack in memory, with the record's own unread pieces, if the container is as the quit left it. */
    private boolean asTheQuitLeftIt(CompanionRecord record, Optional<CompanionRecord> image) {
        boolean same = image.filter(record::equals).isPresent();
        if (same) {
            keeper.openOnThePackInMemory();
            sayOfWhatStaysUnread();
        }
        return same;
    }

    /** Always false: the companion is not as it was. */
    private boolean becomes(CompanionRecord record, InMemory<I> inMemory) {
        Restored<I> items = Restored.of(record, decode);
        inMemory.becomes(items, record);
        // The point of no return, as at a first join: only now may anything be written.
        keeper.open(items);
        sayOfWhatStaysUnread();
        return false;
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
