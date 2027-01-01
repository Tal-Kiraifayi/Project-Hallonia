package dev.hallonia.spike.paper.player;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;

/**
 * The question "may the owner break this block", raised before a companion breaks it: the event a protection plugin
 * hears when the owner breaks a block, in a class of its own, so that a plugin that counts, pays or fells a whole tree
 * for a player's own breaking can tell that the player did not break it (as mcMMO marks its own events). It reaches
 * every listener of {@link BlockBreakEvent}. Experience set on it is not given out.
 */
public final class CompanionBreaksBlockEvent extends BlockBreakEvent {
    CompanionBreaksBlockEvent(Block block, Player owner) {
        super(block, owner);
    }
}
