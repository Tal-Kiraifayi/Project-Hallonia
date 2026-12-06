package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;

/** Checks that prove how a mannequin walks, climbs and takes knockback when it is moved by added velocity. */
final class MovementChecks {
    private MovementChecks() {
    }

    static List<Check> all() {
        return List.of(
                new Walk("walk_stone", Material.STONE, false, 16.64),
                new Walk("walk_ice", Material.ICE, false, 14.68),
                new Walk("walk_water", Material.STONE, true, 7.35),
                new Obstacle("step_up_slab", Material.STONE_SLAB, false),
                new Obstacle("jump_full_block", Material.STONE, true),
                new Knockback());
    }

    /** Full forward input along +X, through the same walking rule the demo companion uses. */
    private static void pushForward(Mannequin mannequin) {
        mannequin.setRotation(Arena.FACING_PLUS_X, 0.0F);
        Walker.step(mannequin, Arena.FACING_PLUS_X, Walker.WALK_SPEED);
    }

    private static final class Walk implements Check {
        private final String id;
        private final Material floor;
        private final boolean flooded;
        private final double neoForgeBlocks;
        private Mannequin mannequin;
        private double xAt60;

        Walk(String id, Material floor, boolean flooded, double neoForgeBlocks) {
            this.id = id;
            this.floor = floor;
            this.flooded = flooded;
            this.neoForgeBlocks = neoForgeBlocks;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Walking by added velocity covers the same distance in 80 ticks as the NeoForge input route (within 0.5 blocks)";
        }

        @Override
        public int timeoutTicks() {
            return 100;
        }

        @Override
        public void start(Arena arena) {
            arena.floor(floor);
            if (flooded) {
                arena.flood();
            }
            mannequin = arena.mannequin(-10, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            pushForward(mannequin);
            if (tick == 60) {
                xAt60 = mannequin.getLocation().getX();
            }
            if (tick < 80) {
                return null;
            }
            double x = mannequin.getLocation().getX();
            double blocks = x - arena.x(-10);
            double drift = Math.abs(mannequin.getLocation().getZ() - arena.z(0));
            String detail = Checks.fmt("%.2f blocks in 80 ticks (NeoForge %.2f), final speed %.4f blocks/tick, drift %.3f, in water %b",
                    blocks, neoForgeBlocks, (x - xAt60) / 20.0, drift, mannequin.isInWater());
            return Math.abs(blocks - neoForgeBlocks) < 0.5 && drift < 0.5 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private static final class Obstacle implements Check {
        private final String id;
        private final Material obstacle;
        private final boolean jump;
        private Mannequin mannequin;
        private double lastX;

        Obstacle(String id, Material obstacle, boolean jump) {
            this.id = id;
            this.obstacle = obstacle;
            this.jump = jump;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return jump
                    ? "The mannequin gets over a full block when told to jump while blocked"
                    : "The mannequin steps up a half block while walking, with no jump";
        }

        @Override
        public int timeoutTicks() {
            return 140;
        }

        @Override
        public void start(Arena arena) {
            for (int dz = -1; dz <= 1; dz++) {
                arena.block(-3, 1, dz, obstacle);
            }
            mannequin = arena.mannequin(-8, 0);
            lastX = mannequin.getLocation().getX();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            double x = mannequin.getLocation().getX();
            if (jump) {
                // The API has no "blocked" flag, so no forward progress stands in for it.
                mannequin.setJumping(tick > 5 && x - lastX < 0.003);
            }
            lastX = x;
            pushForward(mannequin);
            if (x > arena.x(0)) {
                return Outcome.pass("crossed at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("stuck %.2f blocks before the obstacle", arena.x(-3) - mannequin.getLocation().getX()));
        }
    }

    private static final class Knockback implements Check {
        private Mannequin mannequin;
        private double maxSideways;

        @Override
        public String id() {
            return "knockback_while_walking";
        }

        @Override
        public String claim() {
            return "A knockback while walking still moves the mannequin sideways (steering does not cancel it)";
        }

        @Override
        public int timeoutTicks() {
            return 80;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(-10, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            pushForward(mannequin);
            if (tick == 20) {
                mannequin.knockback(1.0, 0.0, -1.0);
            }
            maxSideways = Math.max(maxSideways, Math.abs(mannequin.getLocation().getZ() - arena.z(0)));
            if (tick < 50) {
                return null;
            }
            String detail = Checks.fmt("pushed %.2f blocks sideways (NeoForge 5.17)", maxSideways);
            return maxSideways > 0.5 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
