package dev.hallonia.spike;

import com.mojang.serialization.DynamicOps;
import dev.hallonia.spike.core.PackDoorLines;
import dev.hallonia.spike.core.RecordBound;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * Whether an item may come into a pack: a move that makes the pack larger must leave it under the core's
 * {@link RecordBound#BYTES}, as on Paper. It is counted as Paper counts it, each stack as its own compressed bytes.
 * Taking out is never refused. Only a pack of boxes full of written books and the like comes near.
 *
 * @platform.neoforge pack-door: Asked by {@link PackMenu} before each of the game's clicks, with the stack that click
 *     would bring in (the core's ComesIntoPack), or a drag with one for each slot it reached. Read in the 26.3 source;
 *     Tested headless by pack_takes_nothing_too_heavy (GitHub run 53094152712).
 * @platform.neoforge item-bytes: ItemStack.CODEC over NbtOps, then NbtIo#writeCompressed: for counting only, as the
 *     pack is stored as plain tags. No stored item is upgraded between versions of the game: NeoForge runs no data
 *     fixers on a mod's data.
 */
final class PackDoor {
    private final CompanionPack pack;
    private final DynamicOps<Tag> ops;
    private final String companionName;

    PackDoor(CompanionPack pack, HolderLookup.Provider registries, String companionName) {
        this.pack = pack;
        this.ops = registries.createSerializationContext(NbtOps.INSTANCE);
        this.companionName = companionName;
    }

    /** Why these stacks may not take the place of those; empty if they may. None is empty. */
    Optional<String> refusal(List<ItemStack> incoming, List<ItemStack> displaced) {
        return judged(incoming, () -> cost(incoming) - cost(displaced));
    }

    /** Why this stack may not come in by a shift-click, tried on a copy: what merges into a stack there adds little. */
    Optional<String> refusalOfAShiftClick(ItemStack incoming) {
        return judged(List.of(incoming), () -> {
            CompanionPack after = pack.copy();
            after.takeIn(incoming.copy());
            return cost(after.filled()) - cost(pack.filled());
        });
    }

    private interface Growth {
        long inBytes();
    }

    private Optional<String> judged(List<ItemStack> incoming, Growth growth) {
        if (incoming.isEmpty()) {
            return Optional.empty();
        }
        String item = BuiltInRegistries.ITEM.getKey(incoming.getFirst().getItem()).getPath();
        try {
            long before = RecordBound.FIXED + cost(pack.filled());
            long unreadable = pack.costOfWhatIsNotPlaced(this::costOf, PackDoor::costAsWritten);
            return PackDoorLines.refusal(RecordBound.doorAnswers(before, before + growth.inBytes(),
                    new RecordBound.Kept(unreadable, true), RecordBound.BYTES), companionName, item);
        } catch (RuntimeException cannotBeWritten) {
            return Optional.of(PackDoorLines.cannotBeSaved(item));
        }
    }

    private long cost(List<ItemStack> stacks) {
        return stacks.stream().mapToLong(this::costOf).sum();
    }

    private long costOf(ItemStack stack) {
        return costAsWritten((CompoundTag) ItemStack.CODEC.encodeStart(ops, stack).getOrThrow());
    }

    private static long costAsWritten(CompoundTag written) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(written, bytes);
        } catch (IOException trouble) {
            throw new UncheckedIOException(trouble);
        }
        return RecordBound.rowCost(bytes.size());
    }
}
