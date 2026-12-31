package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.items.ItemWords;
import java.util.List;
import java.util.Optional;
import org.bukkit.entity.Player;

/**
 * {@code /companion craft <item> [count]}: asks the companion to make an item from its pack, without the
 * request screen. It answers in chat when it has made it or cannot.
 */
final class CraftCommand implements Subcommand {
    private static final String USAGE = "craft <item> [count]";

    @Override
    public String usage() {
        return USAGE;
    }

    @Override
    public Optional<TypedOrder> run(Player player, DemoCompanion companion, List<String> words) {
        ItemWords asked = ItemWords.read(player, words, 1, USAGE);
        return asked == null ? Optional.empty()
                : companion.take(new CraftErrand(asked.item(), asked.count(), RecipeBook.ofServer()));
    }

    /** A few things worth trying first. Any item id is accepted. */
    @Override
    public List<String> options() {
        return List.of("chest", "crafting_table", "furnace", "oak_planks", "spruce_planks", "stick", "torch",
                "wooden_pickaxe");
    }
}
