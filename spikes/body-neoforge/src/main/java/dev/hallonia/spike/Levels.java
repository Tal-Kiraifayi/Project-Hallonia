package dev.hallonia.spike;

import dev.hallonia.spike.core.Position;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * The one place the mod names a level for the core and finds it again: by its dimension's id as text, such as
 * {@code minecraft:overworld}.
 *
 * @platform.neoforge join-world: Level.dimension().identifier() as text names a level in a position, unique among a
 *     server's levels; MinecraftServer#getLevel finds it again by that key, null if no such level is loaded. A name the
 *     game cannot read as an id (Identifier#tryParse) finds nothing and throws nothing. Tested headless
 *     (ground_terrain_by_dimension_name).
 */
final class Levels {
    private Levels() {
    }

    /** The loaded level with this dimension id; empty if none is loaded or the name is not an id. */
    static Optional<ServerLevel> named(MinecraftServer server, String name) {
        Identifier id = Identifier.tryParse(name);
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, id)));
    }

    /** Where this entity's feet are, for the core. */
    static Position positionOf(Entity entity) {
        return new Position(nameOf(entity.level()), entity.getX(), entity.getY(), entity.getZ());
    }

    /** This level's name for the core: its dimension's id as text. */
    static String nameOf(Level level) {
        return nameOf(level.dimension());
    }

    /** The name of the level of this dimension, loaded or not. */
    static String nameOf(ResourceKey<Level> dimension) {
        return dimension.identifier().toString();
    }
}
