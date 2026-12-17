package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.TypedOrder;
import java.util.List;
import java.util.Optional;
import org.bukkit.entity.Player;

/** One word after {@code /companion}, kept in a file of its own so that each behaviour brings its command. */
interface Subcommand {
    /** For the help message, for example {@code gather <logs|saplings>}. */
    String usage();

    /**
     * {@code words} are what the player typed after the subcommand's own name. Returns the order as the companion took
     * it on, with its arguments and outcome; empty if it was refused (bad words, or the companion would not take it
     * on), the player having been told why, or if the word gives no order. A word that changes what the companion does
     * raises its version only when taken on (loop contract, section 6).
     */
    Optional<TypedOrder> run(Player player, DemoCompanion companion, List<String> words);

    /** What tab completion offers for the first word after the subcommand's name. */
    default List<String> options() {
        return List.of();
    }
}
