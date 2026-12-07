package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.entity.Player;

/** One word after {@code /companion}, kept in a file of its own so that each behaviour brings its command. */
interface Subcommand {
    /** For the help message, for example {@code gather <logs|saplings>}. */
    String usage();

    /**
     * {@code words} are what the player typed after the subcommand's own name. Returns true if the companion took it
     * on; false if it was refused (bad words, or the companion would not take it on), the player having been told why. A
     * word that changes what the companion does raises its version only when taken on (loop contract, section 6).
     */
    boolean run(Player player, DemoCompanion companion, List<String> words);

    /** What tab completion offers for the first word after the subcommand's name. */
    default List<String> options() {
        return List.of();
    }
}
