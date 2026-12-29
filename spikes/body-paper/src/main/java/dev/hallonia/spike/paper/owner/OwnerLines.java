package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.ItemLine;
import dev.hallonia.spike.paper.items.Items;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import org.bukkit.Material;

/**
 * A core {@link ItemLine} for a player: each item is a translatable component with the game's own translation key, so
 * the client shows the item's real name, in the player's own language. The flat text a stand-in owner keeps (and the
 * checks read) writes each item as its key in braces: "4 \u00d7 {block.minecraft.oak_planks}".
 *
 * @platform.paper item-names: Material#translationKey() as a translatable component, which the client shows by the
 *     item's name in the player's own language. Hypothesis until the server checks have run.
 * @platform.neoforge item-names: Component.translatable(item.getDescriptionId()). Not built.
 */
public final class OwnerLines {
    private OwnerLines() {
    }

    public static Component component(ItemLine line) {
        return component(line, OwnerLines::keyOf);
    }

    /**
     * As above, the translation key of an item asked of {@code keyOf} (null for an id the game has no item for, which is
     * shown as the id). The key is the item's own, not a stack's: a line carries an id, never a stack, and
     * {@code RecipeBook} keeps only a recipe result's type and amount (lines 122, 149 and 166), so a recipe whose
     * result has a name of its own shows the material's name (known limit LIM-16).
     */
    static Component component(ItemLine line, Function<String, String> keyOf) {
        Component whole = Component.empty();
        for (ItemLine.Part part : line.parts()) {
            Component piece = switch (part) {
                case ItemLine.Text text -> Component.text(text.words());
                case ItemLine.Item item -> item(item.id(), keyOf);
            };
            whole = whole.append(piece);
        }
        return whole;
    }

    /** The item by the game's own name; an id the game has no item for is shown as the id. */
    private static Component item(String id, Function<String, String> keyOf) {
        String key = keyOf.apply(id);
        return key == null ? Component.text(id) : Component.translatable(key);
    }

    private static String keyOf(String id) {
        Material material = Items.material(id);
        return material == null ? null : material.translationKey();
    }

    /** The words of a component, with each translatable one as its key in braces. */
    public static String flat(Component component) {
        StringBuilder text = new StringBuilder();
        if (component instanceof TextComponent words) {
            text.append(words.content());
        } else if (component instanceof TranslatableComponent translatable) {
            text.append('{').append(translatable.key()).append('}');
        }
        component.children().forEach(child -> text.append(flat(child)));
        return text.toString();
    }

    /** What {@link #flat} writes for one item, for a check to expect. */
    public static String flatItem(String id) {
        String key = keyOf(id);
        return key == null ? id : "{" + key + "}";
    }
}
