package dev.hallonia.spike.paper;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** {@code /companion craft}. A placeholder: it only says the behaviour is not built. */
final class CraftCommand implements Subcommand {
    @Override
    public String usage() {
        return "craft";
    }

    @Override
    public void run(Player player, DemoCompanion companion, List<String> words) {
        player.sendMessage(Component.text("Crafting is not built yet."));
    }
}
