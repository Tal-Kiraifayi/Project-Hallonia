package dev.hallonia.spike;

import net.minecraft.nbt.CompoundTag;

/**
 * A skin built into the game, written in the game's own saved form of a mannequin's profile: every client already has
 * it, so nothing is fetched from the skin servers. The twin of the Paper spike's {@code Skins.builtIn}.
 *
 * @platform.neoforge skin: The saved form's "profile" key, a texture id and a model, loaded into the mannequin before
 *     anything else is set (MannequinMaker): Mannequin's own setters are private in 26.3, and the save format is the
 *     game's versioned way in. "wide" is the model Paper's PlayerTextures.SkinModel.CLASSIC writes. No access
 *     transformer, no reflection. Read back through the public Mannequin#getProfile. Tested headless
 *     (mannequin_made_where_and_as_asked).
 */
final class Skins {
    static final String DEFAULT_BUILT_IN = "sunny";

    private Skins() {
    }

    /** The saved form of a built-in skin's profile, by its name ("sunny", "alex", ...). */
    static CompoundTag builtIn(String name) {
        CompoundTag profile = new CompoundTag();
        profile.putString("texture", "minecraft:entity/player/wide/" + name);
        profile.putString("model", "wide");
        return profile;
    }
}
