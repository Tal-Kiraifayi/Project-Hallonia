package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.entity.Player;

/** One word after {@code /companion}, kept in a file of its own so that each behaviour brings its command. */
interface Subcommand {
    /** For the help message, for example {@code gather <logs|saplings>}. */
    String usage();

    /** {@code words} are what the player typed after the subcommand's own name. */
    void run(Player player, DemoCompanion companion, List<String> words);

    /** What tab completion offers for the first word after the subcommand's name. */
    default List<String> options() {
        return List.of();
    }
}
