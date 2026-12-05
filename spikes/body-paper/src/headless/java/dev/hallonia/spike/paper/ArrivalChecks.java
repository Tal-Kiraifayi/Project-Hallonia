package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;

/**
 * Where the demo companion's body is put beside its owner: on ground it can stand on, never in the air, and
 * not at all while there is none. They prove what the server does with a stand-in owner, not what a client draws.
 */
final class ArrivalChecks {
    private ArrivalChecks() {
    }

    static List<Check> all() {
        return List.of(
                new JoinsOnGroundUnderHoveringOwner(),
                new ReturnsOnGroundAfterKill(),
                new WaitsForGround());
    }

    /**
     * The owner hovers 20 blocks over the arena's floor, with the roof taken off, as a player in creative
     * flight does. A body put beside them in the air would fall 20 blocks.
     */
    private abstract static class HoveringOwner extends ScriptedCompanionCheck {
        static final int HOVER = 20;
        private static final int ROOF_DY = 5;
        private static final int HALF_LENGTH = 15;
        private static final int HALF_WIDTH = 6;
        double floorY;
        double lowestHealth = Double.MAX_VALUE;

        @Override
        public void start(Arena arena) {
            for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
                for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                    arena.block(dx, ROOF_DY, dz, Material.AIR);
                }
            }
            floorY = arena.at(0, 0, 0.0F).getY();
            startCompanion(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X).add(0.0, HOVER, 0.0));
        }

        /** Its health, every tick it has a living body, so that a fall shows even if it healed since. */
        void watchHealth() {
            if (body() != null && !body().isDead()) {
                lowestHealth = Math.min(lowestHealth, body().getHealth());
            }
        }

        boolean onTheFloor() {
            return body() != null && !body().isDead() && body().getY() == floorY;
        }
    }

    /** Joining beside a hovering owner: on the floor below, unhurt, and still there 100 ticks on. */
    private static final class JoinsOnGroundUnderHoveringOwner extends HoveringOwner {
        private static final int VERDICT_AT = 100;
        private boolean onFloorAtFirst;

        @Override
        public String id() {
            return "demo_join_owner_in_air";
        }

        @Override
        public String claim() {
            return "Joining beside an owner who hovers 20 blocks over the ground, the demo companion is put on the ground below,"
                    + " not in the air, takes no damage and is still alive 100 ticks later";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == 1) {
                onFloorAtFirst = onTheFloor();
            }
            watchHealth();
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("on the floor on its first tick: %b; at tick %d alive: %b, %.2f above the floor, lowest"
                            + " health %.1f, deaths: %d; owner told: %s; log: %s",
                    onFloorAtFirst, VERDICT_AT, !body().isDead(), body().getY() - floorY, lowestHealth, timesSaid("killed"),
                    owner.told(), log());
            return verdict(onFloorAtFirst && onTheFloor() && lowestHealth == 20.0 && timesSaid("killed") == 0
                    && timesSaid("body spawned") == 1 && owner.told().isEmpty(), detail);
        }
    }

    /** Killed beside a hovering owner: it comes back on the floor below and does not die again. */
    private static final class ReturnsOnGroundAfterKill extends HoveringOwner {
        private static final int KILLED_AT = 5;
        private static final int VERDICT_AT = 220;

        @Override
        public String id() {
            return "demo_return_owner_in_air";
        }

        @Override
        public String claim() {
            return "Killed beside an owner who hovers 20 blocks over the ground, the demo companion comes back after 5 seconds"
                    + " on the ground below, not in the air, and does not die again";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (tick > KILLED_AT && timesSaid("body spawned") == 2) {
                watchHealth();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("killed at tick %d; came back: %b; at tick %d alive: %b, %.2f above the floor, lowest"
                            + " health since it came back %.1f; deaths: %d; log: %s",
                    KILLED_AT, timesSaid("body spawned") == 2, VERDICT_AT, !body().isDead(), body().getY() - floorY,
                    lowestHealth, timesSaid("killed"), log());
            return verdict(timesSaid("body spawned") == 2 && onTheFloor() && lowestHealth == 20.0
                    && timesSaid("killed") == 1, detail);
        }
    }

    /**
     * The owner hovers just over a pit of lava beyond the arena's edge, with nothing else below: no standing
     * place. The companion is not put anywhere; its owner is told once; once the lava has turned to stone it
     * is put there within a second.
     */
    private static final class WaitsForGround extends ScriptedCompanionCheck {
        private static final int PIT_DZ = 10;
        private static final int PIT_FROM_DX = (int) OWNER_DX;
        private static final int PIT_TO_DX = (int) OWNER_DX + 2;
        private static final int GROUND_AT = 60;
        private static final int VERDICT_AT = 120;
        private static final int ONE_SECOND = 20;
        private final List<Block> built = new ArrayList<>();
        private boolean placedBeforeGround;
        private int placedAt = -1;
        private double floorY;

        @Override
        public String id() {
            return "demo_waits_for_ground";
        }

        @Override
        public String claim() {
            return "Beside an owner over a pit of lava, the demo companion is not put anywhere, its owner is told once that it"
                    + " is waiting for ground, and it is put on the ground within a second of there being some";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            for (int dx = PIT_FROM_DX - 1; dx <= PIT_TO_DX + 1; dx++) {
                for (int dz = PIT_DZ - 1; dz <= PIT_DZ + 1; dz++) {
                    boolean inside = dz == PIT_DZ && dx >= PIT_FROM_DX && dx <= PIT_TO_DX;
                    build(arena, dx, -1, dz, Material.STONE);
                    build(arena, dx, 0, dz, inside ? Material.LAVA : Material.STONE);
                }
            }
            floorY = arena.at(0, 0, 0.0F).getY();
            startCompanion(arena, OWNER_DX, PIT_DZ);
        }

        private void build(Arena arena, int dx, int dy, int dz, Material material) {
            arena.block(dx, dy, dz, material);
            built.add(arena.at(dx, dz, 0.0F).getBlock().getRelative(0, dy - 1, 0));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < GROUND_AT) {
                placedBeforeGround |= companion.hasArrived();
            }
            if (tick == GROUND_AT) {
                built.stream().filter(block -> block.getType() == Material.LAVA).forEach(block -> block.setType(Material.STONE));
            }
            if (placedAt < 0 && companion.hasArrived()) {
                placedAt = tick;
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String waiting = DemoCompanion.NAME + Arrival.WAITING;
            boolean alive = companion.hasArrived() && !body().isDead();
            String detail = Checks.fmt("put anywhere before the lava turned to stone at tick %d: %b; put on the ground at tick %d;"
                            + " at tick %d alive: %b, %.2f above the floor, on fire: %b, health %.1f; owner told: %s; log: %s",
                    GROUND_AT, placedBeforeGround, placedAt, VERDICT_AT, alive, alive ? body().getY() - floorY : -1.0,
                    alive && body().getFireTicks() > 0, alive ? body().getHealth() : 0.0, owner.told(), log());
            built.forEach(block -> block.setType(Material.AIR));
            return verdict(!placedBeforeGround && placedAt >= GROUND_AT && placedAt <= GROUND_AT + ONE_SECOND && alive
                    && body().getY() == floorY && body().getFireTicks() <= 0 && body().getHealth() == 20.0
                    && owner.told().equals(List.of(waiting)) && timesSaid("waiting: no ground") == 1, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            built.forEach(block -> block.setType(Material.AIR));
            return Outcome.fail("timed out; log: " + log());
        }
    }
}
