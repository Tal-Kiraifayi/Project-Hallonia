package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.body.FarmlandRule;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Mannequin;

/**
 * A companion that drops onto a field leaves it a field ({@link FarmlandRule}); a mannequin that is no companion still
 * tramples the same field from the same height, which shows that the scene would. Both show too that the stand-in
 * plugin of the gathering checks ({@link JudgesOwnersBlocks}) hears a block change in a mannequin's name at its place.
 */
final class FarmlandChecks {
    private FarmlandChecks() {
    }

    static List<Check> all() {
        return List.of(new DropOntoAField(true), new DropOntoAField(false));
    }

    /**
     * One plot of damp farmland with ripe wheat, and a mannequin let go 2 blocks above the floor. It falls 2.06 blocks,
     * and the game tramples for certain from 1.5 on: a random number under 1 is less than the fall less 0.5 (Paper 26.3
     * build 273, {@code FarmlandBlock#fallOn}). Water beside the plot keeps it damp, so that nothing else changes it.
     */
    private static final class DropOntoAField implements Check {
        private static final int JUDGE_AT = 30;
        private static final double DROP = 2.0;
        /** Farmland is a sixteenth lower than dirt: whoever stands on either has their feet under this. */
        private static final double LANDED_UNDER = Arena.FLOOR_Y + 1.01;
        private static final BlockData RIPE_WHEAT = Material.WHEAT.createBlockData("[age=7]");
        private final boolean ofACompanion;
        private Mannequin body;
        private Block plot;
        private Block crop;
        private JudgesOwnersBlocks plugin;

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
            arena.block(0, -1, -1, Material.STONE);
            arena.blockWithoutUpdates(0, 0, -1, Material.WATER.createBlockData());
            plot = arena.blockWithoutUpdates(0, 0, 0, Material.FARMLAND.createBlockData("[moisture=7]"));
            crop = arena.blockWithoutUpdates(0, 1, 0, RIPE_WHEAT);
            plugin = new JudgesOwnersBlocks(UUID.randomUUID(), arena).listen();
            body = arena.mannequin(0, 0);
            if (!ofACompanion) {
                Companions.unmark(body);
            }
            Location above = arena.at(0, 0, Arena.FACING_PLUS_X).add(0.0, DROP, 0.0);
            if (!body.teleport(above)) {
                throw new IllegalStateException("the mannequin could not be put above the field");
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < JUDGE_AT) {
                return null;
            }
            double feet = body.getLocation().getY();
            boolean landed = body.isValid() && feet < LANDED_UNDER;
            boolean fieldStays = plot.getType() == Material.FARMLAND && crop.getBlockData().equals(RIPE_WHEAT);
            boolean trampled = plot.getType() == Material.DIRT && crop.getType() == Material.AIR;
            boolean heard = !plugin.strays().isEmpty();
            String detail = Checks.fmt("companion %s; landed %s, feet at %.4f; plot %s, above it %s; the plugin"
                    + " heard %s", ofACompanion, landed, feet, plot.getBlockData().getAsString(),
                    crop.getBlockData().getAsString(), plugin.strays());
            plugin.stop();
            takeTheFieldAway(arena);
            return landed && heard && (ofACompanion ? fieldStays : trampled) ? Outcome.pass(detail)
                    : Outcome.fail(detail);
        }

        @Override
        public void onThrow(Arena arena) {
            if (plugin != null) {
                plugin.stop();
            }
        }

        /** So that no water is left to flow, and no wheat to drop, when the arena is next rebuilt. */
        private static void takeTheFieldAway(Arena arena) {
            arena.blockWithoutUpdates(0, 1, 0, Material.AIR.createBlockData());
            arena.blockWithoutUpdates(0, 0, 0, Material.STONE.createBlockData());
            arena.blockWithoutUpdates(0, 0, -1, Material.STONE.createBlockData());
        }
    }
}
