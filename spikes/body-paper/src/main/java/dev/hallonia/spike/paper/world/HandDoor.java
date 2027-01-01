package dev.hallonia.spike.paper.world;

import java.util.Optional;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Door;

/**
 * A door or gate that a companion may move by hand: the game's tags {@code wooden_doors} and {@code fence_gates}, and
 * nothing else (design of the doors, D7; the owner, 2026-12-06: "wooden doors and fence gates only"). Copper and iron
 * doors and trapdoors are none.
 *
 * @param half the block it was asked of
 * @param lower its lower half: the same block, or the one below; a gate is one block
 * @param data what stands in {@code half}
 * @platform.paper hand-doors: Tag.WOODEN_DOORS and Tag.FENCE_GATES with Openable; Door#getHalf for its lower half. Read
 *     in the API of 26.3 build 273. Tested headless (GitHub run 53057686986, 5 of 5): an oak door and a gate are
 *     opened, a copper and an iron door are not; bamboo and crimson doors are read as doors that may be opened.
 * @platform.neoforge hand-doors: BlockTags.WOODEN_DOORS and BlockTags.FENCE_GATES, in the mod's class of
 *     this name. Tested headless on the mod (GitHub run 53077029701).
 */
record HandDoor(Block half, Block lower, Openable data) {
    /** The door this block is a half of; empty if it is none. The block's chunk is loaded: the caller asked. */
    static Optional<HandDoor> in(Block block) {
        return isOne(block.getType()) && block.getBlockData() instanceof Openable half
                ? Optional.of(new HandDoor(block, lowerHalf(block, half), half)) : Optional.empty();
    }

    /** True if this kind of block is one. */
    static boolean isOne(Material kind) {
        return Tag.WOODEN_DOORS.isTagged(kind) || Tag.FENCE_GATES.isTagged(kind);
    }

    private static Block lowerHalf(Block block, BlockData half) {
        return half instanceof Door door && door.getHalf() == Bisected.Half.TOP ? block.getRelative(0, -1, 0) : block;
    }

    boolean isShut() {
        return !data.isOpen();
    }

    /** What this half would be if the door stood so. No block is changed. */
    Openable asIf(boolean open) {
        Openable copy = (Openable) data.clone();
        copy.setOpen(open);
        return copy;
    }
}
