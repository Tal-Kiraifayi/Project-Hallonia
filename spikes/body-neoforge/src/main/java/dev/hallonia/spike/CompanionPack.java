package dev.hallonia.spike;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.PackRules.Worn;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackWithSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.neoforged.neoforge.attachment.AttachmentType;

/**
 * What one player's companion carries, wears and holds, in the slots of the core's {@link PackRules}. It is the
 * player's, not the companion's: it hangs on the player object and is written into their own file in the same save as
 * their inventory. So an item that moved between the two is in exactly one of them in every file, and a companion that
 * dies, leaves or is replaced moves nothing. Only the items are here: what an empty slot shows is the screen's
 * ({@link PackMenu}).
 *
 * @platform.neoforge stored-record: An AttachmentType on the player, with a codec as its serializer, copyOnDeath, and a
 *     copyHandler that hands the same object on, as the player it comes from is gone. The game writes it with the
 *     player's file (Entity#saveWithoutId). It holds the pack alone; where the companion stood, its health and its
 *     hunger are not stored. Read in the 26.3 source, not run yet: Hypothesis (pack_kept_over_a_restart,
 *     pack_kept_over_its_owners_death).
 */
final class CompanionPack extends SimpleContainer {
    /**
     * Each stack with its slot. One this game cannot read (an item of a mod that is gone) stays as it was written, and
     * is written again: to fail on it would lose the whole pack.
     */
    static final MapCodec<CompanionPack> CODEC = Codec.either(ItemStackWithSlot.CODEC, CompoundTag.CODEC).listOf()
            .fieldOf("items").xmap(CompanionPack::read, CompanionPack::written);
    /** On every player it is asked of. One who has none has a new companion: its kit and its rations, once. */
    static final AttachmentType<CompanionPack> ON_ITS_OWNER = AttachmentType.builder(CompanionPack::ofANewCompanion)
            .serialize(CODEC).copyOnDeath().copyHandler((pack, newPlayer, registries) -> pack).build();

    private final List<Either<ItemStackWithSlot, CompoundTag>> notPlaced = new ArrayList<>();

    /** An empty one. */
    CompanionPack() {
        super(PackRules.CARRIED_SLOTS.size());
    }

    static CompanionPack ofANewCompanion() {
        CompanionPack pack = new CompanionPack();
        for (Worn worn : Worn.values()) {
            pack.setItem(worn.index(), IronKit.pieceFor(worn));
        }
        pack.setItem(0, new ItemStack(Items.BREAD, PackRules.RATION_PIECES));
        return pack;
    }

    /** True if a player would wear or hold this there by the item's own rule: a helmet, or a shield in the off hand. */
    static boolean isMadeFor(Worn worn, ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == slotOf(worn);
    }

    /** The body's slot that shows what lies in this one. */
    static EquipmentSlot slotOf(Worn worn) {
        return switch (worn) {
            case HELMET -> EquipmentSlot.HEAD;
            case CHESTPLATE -> EquipmentSlot.CHEST;
            case LEGGINGS -> EquipmentSlot.LEGS;
            case BOOTS -> EquipmentSlot.FEET;
            case MAIN_HAND -> EquipmentSlot.MAINHAND;
            case OFF_HAND -> EquipmentSlot.OFFHAND;
        };
    }

    private static CompanionPack read(List<Either<ItemStackWithSlot, CompoundTag>> entries) {
        CompanionPack pack = new CompanionPack();
        entries.forEach(entry -> entry.left().filter(pack::hasRoomFor).ifPresentOrElse(
                placed -> pack.setItem(placed.slot(), placed.stack()), () -> pack.notPlaced.add(entry)));
        return pack;
    }

    private boolean hasRoomFor(ItemStackWithSlot entry) {
        return entry.isValidInContainer(getContainerSize()) && getItem(entry.slot()).isEmpty();
    }

    private List<Either<ItemStackWithSlot, CompoundTag>> written() {
        List<Either<ItemStackWithSlot, CompoundTag>> entries = new ArrayList<>();
        for (int slot = 0; slot < getContainerSize(); slot++) {
            if (!getItem(slot).isEmpty()) {
                entries.add(Either.left(new ItemStackWithSlot(slot, getItem(slot))));
            }
        }
        entries.addAll(notPlaced);
        return entries;
    }
}
