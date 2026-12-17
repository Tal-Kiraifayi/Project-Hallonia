package dev.hallonia.spike;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Position;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * A real player as a companion's owner, as the core asks of one ({@link Owner}) and nothing more. It holds the server
 * and the player's id, never a player object, and finds the player on the server's list at each ask: the game makes a
 * new player object at every respawn, and no join event follows (PlayerList#respawn). A player not on the list is
 * refused with an {@link IllegalStateException}, never answered from an older read: on the server thread the list
 * holds a player from before their join event until after their leave event, through a respawn too (PlayerList
 * #placeNewPlayer, #remove, #respawn, 26.3 source), so the refusal is a programming error.
 *
 * @param server the server whose player list is asked
 * @param id the owner's id
 * @platform.neoforge owner: For the core's Owner only: PlayerList#getPlayer(UUID) at each ask, then the player's
 *     position() with Levels.nameOf(level()) as the world's name, getYRot and getXRot, isShiftKeyDown, and
 *     sendSystemMessage of one literal line. Not tested headless: no player is online in a checks run, and the refusal
 *     of a player not on the list is (owner_not_on_the_list_is_refused); the rest has its played case. What Paper's
 *     wider owner also asks (isSleeping, isDeadOrDying, a mob's getTarget) is not built.
 */
record PlayerOwner(MinecraftServer server, UUID id) implements Owner {
    @Override
    public Position position() {
        ServerPlayer player = player();
        Vec3 at = player.position();
        return new Position(Levels.nameOf(player.level()), at.x, at.y, at.z);
    }

    @Override
    public Facing facing() {
        ServerPlayer player = player();
        return new Facing(player.getYRot(), player.getXRot());
    }

    @Override
    public boolean isSneaking() {
        return player().isShiftKeyDown();
    }

    @Override
    public void tell(String line) {
        player().sendSystemMessage(Component.literal(line));
    }

    private ServerPlayer player() {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null) {
            throw new IllegalStateException("No player with id " + id + " is on the server's list");
        }
        return player;
    }
}
