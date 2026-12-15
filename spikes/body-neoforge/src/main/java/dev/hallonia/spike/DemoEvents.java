package dev.hallonia.spike;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The play start's four handlers, each passing one game event to the session and doing nothing else.
 *
 * @param session the play start's one session
 * @platform.neoforge session-events: On NeoForge.EVENT_BUS: PlayerEvent.PlayerLoggedInEvent builds a PlayerOwner and
 *     calls joined (posted last in PlayerList#placeNewPlayer, after the player is added to its level);
 *     PlayerLoggedOutEvent calls left (posted first in PlayerList#remove, while the player is still in its level);
 *     ServerTickEvent.Post calls tick; ServerStoppingEvent calls stopping (posted before the players are removed, so a
 *     leave then finds no companion; a crash posts none, and bodies are then saved with their chunks and refused at
 *     the next start, body-entry). Read (26.3 source and NeoForge's), not tested headless: no player is online in a
 *     checks run; the played case comes with the played cases of the join.
 */
record DemoEvents(DemoMode<MannequinBody> session) {
    void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        ServerPlayer player = (ServerPlayer) event.getEntity();
        session.joined(player.getUUID(), new PlayerOwner(player.level().getServer(), player.getUUID()));
    }

    void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        session.left(event.getEntity().getUUID());
    }

    void onServerTick(ServerTickEvent.Post event) {
        session.tick();
    }

    void onServerStopping(ServerStoppingEvent event) {
        session.stopping();
    }
}
