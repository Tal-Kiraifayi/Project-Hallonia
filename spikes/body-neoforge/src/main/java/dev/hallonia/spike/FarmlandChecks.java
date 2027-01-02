package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A companion that drops onto a field leaves it a field ({@link FarmlandRule}); a mannequin that is no companion still
 * tramples the same field from the same height, which shows that the scene would. The same two checks as Paper's.
 */
final class FarmlandChecks {
    private FarmlandChecks() {
    }

    static List<Check> all() {
        return List.of(new DropOntoAField(true), new DropOntoAField(false));
    }

    /**
     * One plot of damp farmland with ripe wheat, and a mannequin let go 2 blocks above the floor. It falls 2.06 blocks,
     * and the game tramples for certain from 1.5 on: a random number under 1 is less than the fall less 0.5 (26.3
     * source, NeoForge 26.3.0.119, {@code Entity#canTrample}). Water beside the plot keeps it damp, so that nothing
     * else changes it.
     */
    private static final class DropOntoAField implements Check {
        private static final int JUDGE_AT = 30;
        private static final double DROP = 2.0;
        /** Farmland is a sixteenth lower than dirt: whoever stands on either has their feet under this. */
        private static final double LANDED_UNDER = Arena.FLOOR_Y + 1.01;
        private final BlockState ripeWheat =
                Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, CropBlock.MAX_AGE);
        private final boolean ofACompanion;
        private Mannequin body;
        private BlockPos plot;
        private BlockPos crop;

        DropOntoAField(boolean ofACompanion) {
            this.ofACompanion = ofACompanion;
        }

        @Override
        public String id() {
            return ofACompanion ? "farmland_and_crop_stay_when_a_companion_drops_on_them"
                    : "farmland_is_trampled_by_a_mannequin_that_is_no_companion";
        }

        @Override
        public String claim() {
            return ofACompanion
                    ? "A companion that drops 2 blocks onto farmland with ripe wheat leaves both as they were"
                    : "A mannequin without the companion's tag that drops 2 blocks onto farmland with ripe wheat turns"
                            + " it to dirt, and the wheat is gone: the rule is for companions only";
        }

        @Override
        public int timeoutTicks() {
            return JUDGE_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            arena.block(0, -1, -1, Blocks.STONE.defaultBlockState());
            arena.blockWithoutUpdates(0, 0, -1, Blocks.WATER.defaultBlockState());
            plot = arena.blockWithoutUpdates(0, 0, 0,
                    Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, FarmlandBlock.MAX_MOISTURE));
            crop = arena.blockWithoutUpdates(0, 1, 0, ripeWheat);
            body = arena.mannequin(0, 0, Arena.FACING_PLUS_X);
            if (ofACompanion) {
                Companions.mark(body);
            }
            body.snapTo(body.getX(), body.getY() + DROP, body.getZ(), Arena.FACING_PLUS_X, 0.0F);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < JUDGE_AT) {
                return null;
            }
            BlockState plotNow = arena.level.getBlockState(plot);
            BlockState cropNow = arena.level.getBlockState(crop);
            boolean landed = body.isAlive() && body.getY() < LANDED_UNDER;
            boolean fieldStays = plotNow.is(Blocks.FARMLAND) && cropNow.equals(ripeWheat);
            boolean trampled = plotNow.is(Blocks.DIRT) && cropNow.isAir();
            String detail = fmt("companion %s; landed %s, feet at %.4f; plot %s, above it %s", ofACompanion, landed,
                    body.getY(), plotNow, cropNow);
            takeTheFieldAway(arena);
            return landed && (ofACompanion ? fieldStays : trampled) ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        /** So that no water is left to flow, and no wheat to drop, when the arena is next rebuilt. */
        private static void takeTheFieldAway(Arena arena) {
            arena.blockWithoutUpdates(0, 1, 0, Blocks.AIR.defaultBlockState());
            arena.blockWithoutUpdates(0, 0, 0, Blocks.STONE.defaultBlockState());
            arena.blockWithoutUpdates(0, 0, -1, Blocks.STONE.defaultBlockState());
        }
    }
}
