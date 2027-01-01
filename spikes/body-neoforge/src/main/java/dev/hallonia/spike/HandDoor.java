package dev.hallonia.spike;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * A door or gate that a companion may move by hand: the game's tags {@code wooden_doors} and {@code fence_gates}, and
 * nothing else, as on Paper (its {@code HandDoor}). Copper and iron doors and trapdoors are none.
 *
 * @param half the block it was asked of
 * @param lower its lower half: the same block, or the one below; a gate is one block
 * @param state what stands in {@code half}
 * @platform.neoforge hand-doors: BlockTags.WOODEN_DOORS and BlockTags.FENCE_GATES on a DoorBlock or a FenceGateBlock,
 *     whose OPEN is read; DoorBlock.HALF for its lower half. A mod's block that is in a tag and is neither is none
 *     here, as nothing says how it is moved (not run: Hypothesis). Tested headless for oak, bamboo and crimson doors
 *     and an oak gate (way_terrain_opened_wooden_door_is_a_way, follow_opens_a_door_its_owner_may_use and
 *     follow_opens_and_closes_a_fence_gate, GitHub run 53077029701).
 */
record HandDoor(ServerLevel level, BlockPos half, BlockPos lower, BlockState state) {
    /** The door this block is a half of; empty if it is none. The block's chunk is loaded: the caller asked. */
    static Optional<HandDoor> in(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        boolean isOne = state.is(BlockTags.WOODEN_DOORS) && state.getBlock() instanceof DoorBlock
                || state.is(BlockTags.FENCE_GATES) && state.getBlock() instanceof FenceGateBlock;
        return isOne ? Optional.of(new HandDoor(level, pos, lowerHalf(pos, state), state)) : Optional.empty();
    }

    private static BlockPos lowerHalf(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                ? pos.below() : pos;
    }

    boolean isShut() {
        return !state.getValue(BlockStateProperties.OPEN);
    }

    /** What this half would be if the door stood so. No block is changed. */
    BlockState asIf(boolean open) {
        return state.setValue(BlockStateProperties.OPEN, open);
    }
}
