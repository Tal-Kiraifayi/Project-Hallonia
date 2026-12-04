package dev.hallonia.spike.paper;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** {@code /companion hunger}. A placeholder: it only says the behaviour is not built. */
final class HungerCommand implements Subcommand {
    @Override
    public String usage() {
        return "hunger";
    }

    @Override
    public void run(Player player, DemoCompanion companion, List<String> words) {
        player.sendMessage(Component.text("Hunger is not built yet."));
    }
}
