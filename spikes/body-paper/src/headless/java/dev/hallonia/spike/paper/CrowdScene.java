package dev.hallonia.spike.paper;

import java.util.List;
import java.util.stream.IntStream;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Zombie;

/**
 * Where the server's tick time is measured: a flat stone arena, walled and roofed, with one companion in the middle and
 * a crowd of zombies that can be put in and taken out. The same every time, but for the stone box a companion out of
 * sight stands in.
 *
 * <p>The floor is 25 blocks by 25. A body's middle comes no nearer to a wall than 0.3 blocks, so no two bodies in it are
 * more than 24.4 x sqrt(2) = 34.5 blocks apart, and none is more than half of that from the companion in the middle:
 * every zombie is always within its follow range, 35, of them. It leaves three blocks of floor for each of 200.
 */
final class CrowdScene {
    static final int CROWD = 200;
    /** 15 by 15 places, 1.6 blocks apart, the 5 by 5 in the middle left empty for the companion and their box. */
    private static final int PLACES_A_SIDE = 15;
    private static final int EMPTY_A_SIDE = 5;
    private static final double PLACE_SPACING = 1.6;

    private static final int FLOOR_Y = 100;
    private static final int CENTER = 8;
    private static final int WALL = 13;
    private static final int ROOF_DY = 5;
    /** The companion's own two blocks, and the box's top one above them. */
    private static final int BOX_TOP_DY = 3;

    private final World world;
    private final Location companionPlace;
    private final Mannequin companion;
    private List<Zombie> crowd = List.of();

    CrowdScene(World world, boolean companionIsBoxedIn) {
        this.world = world;
        this.companionPlace = at(0, 0);
        setTheWorld();
        keepTheArenaAwake();
        buildTheArena();
        if (companionIsBoxedIn) {
            buildTheBox();
        }
        companion = world.spawn(companionPlace, Mannequin.class, false, fresh -> {
            Companions.mark(fresh);
            // Left free, they are pushed into a corner within half a minute, which is another scene.
            fresh.setImmovable(true);
        });
    }

    /**
     * @platform.paper crowding-rule: World#setGameRule with GameRules.MAX_ENTITY_CRAMMING; 0 turns the game's crowding
     *     damage off. How many others one mob pushes in a tick is Paper's own setting, max-entity-collisions, 8 unless
     *     changed. Seen working in the measurement.
     * @platform.neoforge crowding-rule: The same rule, set through the level's GameRules. The game's own code has no
     *     such limit on pushing, so a packed crowd can cost more there. Read from code. Not built.
     */
    private void setTheWorld() {
        world.setDifficulty(Difficulty.NORMAL);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.MAX_ENTITY_CRAMMING, 0);
        SpikeRun.keepTheWeatherClear(world);
    }

    private void keepTheArenaAwake() {
        int chunk = CENTER >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setChunkForceLoaded(chunk + dx, chunk + dz, true);
            }
        }
    }

    private void buildTheArena() {
        for (int dx = -WALL; dx <= WALL; dx++) {
            for (int dz = -WALL; dz <= WALL; dz++) {
                boolean wall = Math.abs(dx) == WALL || Math.abs(dz) == WALL;
                for (int dy = 0; dy <= ROOF_DY; dy++) {
                    boolean stone = wall || dy == 0 || dy == ROOF_DY;
                    block(dx, dy, dz, stone ? Material.STONE : Material.AIR);
                }
            }
        }
    }

    /** One block thick and closed: the arena's floor is its floor. */
    private void buildTheBox() {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 1; dy <= BOX_TOP_DY; dy++) {
                    boolean theirPlace = dx == 0 && dz == 0 && dy < BOX_TOP_DY;
                    block(dx, dy, dz, theirPlace ? Material.AIR : Material.STONE);
                }
            }
        }
    }

    void putTheCrowdIn() {
        crowd = IntStream.range(0, PLACES_A_SIDE * PLACES_A_SIDE)
                .filter(place -> !isLeftEmpty(fromMiddle(place / PLACES_A_SIDE), fromMiddle(place % PLACES_A_SIDE)))
                .mapToObj(place -> zombie(fromMiddle(place / PLACES_A_SIDE) * PLACE_SPACING,
                        fromMiddle(place % PLACES_A_SIDE) * PLACE_SPACING))
                .toList();
        if (crowd.size() != CROWD) {
            throw new IllegalStateException(crowd.size() + " zombies put in, not " + CROWD);
        }
    }

    private static int fromMiddle(int place) {
        return place - PLACES_A_SIDE / 2;
    }

    private static boolean isLeftEmpty(int placesAlong, int placesAcross) {
        return Math.abs(placesAlong) <= EMPTY_A_SIDE / 2 && Math.abs(placesAcross) <= EMPTY_A_SIDE / 2;
    }

    /** Without the game's random spawn extras, so no baby, no gear and no longer sight: all are alike. */
    private Zombie zombie(double dx, double dz) {
        return world.spawn(at(dx, dz), Zombie.class, false, fresh -> {
            fresh.setCanPickupItems(false);
            fresh.setRemoveWhenFarAway(false);
        });
    }

    void takeTheCrowdOut() {
        crowd.forEach(Zombie::remove);
        crowd = List.of();
    }

    /** Each zombie that has no target gets the companion as its target, with no rule of ours in the mob. */
    void pointTheCrowdAtTheCompanion() {
        for (Zombie zombie : crowd) {
            if (zombie.getTarget() == null) {
                zombie.setTarget(companion);
            }
        }
    }

    /** Back to full health, so that they take every blow and outlive them all. */
    void healTheCompanion() {
        if (!companion.isValid()) {
            throw new IllegalStateException("the companion is gone");
        }
        companion.setHealth(companion.getAttribute(Attribute.MAX_HEALTH).getValue());
    }

    long living() {
        return crowd.stream().filter(Zombie::isValid).count();
    }

    long afterTheCompanion() {
        return crowd.stream().filter(zombie -> companion.equals(zombie.getTarget())).count();
    }

    long hurt() {
        return crowd.stream()
                .filter(zombie -> zombie.getHealth() < zombie.getAttribute(Attribute.MAX_HEALTH).getValue())
                .count();
    }

    /** How far the companion is from the middle, in blocks: 0, or the game did not hold them there. */
    double companionMoved() {
        return companion.getLocation().distance(companionPlace);
    }

    private void block(int dx, int dy, int dz, Material material) {
        world.getBlockAt(CENTER + dx, FLOOR_Y + dy, CENTER + dz).setType(material);
    }

    private Location at(double dx, double dz) {
        return new Location(world, CENTER + 0.5 + dx, FLOOR_Y + 1, CENTER + 0.5 + dz);
    }
}
