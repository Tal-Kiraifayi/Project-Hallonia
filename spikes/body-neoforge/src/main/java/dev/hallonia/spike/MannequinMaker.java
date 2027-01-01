package dev.hallonia.spike;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Standing;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.storage.TagValueInput;

/**
 * Makes a companion's body on NeoForge, one mannequin with the companion's name and skin, for the core's presence rule
 * ({@link BodyMaker}). It reads no block.
 *
 * @param server the server whose levels the bodies go in
 * @param name the companion's name, on its name plate
 * @param skin the built-in skin each body wears ({@link Skins#builtIn})
 * @param held the server's held body ids, which each body's id joins before the body enters its level
 *
 * @platform.neoforge not-saved: No per-entity "not saved" member in 26.3: Entity#shouldBeSaved turns only on the
 *     removal reason, a passenger and a single-player vehicle, and EntityType#canSerialize is per type (26.3 source); a
 *     body is saved with its chunk like any mannequin (Tested on 26.3). The mod keeps the ids it holds instead (the
 *     core's HeldBodies, which this maker fills), and refuses at entry a tagged mannequin that comes from a save or
 *     whose id it does not hold (body-entry),
 *     so the saved copy does not come back. The maker drops a body's id on every way out that does not add the body
 *     (Read). At an ordinary stop the session takes every body out before the chunks are saved; a crash posts no
 *     stopping event, so the bodies are then saved with their chunks and refused at the next start (Read, 26.3 and
 *     NeoForge source, not run). Tested headless for the set (mannequin_taken_out_is_gone_and_not_held,
 *     mannequin_below_full_is_not_in_the_world) and for the refusal of the saved copy
 *     (session_tagged_mannequin_does_not_enter_unless_the_maker_added_it).
 */
record MannequinMaker(MinecraftServer server, String name, String skin, HeldBodies held)
        implements BodyMaker<MannequinBody> {
    /**
     * A new mannequin at the standing place, facing as it says, in this order: made; the saved form with the skin and
     * the hidden description line loaded first, because a load resets the position, the rotation, the name and the tags
     * (Entity#load); placed and turned, head and body too; tagged; named; its id held; added to the level. The id is
     * the game's own random one, never set. A place in a level that is not loaded is refused with an
     * {@link IllegalArgumentException}: the place came from the core's Ground, so that is a programming error. On every
     * way out that does not add the body, the level refusing it or the add throwing, its id is dropped again, so no id
     * stays held for a body nothing can take out. A body the level refuses is the answer empty, not a throw.
     *
     * @platform.neoforge body-refused: ServerLevel#addFreshEntity answers false when an EntityJoinLevelEvent listener
     *     cancelled the event; the entity is then in no section and not set removed. A body that entered and was
     *     killed in the same call is a dead body here, not a refused one as on Paper. Read (26.3 source, as for
     *     body-entry), and Tested by the check presence_waits_while_a_body_is_refused.
     * @platform.neoforge body-made-at: EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND), then snapTo at
     *     the place with its yaw and pitch, setYHeadRot and setYBodyRot to the same yaw (snapTo sets yaw and pitch
     *     only, Tested on 26.3), then ServerLevel#addFreshEntity. Tested headless (mannequin_made_where_and_as_asked).
     * @platform.neoforge name-plate: setCustomName(Component.literal(name)) and setCustomNameVisible(true), after the
     *     load. Tested headless (mannequin_made_where_and_as_asked).
     * @platform.neoforge hidden-description: The saved form's "hide_description" key, true, loaded with the skin: the
     *     setter is private in 26.3 and there is no public read. Read back by the saved form and by the synced values a
     *     client is sent on pairing (an empty optional text beside the name). Tested headless
     *     (mannequin_made_where_and_as_asked); what a client draws is a played case.
     */
    @Override
    public Optional<MannequinBody> make(Standing at) {
        Position place = at.at();
        ServerLevel level = Levels.named(server, place.world()).orElseThrow(() ->
                new IllegalArgumentException("No level named " + place.world() + " is loaded to make a body in"));
        Mannequin mannequin = madeOrRefused(EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND),
                place.world());
        load(mannequin, level);
        float yaw = at.facing().yaw();
        mannequin.snapTo(place.x(), place.y(), place.z(), yaw, at.facing().pitch());
        mannequin.setYHeadRot(yaw);
        mannequin.setYBodyRot(yaw);
        Companions.mark(mannequin);
        mannequin.setCustomName(Component.literal(name));
        mannequin.setCustomNameVisible(true);
        return isAdded(mannequin, () -> level.addFreshEntity(mannequin))
                ? Optional.of(new MannequinBody(mannequin, held)) : Optional.empty();
    }

    /**
     * Whether its level took the body, which is held from before it is added. If adding it throws, it is taken out
     * again and the throw goes on: the next try would otherwise stand a second body beside it. Apart so that a check
     * can throw once the body is in its level (mannequin_out_again_when_adding_it_throws).
     *
     * @platform.neoforge listener-throws: EntityJoinLevelEvent is posted before the level takes the body, but
     *     PlayerEvent.StartTracking after, for each player near it (ChunkMap#addEntity, ServerEntity#addPairing; 26.3
     *     and NeoForge source), and the bus passes a listener's throw on (LevelDoors). Tested headless with a throw
     *     that the check
     *     stages after the level has the body (mannequin_out_again_when_adding_it_throws, GitHub run 53077029701): the
     *     body is removed, not found by its level and not held. A real StartTracking listener: not run, Hypothesis.
     */
    boolean isAdded(Mannequin mannequin, BooleanSupplier adding) {
        held.add(mannequin.getUUID());
        boolean added = false;
        try {
            added = adding.getAsBoolean();
            return added;
        } catch (RuntimeException | Error threw) {
            try {
                mannequin.discard();
            } catch (RuntimeException whileTakingOut) {
                threw.addSuppressed(whileTakingOut);
            }
            throw threw;
        } finally {
            if (!added) {
                held.drop(mannequin.getUUID());
            }
        }
    }

    /**
     * What the game made, or the refusal, with its line, when it made nothing. Apart so that a check can hold the
     * refusal and its text (mannequin_made_where_and_as_asked): by reading, 26.3 makes no null for this type, as
     * EntityType#create answers null only for a type not enabled or not allowed in peaceful, and the mannequin is
     * neither.
     */
    static Mannequin madeOrRefused(Mannequin made, String world) {
        if (made == null) {
            throw new IllegalStateException("The game made no body for the companion in " + world);
        }
        return made;
    }

    /** Loads the saved form with exactly two keys: the skin's profile, and the description line hidden. */
    private void load(Mannequin mannequin, ServerLevel level) {
        CompoundTag form = new CompoundTag();
        form.put("profile", Skins.builtIn(skin));
        form.putBoolean("hide_description", true);
        ProblemReporter.Collector problems = new ProblemReporter.Collector();
        mannequin.load(TagValueInput.create(problems, level.registryAccess(), form));
        if (problems.hasAnyProblems()) {
            throw new IllegalStateException("The body's saved form did not load: " + problems.getReport());
        }
    }
}
