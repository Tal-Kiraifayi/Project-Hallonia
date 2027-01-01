package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.AskedOnce.Answer;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/**
 * What an owner with no player behind it may do: everything or nothing, as told, with no plugin asked and nothing
 * changed by asking. Public for the unit tests of the other packages.
 */
public record ScriptedPlaces(boolean allows) implements ProtectedPlaces {
    /** Everything: for a check or a test that is about something else. */
    public static final ProtectedPlaces OPEN = new ScriptedPlaces(true);

    @Override
    public boolean canBeAskedAbout(Block block) {
        return true;
    }

    @Override
    public boolean mayUse(Block block) {
        return allows;
    }

    @Override
    public BreakAnswer mayBreak(Block block) {
        return allows ? BreakAnswer.YES : BreakAnswer.NO;
    }

    @Override
    public PlantAnswer mayPlant(Block spot, BlockData plant, ItemStack seed) {
        return new PlantAnswer(allows, false);
    }

    @Override
    public Answer mayTake(Item item) {
        return allows ? Answer.YES : Answer.NO;
    }
}
