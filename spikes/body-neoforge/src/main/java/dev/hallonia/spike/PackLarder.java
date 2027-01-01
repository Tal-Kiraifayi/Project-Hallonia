package dev.hallonia.spike;

import dev.hallonia.spike.core.Larder;
import dev.hallonia.spike.core.PackRules;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;

/**
 * A companion's pack as its meals see it: the carried rows, never what it wears or holds. A piece is taken out of the
 * pack itself as its meal begins. Every step is one change of one slot, so nothing is ever in doubt.
 *
 * @param pack its owner's pack now, asked for each time
 */
record PackLarder(Supplier<CompanionPack> pack) implements Larder<ItemStack> {
    @Override
    public Optional<ItemStack> firstFood(Predicate<ItemStack> wanted) {
        CompanionPack items = pack.get();
        for (int slot = 0; slot < PackRules.STORAGE_SLOTS; slot++) {
            ItemStack item = items.getItem(slot);
            if (FoodItems.isFood(item) && wanted.test(item)) {
                return Optional.of(item.copyWithCount(1));
            }
        }
        return Optional.empty();
    }

    @Override
    public boolean takeOut(ItemStack piece) {
        CompanionPack items = pack.get();
        for (int slot = 0; slot < PackRules.STORAGE_SLOTS; slot++) {
            if (ItemStack.isSameItemSameComponents(items.getItem(slot), piece)) {
                return !items.removeItem(slot, 1).isEmpty();
            }
        }
        return false;
    }

    @Override
    public Collection<ItemStack> takeIn(ItemStack item) {
        ItemStack left = item.copy();
        pack.get().takeIn(left, PackRules.STORAGE_SLOTS);
        return left.isEmpty() ? List.of() : List.of(left);
    }

    @Override
    public boolean isInDoubt() {
        return false;
    }

    @Override
    public boolean isClosed() {
        return false;
    }
}
