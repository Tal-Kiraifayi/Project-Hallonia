package dev.hallonia.spike;

import dev.hallonia.spike.core.SecondLoginWait;
import dev.hallonia.spike.core.SecondLoginWait.Login;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraft.server.network.ServerLoginPacketListenerImpl.State;

/**
 * The thin reader of the login connections, the only user of the mod's access transformer: it lists the logins the
 * server has in hand as plain values and lets the core's {@link SecondLoginWait} decide. The states are read as the
 * enum's constants by name in code, so a renamed state, like a renamed field, stops the build. Call it on the server
 * thread; the connection list is read inside {@code synchronized} on the list itself, as the game's own loop does.
 */
final class SecondLoginReader {
    /** The state that waits for the old connection to be gone, and the one before it ({@link SecondLoginWait}). */
    private static final Set<String> ACCEPTED =
            Set.of(State.WAITING_FOR_DUPE_DISCONNECT.name(), State.VERIFYING.name());

    private SecondLoginReader() {
    }

    /** True if a login of the leaving player's account is waiting to take their place. */
    static boolean isSecondLogin(MinecraftServer server, UUID leaving) {
        return SecondLoginWait.isSecondLogin(leaving, loginsOf(server), ACCEPTED);
    }

    private static List<Login> loginsOf(MinecraftServer server) {
        List<Connection> connections = server.getConnection().getConnections();
        List<Login> logins = new ArrayList<>();
        synchronized (connections) {
            for (Connection connection : connections) {
                if (connection.getPacketListener() instanceof ServerLoginPacketListenerImpl login) {
                    // 26.4.1 renamed authenticatedProfile to resolvedUserProfile. As on 26.3, an online-mode server
                    // sets it only from the session server's confirmed profile (applyConnectionEncryption, after
                    // hasJoinedServer), never from the name the client sent; offline it is the name's offline id.
                    logins.add(new Login(login.state.name(),
                            Optional.ofNullable(login.resolvedUserProfile).map(profile -> profile.id())));
                }
            }
        }
        return logins;
    }
}
