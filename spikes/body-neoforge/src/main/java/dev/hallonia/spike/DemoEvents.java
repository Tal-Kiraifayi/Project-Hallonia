package dev.hallonia.spike;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.EachTried;
import dev.hallonia.spike.core.SessionLog;
import dev.hallonia.spike.core.SessionCompanion;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The play start's four handlers, each passing one game event to the session, the tick and the stop to the doors after
 * it, and a leave for a second login to the packs before it, whatever the one before threw; they do nothing else.
 *
 * @param session the play start's one session
 * @param doors the doors its companions open; ticked after them, and stopped once their bodies are gone, which would
 *     keep a door open
 * @platform.neoforge session-events: On NeoForge.EVENT_BUS: PlayerEvent.PlayerLoggedInEvent builds a PlayerOwner and
 *     calls joined (posted last in PlayerList#placeNewPlayer, after the player is added to its level);
 *     PlayerLoggedOutEvent calls left (posted first in PlayerList#remove, while the player is still in its level);
 *     ServerTickEvent.Post calls tick; ServerStoppingEvent calls stopping (posted before the players are removed, so a
 *     leave then finds no companion; a crash posts none, and bodies are then saved with their chunks and refused at
 *     the next start, body-entry). Read (26.3 source and NeoForge's), not tested headless: no player is online in a
 *     checks run; the played case comes with the played cases of the join. Through left and joined the core's
 *     session keeps where the companion stood and weighs it on the next join by the core's join rule, as Paper's
 *     quit and join handlers do; tested headless through the session, not the handlers (KeptPlaceChecks).
 * @platform.neoforge second-login-cause: onLogout asks SecondLoginReader, on the server thread (PlayerLoggedOutEvent
 *     is posted first in PlayerList#remove, from ServerConnectionListener#tick), whether a login of the same account
 *     is in hand: inside synchronized on MinecraftServer#getConnection().getConnections() it looks at each
 *     Connection#getPacketListener() that is a ServerLoginPacketListenerImpl, reads its state and
 *     authenticatedProfile (opened by the mod's access transformer, META-INF/accesstransformer.cfg), and the core's
 *     SecondLoginWait decides: the same id in the state WAITING_FOR_DUPE_DISCONNECT, or VERIFYING when the old
 *     connection was already closed and the logout came inside PlayerList#disconnectAllPlayersWithProfile. Found:
 *     the session's leftForSecondLogin; otherwise, or if the reading throws, left. Read, not tested headless: no
 *     client in a checks run (the session's side is, session_second_login_keeps_the_companion_until_the_limit); the
 *     played case is NFD-18.
 * @platform.neoforge session-trouble: What a companion threw is one line of the server's log at the level of every
 *     other, with the exception's text and no stack trace; what the session does about it is the core's.
 * @platform.neoforge tick-parts: The parts of the session's companion's tick (the core's TickParts) are the fight's
 *     cooldown, its hunger, the touch of cubes, the dressing from the pack, the look round for an attacker, the fight
 *     or following, a meal (not counted toward a new body, as it has its own limit), and the pose: what one throws is
 *     kept to the end of the tick and leaves it, to be logged and told once by the session, as any other. It has no
 *     errand to stop. Tested with the pose alone headless 2026-12-24
 *     (session_companion_that_keeps_failing_gets_a_new_body); the core's unit tests hold the rule.
 * @platform.neoforge body-reset: A tick in which a part threw counts one toward the core's BodyReset, the same rule
 *     Paper runs. At 100 in a row the companion is given a new body where it stands (BodyPresence#remakeInPlace): the
 *     same place, facing and health, dressed from its owner's pack as any new body is, its owner told
 *     once and the log saying so. The presence's own tick is not counted. Tested headless 2026-12-24
 *     (session_companion_that_keeps_failing_gets_a_new_body); the played case is NFD-20.
 * @platform.neoforge companion-replacement: 100 more throws ask for a replacement (the core's
 *     SessionMember#asksToBeReplaced): the session has the mod's maker make a new companion that takes its place
 *     (MemberMaker#makeInPlaceOf, BodyPresence#takeThePlaceOf), with the same place, facing and health; the pack
 *     is its owner's, so nothing of it is handed over, and a screen of it closes; its hunger and what it has
 *     beside its pack are (Nourishment#takesOver); its owner is told once; 100 more
 *     only log. The mod's companion has no skin of its own to hand over. Paper
 *     hands over the whole pack, the hunger, the stance and the skin, and
 *     gives the new companion no starting kit. Tested headless 2026-12-24
 *     (session_companion_that_keeps_failing_gets_a_new_body), but for the hunger and what it has beside its pack:
 *     that check has neither, so their hand-over is a Hypothesis on the mod; the played case is NFD-20.
 * @platform.neoforge join-operator-rights: Not built: no operator right is given on a join, whoever the server listens
 *     to.
 * @platform.neoforge join-settings: Not built: no settings file is read; the kept-place minutes are the core's default,
 *     30 (CompanionSettings.DEFAULTS), the expiry of the place the core's session keeps.
 * @platform.neoforge death-return: The session's own tick runs the return (the core's Respawn, asking LevelReturn);
 *     no event is listened to for a death. A leave, a throw that takes the companion out and the server's stop end it
 *     with the companion. A leave while they are dead keeps no place (a dead companion stood nowhere, BodyPresence), so
 *     the next join is beside the owner, as on Paper. Tested headless (GitHub run 53079240361):
 *     session_owner_leaves_in_its_return_and_joins_again (no body while they were away, one beside them after the join)
 *     and session_stops_in_its_return (no body after the stop).
 *     (session_owner_leaves_in_its_return_and_joins_again).
 */
record DemoEvents(CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session, CompanionDoors doors,
        CompanionPacks packs, SessionLog log) {
    void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        ServerPlayer player = (ServerPlayer) event.getEntity();
        session.joined(player.getUUID(), new PlayerOwner(player.level().getServer(), player.getUUID()));
    }

    void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        if (isSecondLogin(event.getEntity().level().getServer(), id)) {
            EachTried.all(List.of(() -> packs.ownerLeaves(id), () -> session.leftForSecondLogin(id)));
        } else {
            session.left(id);
        }
    }

    /** False, with one line, if reading the logins throws: the leave is then an ordinary one, and never no leave. */
    private boolean isSecondLogin(MinecraftServer server, UUID leaving) {
        try {
            return SecondLoginReader.isSecondLogin(server, leaving);
        } catch (RuntimeException thrown) {
            log.trouble("SPIKE|demo|the logins could not be read, so this is an ordinary leave", thrown);
            return false;
        }
    }

    void onServerTick(ServerTickEvent.Post event) {
        EachTried.all(List.of(session::tick, doors::tick));
    }

    void onServerStopping(ServerStoppingEvent event) {
        EachTried.all(List.of(session::stopping, doors::stop));
    }
}
