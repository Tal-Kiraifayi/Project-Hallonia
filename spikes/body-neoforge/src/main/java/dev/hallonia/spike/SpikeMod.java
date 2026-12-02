package dev.hallonia.spike;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Throwaway spike: proves or disproves the companion body claims on a headless dedicated server. */
@Mod(value = SpikeMod.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class SpikeMod {
    static final String MOD_ID = "hallonia_spike";
    private static SpikeRun run;

    public SpikeMod(IEventBus modBus) {
        modBus.addListener(SpikeMod::giveMannequinAttributes);
        NeoForge.EVENT_BUS.addListener(SpikeMod::onServerTick);
    }

    /**
     * A mannequin has neither attribute in vanilla; this is the supported NeoForge way to add them.
     * Attack damage lets a held weapon count. Follow range is read by vanilla's nearest-entity sensor.
     * Neither attribute is marked syncable, so neither is ever sent to a client.
     */
    private static void giveMannequinAttributes(EntityAttributeModificationEvent event) {
        event.add(EntityType.MANNEQUIN, Attributes.ATTACK_DAMAGE);
        event.add(EntityType.MANNEQUIN, Attributes.FOLLOW_RANGE);
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (run == null) {
            run = new SpikeRun(event.getServer(), Checks.all());
        }
        run.tick();
    }
}
