package dev.hallonia.spike;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.KeptCondition;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;

/**
 * A companion's food, saturation, health and what it has beside its pack, as they lie in the same record as the pack
 * ({@link CompanionPack#ON_ITS_OWNER}). While the companion is there, each save asks it how it is now; without one, it
 * is as it was last. What this game cannot read is kept as it was written and written again: one piece beside the pack
 * on its own, or the whole condition, whose companion then starts fed.
 */
final class StoredCondition {
    private record Fields(List<Either<ItemStack, Tag>> beside, int food, double saturation, Optional<Double> health) {
        static final Codec<Fields> CODEC = RecordCodecBuilder.create(fields -> fields.group(
                Codec.either(ItemStack.CODEC, ExtraCodecs.NBT).listOf().optionalFieldOf("beside", List.of())
                        .forGetter(Fields::beside),
                Codec.intRange(0, HungerRules.MAX_FOOD).fieldOf("food").forGetter(Fields::food),
                Codec.doubleRange(0.0, Double.MAX_VALUE).fieldOf("saturation").forGetter(Fields::saturation),
                Codec.doubleRange(0.0, Double.MAX_VALUE).optionalFieldOf("health").forGetter(Fields::health)
        ).apply(fields, Fields::new));

        KeptCondition<ItemStack> readable() {
            return new KeptCondition<>(beside.stream().flatMap(piece -> piece.left().stream()).toList(), food,
                    saturation, health.map(OptionalDouble::of).orElseGet(OptionalDouble::empty));
        }
    }

    /** Two fields of the pack's record; a record without them is of a companion that is fed and in full health. */
    static final MapCodec<StoredCondition> IN_THE_RECORD = RecordCodecBuilder.mapCodec(fields -> fields.group(
            Codec.either(Fields.CODEC, ExtraCodecs.NBT).optionalFieldOf("condition")
                    .forGetter(StoredCondition::written),
            ExtraCodecs.NBT.listOf().optionalFieldOf("unread_conditions", List.of())
                    .forGetter(stored -> stored.unread)
    ).apply(fields, StoredCondition::new));

    private final List<Tag> unread;
    private final List<Tag> unreadBeside;
    private Supplier<KeptCondition<ItemStack>> now;

    /** A new companion's. */
    StoredCondition() {
        this(Optional.empty(), List.of());
    }

    private StoredCondition(Optional<Either<Fields, Tag>> read, List<Tag> unreadBefore) {
        unread = new ArrayList<>(unreadBefore);
        read.flatMap(either -> either.right()).ifPresent(unread::add);
        Optional<Fields> fields = read.flatMap(either -> either.left());
        unreadBeside = fields.map(Fields::beside).orElse(List.of()).stream()
                .flatMap(piece -> piece.right().stream()).toList();
        staysAs(fields.map(Fields::readable).orElseGet(() -> KeptCondition.fed(List.of())));
    }

    KeptCondition<ItemStack> now() {
        return now.get();
    }

    /** How many pieces beside the pack this game cannot read. */
    int unreadPieces() {
        return unreadBeside.size();
    }

    /** From now on each save asks here. */
    void isAskedOf(Supplier<KeptCondition<ItemStack>> companion) {
        now = companion;
    }

    /** From now on it is this, until a companion is there again. */
    void staysAs(KeptCondition<ItemStack> last) {
        now = () -> last;
    }

    private Optional<Either<Fields, Tag>> written() {
        KeptCondition<ItemStack> condition = now();
        List<Either<ItemStack, Tag>> beside = new ArrayList<>();
        condition.beside().forEach(piece -> beside.add(Either.left(piece)));
        unreadBeside.forEach(piece -> beside.add(Either.right(piece)));
        Optional<Double> health = condition.health().stream().boxed().findFirst();
        return Optional.of(Either.left(new Fields(beside, condition.food(), condition.saturation(), health)));
    }
}
