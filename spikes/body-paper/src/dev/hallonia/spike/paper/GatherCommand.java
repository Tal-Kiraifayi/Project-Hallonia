package dev.hallonia.spike.paper;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** {@code /companion gather}. A placeholder: it only says the behaviour is not built. */
final class GatherCommand implements Subcommand {
    @Override
    public String usage() {
        return "gather";
    }

    @Override
    public void run(Player player, DemoCompanion companion, List<String> words) {
        player.sendMessage(Component.text("Gathering is not built yet."));
    }
}
