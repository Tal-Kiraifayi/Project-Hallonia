package dev.hallonia.spike;

import net.minecraft.world.entity.decoration.Mannequin;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * A companion never turns farmland to dirt by jumping or dropping onto it, whoever owns the field and whatever it is
 * doing. A player, a mob and a mannequin that is no companion trample as the game has it.
 *
 * @platform.neoforge farmland-trample: BlockEvent.FarmlandTrampleEvent, cancelled for a companion's body. NeoForge posts
 *     it from the block a body lands on (FarmlandBlock#fallOn, CommonHooks#onFarmlandTrample) for any living entity
 *     large enough, a mannequin too, and leaves the farmland if it is cancelled. Read (26.3 source, NeoForge
 *     26.3.0.119); in a run: Hypothesis until farmland_is_trampled_by_a_mannequin_that_is_no_companion and
 *     farmland_and_crop_stay_when_a_companion_drops_on_them have run.
 */
final class FarmlandRule {
    private FarmlandRule() {
    }

    static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof Mannequin body && Companions.isCompanion(body)) {
            event.setCanceled(true);
        }
    }
}
