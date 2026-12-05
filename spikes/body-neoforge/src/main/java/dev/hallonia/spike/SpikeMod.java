package dev.hallonia.spike;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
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
     *
     * @platform.neoforge attack-attribute: EntityAttributeModificationEvent adds the attribute to the mannequin
     *     type once at startup. Tested on 26.1.2.
     */
    private static void giveMannequinAttributes(EntityAttributeModificationEvent event) {
        event.add(EntityTypes.MANNEQUIN, Attributes.ATTACK_DAMAGE);
        event.add(EntityTypes.MANNEQUIN, Attributes.FOLLOW_RANGE);
    }

    /**
     * @platform.neoforge per-tick: A server tick event drives the checks here. For companions the proposal uses
     *     the entity tick event, so the movement input is set just before the game reads it. Untested.
     */
    private static void onServerTick(ServerTickEvent.Post event) {
        if (run == null) {
            run = new SpikeRun(event.getServer(), Checks.all());
        }
        run.tick();
    }
}
