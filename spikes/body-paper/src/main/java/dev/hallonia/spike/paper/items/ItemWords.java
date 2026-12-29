package dev.hallonia.spike.paper.items;

import dev.hallonia.spike.paper.Items;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The words after {@code /companion craft} or {@code smelt}: an item id and, if given, how many. */
public record ItemWords(String item, int count) {
    private static final int MOST = 64;

    /**
     * Reads {@code <item> [count]}. Tells the player what is wrong and returns null if the item is not
     * one the game has or the count is not a number from 1 to 64.
     */
    public static ItemWords read(Player player, List<String> words, int countIfNotGiven, String usage) {
        if (words.isEmpty()) {
            player.sendMessage(Component.text("/companion " + usage + ". Items go by their game id, for example oak_planks."));
            return null;
        }
        Material material = Items.material(words.getFirst());
        if (material == null) {
            player.sendMessage(Component.text("The game has no item called " + words.getFirst() + "."));
            return null;
        }
        int count = words.size() > 1 ? numberIn(words.get(1)) : countIfNotGiven;
        if (count < 1) {
            player.sendMessage(Component.text("The count is a number from 1 to " + MOST + "."));
            return null;
        }
        return new ItemWords(Items.id(material), count);
    }

    /** The number, or 0 if the word is not a number in range. */
    private static int numberIn(String word) {
        try {
            int number = Integer.parseInt(word);
            return number <= MOST ? number : 0;
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }
}
