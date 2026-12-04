package dev.hallonia.spike.paper;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /companion gather wood [count]}: sends the companion to fell trees near its owner until it has
 * picked up that many logs. {@code /companion follow} or {@code hold} calls it off.
 */
final class GatherCommand implements Subcommand {
    private static final String WOOD = "wood";
    private static final int DEFAULT_COUNT = 8;
    private static final int MOST = 256;

    @Override
    public String usage() {
        return "gather wood [count]";
    }

    @Override
    public List<String> options() {
        return List.of(WOOD);
    }

    @Override
    public void run(Player player, DemoCompanion companion, List<String> words) {
        Integer count = words.size() < 2 ? Integer.valueOf(DEFAULT_COUNT) : countFrom(words.get(1));
        if (words.isEmpty() || !words.getFirst().equalsIgnoreCase(WOOD) || count == null) {
            player.sendMessage(Component.text("/companion " + usage() + ": a count from 1 to " + MOST
                    + ", " + DEFAULT_COUNT + " if you give none."));
            return;
        }
        companion.start(new GatherWood(count));
        player.sendMessage(Component.text(DemoCompanion.NAME + " will gather " + count + " logs from trees within "
                + (int) GatherWood.SEARCH_RANGE + " blocks of you. It finishes the tree it starts and replants it."
                + " /companion follow calls it back."));
    }

    /** The count a player typed, or null if it is not a number from 1 to the most allowed. */
    private static Integer countFrom(String word) {
        try {
            int count = Integer.parseInt(word);
            return count >= 1 && count <= MOST ? count : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
