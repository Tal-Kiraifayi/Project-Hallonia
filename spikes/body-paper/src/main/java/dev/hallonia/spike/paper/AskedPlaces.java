package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * The server's answer to what a player may do: the other plugins are asked in the player's name, with the event they
 * hear when that player acts. GriefPrevention and Towny listen for a player's click and ignore a mob's change of a block,
 * and WorldGuard judges a mob by where it stands, so only the owner's name asks them what the owner may do.
 *
 * <p>Asked as a player: no item in the hand, a right click on the top of the block, the main hand. Refused if any
 * plugin sets {@code useInteractedBlock()} to DENY, which cancelling the event does. The owner cannot be asked if they are
 * offline or in another world than the block (Towny first looks at the world the player is in, so an ask from elsewhere
 * could skip its rules): then the answer is no, and no event is raised. A crafting table is never asked (design of
 * 2026-12-29, section 4): a click on it with a golden shovel in hand could change a claim in GriefPrevention, and
 * using it harms nobody; the answer is yes and no event is raised.
 *
 * @platform.paper protected-places: PlayerInteractEvent(owner, RIGHT_CLICK_BLOCK, no item, block, UP, HAND) raised with
 *     callEvent and read back through useInteractedBlock. Its constructor is marked internal by Paper (read in the API
 *     of 26.3 build 273, not API in Paper's own words); the loop contract's count of Paper internals (net.minecraft,
 *     craftbukkit, com.mojang, reflection) is not changed by it. Written and compiled, not run on a server with a
 *     protection plugin: Hypothesis. Headless with a stand-in listener that cancels the owner's click.
 * @platform.neoforge protected-places: PlayerInteractEvent.RightClickBlock for the owner's ServerPlayer, posted on the
 *     game's event bus and read back through isCanceled. Not built.
 */
record AskedPlaces(Player owner) implements ProtectedPlaces {
    @Override
    public boolean mayUse(Block block) {
        if (!canBeAskedAbout(block)) {
            return false;
        }
        return block.getType() == Material.CRAFTING_TABLE || noPluginObjectsToAClickOn(block);
    }

    private boolean canBeAskedAbout(Block block) {
        return owner.isOnline() && owner.getWorld().equals(block.getWorld());
    }

    private boolean noPluginObjectsToAClickOn(Block block) {
        PlayerInteractEvent click = new PlayerInteractEvent(owner, Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.UP,
                EquipmentSlot.HAND);
        click.callEvent();
        return click.useInteractedBlock() != Event.Result.DENY;
    }
}
