package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.BuildMode;
import dev.hallonia.spike.core.SpawnProtection;
import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemAdventurePredicate;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * What the game itself refuses a player before it raises an event, so that no listener can tell: the protection of the
 * world's spawn, and their game mode (the owner's answer of 2026-12-31: companions follow the same limits as players
 * there). Read afresh at each question, so the mode is the one they are in now. Asks no plugin and changes nothing.
 *
 * <p>In adventure mode the item decides: for breaking the one in the player's own main hand, as it would be for them,
 * and for planting the seed itself, by the block it is set on.
 *
 * @platform.paper spawn-protection: the rule of DedicatedServer#isUnderSpawnProtection with public API:
 *     Server#getSpawnRadius, getOperators and getRespawnWorld, and Player#isOp. World#getSpawnLocation is the spawn as
 *     it was set; the game takes the middle of the world's border instead while that lies outside it
 *     (Level#getWorldBorderAdjustedRespawnData), and so does this. Read in 26.3 build 273. Headless against the game's
 *     own answer (spawn_protection_answers_as_the_games_own_rule).
 * @platform.neoforge spawn-protection: ServerLevel#mayInteract, which asks
 *     MinecraftServer#isUnderSpawnProtection(level, pos, player) itself: for a door only, in the mod's LevelDoors; the
 *     rest is not built.
 * @platform.paper game-mode-limits: Player#getGameMode, and for adventure mode the item's CAN_BREAK or CAN_PLACE_ON
 *     (DataComponentTypes) as ServerPlayerGameMode and ItemStack#useOn ask them. The API shows only the blocks of such
 *     a rule, not a condition on the block's state or data: a rule with one is taken as a no. Read in 26.3 build 273.
 * @platform.neoforge game-mode-limits: Player#blockActionRestricted for breaking and
 *     ItemStack#canPlaceOnBlockInAdventureMode for planting: not built. A spectator may open no door (the mod's
 *     LevelDoors).
 */
public record GameLimits(Player player) {
    public boolean allowsUse(Block block) {
        return mode().mayUse() && !isSpawnProtected(block);
    }

    public boolean allowsBreak(Block block) {
        return mode().mayChange(() -> covers(player.getInventory().getItemInMainHand(), DataComponentTypes.CAN_BREAK,
                block)) && !isSpawnProtected(block);
    }

    /** Setting {@code seed} on the block below {@code spot}, which is the block a player clicks. */
    public boolean allowsPlanting(Block spot, ItemStack seed) {
        return mode().mayChange(() -> covers(seed, DataComponentTypes.CAN_PLACE_ON, spot.getRelative(BlockFace.DOWN)))
                && !isSpawnProtected(spot);
    }

    /**
     * A spectator, who only looks on: the game lets them pick nothing up, and move nothing in a screen that is still
     * open. The spawn's protection asks about neither.
     */
    public boolean looksOn() {
        return !mode().mayUse();
    }

    private BuildMode mode() {
        return switch (player.getGameMode()) {
            case SURVIVAL, CREATIVE -> BuildMode.BUILDS;
            case ADVENTURE -> BuildMode.ONLY_WITH_ITS_ITEM;
            case SPECTATOR -> BuildMode.LOOKS_ON;
        };
    }

    /** Whether the game keeps this block from the player as part of the spawn. */
    public boolean isSpawnProtected(Block block) {
        Server server = player.getServer();
        World respawnWorld = server.getRespawnWorld();
        if (!respawnWorld.equals(block.getWorld())) {
            return false;
        }
        SpawnProtection protection = protectionOf(respawnWorld, server.getSpawnRadius());
        return protection.refuses(block.getX(), block.getZ(), !server.getOperators().isEmpty(), player.isOp());
    }

    private static SpawnProtection protectionOf(World respawnWorld, int radius) {
        Location spawn = respawnWorld.getSpawnLocation();
        WorldBorder border = respawnWorld.getWorldBorder();
        Location middle = border.isInside(spawn) ? spawn : border.getCenter();
        return new SpawnProtection(middle.getBlockX(), middle.getBlockZ(), radius);
    }

    /**
     * Whether the item's rule names this block. The rule is compared with one made anew from what the API shows of it:
     * if they differ, it has a condition we cannot read, and we don't say yes for the game.
     */
    private static boolean covers(ItemStack item, DataComponentType.Valued<ItemAdventurePredicate> which, Block block) {
        ItemAdventurePredicate rule = item.getData(which);
        if (rule == null || !rule.equals(ItemAdventurePredicate.itemAdventurePredicate(rule.predicates()))) {
            return false;
        }
        TypedKey<BlockType> kind = TypedKey.create(RegistryKey.BLOCK, block.getType().key());
        return rule.predicates().stream().anyMatch(named -> named.blocks() == null || named.blocks().contains(kind));
    }
}
