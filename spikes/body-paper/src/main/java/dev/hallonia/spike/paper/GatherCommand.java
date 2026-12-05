package dev.hallonia.spike.paper;

import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /companion gather <wood|crops> [count]}: sends the companion to fell trees or to harvest ripe crops
 * near its owner. {@code /companion follow} or {@code hold} calls it off.
 */
final class GatherCommand implements Subcommand {
    private static final String WOOD = "wood";
    private static final String CROPS = "crops";
    private static final int DEFAULT_COUNT = 8;
    private static final int MOST = 256;

    @Override
    public String usage() {
        return "gather <wood|crops> [count]";
    }

    @Override
    public List<String> options() {
        return List.of(WOOD, CROPS);
    }

    @Override
    public void run(Player player, DemoCompanion companion, List<String> words) {
        String what = words.isEmpty() ? "" : words.getFirst().toLowerCase(Locale.ROOT);
        Integer count = words.size() < 2 ? Integer.valueOf(DEFAULT_COUNT) : countFrom(words.get(1));
        if (count == null || !(what.equals(WOOD) || what.equals(CROPS))) {
            player.sendMessage(Component.text("/companion " + usage() + ": a count from 1 to " + MOST
                    + ", " + DEFAULT_COUNT + " if you give none."));
            return;
        }
        String within = " within " + (int) WorkArea.SEARCH_RANGE + " blocks of you. ";
        if (what.equals(WOOD)) {
            companion.start(new GatherWood(count));
            tell(player, " will gather " + count + " logs from trees" + within + "It takes only a tree it can take whole, and replants it.");
        } else {
            companion.start(new HarvestCrops(count));
            tell(player, " will harvest " + count + " ripe plants" + within + "It plants each one again.");
        }
    }

    private static void tell(Player player, String plan) {
        player.sendMessage(Component.text(DemoCompanion.NAME + plan + " /companion follow calls it back."));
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
