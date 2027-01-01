package dev.hallonia.spike;

import dev.hallonia.spike.core.Foods;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;

/**
 * What the game's own data says of a food ({@link Foods}).
 *
 * @platform.neoforge food-values: stack.get(DataComponents.FOOD), a FoodProperties with the item's own nutrition,
 *     saturation and canAlwaysEat. Tested headless by hunger_eats_bread (GitHub run 53094152712).
 * @platform.neoforge food-remainder: stack.get(DataComponents.USE_REMAINDER).convertInto().create(). Tested headless
 *     by hunger_stew_bowl (GitHub run 53094152712): the bowl is in the pack.
 */
final class FoodItems implements Foods<ItemStack> {
    static boolean isFood(ItemStack item) {
        return item.has(DataComponents.FOOD);
    }

    /** The status effects a food gives when eaten; empty for plain food. */
    static List<Holder<MobEffect>> effectsOf(ItemStack food) {
        Consumable consumable = food.get(DataComponents.CONSUMABLE);
        if (consumable == null) {
            return List.of();
        }
        return consumable.onConsumeEffects().stream()
                .filter(ApplyStatusEffectsConsumeEffect.class::isInstance)
                .map(ApplyStatusEffectsConsumeEffect.class::cast)
                .flatMap(applies -> applies.effects().stream())
                .map(MobEffectInstance::getEffect)
                .toList();
    }

    @Override
    public int nutrition(ItemStack food) {
        return food.get(DataComponents.FOOD).nutrition();
    }

    @Override
    public float saturation(ItemStack food) {
        return food.get(DataComponents.FOOD).saturation();
    }

    @Override
    public boolean isMedicine(ItemStack food) {
        return food.get(DataComponents.FOOD).canAlwaysEat() && !effectsOf(food).isEmpty();
    }

    @Override
    public Optional<ItemStack> remainderOf(ItemStack food) {
        return Optional.ofNullable(food.get(DataComponents.USE_REMAINDER)).map(left -> left.convertInto().create());
    }

    @Override
    public String name(ItemStack item) {
        return BuiltInRegistries.ITEM.getKey(item.getItem()).getPath();
    }

    @Override
    public ItemStack copyOf(ItemStack item) {
        return item.copy();
    }
}
