package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

/**
 * What was in each block a check sets, written down just before it sets it, so that the check can put every one back
 * as it was, whatever the world held there: a kept world's second run then finds what the first found.
 */
final class PutBack {
    private final List<Before> before = new ArrayList<>();

    /** Writes down what is in the block now; called just before the block is set. Returns the block. */
    Block record(Block block) {
        before.add(new Before(block, block.getBlockData()));
        return block;
    }

    /**
     * Puts back every block written down, the last set first, without block updates, so nothing round it reacts. The
     * list is cleared whatever putting a block back throws, so a second call puts nothing back.
     */
    void putBack() {
        try {
            for (int i = before.size() - 1; i >= 0; i--) {
                before.get(i).block().setBlockData(before.get(i).data(), false);
            }
        } finally {
            before.clear();
        }
    }

    private record Before(Block block, BlockData data) {
    }
}
