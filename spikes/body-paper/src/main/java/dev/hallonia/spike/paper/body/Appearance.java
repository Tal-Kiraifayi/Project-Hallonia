package dev.hallonia.spike.paper.body;

import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.Pose;
import dev.hallonia.spike.core.Posture;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.entity.Mannequin;

/**
 * How a companion's body looks: its skin, its pose, its arm's swing, and what it wears and holds from the pack. It
 * keeps no body of its own: each call is given the body it dresses, so a new body after an unload or a death looks as
 * the last one did.
 */
public final class Appearance {
    private final Supplier<CompanionPack> pack;
    private final Posture posture;
    private ResolvableProfile skin = Skins.builtIn(Skins.DEFAULT_BUILT_IN);

    public Appearance(Owner owner, Sleep sleep, Supplier<CompanionPack> pack, Consumer<String> say) {
        this.pack = pack;
        this.posture = new Posture(owner, sleep::isAsleep, say);
    }

    /** The skin every new body is made with. */
    public ResolvableProfile skin() {
        return skin;
    }

    /** The skin another companion has, for a companion that takes its place; set before its first body is made. */
    public void skinOf(Appearance other) {
        skin = other.skin;
    }

    /**
     * The skin from now on, on this body and every body after it. With no body (gone with its chunk, or not yet put
     * anywhere) there is none to change: its next body is made with this skin.
     */
    public void skin(ResolvableProfile newSkin, Mannequin body) {
        skin = newSkin;
        if (body == null) {
            return;
        }
        body.setProfile(newSkin);
    }

    /** A pose asked for by command lasts only while the companion stands idle; see {@link Posture}. */
    public void pose(org.bukkit.entity.Pose pose) {
        posture.ask(corePose(pose));
    }

    /** The core's pose for a game pose: its name in lower case, the word the log gives it. */
    public static Pose corePose(org.bukkit.entity.Pose pose) {
        return new Pose(pose.name().toLowerCase(Locale.ROOT));
    }

    /** The game's pose for a core pose: the one whose name is its word in upper case. */
    static org.bukkit.entity.Pose gamePose(Pose pose) {
        return org.bukkit.entity.Pose.valueOf(pose.word().toUpperCase(Locale.ROOT));
    }

    /** Once a tick, after the companion has decided what to do: the pose follows from it ({@link Posture#update}). */
    public void updatePose(BodyPose body, boolean fighting, boolean walking) {
        posture.update(body, fighting, walking);
    }

    /**
     * @platform.paper arm-swing: swingMainHand(). Seen in a client.
     * @platform.neoforge arm-swing: swing(InteractionHand.MAIN_HAND). Tested server side on 26.1.2.
     */
    public void swing(Mannequin body) {
        if (body == null) {
            return;
        }
        body.swingMainHand();
    }

    /** Puts in the body's hands and on the body what the pack says. */
    public void dress(Mannequin body) {
        pack.get().dress(body);
    }
}
