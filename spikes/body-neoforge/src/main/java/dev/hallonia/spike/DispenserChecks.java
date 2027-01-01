package dev.hallonia.spike;

import dev.hallonia.spike.PackChecks.Packed;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Armour that a dispenser puts on a companion is its pack's (HAL-DEF-42; the owner, 2026-12-31). The dispenser is the
 * game's own block over the companion's head, and it lets go of its one stack by the game's own tick of it. Only the
 * redstone before that is not staged. Each piece is another item, so that one that is twice or gone shows.
 */
final class DispenserChecks {
    private static final int HELMET = 36;
    private static final int CHESTPLATE = 37;
    private static final int LEGGINGS = 38;
    private static final int BOOTS = 39;
    private static final int OFF_HAND = 41;
    private static final Map<Integer, String> ONLY_THE_HELMET = Map.of(HELMET, "1 diamond_helmet");

    private DispenserChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new GoesIntoThePack(held), new WithNoFreeSlot(held), new OverADeath(held),
                new ThenALeave(held));
    }

    /** A companion with a dispenser over its head. */
    private abstract static class UnderADispenser extends Packed {
        UnderADispenser(HeldBodies held) {
            super(held);
        }

        /** What is left in a dispenser over the companion, pointing down, once it let go of this one stack. */
        final String leftAfterDispensing(Arena arena, ItemStack stack) {
            ServerLevel level = arena.level;
            BlockPos overIt = made.getLast().mannequin().blockPosition().above(2);
            BlockState dispenser = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN);
            level.setBlockAndUpdate(overIt, dispenser);
            DispenserBlockEntity inside = level.getBlockEntity(overIt, BlockEntityTypes.DISPENSER).orElseThrow();
            inside.setItem(0, stack);
            dispenser.tick(level, overIt, level.getRandom());
            String left = PackChecks.named(inside.getItem(0));
            inside.clearContent();
            level.removeBlock(overIt, false);
            return left;
        }

        final void dispenses(Arena arena, ItemStack stack) {
            String what = PackChecks.named(stack);
            record("left in the dispenser of " + what, leftAfterDispensing(arena, stack), "nothing");
        }

        final void dispenses(Arena arena, Item item) {
            dispenses(arena, new ItemStack(item));
        }

        /** What lies in the arena, which is then taken up. */
        final void recordLying(Arena arena, String when, List<String> expected) {
            List<ItemEntity> lying = arena.level.getEntitiesOfClass(ItemEntity.class,
                    AABB.ofSize(new Vec3(arena.x(0), FEET + 2, arena.z(0)), 32, 8, 14));
            record("lying " + when, lying.stream().map(item -> PackChecks.named(item.getItem())).sorted().toList()
                    .toString(), expected.toString());
            lying.forEach(ItemEntity::discard);
        }
    }

    private static final class GoesIntoThePack extends UnderADispenser {
        private static final int DAMAGE = 7;
        private static final int LOOKS_AGAIN_AT = 6;
        private static final Map<Integer, String> ALL = Map.of(HELMET, "1 diamond_helmet",
                CHESTPLATE, "1 diamond_chestplate", LEGGINGS, "1 diamond_leggings", BOOTS, "1 diamond_boots",
                OFF_HAND, "1 shield");
        private PackChecks.PackPlayer other;

        GoesIntoThePack(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "dispenser_armour_goes_into_the_pack";
        }

        @Override
        public String claim() {
            return "Each piece of armour and a shield that a dispenser puts on a bare companion is in its own slot of"
                    + " the pack in the same call, once, as worn as it was, shown in the open screen, still on the body"
                    + " ticks later and in its owner's file; one put on a body just made, a tick later. A bare"
                    + " companion of another owner gets none of it";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                session = session(arena.level.getServer());
                other = joinsWithAnEmptyPack(arena, idOf(id() + " other"), 4);
                player = joinsWithAnEmptyPack(arena, id, 0); // last, so that the dispenser is over this one's companion
                opens();
                if (!answers.staged()) {
                    return finish(arena.level);
                }
                ItemStack helmet = new ItemStack(Items.DIAMOND_HELMET);
                helmet.setDamageValue(DAMAGE);
                dispenses(arena, helmet); // the body has not ticked yet, so the game tells nobody of it
                return null;
            }
            session.tick();
            if (tick == 2) {
                recordItems("the pack a tick after a new body got a helmet", player.pack(), ONLY_THE_HELMET);
                dispenses(arena, Items.DIAMOND_CHESTPLATE);
                dispenses(arena, Items.DIAMOND_LEGGINGS);
                dispenses(arena, Items.DIAMOND_BOOTS);
                dispenses(arena, Items.SHIELD);
                recordItems("the pack in the call of the last", player.pack(), ALL);
                record("shown in the screen's chestplate slot",
                        PackChecks.named(player.containerMenu.getSlot(CHESTPLATE).getItem()), "1 diamond_chestplate");
            }
            if (tick < LOOKS_AGAIN_AT) {
                return null;
            }
            recordItems("the pack ticks later", player.pack(), ALL);
            record("on its head", worn(EquipmentSlot.HEAD), "1 diamond_helmet");
            record("on its chest", worn(EquipmentSlot.CHEST), "1 diamond_chestplate");
            record("on its legs", worn(EquipmentSlot.LEGS), "1 diamond_leggings");
            record("on its feet", worn(EquipmentSlot.FEET), "1 diamond_boots");
            record("in its off hand", worn(EquipmentSlot.OFFHAND), "1 shield");
            CompanionPack inTheFile = readFrom(player.saved(), arena).pack();
            recordItems("the pack in the file", inTheFile, ALL);
            record("the helmet's wear in the file", "" + inTheFile.getItem(HELMET).getDamageValue(), "" + DAMAGE);
            recordItems("the other owner's pack", other.pack(), Map.of());
            recordLying(arena, "at the end", List.of());
            return finish(arena.level);
        }
    }

    private static final class WithNoFreeSlot extends UnderADispenser {
        WithNoFreeSlot(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "dispenser_armour_with_no_free_slot_lies_on_the_ground";
        }

        @Override
        public String claim() {
            return "A helmet dispensed in the tick its owner put one in, and boots too heavy for the pack, lie on the"
                    + " ground, once each, as does one dispensed on a companion that wears one; the pack and the body"
                    + " keep what its owner put there";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                opensAnEmptyPack(arena);
                return answers.staged() ? null : finish(arena.level);
            }
            session.tick();
            if (tick == 2) {
                player.pack().setItem(HELMET, new ItemStack(Items.IRON_HELMET)); // its body is bare until the next tick
                player.pack().setItem(0, PackChecks.heavy(Items.PAPER, 1));
                record("on its head before", worn(EquipmentSlot.HEAD), "nothing");
                dispenses(arena, Items.DIAMOND_HELMET);
                recordLying(arena, "with the slot filled", List.of("1 diamond_helmet"));
                dispenses(arena, PackChecks.heavy(Items.DIAMOND_BOOTS, 2));
                recordLying(arena, "of what is too heavy", List.of("1 diamond_boots"));
                return null;
            }
            record("on its head", worn(EquipmentSlot.HEAD), "1 iron_helmet");
            record("on its feet", worn(EquipmentSlot.FEET), "nothing");
            dispenses(arena, Items.GOLDEN_HELMET);
            recordLying(arena, "with a helmet on", List.of("1 golden_helmet"));
            recordItems("the pack", player.pack(), Map.of(0, "1 paper", HELMET, "1 iron_helmet"));
            return finish(arena.level);
        }
    }

    private static final class OverADeath extends UnderADispenser {
        private static final int KILLED_AT = 2;

        OverADeath(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "dispenser_armour_is_kept_over_its_death";
        }

        @Override
        public String claim() {
            return "A companion killed in the call a dispenser put a helmet on it drops nothing and its new body wears"
                    + " it; boots dispensed on the dead body lie on the ground and are not its pack's";
        }

        /** 5 seconds from the kill, and one try a second. */
        @Override
        public int timeoutTicks() {
            return KILLED_AT + 130;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                joins(arena).respawnsAt(() -> Optional.of(new Home(Optional.of(new Standing(
                        new Position(OVERWORLD, arena.x(-4), FEET, arena.z(0)), new Facing(0.0F, 0.0F))), "your bed")));
                player.pack().clearContent();
                return null;
            }
            session.tick();
            if (tick == KILLED_AT) {
                dispenses(arena, Items.DIAMOND_HELMET);
                made.getFirst().mannequin().kill(arena.level);
                dispenses(arena, Items.DIAMOND_BOOTS);
                recordLying(arena, "by the dead body", List.of("1 diamond_boots"));
            }
            if (made.size() == 1) {
                return null;
            }
            recordItems("the pack", player.pack(), ONLY_THE_HELMET);
            record("on the new body's head", worn(EquipmentSlot.HEAD), "1 diamond_helmet");
            record("on its feet", worn(EquipmentSlot.FEET), "nothing");
            recordLying(arena, "at the end", List.of());
            return finish(arena.level);
        }
    }

    private static final class ThenALeave extends UnderADispenser {
        ThenALeave(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "dispenser_armour_is_in_the_file_of_a_leave_right_after";
        }

        @Override
        public String claim() {
            return "An owner who leaves in the call a dispenser put a helmet on their companion has it in their file,"
                    + " once, and the next login's companion wears it; boots dispensed while the companion waits for a"
                    + " second login lie on the ground, as that file is written";
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                opensAnEmptyPack(arena);
                return answers.staged() ? null : finish(arena.level);
            }
            session.tick();
            dispenses(arena, Items.DIAMOND_HELMET);
            session.leftForSecondLogin(id);
            player = readFrom(player.saved(), arena);
            dispenses(arena, Items.DIAMOND_BOOTS);
            recordLying(arena, "while it waits", List.of("1 diamond_boots"));
            joins(arena, id, player, 0);
            session.tick();
            recordItems("the second login's pack", player.pack(), ONLY_THE_HELMET);
            record("on the same body's head", worn(EquipmentSlot.HEAD), "1 diamond_helmet");
            record("on its feet", worn(EquipmentSlot.FEET), "nothing");

            dispenses(arena, Items.DIAMOND_LEGGINGS);
            session.left(id);
            player = readFrom(player.saved(), arena);
            joins(arena, id, player, 0);
            recordItems("the third login's pack", player.pack(),
                    Map.of(HELMET, "1 diamond_helmet", LEGGINGS, "1 diamond_leggings"));
            recordItems("the third login's own", player.getInventory(), Map.of());
            record("on the new body's legs", worn(EquipmentSlot.LEGS), "1 diamond_leggings");
            record("bodies made", "" + made.size(), "2");
            recordLying(arena, "at the end", List.of());
            return finish(arena.level);
        }
    }
}
