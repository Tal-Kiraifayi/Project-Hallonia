package dev.hallonia.spike;

import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.KeptCondition;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;

/**
 * A companion's food, saturation, health and what it has beside its pack, as they lie in the same record as the pack
 * ({@link CompanionPack#ON_ITS_OWNER}). While the companion is there, each save asks it how it is now; without one, it
 * is as it was last. A number out of its range is read as the nearest one in it. What this game cannot read is kept as
 * it was written and written again: one piece beside the pack on its own, or the whole condition but for those pieces,
 * whose companion then starts fed and still has them.
 */
final class StoredCondition {
    /** The numbers have no range here: one that is refused would take the condition, or a save of the pack, with it. */
    private record Fields(List<Either<ItemStack, Tag>> beside, int food, double saturation, Optional<Double> health) {
        static final String BESIDE_KEY = "beside";
        static final MapCodec<List<Either<ItemStack, Tag>>> BESIDE =
                new Pieces().optionalFieldOf(BESIDE_KEY, List.of());
        static final Codec<Fields> CODEC = RecordCodecBuilder.create(fields -> fields.group(
                BESIDE.forGetter(Fields::beside),
                Codec.INT.fieldOf("food").forGetter(Fields::food),
                Codec.DOUBLE.fieldOf("saturation").forGetter(Fields::saturation),
                Codec.DOUBLE.optionalFieldOf("health").forGetter(Fields::health)
        ).apply(fields, Fields::new));

        static Fields fedWith(List<Either<ItemStack, Tag>> beside) {
            return new Fields(beside, HungerRules.MAX_FOOD, HungerRules.START_SATURATION, Optional.empty());
        }

        KeptCondition<ItemStack> readable() {
            return new KeptCondition<>(beside.stream().flatMap(piece -> piece.left().stream()).toList(),
                    Math.clamp(food, 0, HungerRules.MAX_FOOD), inRange(saturation),
                    health.map(stored -> OptionalDouble.of(inRange(stored))).orElseGet(OptionalDouble::empty));
        }

        /** Hunger and health are floats in the game: a greater number would become an infinite one. */
        private static double inRange(double stored) {
            return stored > 0.0 ? Math.min(stored, Float.MAX_VALUE) : 0.0;
        }
    }

    /**
     * What it has beside the pack, each piece on its own. One that cannot be written is left out, and the game's log
     * says so: an error with nothing to write beside it would leave the whole pack out of its owner's file.
     */
    private static final class Pieces implements Codec<List<Either<ItemStack, Tag>>> {
        private static final Codec<Either<ItemStack, Tag>> PIECE = Codec.either(ItemStack.CODEC, ExtraCodecs.NBT);

        @Override
        public <T> DataResult<Pair<List<Either<ItemStack, Tag>>, T>> decode(DynamicOps<T> ops, T stored) {
            return PIECE.listOf().decode(ops, stored);
        }

        @Override
        public <T> DataResult<T> encode(List<Either<ItemStack, Tag>> pieces, DynamicOps<T> ops, T prefix) {
            List<Either<ItemStack, Tag>> writable =
                    pieces.stream().filter(piece -> PIECE.encodeStart(ops, piece).isSuccess()).toList();
            DataResult<T> written = PIECE.listOf().encode(writable, ops, prefix);
            int leftOut = pieces.size() - writable.size();
            return leftOut == 0 ? written : written.flatMap(list ->
                    DataResult.error(() -> leftOut + " of the pieces beside the pack cannot be written", list));
        }
    }

    /**
     * What stood in the record and was no condition.
     *
     * @param tag as it was written, but without the pieces beside the pack that could be taken from it
     */
    private record SetAside(Tag tag, String why) {
    }

    private record Read(Fields fields, Optional<SetAside> setAside) {
    }

    /** Reads whatever stands there; only a condition is ever written. */
    private static final class AnyTag implements Codec<Read> {
        @Override
        public <T> DataResult<Pair<Read, T>> decode(DynamicOps<T> ops, T stored) {
            Read read = Fields.CODEC.parse(ops, stored).result().map(fields -> new Read(fields, Optional.empty()))
                    .orElseGet(() -> withItsPieces(ops, stored));
            return DataResult.success(Pair.of(read, ops.empty()));
        }

        private static <T> Read withItsPieces(DynamicOps<T> ops, T stored) {
            Optional<List<Either<ItemStack, Tag>>> beside = Fields.BESIDE.codec().parse(ops, stored).result();
            T rest = beside.isPresent() ? ops.remove(stored, Fields.BESIDE_KEY) : stored;
            // Asked of the rest, so that the reason does not quote the pieces.
            String why = Fields.CODEC.parse(ops, rest).error().map(DataResult.Error::message).orElse("no reason");
            return new Read(Fields.fedWith(beside.orElse(List.of())),
                    Optional.of(new SetAside(ops.convertTo(NbtOps.INSTANCE, rest), why)));
        }

        @Override
        public <T> DataResult<T> encode(Read read, DynamicOps<T> ops, T prefix) {
            return Fields.CODEC.encode(read.fields(), ops, prefix);
        }
    }

    /** Two fields of the pack's record; a record without them is of a companion that is fed and in full health. */
    static final MapCodec<StoredCondition> IN_THE_RECORD = RecordCodecBuilder.mapCodec(fields -> fields.group(
            new AnyTag().optionalFieldOf("condition").forGetter(StoredCondition::written),
            ExtraCodecs.NBT.listOf().optionalFieldOf("unread_conditions", List.of())
                    .forGetter(stored -> stored.unread)
    ).apply(fields, StoredCondition::new));

    private final List<Tag> unread;
    private final List<Tag> unreadBeside;
    /** Why this login's record had no condition to read, until the log has it. */
    private Optional<String> whySetAside;
    private Supplier<KeptCondition<ItemStack>> now;

    /** A new companion's. */
    StoredCondition() {
        this(Optional.empty(), List.of());
    }

    private StoredCondition(Optional<Read> read, List<Tag> unreadBefore) {
        Optional<SetAside> setAside = read.flatMap(Read::setAside);
        unread = new ArrayList<>(unreadBefore);
        setAside.map(SetAside::tag).ifPresent(unread::add);
        whySetAside = setAside.map(SetAside::why);
        Fields fields = read.map(Read::fields).orElseGet(() -> Fields.fedWith(List.of()));
        unreadBeside = fields.beside().stream().flatMap(piece -> piece.right().stream()).toList();
        staysAs(fields.readable());
    }

    KeptCondition<ItemStack> now() {
        return now.get();
    }

    /** How many pieces beside the pack this game cannot read. */
    int unreadPieces() {
        return unreadBeside.size();
    }

    /** Says once why it was set aside; nothing if it could be read. */
    void sayWhyItWasSetAside(Consumer<String> log) {
        whySetAside.ifPresent(log);
        whySetAside = Optional.empty();
    }

    /** From now on each save asks here. */
    void isAskedOf(Supplier<KeptCondition<ItemStack>> companion) {
        now = companion;
    }

    /** From now on it is this, until a companion is there again. */
    void staysAs(KeptCondition<ItemStack> last) {
        now = () -> last;
    }

    private Optional<Read> written() {
        KeptCondition<ItemStack> condition = now();
        List<Either<ItemStack, Tag>> beside = new ArrayList<>();
        condition.beside().forEach(piece -> beside.add(Either.left(piece)));
        unreadBeside.forEach(piece -> beside.add(Either.right(piece)));
        Optional<Double> health = condition.health().stream().boxed().findFirst();
        return Optional.of(new Read(new Fields(beside, condition.food(), condition.saturation(), health),
                Optional.empty()));
    }
}
