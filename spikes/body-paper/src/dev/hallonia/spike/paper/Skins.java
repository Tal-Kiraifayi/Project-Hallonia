package dev.hallonia.spike.paper;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.kyori.adventure.key.Key;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;

/**
 * The three ways a mannequin can be given a skin: a skin built into the game, a copy of a player's, or a lookup by name.
 *
 * @platform.paper skin: Paper's ResolvableProfile data-component type, set with Mannequin#setProfile. Seen in a client.
 * @platform.neoforge skin: The game's own ResolvableProfile, set with Mannequin#setProfile. Untested.
 */
final class Skins {
    static final String OWN = "own";
    static final String DEFAULT_BUILT_IN = "sunny";
    static final List<String> BUILT_IN = List.of("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri");
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private Skins() {
    }

    /** A skin every client already has, so nothing is fetched from the skin servers. */
    static ResolvableProfile builtIn(String name) {
        Key texture = Key.key(Key.MINECRAFT_NAMESPACE, "entity/player/wide/" + name);
        return ResolvableProfile.resolvableProfile()
                .skinPatch(patch -> patch.body(texture).model(PlayerTextures.SkinModel.CLASSIC))
                .build();
    }

    /** Returns null when the choice is neither "own", a built-in skin nor a valid player name. */
    static ResolvableProfile choose(String choice, Player owner) {
        String lower = choice.toLowerCase(Locale.ROOT);
        if (lower.equals(OWN)) {
            return ResolvableProfile.resolvableProfile(owner.getPlayerProfile());
        }
        if (BUILT_IN.contains(lower)) {
            return builtIn(lower);
        }
        if (PLAYER_NAME.matcher(choice).matches()) {
            return ResolvableProfile.resolvableProfile().name(choice).build();
        }
        return null;
    }
}
