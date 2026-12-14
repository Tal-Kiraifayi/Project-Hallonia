package dev.hallonia.spike.core;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Where a companion is aimed when their owner joins: the one rule for it, which the game asks on every join, and
 * nothing else decides it. From the Epic 0 design, decision 38: the owner, 2026-12-08, asked whether the place a
 * companion stood when their owner left should expire, "A, but companions tbh should be at this minion level and cohort
 * level just appearing at login if you are using the mod, within 1 chunk", and of the default, "For number 1, I'm okay
 * with 30 minutes." Beyond those words the table is Proposed, each a reading of decision 38:
 * <table>
 *   <caption>The first row that holds decides</caption>
 *   <tr><th>#</th><th>At login</th><th>The companion is aimed</th></tr>
 *   <tr><td>1</td><td>No place is kept for this owner</td><td>Near the owner</td></tr>
 *   <tr><td>2</td><td>The kept place is in another world than the owner is in now</td><td>Near the owner</td></tr>
 *   <tr><td>3</td><td>The kept place is more than 16 blocks from the owner</td><td>Near the owner</td></tr>
 *   <tr><td>4</td><td>The owner was away for the expiry or longer, or the expiry is 0</td><td>Near the owner</td></tr>
 *   <tr><td>5</td><td>Otherwise: within 16 blocks and away for less than the expiry</td><td>At the nearest standing
 *       place to the kept place if that place is within 16 blocks of the owner, else near the owner</td></tr>
 *   <tr><td>-</td><td>Anything else (a place no row can read)</td><td>Near the owner</td></tr>
 * </table>
 * Near the owner is beside them, as {@code /companion fresh} puts a companion, failing that the nearest standing place
 * within 16 blocks of them; the game tries the places {@link Aim#tries} names, in that order, takes a place found only
 * if it is {@link #withinAChunk} of the owner, and with none, the companion waits as they always have. So a companion
 * appears within 16 blocks of their owner, whatever place is tried. The 16 blocks are "within 1 chunk" (a chunk is 16
 * blocks across), measured as the work area measures its 16 blocks: straight across, height not asked
 * ({@link HorizontalDistance}), in the same world, exactly 16 counting as within. The time away is wall-clock time from
 * the owner's leaving to this join, by the clock passed in; exactly the expiry counts as expired.
 */
public final class JoinRule {
    /** "Within 1 chunk" (decision 38): a chunk is 16 blocks across. */
    public static final int WITHIN_BLOCKS = 16;

    /**
     * Where a place is, as the rule needs it: its world's name and where across, height left out as the measure leaves
     * it.
     */
    public record Spot(String world, double x, double z) {
        public Spot {
            Objects.requireNonNull(world, "world");
        }

        /** A position as the rule reads it: its world's name and where it is across. */
        public static Spot of(Position place) {
            return new Spot(place.world(), place.x(), place.z());
        }
    }

    /** What is kept when an owner leaves: where their companion stood, and when the owner left. */
    public record KeptPlace(Spot stood, Instant left) {
        public KeptPlace {
            Objects.requireNonNull(stood, "stood");
            Objects.requireNonNull(left, "left");
        }
    }

    /**
     * What an adapter keeps for an owner who left: where their companion stood, facing as it did, and that place with
     * the time, as the rule reads it.
     */
    public record Kept(Standing stood, KeptPlace forTheRule) {
        public Kept {
            Objects.requireNonNull(stood, "stood");
            Objects.requireNonNull(forTheRule, "forTheRule");
        }
    }

    /** A place the game tries for a joining companion's first body. */
    public enum Place {
        /** The nearest standing place to the kept place, as the game has always looked for it, if within 16 blocks. */
        KEPT_PLACE,
        /** Beside the owner, as {@code /companion fresh} puts a companion. */
        BESIDE_THE_OWNER,
        /** The nearest standing place within 16 blocks of the owner. */
        WITHIN_A_CHUNK_OF_THE_OWNER
    }

    /** The rule's answer: which row held, and so the places to try. */
    public enum Aim {
        NO_KEPT_PLACE, OTHER_WORLD, MORE_THAN_A_CHUNK_AWAY, AWAY_FOR_THE_EXPIRY, AT_THE_KEPT_PLACE, ANYTHING_ELSE;

        private static final List<Place> NEAR_THE_OWNER = List.of(Place.BESIDE_THE_OWNER,
                Place.WITHIN_A_CHUNK_OF_THE_OWNER);
        private static final List<Place> KEPT_THEN_NEAR =
                List.of(Place.KEPT_PLACE, Place.BESIDE_THE_OWNER, Place.WITHIN_A_CHUNK_OF_THE_OWNER);

        /** The places to try, first to last: the first with ground to stand on is where the companion appears. */
        public List<Place> tries() {
            return this == AT_THE_KEPT_PLACE ? KEPT_THEN_NEAR : NEAR_THE_OWNER;
        }
    }

    private final Duration expiry;
    private final InstantSource clock;

    public JoinRule(CompanionSettings settings, InstantSource clock) {
        this.expiry = settings.keptPlaceExpiry();
        this.clock = clock;
    }

    /**
     * True if a place is within 16 blocks of the owner by the rule's own measure: in the owner's world, and straight
     * across no more than 16 blocks from where the owner is. The game asks it of every place it finds for a joining
     * companion, at each try, so a companion appears within 16 blocks of their owner whichever place is tried, and an
     * owner who has moved on while the companion waits is measured where they are now (decision 38, as ruled for its
     * build on 2026-12-08).
     */
    public static boolean withinAChunk(Spot place, Spot owner) {
        return place.world().equals(owner.world())
                && HorizontalDistance.between(place.x(), place.z(), owner.x(), owner.z()) <= WITHIN_BLOCKS;
    }

    /** What to keep when an owner leaves while their companion stood here: the place, and now, by the clock. */
    public KeptPlace keep(Spot stood) {
        return new KeptPlace(stood, clock.instant());
    }

    /**
     * What to keep when an owner leaves: where their companion's body last stood this visit, with now, by the clock;
     * empty if it stood nowhere this visit (dead, or never put anywhere), so a place from an earlier visit is not kept.
     */
    public Optional<Kept> keep(Optional<Standing> lastPlace) {
        return lastPlace.map(stood -> new Kept(stood, keep(Spot.of(stood.at()))));
    }

    /** Where the companion of an owner who joins now at this position is aimed, from what was kept when they left. */
    public Aim aimOnJoining(Optional<Kept> kept, Position owner) {
        return aim(kept.map(Kept::forTheRule), Spot.of(owner));
    }

    /** Where the companion of an owner who joins now at {@code owner} is aimed, from the place kept when they left. */
    public Aim aim(Optional<KeptPlace> kept, Spot owner) {
        if (kept.isEmpty()) {
            return Aim.NO_KEPT_PLACE;
        }
        Spot stood = kept.get().stood();
        if (!stood.world().equals(owner.world())) {
            return Aim.OTHER_WORLD;
        }
        double across = HorizontalDistance.between(stood.x(), stood.z(), owner.x(), owner.z());
        if (across > WITHIN_BLOCKS) {
            return Aim.MORE_THAN_A_CHUNK_AWAY;
        }
        Duration away = Duration.between(kept.get().left(), clock.instant());
        if (expiry.isZero() || away.compareTo(expiry) >= 0) {
            return Aim.AWAY_FOR_THE_EXPIRY;
        }
        if (across <= WITHIN_BLOCKS) {
            return Aim.AT_THE_KEPT_PLACE;
        }
        return Aim.ANYTHING_ELSE;
    }
}
