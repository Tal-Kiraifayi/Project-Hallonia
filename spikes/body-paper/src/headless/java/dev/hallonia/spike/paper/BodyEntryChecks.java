package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.body.BodyEntry;
import dev.hallonia.spike.paper.body.CompanionBody;
import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.body.Skins;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;

/**
 * The entry rule ({@link BodyEntry}): a mannequin with the companion's tag whose id is not held does not enter, by code
 * or by the summon command; an armour stand with the tag enters (mannequins only); and a body taken out is no longer
 * held. Each check makes its own entities on its arena and counts them two ticks later; the arena removes what is left.
 */
final class BodyEntryChecks {
    private static final int JUDGE_AT = 2;
    private static final double NEAR = 1.5;

    private BodyEntryChecks() {
    }

    static List<Check> all() {
        return List.of(new AddedByCode(), new Summoned(), new ArmourStandEnters(), new TakenOutIsNotHeld());
    }

    /**
     * How many entities of this type with the companion's tag, or without it, stand within reach of the place. Each one
     * found is tracked, so the arena removes it, whatever the outcome.
     */
    static long counted(Arena arena, Location at, Class<? extends Entity> type, boolean tagged) {
        List<? extends Entity> found = at.getWorld().getNearbyEntitiesByType(type, at, NEAR).stream()
                .filter(entity -> Companions.isCompanion(entity) == tagged)
                .toList();
        found.forEach(arena::track);
        return found.size();
    }

    /** A tagged mannequin added by code with an id not held: none counted; the same add untagged: 1 counted. */
    private static final class AddedByCode implements Check {
        private Location taggedAt;
        private Location plainAt;

        @Override
        public String id() {
            return "tagged_mannequin_added_by_code_does_not_enter";
        }

        @Override
        public String claim() {
            return "A mannequin with the companion's tag, added by code with an id the plugin does not hold, is not in the"
                    + " world after the add (0 counted); the same add without the tag is (1 counted)";
        }

        @Override
        public int timeoutTicks() {
            return JUDGE_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            taggedAt = arena.at(-4, 0, Arena.FACING_PLUS_X);
            plainAt = arena.at(4, 0, Arena.FACING_PLUS_X);
            arena.track(arena.world.spawn(taggedAt, Mannequin.class, false, Companions::mark));
            arena.track(arena.world.spawn(plainAt, Mannequin.class, false, fresh -> { }));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < JUDGE_AT) {
                return null;
            }
            long tagged = counted(arena, taggedAt, Mannequin.class, true);
            long plain = counted(arena, plainAt, Mannequin.class, false);
            String detail = Checks.fmt("tagged mannequins counted: %d (0); untagged: %d (1)", tagged, plain);
            return tagged == 0 && plain == 1 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /** The console's summon of a tagged mannequin, at the arena: none counted after it. The answer is not judged. */
    private static final class Summoned implements Check {
        private static final String SUMMON = "summon minecraft:mannequin ~ ~ ~ {Tags:[\"hallonia_companion\"]}";
        private Location at;
        private long before = -1;

        @Override
        public String id() {
            return "tagged_mannequin_summoned_does_not_enter";
        }

        @Override
        public String claim() {
            return "The console's " + SUMMON + ", run at the arena: no mannequin with the tag is there before it (0) or"
                    + " after it (0); the command's own answer is not judged";
        }

        @Override
        public int timeoutTicks() {
            return JUDGE_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            at = arena.at(0, 0, Arena.FACING_PLUS_X);
            before = counted(arena, at, Mannequin.class, true);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), String.format(Locale.ROOT,
                    "execute positioned %.1f %.1f %.1f run %s", at.getX(), at.getY(), at.getZ(), SUMMON));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < JUDGE_AT) {
                return null;
            }
            long after = counted(arena, at, Mannequin.class, true);
            String detail = Checks.fmt("tagged mannequins counted before: %d (0); after: %d (0)", before, after);
            return before == 0 && after == 0 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /** Mannequins only: an armour stand with the tag, added by code, enters (1 counted). Changes only on the owner's word. */
    private static final class ArmourStandEnters implements Check {
        private Location at;

        @Override
        public String id() {
            return "tagged_armour_stand_enters";
        }

        @Override
        public String claim() {
            return "An armour stand with the companion's tag, added by code with an id the plugin does not hold, enters"
                    + " (1 counted): the entry rule refuses mannequins only";
        }

        @Override
        public int timeoutTicks() {
            return JUDGE_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            at = arena.at(0, 0, Arena.FACING_PLUS_X);
            arena.track(arena.world.spawn(at, ArmorStand.class, Companions::mark));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < JUDGE_AT) {
                return null;
            }
            long stands = counted(arena, at, ArmorStand.class, true);
            String detail = Checks.fmt("tagged armour stands counted: %d (1)", stands);
            return stands == 1 ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /** A body the plugin's maker made is held and in the world; once taken out, its id is no longer held. */
    private static final class TakenOutIsNotHeld implements Check {
        private MannequinBody body;

        @Override
        public String id() {
            return "body_taken_out_is_not_held";
        }

        @Override
        public String claim() {
            return "A body made by the plugin's maker is in the world with its id held; after its take-out its id is not"
                    + " held and it is not in the world";
        }

        @Override
        public int timeoutTicks() {
            return JUDGE_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            Mannequin made = arena.track(CompanionBody.spawn(arena.held, "Ranger", arena.at(0, 0, Arena.FACING_PLUS_X),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            body = new MannequinBody(made, arena.held);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < JUDGE_AT) {
                return null;
            }
            Mannequin mannequin = body.mannequin();
            boolean heldBefore = arena.held.holds(mannequin.getUniqueId());
            boolean inBefore = body.isInTheWorld();
            body.takeOutOfTheWorld();
            boolean heldAfter = arena.held.holds(mannequin.getUniqueId());
            String detail = Checks.fmt("before the take-out: held %b (true), in the world %b (true); after it: held %b"
                    + " (false), in the world %b (false)", heldBefore, inBefore, heldAfter, body.isInTheWorld());
            boolean asExpected = heldBefore && inBefore && !heldAfter && !body.isInTheWorld();
            return asExpected ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }
}
