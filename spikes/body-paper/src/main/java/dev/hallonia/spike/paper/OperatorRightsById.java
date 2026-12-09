package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.OperatorRights;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * The game's operator right, given and taken back by id, through the player the demo has present for that id, or
 * through the server's own record of a player who is not online.
 *
 * @platform.paper operator-right-by-id: OfflinePlayer#setOp. A player present is the Player of their join, which on a
 *     real server is the online player itself, and a stand-in in the checks. A player not present is
 *     Bukkit.getOfflinePlayer(UUID), whose setOp reaches PlayerList#op or #deop with the id; the game keys its operator
 *     list by id (ServerOpList#getKeyForUser), so no name is needed. Tested headless
 *     (demo_operator_right_taken_back_after_a_hard_stop). If the game cannot save its operator list, setOp still
 *     succeeds in memory and the game only logs the failed save (StoredUserList#remove): known limit LIM-6.
 * @platform.neoforge operator-right-by-id: server.getPlayerList().op(new NameAndId(id, "")) and
 *     server.getPlayerList().deop(new NameAndId(id, "")), the same list keyed by id. Not built.
 */
final class OperatorRightsById implements OperatorRights {
    private final Function<UUID, Player> present;

    /** {@code present} finds the player the demo has for an id, or null. */
    OperatorRightsById(Function<UUID, Player> present) {
        this.present = present;
    }

    @Override
    public void give(UUID player) {
        holder(player).setOp(true);
    }

    @Override
    public void takeBack(UUID player) {
        holder(player).setOp(false);
    }

    private OfflinePlayer holder(UUID player) {
        Player here = present.apply(player);
        return here != null ? here : Bukkit.getOfflinePlayer(player);
    }
}
