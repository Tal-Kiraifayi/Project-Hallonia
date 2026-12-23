package dev.hallonia.spike;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.SessionCompanion;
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
 *     checks run; the played case comes with the played cases of the join. Through left and joined the core's
 *     session keeps where the companion stood and weighs it on the next join by the core's join rule, as Paper's
 *     quit and join handlers do; tested headless through the session, not the handlers (KeptPlaceChecks).
 * @platform.neoforge second-join: A join for an owner whose companion is still in the session, no leave having come
 *     before it, keeps that companion, in the core's session, which the mod's play start uses: the same body, where it
 *     stands, answering the new login. Unit tested in the core; its check has not run yet
 *     (session_second_join_leaves_one_body).
 * @platform.neoforge session-trouble: The core's session, which the mod's play start uses, runs each companion's tick
 *     through the core's TickGuard over a copy of the owners' ids; a companion whose tick throws is logged once and
 *     kept, and ticked again, as on Paper, and their owner is told once that they may not respond. The join and the
 *     leave each run inside a containment of the session's own; on a throw there the trouble is logged as
 *     SPIKE|demo|Ranger|..., the companion is taken out (out of the session, then their body out of the world inside
 *     its own try), and the owner whose join threw is told so. Tested headless (session_throwing_owner_on_join,
 *     session_throwing_owner_on_tick, session_trouble_taking_a_companion_out).
 * @platform.neoforge join-operator-rights: Not built: no operator right is given on a join, whoever the server listens
 *     to.
 * @platform.neoforge join-settings: Not built: no settings file is read; the kept-place minutes are the core's default,
 *     30 (CompanionSettings.DEFAULTS), the expiry of the place the core's session keeps.
 * @platform.neoforge death-return: Not built: the core's session, which the mod's play start uses, gives each
 *     companion a death return that is never under way (NoDeathReturn), so a dead companion stays gone until their
 *     owner leaves and joins again. The dead body stays referenced and its id held until the owner leaves, a throw
 *     takes the companion out, or the server stops. A leave while they are dead keeps no place (a dead companion
 *     stood nowhere, BodyPresence), so the next join is beside the owner, as on Paper; unit tested in the core, not
 *     staged on the mod.
 */
record DemoEvents(CompanionSession<Owner, SessionCompanion<MannequinBody>> session) {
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
