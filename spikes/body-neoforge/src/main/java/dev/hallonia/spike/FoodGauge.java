package dev.hallonia.spike;

import dev.hallonia.spike.core.HungerGauge;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/** The item that shows a companion's hunger in its pack's screen, made anew only when it would read otherwise. */
final class FoodGauge {
    private record Reading(int foodLevel, int tenthsOfSaturation, boolean hungerEffect) {
    }

    private Reading shown;
    private ItemStack item = ItemStack.EMPTY;

    /** Its count is the food level, and it is rotten flesh under the Hunger effect. */
    ItemStack at(int foodLevel, float saturation, boolean hungerEffect) {
        Reading reading = new Reading(foodLevel, Math.round(saturation * 10.0F), hungerEffect);
        if (!reading.equals(shown)) {
            shown = reading;
            item = new ItemStack(hungerEffect ? Items.ROTTEN_FLESH : Items.COOKED_CHICKEN,
                    HungerGauge.pieces(foodLevel));
            item.set(DataComponents.ITEM_NAME, Component.literal(HungerGauge.name(foodLevel)));
            item.set(DataComponents.LORE, new ItemLore(List.of(
                    Component.literal(HungerGauge.detail(foodLevel, saturation, hungerEffect)))));
        }
        return item;
    }
}
