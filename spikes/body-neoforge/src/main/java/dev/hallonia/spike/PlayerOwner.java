package dev.hallonia.spike;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.PutAwayLines.Place;
import dev.hallonia.spike.core.Standing;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

/**
 * A real player as a companion's owner, as the mod's companion asks of one ({@link ModOwner}) and nothing more. It
 * holds the server and the player's id, never a player object, and finds the player on the server's list at each ask:
 * the game makes a new player object at every respawn, and no join event follows (PlayerList#respawn). A player not on
 * the list is refused with an {@link IllegalStateException}, never answered from an older read: on the server thread
 * the list holds a player from before their join event until after their leave event, through a respawn too (PlayerList
 * #placeNewPlayer, #remove, #respawn, 26.3 source), so the refusal is a programming error.
 *
 * @param server the server whose player list is asked
 * @param id the owner's id
 * @platform.neoforge owner: PlayerList#getPlayer(UUID) at each ask, then the player's position() with
 *     Levels.nameOf(level()) as the world's name, getYRot and getXRot, isShiftKeyDown, isDeadOrDying, and
 *     sendSystemMessage of one literal line. Not tested headless: no player is online in a checks run, and the refusal
 *     of a player not on the list is (owner_not_on_the_list_is_refused); the rest has its played case. What Paper's
 *     wider owner also asks (isSleeping) is not built.
 */
record PlayerOwner(MinecraftServer server, UUID id) implements ModOwner {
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

    @Override
    public boolean isDead() {
        return player().isDeadOrDying();
    }

    @Override
    public Optional<Home> respawnPoint() {
        return respawnPointOf(player());
    }

    @Override
    public boolean hasId(UUID entityId) {
        return id.equals(entityId);
    }

    @Override
    public Place take(ItemStack piece, Consumer<ItemStack> refused) {
        return new PlayersHands(player()).take(piece, refused);
    }

    @Override
    public CompanionPack pack() {
        return player().getData(CompanionPack.ON_ITS_OWNER);
    }

    /**
     * Where the game would have this player stand up after dying, by its own rule: a bed, a charged anchor or a forced
     * point that is still there, with room beside it. Nothing is used up: an anchor keeps its charge. Empty with no
     * point set, with one whose block is gone or blocked, and with one in a level that is not loaded.
     *
     * @platform.neoforge respawn-point: ServerPlayer#getRespawnConfig and the game's private
     *     ServerPlayer.findRespawnAndUseSpawnBlock with consumeSpawnBlock false, opened by the access transformer: what
     *     Paper's checked Player#getRespawnLocation calls. It reads the block there and so loads its chunk, as on
     *     Paper. Not the public findRespawnPositionAndUseSpawnBlock: with no block there it goes on to look for a place
     *     round the world's spawn, which loads chunks. What a mod changes in NeoForge's PlayerRespawnPositionEvent as
     *     a player respawns is not asked. Tested headless by respawn_point_read_as_the_game_has_it (GitHub run
     *     53079240361): none, a bed, the bed
     *     gone, a forced point and a level not loaded; an anchor is not run: Hypothesis.
     */
    static Optional<Home> respawnPointOf(ServerPlayer player) {
        ServerPlayer.RespawnConfig config = player.getRespawnConfig();
        if (config == null) {
            return Optional.empty();
        }
        LevelData.RespawnData set = config.respawnData();
        ServerLevel level = player.level().getServer().getLevel(set.dimension());
        if (level == null) {
            return Optional.empty();
        }
        return ServerPlayer.findRespawnAndUseSpawnBlock(level, config, false).map(stands -> {
            Vec3 at = stands.position();
            Standing place = new Standing(new Position(Levels.nameOf(level), at.x, at.y, at.z),
                    new Facing(stands.yaw(), stands.pitch()));
            return new Home(Optional.of(place), called(level.getBlockState(set.pos())));
        });
    }

    private static String called(BlockState block) {
        if (block.is(BlockTags.BEDS)) {
            return Home.BED;
        }
        return block.is(Blocks.RESPAWN_ANCHOR) ? Home.ANCHOR : Home.OTHER;
    }

    private ServerPlayer player() {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null) {
            throw new IllegalStateException("No player with id " + id + " is on the server's list");
        }
        return player;
    }
}
