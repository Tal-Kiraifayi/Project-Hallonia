package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/**
 * The usual spot beside an owner, to the last bit: 2 blocks in front of them, at their height, facing them, level. The
 * owner is a place with no world, as in {@link RespawnTest}: only the numbers are read. Each expected value is today's
 * arithmetic worked by hand in doubles, not read from the code under test.
 */
class CompanionBodyTest {
    @Test
    void theUsualSpotIsTwoBlocksInFrontOfTheOwnerFacingThem() {
        Location spot = CompanionBody.besideOwner(ownerAt(new Location(null, 0.5, 1.0, 0.5, 0.0F, 30.0F)));

        assertEquals(0.5, spot.getX());
        assertEquals(1.0, spot.getY());
        assertEquals(2.5, spot.getZ());
        assertEquals(180.0F, spot.getYaw());
        assertEquals(0.0F, spot.getPitch());
    }

    /**
     * Facing -X (yaw 90): sin of a right angle is 1.0 exactly, so across is 0.5 - 2.0; its cosine in doubles is
     * 6.123233995736766E-17, not 0, so along is 0.5 plus twice that, which rounds to the next double above 0.5.
     */
    @Test
    void theUsualSpotKeepsTheLastBitOfTheArithmetic() {
        Location spot = CompanionBody.besideOwner(ownerAt(new Location(null, 0.5, 64.0, 0.5, 90.0F, -15.0F)));

        assertEquals(-1.5, spot.getX());
        assertEquals(64.0, spot.getY());
        assertEquals(0.5000000000000001, spot.getZ());
        assertEquals(270.0F, spot.getYaw());
        assertEquals(0.0F, spot.getPitch());
    }

    /** An owner who is only a place: each call gives a copy, as a player's location does. */
    private static Owner ownerAt(Location at) {
        return new Owner() {
            @Override
            public Location location() {
                return at.clone();
            }

            @Override
            public boolean isSleeping() {
                return false;
            }

            @Override
            public boolean isSneaking() {
                return false;
            }

            @Override
            public boolean isDead() {
                return false;
            }

            @Override
            public Optional<RespawnPoint> respawnPoint() {
                return Optional.empty();
            }

            @Override
            public boolean hasId(UUID entityId) {
                return false;
            }

            @Override
            public boolean isTargetOf(Mob mob) {
                return false;
            }

            @Override
            public void tell(String message) {
            }
        };
    }
}
