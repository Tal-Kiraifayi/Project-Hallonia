package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.items.ItemWords;
import java.util.List;
import java.util.Optional;
import org.bukkit.entity.Player;

/**
 * {@code /companion smelt <item> [count]}: asks the companion to smelt what its pack holds into an item,
 * at the nearest furnace, without the request screen. With no count it smelts all it holds.
 */
final class SmeltCommand implements Subcommand {
    private static final String USAGE = "smelt <item> [count]";

    @Override
    public String usage() {
        return USAGE;
    }

    @Override
    public Optional<TypedOrder> run(Player player, DemoCompanion companion, List<String> words) {
        ItemWords asked = ItemWords.read(player, words, SmeltErrand.ALL, USAGE);
        return asked == null ? Optional.empty() : companion.take(new SmeltErrand(asked.item(), asked.count(),
                RecipeBook.ofServer(), FuelRule.withPlanksBeforeLogs()));
    }

    /** What comes out of the furnace, not what goes in. Any item id is accepted. */
    @Override
    public List<String> options() {
        return List.of("charcoal", "cooked_beef", "glass", "iron_ingot", "smooth_stone", "stone");
    }
}
