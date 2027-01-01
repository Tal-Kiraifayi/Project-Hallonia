package dev.hallonia.spike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** Lays an item on the ground at someone's feet, and finds out whether it came to lie there. */
final class ItemDrop {
    private ItemDrop() {
    }

    /** Throws if the level does not hold it at once (its chunk is going, or another mod refused it): it is nowhere. */
    static void atTheFeetOf(Entity someone, ItemStack item) {
        ServerLevel level = (ServerLevel) someone.level();
        ItemEntity dropped = new ItemEntity(level, someone.getX(), someone.getY(), someone.getZ(), item.copy());
        dropped.setDefaultPickUpDelay();
        if (!level.addFreshEntity(dropped) || level.getEntity(dropped.getUUID()) != dropped) {
            dropped.discard();
            throw new IllegalStateException("the dropped item did not come into the world");
        }
    }
}
